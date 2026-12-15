package org.phioster.rootd.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.Dispatcher
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.phioster.rootd.core.DecodePlan
import org.phioster.rootd.core.FEED_USER_AGENT
import org.phioster.rootd.core.PICTURE_DISK_CAP_BYTES
import org.phioster.rootd.core.PICTURE_DISK_MAX_FILES
import org.phioster.rootd.core.PICTURE_MAX_BYTES
import org.phioster.rootd.core.PICTURE_MAX_DECODED_BYTES
import org.phioster.rootd.core.PICTURE_MEMORY_CAP_BYTES
import org.phioster.rootd.core.MissState
import org.phioster.rootd.core.PictureChoice
import org.phioster.rootd.core.PictureKind
import org.phioster.rootd.core.PictureMisses
import org.phioster.rootd.core.addDenied
import org.phioster.rootd.core.cacheFileName
import org.phioster.rootd.core.decodePlan
import org.phioster.rootd.core.evictOrder
import org.phioster.rootd.core.isCacheEntryName
import org.phioster.rootd.core.markerHash
import org.phioster.rootd.core.markerName
import org.phioster.rootd.core.parseDenyList
import org.phioster.rootd.core.pictureRedirectHop
import org.phioster.rootd.core.pictureRequestUrl

/**
 * The news page's pictures (spec 7.15): decoded pictures in memory (LRU, 12 MB by bitmap bytes, none over 8 MB),
 * the downloaded files in `cacheDir/news-img/` (≤ 30 MB and ≤ 600 files with the temp files counted, least
 * recently used deleted after each write, touched on read). Downloads: `https` only (`http` asked as `https`, no
 * IPv4 hosts, redirects only to such addresses), `User-Agent` only, no cookies, 10 s, ≤ 4 MB, at most 3 at once,
 * each started no sooner than 150 ms after memory and disk missed (a row that leaves the list meanwhile is
 * cancelled and asks nothing); at most 2 decodes at once, each planned from the bounds ([decodePlan]).
 * Misses per address and kind: a failure blocks 10 minutes, an unusable picture this process. A picture whose
 * first decode never returned (a native crash) is put on a deny list on disk and never downloaded again. Also
 * remembers, for the process, what each news row ended with. Nothing here throws but cancellation; nothing runs
 * unless asked.
 */
class NewsImages(context: Context, private val scope: CoroutineScope) {
    private val dir = File(context.applicationContext.cacheDir, "news-img")
    private val denyFile = File(dir, DENY_FILE)
    private val memory = object : LruCache<String, ImageBitmap>(PICTURE_MEMORY_CAP_BYTES) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.asAndroidBitmap().allocationByteCount
    }
    private val misses = PictureMisses()
    private val downloads = Semaphore(MAX_DOWNLOADS)
    private val decodes = Semaphore(MAX_DECODES)
    private val diskLock = Mutex()
    private val tmpCount = AtomicLong()
    private val perUrl = HashMap<String, UrlLock>()
    private var prepared = false
    @Volatile
    private var denied: Set<String> = emptySet()
    private val rows = object : LinkedHashMap<String, PictureChoice>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PictureChoice>?): Boolean = size > MAX_ROWS
    }

    // Redirects are followed here, not by OkHttp, and only to an address pictureRedirectHop takes (https, a real
    // host name, no IP literal); any other is not followed and the 3xx counts as a failure.
    private val client by lazy {
        OkHttpClient.Builder()
            .callTimeout(CALL_TIMEOUT_S, TimeUnit.SECONDS)
            .cache(null)
            .cookieJar(CookieJar.NO_COOKIES)
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor { chain -> followSafeRedirects(chain) }
            .dispatcher(Dispatcher().apply { maxRequests = MAX_DOWNLOADS; maxRequestsPerHost = MAX_DOWNLOADS })
            .build()
    }

    /**
     * What one try gave: the picture; [Gone]: the address answered without a usable picture (404/410, not a
     * picture, unusable for the kind); [Unavailable]: nothing is known (offline, timeout, other answers, memory,
     * the folder cleared meanwhile); [Disk]: our own file could not be written.
     */
    sealed interface Outcome {
        class Ok(val bitmap: ImageBitmap) : Outcome
        data object Gone : Outcome
        data object Unavailable : Outcome
        data object Disk : Outcome
    }

    /** The decoded picture if it is in memory; no IO, safe to call while composing. */
    fun peek(url: String, wantW: Int, wantH: Int): ImageBitmap? = memory.get(memoryKey(url, wantW, wantH))

    /** True while [url] as [kind] is remembered as failed (10 minutes) or unusable (this process). */
    fun blocked(url: String, kind: PictureKind): Boolean = misses.blocks(url, kind, System.currentTimeMillis())

    /** Whether [url] as [kind] is blocked now, and whether definitely (see [PictureMisses]). */
    fun missState(url: String, kind: PictureKind): MissState = misses.state(url, kind, System.currentTimeMillis())

    /** A row tried again on a new visit asks its inconclusive candidates again. */
    fun forgetMiss(url: String, kind: PictureKind) {
        misses.forget(url, kind)
    }

    /** What row [rowKey] with its own picture [image] ended with in this process, or null. */
    fun settledRow(rowKey: String, image: String?): PictureChoice? = synchronized(rows) { rows[rowKey + "\n" + image] }

    fun settleRow(rowKey: String, image: String?, choice: PictureChoice) {
        synchronized(rows) { rows[rowKey + "\n" + image] = choice }
    }

    /** Pull to refresh: failed addresses are asked again (unusable pictures stay refused). */
    fun clearFailures() {
        misses.clearTransient()
    }

    /** Drops the decoded pictures (the files stay). */
    fun trim() {
        memory.evictAll()
    }

    /**
     * One picture of [kind], decoded for a [wantW]×[wantH] px slot ([hero]: kept in full colour): memory, then
     * disk, then the network.
     */
    suspend fun fetch(url: String, kind: PictureKind, wantW: Int, wantH: Int, hero: Boolean): Outcome {
        val key = memoryKey(url, wantW, wantH)
        memory.get(key)?.let { return Outcome.Ok(it) }
        if (blocked(url, kind)) return Outcome.Unavailable
        return try {
            withContext(Dispatchers.IO) { oneAtATime(url) { fetchLocked(url, key, kind, wantW, wantH, hero) } }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "picture failed: $t")
            misses.record(url, kind, System.currentTimeMillis(), permanent = false)
            Outcome.Unavailable
        }
    }

    private suspend fun fetchLocked(url: String, key: String, kind: PictureKind, wantW: Int, wantH: Int, hero: Boolean): Outcome {
        // Another row may have brought it in while this one waited for the address.
        memory.get(key)?.let { return Outcome.Ok(it) }
        if (blocked(url, kind)) return Outcome.Unavailable
        prepareOnce()
        val name = cacheFileName(url)
        val file = File(dir, name)
        if (name in denied) {
            file.delete()
            return miss(url, kind, permanent = true, Outcome.Gone)
        }
        if (file.isFile) {
            when (val d = decodeMarked(file, name, kind, wantW, wantH, hero)) {
                is Decoded.Ok -> {
                    file.setLastModified(System.currentTimeMillis())
                    return keep(url, kind, key, d.bitmap)
                }
                // A good file, only not for this kind (a site icon asked as an own picture): it stays.
                Decoded.KindRefused -> return miss(url, kind, permanent = true, Outcome.Gone)
                Decoded.Failed -> return miss(url, kind, permanent = false, Outcome.Unavailable)
                Decoded.BadFile -> {
                    // Gone meanwhile (evicted): just not there. Still there: a bad file, never read again.
                    if (!file.exists()) return Outcome.Unavailable
                    file.delete()
                    return miss(url, kind, permanent = true, Outcome.Gone)
                }
            }
        }
        val target = pictureRequestUrl(url) ?: return miss(url, kind, permanent = true, Outcome.Gone)
        // Asked by a composed row in view or just below it; one that leaves the list within this time is
        // cancelled here and asks nothing.
        delay(REQUEST_DELAY_MS)
        val tmp = File(dir, name + "." + tmpCount.incrementAndGet() + ".tmp")
        try {
            // Each time: the folder may have been cleared while RootD runs.
            dir.mkdirs()
            when (downloads.withPermit { download(target, tmp) }) {
                Fetched.SAVED -> Unit
                Fetched.NOT_FOUND -> return miss(url, kind, permanent = false, Outcome.Gone)
                Fetched.REFUSED -> return miss(url, kind, permanent = true, Outcome.Gone)
                Fetched.FAILED -> return miss(url, kind, permanent = false, Outcome.Unavailable)
                // Our disk, not the address: no miss.
                Fetched.NOT_WRITTEN -> return Outcome.Disk
                // The file could not even be opened: nothing is known (this visit only), no miss.
                Fetched.NOT_OPENED -> return Outcome.Unavailable
            }
            // The folder was cleared during the download: nothing is known about the picture.
            if (!tmp.isFile) return Outcome.Unavailable
            val d = decodeMarked(tmp, name, kind, wantW, wantH, hero)
            if (d == Decoded.BadFile && !tmp.isFile) return Outcome.Unavailable
            return when (d) {
                is Decoded.Ok -> {
                    try {
                        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                        scheduleEviction()
                    } catch (e: IOException) {
                        Log.w(TAG, "picture not kept on disk: $e")
                    }
                    keep(url, kind, key, d.bitmap)
                }
                Decoded.KindRefused, Decoded.BadFile -> miss(url, kind, permanent = true, Outcome.Gone)
                Decoded.Failed -> miss(url, kind, permanent = false, Outcome.Unavailable)
            }
        } finally {
            tmp.delete()
        }
    }

    /**
     * [decode] with a marker file standing meanwhile (one per picture; one fetch per address runs at a time).
     * Found at the next process's first use, the decode never returned (the process died in the decoder), and
     * the picture goes on the deny list.
     */
    private suspend fun decodeMarked(file: File, name: String, kind: PictureKind, wantW: Int, wantH: Int, hero: Boolean): Decoded {
        val marker = File(dir, markerName(name))
        runCatching { marker.createNewFile() }
        return try {
            decode(file, kind, wantW, wantH, hero)
        } finally {
            marker.delete()
        }
    }

    /** A [Outcome.Gone] miss is definite (also a 404 that blocks 10 minutes), any other inconclusive. */
    private fun miss(url: String, kind: PictureKind, permanent: Boolean, out: Outcome): Outcome {
        misses.record(url, kind, System.currentTimeMillis(), permanent, definite = out == Outcome.Gone)
        return out
    }

    private fun keep(url: String, kind: PictureKind, key: String, bitmap: ImageBitmap): Outcome {
        // Never an entry larger than the cache: it would push out everything, itself included.
        if (bitmap.asAndroidBitmap().allocationByteCount <= memory.maxSize()) memory.put(key, bitmap)
        misses.forget(url, kind)
        return Outcome.Ok(bitmap)
    }

    private sealed interface Decoded {
        class Ok(val bitmap: ImageBitmap) : Decoded
        /** The bounds are fine as a picture but not for this kind, or too large to plan. */
        data object KindRefused : Decoded
        /** Not a picture the platform can read. */
        data object BadFile : Decoded
        /** Out of memory or another failure that says nothing about the file. */
        data object Failed : Decoded
    }

    /**
     * Two passes: the bounds, then the plan ([decodePlan]: an own picture only its crop region where the format
     * has a region decoder, else the whole picture sampled; never over 8 MB). Opaque JPEG thumbnails as RGB_565,
     * the hero and anything that may have alpha as ARGB_8888. Animated GIF/WebP give their first frame.
     */
    private suspend fun decode(file: File, kind: PictureKind, wantW: Int, wantH: Int, hero: Boolean): Decoded =
        decodes.withPermit {
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, bounds)
                val w = bounds.outWidth
                val h = bounds.outHeight
                if (w <= 0 || h <= 0) return@withPermit Decoded.BadFile
                val jpeg = bounds.outMimeType == "image/jpeg"
                // JPEG has no alpha; for other formats the bounds pass does not say, so they keep it.
                val config = if (jpeg && !hero) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
                val regionPlan = decodePlan(kind, w, h, jpeg, wantW, wantH, crop = true) ?: return@withPermit Decoded.KindRefused
                val fromRegion = regionPlan.region?.let { decodeRegion(file, regionPlan, config) }
                val bitmap = fromRegion ?: run {
                    val plan = decodePlan(kind, w, h, jpeg, wantW, wantH, crop = false) ?: return@withPermit Decoded.KindRefused
                    val options = BitmapFactory.Options().apply {
                        inSampleSize = plan.sample
                        inPreferredConfig = config
                    }
                    BitmapFactory.decodeFile(file.path, options)
                } ?: return@withPermit Decoded.BadFile
                if (bitmap.width <= 0 || bitmap.height <= 0 || bitmap.allocationByteCount > PICTURE_MAX_DECODED_BYTES) {
                    bitmap.recycle()
                    return@withPermit Decoded.KindRefused
                }
                bitmap.prepareToDraw()
                Decoded.Ok(bitmap.asImageBitmap())
            } catch (e: OutOfMemoryError) {
                Log.w(TAG, "picture too large for memory now")
                Decoded.Failed
            } catch (t: Throwable) {
                Log.w(TAG, "picture did not decode: $t")
                Decoded.Failed
            }
        }

    /** Only [plan]'s region; null when the format has no region decoder (GIF, …) or the region fails. */
    private fun decodeRegion(file: File, plan: DecodePlan, config: Bitmap.Config): Bitmap? {
        val r = plan.region ?: return null
        val decoder = try {
            BitmapRegionDecoder.newInstance(file.path)
        } catch (e: IOException) {
            return null
        }
        return try {
            val options = BitmapFactory.Options().apply {
                inSampleSize = plan.sample
                inPreferredConfig = config
            }
            decoder.decodeRegion(Rect(r.x, r.y, r.x + r.w, r.y + r.h), options)
        } finally {
            decoder.recycle()
        }
    }

    private enum class Fetched { SAVED, NOT_FOUND, REFUSED, FAILED, NOT_OPENED, NOT_WRITTEN }

    /**
     * At most [PICTURE_MAX_REDIRECTS] redirects, each target decided by [pictureRedirectHop] before anything
     * connects to it; one it refuses (or OkHttp cannot read) ends here with the 3xx, a failure.
     */
    private fun followSafeRedirects(chain: Interceptor.Chain): Response {
        var response = chain.proceed(chain.request())
        var hops = 0
        while (response.isRedirect) {
            val next = pictureRedirectHop(response.request.url.toString(), response.header("Location"), hops)
                ?.toHttpUrlOrNull() ?: return response
            response.close()
            response = chain.proceed(response.request.newBuilder().url(next).build())
            hops++
        }
        return response
    }

    /** Queued on OkHttp's dispatcher; cancelling the coroutine cancels the call. */
    private suspend fun download(url: String, to: File): Fetched {
        val request = Request.Builder().url(url).header("User-Agent", FEED_USER_AGENT).build()
        return suspendCancellableCoroutine { cont ->
            val call = client.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    cont.resume(Fetched.FAILED)
                }

                override fun onResponse(call: Call, response: Response) {
                    // Never throw out of here: OkHttp rethrows on its own thread, which would end the process.
                    val got = try {
                        response.use { save(it, to) }
                    } catch (t: Throwable) {
                        Fetched.FAILED
                    }
                    cont.resume(got)
                }
            })
        }
    }

    /**
     * The body into [to], at most [PICTURE_MAX_BYTES] counted while streaming; text and SVG are refused. Only
     * 404/410 say the picture is not there; any other answer says nothing.
     */
    private fun save(response: Response, to: File): Fetched {
        if (!response.isSuccessful) return if (response.code == 404 || response.code == 410) Fetched.NOT_FOUND else Fetched.FAILED
        val body = response.body ?: return Fetched.FAILED
        if (body.contentLength() > PICTURE_MAX_BYTES) return Fetched.REFUSED
        val type = body.contentType()
        if (type != null && (type.type == "text" || "svg" in type.subtype)) return Fetched.REFUSED
        // The folder may have been cleared between `mkdirs` and here: made again once.
        val out = try {
            FileOutputStream(to)
        } catch (e: IOException) {
            try {
                to.parentFile?.mkdirs()
                FileOutputStream(to)
            } catch (e2: IOException) {
                return Fetched.NOT_OPENED
            }
        }
        return out.use { copy(body.byteStream(), it) }
    }

    private fun copy(input: InputStream, out: FileOutputStream): Fetched {
        var total = 0L
        val buf = ByteArray(READ_CHUNK)
        input.use {
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > PICTURE_MAX_BYTES) return Fetched.REFUSED
                try {
                    out.write(buf, 0, n)
                } catch (e: IOException) {
                    return Fetched.NOT_WRITTEN
                }
            }
        }
        return if (total > 0) Fetched.SAVED else Fetched.REFUSED
    }

    /**
     * Once per process, before the first download (on IO): the folder exists, temp files a killed process left
     * are gone, and the marker of a decode that never returned puts its picture on the deny list.
     */
    @Synchronized
    private fun prepareOnce() {
        if (prepared) return
        prepared = true
        try {
            dir.mkdirs()
            val files = dir.listFiles().orEmpty()
            val crashed = files.mapNotNull { markerHash(it.name) }
            for (f in files) if (f.name.endsWith(".tmp") || markerHash(f.name) != null) f.delete()
            val old = if (denyFile.isFile && denyFile.length() <= DENY_FILE_MAX_BYTES) parseDenyList(denyFile.readText()) else emptyList()
            val list = addDenied(old, crashed)
            if (crashed.isNotEmpty()) {
                Log.w(TAG, "a picture decode never returned: ${crashed.size} picture(s) denied")
                val tmp = File(dir, DENY_FILE + ".w")
                tmp.writeText(list.joinToString("\n"))
                Files.move(tmp.toPath(), denyFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            }
            denied = list.toHashSet()
        } catch (t: Throwable) {
            Log.w(TAG, "picture folder not prepared: $t")
        }
    }

    private fun scheduleEviction() {
        scope.launch(Dispatchers.IO) {
            try {
                diskLock.withLock { evict() }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "picture cache eviction failed", t)
            }
        }
    }

    /**
     * Deletes stale temp files (over a minute old), then the least recently used pictures until the folder holds
     * at most 30 MB (temp files counted) and 600 pictures.
     */
    private fun evict() {
        val now = System.currentTimeMillis()
        val all = dir.listFiles() ?: return
        var pinned = 0L
        for (t in all) if (t.isFile && t.name.endsWith(".tmp")) {
            if (now - t.lastModified() > STALE_TMP_MS) t.delete() else pinned += t.length()
        }
        val files = all.filter { it.isFile && isCacheEntryName(it.name) }
        val sizes = files.associate { it.name to it.length() }
        val drop = evictOrder(files.map { it.name to it.lastModified() }, sizes, PICTURE_DISK_CAP_BYTES, PICTURE_DISK_MAX_FILES, pinned)
        for (name in drop) File(dir, name).delete()
    }

    /** One fetch per address at a time: rows sharing a picture (a source's logo) wait and then find it in memory. */
    private suspend fun <T> oneAtATime(url: String, block: suspend () -> T): T {
        val lock = synchronized(perUrl) { perUrl.getOrPut(url) { UrlLock() }.also { it.users++ } }
        try {
            return lock.mutex.withLock { block() }
        } finally {
            synchronized(perUrl) { if (--lock.users == 0) perUrl.remove(url) }
        }
    }

    private class UrlLock {
        val mutex = Mutex()
        var users = 0
    }

    private fun memoryKey(url: String, wantW: Int, wantH: Int) = "${wantW}x$wantH $url"

    private companion object {
        const val TAG = "NewsImages"
        const val CALL_TIMEOUT_S = 10L
        const val MAX_DOWNLOADS = 3
        const val MAX_DECODES = 2
        const val READ_CHUNK = 8_192
        const val STALE_TMP_MS = 60_000L
        const val REQUEST_DELAY_MS = 150L
        const val MAX_ROWS = 2_000
        const val DENY_FILE = "deny-list"
        const val DENY_FILE_MAX_BYTES = 64_000L
    }
}
