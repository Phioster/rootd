package org.phioster.rootd.data

import android.content.Context
import android.util.Log
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.Buffer
import org.phioster.rootd.core.FEED_MAX_BYTES
import org.phioster.rootd.core.FEED_USER_AGENT
import org.phioster.rootd.core.FeedCheck
import org.phioster.rootd.core.FeedRequest
import org.phioster.rootd.core.FeedStatus
import org.phioster.rootd.core.NEWS_CACHE_MAX_BYTES
import org.phioster.rootd.core.NewsCache
import org.phioster.rootd.core.NewsItem
import org.phioster.rootd.core.RootdSettings
import org.phioster.rootd.core.SourceFetch
import org.phioster.rootd.core.SourceLogo
import org.phioster.rootd.core.decodeFeedBytes
import org.phioster.rootd.core.decodeNewsCache
import org.phioster.rootd.core.encodeNewsCache
import org.phioster.rootd.core.feedCheck
import org.phioster.rootd.core.feedRequestUrl
import org.phioster.rootd.core.feedStatus
import org.phioster.rootd.core.feedValidator
import org.phioster.rootd.core.foldNewsRefresh
import org.phioster.rootd.core.hasNewSource
import org.phioster.rootd.core.knownSourceIds
import org.phioster.rootd.core.mergeNews
import org.phioster.rootd.core.newsFetchPlan
import org.phioster.rootd.core.reportedLogo
import org.phioster.rootd.core.scanFeed
import org.phioster.rootd.core.shouldRefreshNews

/**
 * The news page's state (spec 7.15). [loaded] is false until `news.json` was read; [offline]: every source
 * asked by the last refresh of this process failed; [logos]: the remembered logo state per source id, for
 * `fallbackFor` (Task 5).
 */
data class NewsState(
    val items: List<NewsItem>,
    val fetchedMs: Long,
    val loading: Boolean,
    val offline: Boolean,
    val loaded: Boolean,
    val logos: Map<String, SourceLogo> = emptyMap(),
)

/**
 * The news feeds on the app scope. Nothing runs by itself: the cache is read at the first use of [state], a
 * refresh only on [pageShown] (15-minute rule), [refresh] or [sourcesChanged]. Every request goes to an enabled
 * source's feed address, at most 4 at once, 10 s each, 25 s for all; a failing source never touches the others.
 */
class NewsRepository(
    context: Context,
    private val scope: CoroutineScope,
    private val settings: () -> RootdSettings,
) {
    private val file = File(context.applicationContext.filesDir, "news.json")
    private val client by lazy {
        OkHttpClient.Builder()
            .callTimeout(CALL_TIMEOUT_S, TimeUnit.SECONDS)
            .cache(null)
            .cookieJar(CookieJar.NO_COOKIES)
            .followRedirects(true)
            .followSslRedirects(true)
            .dispatcher(Dispatcher().apply { maxRequests = MAX_PARALLEL; maxRequestsPerHost = MAX_PARALLEL })
            .build()
    }

    private val mutable = MutableStateFlow(NewsState(emptyList(), 0L, loading = false, offline = false, loaded = false))
    private val loadDone = CompletableDeferred<Unit>()
    /** Guards [cache] and [known]; never held across a request. */
    private val cacheLock = Mutex()
    private val writeLock = Mutex()
    private var cache = EMPTY
    /** Source ids asked in this process or known from the cache; an enabled one outside it is new. */
    private var known: Set<String> = emptySet()
    private val running = AtomicBoolean(false)
    private val refreshAfterRun = AtomicBoolean(false)

    val state: StateFlow<NewsState> by lazy {
        scope.launch(Dispatchers.IO) { load() }
        mutable.asStateFlow()
    }

    /** The page became visible: a refresh when the last attempt is 15 minutes old; on a safe start only the cache. */
    fun pageShown(safeStart: Boolean) {
        state
        if (!safeStart) launchRefresh(force = false)
    }

    /** The owner pulled the list or tapped the header: a refresh now, unless one is running or nothing is enabled. */
    fun refresh() {
        state
        launchRefresh(force = true)
    }

    /** The sources were switched or edited: re-merges at once (disabled sources vanish), refreshes if one is new. */
    fun sourcesChanged() {
        state
        scope.launch(Dispatchers.Default) {
            try {
                loadDone.await()
                val sources = settings().newsSources
                val isNew = cacheLock.withLock {
                    cache = cache.copy(items = mergeNews(cache.items, emptyMap(), sources, System.currentTimeMillis()))
                    hasNewSource(sources, known)
                }
                publish(offline = null)
                if (isNew) {
                    refreshAfterRun.set(true)
                    launchRefresh(force = true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "re-merge failed", t)
            }
        }
    }

    /**
     * Task 5's loader tried [url] as a logo of [sourceId]: the site icon's result or a failed feed logo is
     * remembered and saved with the next cache write.
     */
    fun reportLogo(sourceId: String, url: String, ok: Boolean) {
        state
        scope.launch(Dispatchers.Default) {
            try {
                loadDone.await()
                val source = settings().newsSources.firstOrNull { it.id == sourceId } ?: return@launch
                val changed = cacheLock.withLock {
                    val old = cache.logos[sourceId]
                    val new = reportedLogo(source, old, url, ok, System.currentTimeMillis())
                    if (new != old) cache = cache.copy(logos = cache.logos + (sourceId to new))
                    new != old
                }
                if (changed) publish(offline = null)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "logo report failed", t)
            }
        }
    }

    /** `[+ feed]`'s one fetch of [url] (no validator, nothing kept). */
    suspend fun check(url: String): FeedCheck {
        val target = feedRequestUrl(url) ?: return FeedCheck.BAD_ADDRESS
        return try {
            val got = withTimeoutOrNull(BUDGET_MS) { download(FeedRequest("check", target, null)) }
            val body = got as? Download.Body
            withContext(Dispatchers.Default) {
                val text = body?.let { decodeFeedBytes(it.bytes, it.contentType) }
                feedCheck(url, text, body != null)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "feed check failed", t)
            FeedCheck.UNREACHABLE
        }
    }

    // ------------------------------------------------------------------ refresh

    private fun launchRefresh(force: Boolean) {
        val s = settings()
        // Nothing to ask (news off, no enabled source): no request, no attempt, no `loading`.
        if (newsFetchPlan(s.newsEnabled, s.newsSources, EMPTY).isEmpty()) {
            refreshAfterRun.set(false)
            return
        }
        // While one runs, a request from sourcesChanged is kept in refreshAfterRun and runs after it.
        if (!running.compareAndSet(false, true)) return
        refreshAfterRun.set(false)
        if (force) mutable.update { it.copy(loading = true) }
        scope.launch(Dispatchers.IO) {
            try {
                loadDone.await()
                runRefresh(force)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "news refresh failed", t)
            } finally {
                mutable.update { it.copy(loading = false) }
                running.set(false)
                if (refreshAfterRun.getAndSet(false)) launchRefresh(force = true)
            }
        }
    }

    private suspend fun runRefresh(force: Boolean) {
        val attemptMs = System.currentTimeMillis()
        val s = settings()
        val plan = cacheLock.withLock {
            if (!force && !shouldRefreshNews(cache.attemptMs, attemptMs)) return
            val plan = newsFetchPlan(s.newsEnabled, s.newsSources, cache)
            if (plan.isEmpty()) return
            // The attempt counts before the first request, also if all of them fail or the process dies.
            cache = cache.copy(attemptMs = attemptMs)
            known = known + plan.map { it.sourceId }
            plan
        }
        mutable.update { it.copy(loading = true) }
        writeCache()

        val results = ConcurrentHashMap<String, SourceFetch>()
        withTimeoutOrNull(BUDGET_MS) {
            coroutineScope {
                for (r in plan) launch { fetchSource(r) { results[r.sourceId] = it } }
            }
        }
        val all = plan.associate { it.sourceId to (results[it.sourceId] ?: SourceFetch.Failed) }
        val offline = withContext(Dispatchers.Default) {
            cacheLock.withLock {
                val folded = foldNewsRefresh(cache, settings().newsSources, all, attemptMs, System.currentTimeMillis())
                cache = folded.cache
                folded.offline
            }
        }
        writeCache()
        publish(offline)
    }

    /**
     * One source: download (cancelled by the 25 s budget), then decode and scan on [Dispatchers.Default]. A parse
     * that started finishes and hands its result to [sink] even when the budget ran out meanwhile.
     */
    private suspend fun fetchSource(r: FeedRequest, sink: (SourceFetch) -> Unit) {
        val got = try {
            download(r)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "feed ${r.sourceId} failed: $t")
            Download.Failed
        }
        when (got) {
            Download.Failed -> sink(SourceFetch.Failed)
            Download.NotModified -> sink(SourceFetch.NotModified)
            is Download.Body -> {
                currentCoroutineContext().ensureActive()
                withContext(Dispatchers.Default + NonCancellable) {
                    sink(parse(r.sourceId, got))
                }
            }
        }
    }

    private fun parse(sourceId: String, body: Download.Body): SourceFetch = try {
        // The scanner catches Exception only; out of memory or a deep stack is this source's failure too.
        SourceFetch.Read(scanFeed(decodeFeedBytes(body.bytes, body.contentType)), body.validator)
    } catch (t: Throwable) {
        Log.w(TAG, "feed $sourceId could not be read: $t")
        SourceFetch.Failed
    }

    private sealed interface Download {
        class Body(val bytes: ByteArray, val contentType: String?, val validator: String?) : Download
        data object NotModified : Download
        data object Failed : Download
    }

    /** Queued on OkHttp's dispatcher (at most 4 at once); cancelling the coroutine cancels the call. */
    private suspend fun download(r: FeedRequest): Download {
        val request = Request.Builder()
            .url(r.url)
            .header("User-Agent", FEED_USER_AGENT)
            .apply { r.conditional?.let { (name, value) -> header(name, value) } }
            .build()
        return suspendCancellableCoroutine { cont ->
            val call = client.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    cont.resume(Download.Failed)
                }

                override fun onResponse(call: Call, response: Response) {
                    // Never throw out of here: OkHttp rethrows on its own thread, which would end the process.
                    val d = try {
                        response.use { read(it, r.conditional != null) }
                    } catch (t: Throwable) {
                        Download.Failed
                    }
                    cont.resume(d)
                }
            })
        }
    }

    /** The body after gzip decoding, cut at [FEED_MAX_BYTES]; never the whole of an unbounded body. */
    private fun read(response: Response, conditional: Boolean): Download {
        when (feedStatus(response.code, conditional)) {
            FeedStatus.FAILED -> return Download.Failed
            FeedStatus.NOT_MODIFIED -> return Download.NotModified
            FeedStatus.BODY -> Unit
        }
        val source = response.body?.source() ?: return Download.Failed
        val buffer = Buffer()
        while (buffer.size < FEED_MAX_BYTES) {
            if (source.read(buffer, minOf(READ_CHUNK, FEED_MAX_BYTES - buffer.size)) == -1L) break
        }
        return Download.Body(
            buffer.readByteArray(),
            response.header("Content-Type"),
            feedValidator(response.header("ETag"), response.header("Last-Modified")),
        )
    }

    // ------------------------------------------------------------------ cache file

    private suspend fun load() {
        val loaded = try {
            readFile()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "news cache unreadable, dropped", t)
            runCatching { file.delete() }
            EMPTY
        }
        cacheLock.withLock {
            cache = loaded
            known = knownSourceIds(loaded)
        }
        loadDone.complete(Unit)
        try {
            publish(offline = null)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "news state failed", t)
            mutable.update { it.copy(loaded = true) }
        }
    }

    /** A file over the size limit, or one that decodes to nothing, is deleted so it cannot fail at every start. */
    private fun readFile(): NewsCache {
        if (!file.exists()) return EMPTY
        if (file.length() > NEWS_CACHE_MAX_BYTES) {
            Log.w(TAG, "news cache too large (${file.length()} bytes), dropped")
            file.delete()
            return EMPTY
        }
        val decoded = decodeNewsCache(file.readText())
        if (decoded.attemptMs <= 0L && decoded.items.isEmpty()) {
            Log.w(TAG, "news cache empty or broken, dropped")
            file.delete()
        }
        return decoded
    }

    /** Writes the current cache atomically (temp file + rename); a failed write keeps the old file. */
    private suspend fun writeCache() {
        withContext(Dispatchers.IO) {
            writeLock.withLock {
                try {
                    val text = cacheLock.withLock { cache }.let(::encodeNewsCache)
                    val tmp = File(file.parentFile, file.name + ".tmp")
                    tmp.writeText(text)
                    Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(TAG, "failed to write the news cache", t)
                }
            }
        }
    }

    /** The shown state from the cache: items of enabled sources only. [offline] null keeps the current flag. */
    private suspend fun publish(offline: Boolean?) {
        val c = cacheLock.withLock { cache }
        val items = withContext(Dispatchers.Default) {
            mergeNews(c.items, emptyMap(), settings().newsSources, System.currentTimeMillis())
        }
        mutable.update {
            it.copy(items = items, fetchedMs = c.fetchedMs, offline = offline ?: it.offline, loaded = true, logos = c.logos)
        }
    }

    private companion object {
        const val TAG = "NewsRepository"
        const val CALL_TIMEOUT_S = 10L
        const val BUDGET_MS = 25_000L
        const val MAX_PARALLEL = 4
        const val READ_CHUNK = 8_192L
        val EMPTY = NewsCache(0L, 0L, emptyList(), emptyMap())
    }
}
