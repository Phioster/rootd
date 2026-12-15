package org.phioster.rootd.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.phioster.rootd.core.FEED_USER_AGENT
import org.phioster.rootd.core.PICTURE_DISK_CAP_BYTES
import org.phioster.rootd.core.PICTURE_MAX_BYTES
import org.phioster.rootd.core.PICTURE_MEMORY_CAP_BYTES
import org.phioster.rootd.core.PictureKind
import org.phioster.rootd.core.PictureMisses
import org.phioster.rootd.core.cacheFileName
import org.phioster.rootd.core.evictOrder
import org.phioster.rootd.core.feedRequestUrl
import org.phioster.rootd.core.pictureBoundsOk
import org.phioster.rootd.core.sampleSize

/**
 * The news page's pictures (spec 7.15): decoded pictures in memory (LRU, 12 MB by bitmap bytes), the downloaded
 * files in `cacheDir/news-img/` (≤ 30 MB, least recently used deleted after each write, touched on read).
 * Downloads: `https` only (`http` asked as `https`), `User-Agent` only, no cookies, 10 s, ≤ 4 MB, at most 3 at
 * once; at most 2 decodes at once. A failed download is not asked again for 10 minutes; a picture that does not
 * decode or is unusable for its kind ([pictureBoundsOk]) is not asked again in this process. Nothing here throws
 * but cancellation; nothing runs unless asked.
 */
class NewsImages(context: Context, private val scope: CoroutineScope) {
    private val dir = File(context.applicationContext.cacheDir, "news-img")
    private val memory = object : LruCache<String, ImageBitmap>(PICTURE_MEMORY_CAP_BYTES) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.asAndroidBitmap().allocationByteCount
    }
    private val misses = PictureMisses()
    private val downloads = Semaphore(MAX_DOWNLOADS)
    private val decodes = Semaphore(MAX_DECODES)
    private val diskLock = Mutex()
    private val prepared = AtomicBoolean(false)
    private val tmpCount = AtomicLong()
    private val perUrl = HashMap<String, UrlLock>()

    // Redirects within https only: an https -> http redirect is not followed and counts as a failure.
    private val client by lazy {
        OkHttpClient.Builder()
            .callTimeout(CALL_TIMEOUT_S, TimeUnit.SECONDS)
            .cache(null)
            .cookieJar(CookieJar.NO_COOKIES)
            .followRedirects(true)
            .followSslRedirects(false)
            .dispatcher(Dispatcher().apply { maxRequests = MAX_DOWNLOADS; maxRequestsPerHost = MAX_DOWNLOADS })
            .build()
    }

    /** What one try gave: the picture; [Gone] (the address answered, but with no usable picture); [Unavailable]. */
    sealed interface Outcome {
        class Ok(val bitmap: ImageBitmap) : Outcome
        data object Gone : Outcome
        data object Unavailable : Outcome
    }

    /** The decoded picture if it is in memory; no IO, safe to call while composing. */
    fun peek(url: String, wantW: Int, wantH: Int): ImageBitmap? = memory.get(memoryKey(url, wantW, wantH))

    /** True while [url] is remembered as failed (10 minutes) or unusable (this process). */
    fun blocked(url: String): Boolean = misses.blocks(url, System.currentTimeMillis())

    /** The item's own picture at [wantW]×[wantH] px, or null for "no picture". Never throws but cancellation. */
    suspend fun load(url: String, wantW: Int, wantH: Int): ImageBitmap? =
        (fetch(url, PictureKind.OWN, wantW, wantH) as? Outcome.Ok)?.bitmap

    /** Drops the decoded pictures (the files stay). */
    fun trim() {
        memory.evictAll()
    }

    /** One picture of [kind], decoded for a [wantW]×[wantH] px slot: memory, then disk, then the network. */
    suspend fun fetch(url: String, kind: PictureKind, wantW: Int, wantH: Int): Outcome {
        val key = memoryKey(url, wantW, wantH)
        memory.get(key)?.let { return Outcome.Ok(it) }
        if (blocked(url)) return Outcome.Unavailable
        return try {
            withContext(Dispatchers.IO) { oneAtATime(url) { fetchLocked(url, key, kind, wantW, wantH) } }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "picture failed: $t")
            misses.record(url, System.currentTimeMillis(), permanent = false)
            Outcome.Unavailable
        }
    }

    private suspend fun fetchLocked(url: String, key: String, kind: PictureKind, wantW: Int, wantH: Int): Outcome {
        // Another row may have brought it in while this one waited for the address.
        memory.get(key)?.let { return Outcome.Ok(it) }
        if (blocked(url)) return Outcome.Unavailable
        prepareOnce()
        val file = File(dir, cacheFileName(url))
        if (file.isFile) {
            val bitmap = decode(file, kind, wantW, wantH)
            if (bitmap != null) {
                file.setLastModified(System.currentTimeMillis())
                return keep(url, key, bitmap)
            }
            // Gone meanwhile (evicted): just not there. Still there: a bad file, never read again.
            if (!file.exists()) return Outcome.Unavailable
            file.delete()
            misses.record(url, System.currentTimeMillis(), permanent = true)
            return Outcome.Gone
        }
        val target = feedRequestUrl(url) ?: run {
            misses.record(url, System.currentTimeMillis(), permanent = true)
            return Outcome.Gone
        }
        val tmp = File(dir, file.name + "." + tmpCount.incrementAndGet() + ".tmp")
        try {
            when (downloads.withPermit { download(target, tmp) }) {
                Fetched.FAILED -> {
                    misses.record(url, System.currentTimeMillis(), permanent = false)
                    return Outcome.Unavailable
                }
                Fetched.REFUSED -> {
                    misses.record(url, System.currentTimeMillis(), permanent = false)
                    return Outcome.Gone
                }
                Fetched.SAVED -> Unit
            }
            val bitmap = decode(tmp, kind, wantW, wantH) ?: run {
                misses.record(url, System.currentTimeMillis(), permanent = true)
                return Outcome.Gone
            }
            try {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                scheduleEviction()
            } catch (e: IOException) {
                Log.w(TAG, "picture not kept on disk: $e")
            }
            return keep(url, key, bitmap)
        } finally {
            tmp.delete()
        }
    }

    private fun keep(url: String, key: String, bitmap: ImageBitmap): Outcome {
        memory.put(key, bitmap)
        misses.forget(url)
        return Outcome.Ok(bitmap)
    }

    /**
     * Two passes: the bounds first (refused when [pictureBoundsOk] says so), then the picture sampled down to at
     * most about twice the slot ([sampleSize]), opaque JPEGs as RGB_565. Animated GIF/WebP give their first
     * frame; SVG or anything unknown gives null; so does any failure, out of memory included.
     */
    private suspend fun decode(file: File, kind: PictureKind, wantW: Int, wantH: Int): ImageBitmap? =
        decodes.withPermit {
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, bounds)
                if (!pictureBoundsOk(kind, bounds.outWidth, bounds.outHeight)) return@withPermit null
                val options = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, wantW, wantH)
                    inPreferredConfig = if (bounds.outMimeType == "image/jpeg") Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
                }
                val bitmap = BitmapFactory.decodeFile(file.path, options) ?: return@withPermit null
                if (bitmap.width <= 0 || bitmap.height <= 0) return@withPermit null
                bitmap.prepareToDraw()
                bitmap.asImageBitmap()
            } catch (t: Throwable) {
                Log.w(TAG, "picture did not decode: $t")
                null
            }
        }

    private enum class Fetched { SAVED, REFUSED, FAILED }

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

    /** The body into [to], at most [PICTURE_MAX_BYTES] counted while streaming; text and SVG are refused. */
    private fun save(response: Response, to: File): Fetched {
        if (!response.isSuccessful) return if (response.code in 300..499) Fetched.REFUSED else Fetched.FAILED
        val body = response.body ?: return Fetched.FAILED
        if (body.contentLength() > PICTURE_MAX_BYTES) return Fetched.REFUSED
        val type = body.contentType()
        if (type != null && (type.type == "text" || "svg" in type.subtype)) return Fetched.REFUSED
        var total = 0L
        body.byteStream().use { input ->
            FileOutputStream(to).use { out ->
                val buf = ByteArray(READ_CHUNK)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > PICTURE_MAX_BYTES) return Fetched.REFUSED
                    out.write(buf, 0, n)
                }
            }
        }
        return if (total > 0) Fetched.SAVED else Fetched.REFUSED
    }

    /** The folder exists; temp files a killed process left behind are gone. Once per process, on IO. */
    private fun prepareOnce() {
        if (!prepared.compareAndSet(false, true)) return
        dir.mkdirs()
        dir.listFiles()?.forEach { if (it.name.endsWith(".tmp")) it.delete() }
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

    /** Deletes the least recently used files until the folder is under 30 MB, and stale temp files. */
    private fun evict() {
        val now = System.currentTimeMillis()
        val all = dir.listFiles() ?: return
        val (tmps, files) = all.filter { it.isFile }.partition { it.name.endsWith(".tmp") }
        for (t in tmps) if (now - t.lastModified() > STALE_TMP_MS) t.delete()
        val sizes = files.associate { it.name to it.length() }
        for (name in evictOrder(files.map { it.name to it.lastModified() }, sizes, PICTURE_DISK_CAP_BYTES)) {
            File(dir, name).delete()
        }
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
    }
}
