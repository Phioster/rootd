package org.phioster.rootd.data

import android.content.Context
import android.util.Log
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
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
import org.phioster.rootd.core.NewsRefreshGate
import org.phioster.rootd.core.RootdSettings
import org.phioster.rootd.core.SourceFetch
import org.phioster.rootd.core.SourceLogo
import org.phioster.rootd.core.decodeFeedBytes
import org.phioster.rootd.core.decodeNewsCache
import org.phioster.rootd.core.enabledSourceKeys
import org.phioster.rootd.core.encodeNewsCacheWithin
import org.phioster.rootd.core.feedCheck
import org.phioster.rootd.core.feedRequestUrl
import org.phioster.rootd.core.feedStatus
import org.phioster.rootd.core.feedValidator
import org.phioster.rootd.core.foldNewsRefresh
import org.phioster.rootd.core.hasNewSource
import org.phioster.rootd.core.knownAtLoad
import org.phioster.rootd.core.mergeNews
import org.phioster.rootd.core.newsFetchPlan
import org.phioster.rootd.core.newsOffline
import org.phioster.rootd.core.reportedLogo
import org.phioster.rootd.core.scanFeed
import org.phioster.rootd.core.shouldRefreshNews

/**
 * The news page's state (spec 7.15). [loaded] is false until `news.json` was read; [loading] is true while it is
 * read the first time, while a page show decides, and from the launch of a refresh until it ended; [offline]: the last finished
 * attempt (also one before a restart) got no source to answer, never without an enabled source; [logos]: the remembered logo state per source id, for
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
 * source's feed address; at most 4 sources are downloading or being read at once, 10 s per request, 25 s for all;
 * a failing source never touches the others.
 */
class NewsRepository(
    context: Context,
    private val scope: CoroutineScope,
    private val settings: () -> RootdSettings,
) {
    private val file = File(context.applicationContext.filesDir, "news.json")

    // Redirects are followed within https only (an https -> http redirect is not followed and counts as that
    // source's failure); the hosts of redirects are not filtered. A system DNS lookup that hangs is not bounded by
    // callTimeout and can hold its slot past 10 s: accepted, the 25 s budget ends the refresh in any case.
    private val client by lazy {
        OkHttpClient.Builder()
            .callTimeout(CALL_TIMEOUT_S, TimeUnit.SECONDS)
            .cache(null)
            .cookieJar(CookieJar.NO_COOKIES)
            .followRedirects(true)
            .followSslRedirects(false)
            .dispatcher(Dispatcher().apply { maxRequests = MAX_PARALLEL; maxRequestsPerHost = MAX_PARALLEL })
            .build()
    }

    /** `[+ feed]`'s client: the same settings, its own dispatcher, so a check never queues behind a refresh's calls. */
    private val checkClient by lazy { client.newBuilder().dispatcher(Dispatcher()).build() }

    // `loading` from the start: the first read of the cache counts, so the page shows no empty state before it.
    private val mutable = MutableStateFlow(NewsState(emptyList(), 0L, loading = true, offline = false, loaded = false))
    private val loadDone = CompletableDeferred<Unit>()
    /** Guards [cache] and [enabledBefore]; never held across a request. */
    private val cacheLock = Mutex()
    private val writeLock = Mutex()
    /** One publish at a time, from reading the cache to the update, so an older one never lands last. */
    private val publishLock = Mutex()
    /** At most this many sources download or are read at once: bounds the bodies held in memory. */
    private val slots = Semaphore(MAX_PARALLEL)
    /** `[+ feed]`'s check: one at a time, never waiting behind a refresh's slots. */
    private val checkSlot = Semaphore(1)
    /** Written under [cacheLock]; volatile so that a page show can read the attempt time without it. */
    @Volatile private var cache = EMPTY
    /** The enabled sources' keys ([sourceKey]) at the last [sourcesChanged], or [knownAtLoad]; one outside is new. */
    private var enabledBefore: Set<String> = emptySet()
    /** One refresh at a time; a request from [sourcesChanged] during a run is queued and runs after it. */
    private val gate = NewsRefreshGate()
    /** The refresh that runs now, for [sourcesChanged] to cancel when the page is switched off. */
    @Volatile private var refreshJob: Job? = null
    /** Page shows still deciding whether a refresh is due; `loading` stays true meanwhile. */
    private val deciding = AtomicInteger(0)

    val state: StateFlow<NewsState> by lazy {
        scope.launch(Dispatchers.IO) { load() }
        mutable.asStateFlow()
    }

    /**
     * The page became visible: a refresh when the last attempt is 15 minutes old; while the news is [paused] (after
     * a safe start, `RootdApp.newsPausedNow` read at this show) only the cache.
     * A page show that is not due takes no gate, so a pull at that moment still runs. Once the cache is read the
     * decision is made at once (no `loading` for a page show that finds nothing due); before, it waits for the read.
     */
    fun pageShown(paused: Boolean) {
        state
        if (paused) return
        if (loadDone.isCompleted) {
            // The refresh checks again under the lock; this read only decides whether to ask.
            if (shouldRefreshNews(cache.attemptMs, System.currentTimeMillis())) launchRefresh(force = false)
            return
        }
        deciding.incrementAndGet()
        updateLoading()
        val job = scope.launch(Dispatchers.Default) {
            guarded("page show") {
                loadDone.await()
                val due = cacheLock.withLock { shouldRefreshNews(cache.attemptMs, System.currentTimeMillis()) }
                // A due refresh takes the gate (and `loading`) before this decision ends.
                if (due) launchRefresh(force = false)
            }
        }
        // On every completion, also of a job cancelled before its body ran (a `finally` would not run then).
        job.invokeOnCompletion {
            deciding.decrementAndGet()
            runCatching { updateLoading() }
        }
    }

    /** The owner pulled the list or tapped the header: a refresh now, unless one is running or nothing is enabled. */
    fun refresh() {
        state
        launchRefresh(force = true)
    }

    /**
     * The sources were switched or edited: re-merges at once (disabled sources vanish), refreshes if a source was
     * switched on or added since the last call (only switching off asks nothing). With the news page switched
     * off a running refresh is cancelled (the cache stays).
     */
    fun sourcesChanged() {
        state
        if (!settings().newsEnabled) {
            gate.dropQueued()
            refreshJob?.cancel()
        }
        scope.launch(Dispatchers.Default) {
            guarded("re-merge") {
                loadDone.await()
                val isNew = cacheLock.withLock {
                    // Read inside the lock: two quick calls apply their settings in the order they were read.
                    val s = settings()
                    cache = cache.copy(items = mergeNews(cache.items, emptyMap(), s.newsSources, System.currentTimeMillis()))
                    val enabled = enabledSourceKeys(s.newsEnabled, s.newsSources)
                    val isNew = s.newsEnabled && hasNewSource(s.newsSources, enabledBefore)
                    enabledBefore = enabled
                    isNew
                }
                publish()
                if (isNew) {
                    gate.queue()
                    launchRefresh(force = true)
                }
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
            guarded("logo report") {
                loadDone.await()
                val source = settings().newsSources.firstOrNull { it.id == sourceId } ?: return@guarded
                val changed = cacheLock.withLock {
                    val old = cache.logos[sourceId]
                    val new = reportedLogo(source, old, url, ok, System.currentTimeMillis())
                    if (new != old) cache = cache.copy(logos = cache.logos + (sourceId to new))
                    new != old
                }
                if (changed) publish()
            }
        }
    }

    /** `[+ feed]`'s one fetch of [url] (no validator, nothing kept). */
    suspend fun check(url: String): FeedCheck {
        val target = feedRequestUrl(url) ?: return FeedCheck.BAD_ADDRESS
        return try {
            val got = withTimeoutOrNull(BUDGET_MS) {
                checkSlot.withPermit { download(FeedRequest("check", target, null), checkClient) }
            }
            val body = got as? Download.Body
            withContext(Dispatchers.Default) {
                val text = body?.let { decodeAndDrop(it) }
                feedCheck(url, text, body != null)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "feed check failed: $t")
            FeedCheck.UNREACHABLE
        }
    }

    /** Runs [block]; nothing but cancellation leaves it, so nothing reaches the app scope's handler. */
    private suspend fun guarded(what: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "$what failed", t)
        }
    }

    // ------------------------------------------------------------------ refresh

    /** [requeued]: the queued request's own start after a run ([NewsRefreshGate.startOrQueue]). */
    private fun launchRefresh(force: Boolean, requeued: Boolean = false) {
        val s = settings()
        // Nothing to ask (news off, no enabled source): no request, no attempt, no `loading`.
        if (newsFetchPlan(s.newsEnabled, s.newsSources, EMPTY).isEmpty()) {
            gate.dropQueued()
            return
        }
        // While one runs, a request from sourcesChanged stays queued in the gate and runs after it; a page show
        // (not forced) that starts first leaves that request queued, so it runs afterwards.
        // The queued request, finding a page show's run started in between, is queued again for after that one.
        if (!(if (requeued) gate.startOrQueue() else gate.tryStart(force))) return
        mutable.update { it.copy(loading = true) }
        // Started only once it is known as [refreshJob] and its completion handler is in place.
        val job = scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            try {
                loadDone.await()
                runRefresh(force)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "news refresh failed", t)
            }
        }
        refreshJob = job
        // The one place the gate opens: on every completion, also of a job cancelled before its body ran.
        job.invokeOnCompletion {
            try {
                val again = gate.finish()
                updateLoading()
                if (again) launchRefresh(force = true, requeued = true)
            } catch (t: Throwable) {
                Log.w(TAG, "refresh end failed", t)
            }
        }
        job.start()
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
            plan
        }
        mutable.update { it.copy(loading = true) }
        writeCache()

        val results = ConcurrentHashMap<String, SourceFetch>()
        withTimeoutOrNull(BUDGET_MS) {
            coroutineScope {
                for (r in plan) launch { slots.withPermit { fetchSource(r) { results[r.sourceId] = it } } }
            }
        }
        val all = plan.associate { it.sourceId to (results[it.sourceId] ?: SourceFetch.Failed) }
        withContext(Dispatchers.Default) {
            cacheLock.withLock {
                cache = foldNewsRefresh(cache, settings().newsSources, all, attemptMs, System.currentTimeMillis()).cache
            }
        }
        writeCache()
        publish()
    }

    /**
     * One source, inside a slot: download (cancelled by the 25 s budget), then decode and scan on
     * [Dispatchers.Default]. A parse that started finishes and hands its result to [sink] even when the budget
     * ran out meanwhile; it keeps its slot until then.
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
        // The bytes are let go once the text exists; the scanner catches Exception only, so out of memory or a
        // deep stack is caught here as this source's failure.
        val text = decodeAndDrop(body)
        SourceFetch.Read(scanFeed(text), body.validator)
    } catch (t: Throwable) {
        Log.w(TAG, "feed $sourceId could not be read: $t")
        SourceFetch.Failed
    }

    /** The body's text; afterwards the body holds no bytes any more, so only the text stays reachable. */
    private fun decodeAndDrop(body: Download.Body): String {
        val bytes = body.take() ?: return ""
        return decodeFeedBytes(bytes, body.contentType)
    }

    private sealed interface Download {
        class Body(private var bytes: ByteArray?, val contentType: String?, val validator: String?) : Download {
            fun take(): ByteArray? = bytes.also { bytes = null }
        }
        data object NotModified : Download
        data object Failed : Download
    }

    /** Queued on [http]'s dispatcher (the refresh's: at most 4 at once); cancelling the coroutine cancels the call. */
    private suspend fun download(r: FeedRequest, http: OkHttpClient = client): Download {
        val request = Request.Builder()
            .url(r.url)
            .header("User-Agent", FEED_USER_AGENT)
            .apply { r.conditional?.let { (name, value) -> header(name, value) } }
            .build()
        return suspendCancellableCoroutine { cont ->
            val call = http.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    cont.resume(Download.Failed)
                }

                override fun onResponse(call: Call, response: Response) {
                    // Never throw out of here: OkHttp rethrows on its own thread, which would end the process.
                    val d = try {
                        response.use { read(it, r) }
                    } catch (t: Throwable) {
                        Download.Failed
                    }
                    cont.resume(d)
                }
            })
        }
    }

    /** The body after gzip decoding, cut at [FEED_MAX_BYTES]; never the whole of an unbounded body. */
    private fun read(response: Response, r: FeedRequest): Download {
        when (feedStatus(response.code, r.conditional != null)) {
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
            // Tied to the address asked: after a redirect too, the next request goes to this one again.
            feedValidator(r.url, response.header("ETag"), response.header("Last-Modified")),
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
            // Not simply the current settings: a source switched on before this first read would never count as new.
            enabledBefore = runCatching { settings().let { knownAtLoad(loaded, it.newsEnabled, it.newsSources) } }
                .getOrDefault(emptySet())
        }
        loadDone.complete(Unit)
        try {
            publish()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "news state failed", t)
            mutable.update { it.copy(loaded = true) }
        }
        updateLoading()
    }

    /** `loading` = the first read is not done, a page show is deciding, or a refresh runs. */
    private fun updateLoading() {
        mutable.update { it.copy(loading = !loadDone.isCompleted || deciding.get() > 0 || gate.running) }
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

    /**
     * Writes the current cache atomically (temp file + rename), never larger than [NEWS_CACHE_MAX_BYTES] (the
     * reader would refuse it); a failed write keeps the old file.
     */
    private suspend fun writeCache() {
        withContext(Dispatchers.IO) {
            writeLock.withLock {
                try {
                    val c = cacheLock.withLock { cache }
                    val text = encodeNewsCacheWithin(c, NEWS_CACHE_MAX_BYTES)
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

    /** The shown state from the cache: items of enabled sources only, `offline` from the saved attempt. */
    private suspend fun publish() {
        publishLock.withLock {
            val c = cacheLock.withLock { cache }
            val s = settings()
            val anyEnabled = newsFetchPlan(s.newsEnabled, s.newsSources, EMPTY).isNotEmpty()
            val items = withContext(Dispatchers.Default) {
                mergeNews(c.items, emptyMap(), s.newsSources, System.currentTimeMillis())
            }
            mutable.update {
                it.copy(items = items, fetchedMs = c.fetchedMs, offline = newsOffline(c, anyEnabled), loaded = true, logos = c.logos)
            }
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
