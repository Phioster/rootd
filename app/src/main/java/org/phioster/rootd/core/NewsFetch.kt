package org.phioster.rootd.core

import java.nio.charset.Charset
import java.util.Locale

// The decisions of a news refresh (spec 7.15) that need no network: which feeds to ask and with which
// conditional header, how an answer is classified and decoded, and how the answers fold into the cache.
// data/NewsRepository.kt only does the I/O around these.

/** Most bytes read from one feed response, counted after gzip decoding; the rest is cut. */
const val FEED_MAX_BYTES = 2_000_000L
/** The only header of ours on a feed request (besides the conditional one). */
const val FEED_USER_AGENT = "RootD (feed reader)"
private const val MAX_VALIDATOR = 512
private const val PROLOG_BYTES = 200
private const val ETAG = "etag:"
private const val SINCE = "since:"

/** The address a feed is asked at: a safe `https` one as it is, `http` asked as `https` (no cleartext); else null. */
fun feedRequestUrl(url: String?): String? {
    val u = safeNewsUrl(url) ?: return null
    return if (u.startsWith("http://", ignoreCase = true)) "https://" + u.substring(7) else u
}

/** One feed to ask; [conditional] is the header name and value of a conditional request, or null. */
data class FeedRequest(val sourceId: String, val url: String, val conditional: Pair<String, String>?)

/**
 * The feeds to ask, in the sources' order: every enabled source (first of an id) with an address that can be
 * asked; nothing with the news page off. A stored validator is sent only when [cache] still holds items of that
 * source (a `304` keeps the old items, and there would be none) and it was given for the same address.
 */
fun newsFetchPlan(newsEnabled: Boolean, sources: List<NewsSource>, cache: NewsCache): List<FeedRequest> {
    if (!newsEnabled) return emptyList()
    val withItems = cache.items.mapTo(HashSet()) { it.sourceId }
    return sources.filter { it.enabled }.distinctBy { it.id }.mapNotNull { s ->
        val url = feedRequestUrl(s.url) ?: return@mapNotNull null
        FeedRequest(s.id, url, if (s.id in withItems) conditionalHeader(cache.validators[s.id], url) else null)
    }
}

private fun headerSafe(v: String?): String? =
    v?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_VALIDATOR && it.all { c -> c in ' '..'~' } }

/**
 * What [NewsCache.validators] keeps of the answer to [requestUrl]: the address, a blank, then `etag:` and its
 * `ETag`, else `since:` and its `Last-Modified`; null without a usable one or when longer than
 * [NEWS_MAX_STORED_TEXT]. Addresses hold no blanks.
 */
fun feedValidator(requestUrl: String, etag: String?, lastModified: String?): String? {
    val url = safeNewsUrl(requestUrl)?.takeIf { it == requestUrl } ?: return null
    val v = headerSafe(etag)?.let { ETAG + it } ?: headerSafe(lastModified)?.let { SINCE + it } ?: return null
    // Longer than the cache file keeps: not stored at all, rather than silently dropped when read back.
    return "$url $v".takeIf { it.length <= NEWS_MAX_STORED_TEXT }
}

/**
 * The conditional request header (`If-None-Match` or `If-Modified-Since`) of a stored validator, only when it
 * was given for [requestUrl]; null for anything else (another address, the old form without one, odd values).
 */
fun conditionalHeader(validator: String?, requestUrl: String): Pair<String, String>? {
    val blank = validator?.indexOf(' ') ?: return null
    if (blank <= 0 || validator.substring(0, blank) != requestUrl) return null
    val v = validator.substring(blank + 1)
    return when {
        v.startsWith(ETAG) -> headerSafe(v.substring(ETAG.length))?.let { "If-None-Match" to it }
        v.startsWith(SINCE) -> headerSafe(v.substring(SINCE.length))?.let { "If-Modified-Since" to it }
        else -> null
    }
}

enum class FeedStatus { BODY, NOT_MODIFIED, FAILED }

/** A 2xx answer is read; `304` counts only when the request was [conditional]; everything else is that source's failure. */
fun feedStatus(code: Int, conditional: Boolean): FeedStatus = when {
    code in 200..299 -> FeedStatus.BODY
    code == 304 && conditional -> FeedStatus.NOT_MODIFIED
    else -> FeedStatus.FAILED
}

private fun charsetOrNull(name: String?): Charset? {
    val n = name?.trim()?.trim('"', '\'')?.trim() ?: return null
    if (n.isEmpty()) return null
    val cs = try { Charset.forName(n) } catch (e: Exception) { return null }
    // Feeds that say ISO-8859-1 (or ASCII) mean cp1252, as browsers read them.
    return if (cs.name() == "ISO-8859-1" || cs.name() == "US-ASCII") windows1252() ?: cs else cs
}

private fun windows1252(): Charset? = try { Charset.forName("windows-1252") } catch (e: Exception) { null }

private fun headerCharset(contentType: String?): Charset? {
    val params = contentType?.split(';')?.drop(1) ?: return null
    for (p in params) {
        val eq = p.indexOf('=')
        if (eq < 0) continue
        if (p.substring(0, eq).trim().lowercase(Locale.ROOT) == "charset") return charsetOrNull(p.substring(eq + 1))
    }
    return null
}

/** `encoding="…"` of an XML prolog within the first 200 bytes, read as ASCII; UTF-16/32 names are ignored there. */
private fun prologCharset(bytes: ByteArray): Charset? {
    val head = String(bytes, 0, minOf(bytes.size, PROLOG_BYTES), Charsets.ISO_8859_1).trimStart()
    if (!head.startsWith("<?xml")) return null
    val decl = head.substring(0, head.indexOf("?>").let { if (it < 0) head.length else it })
    var i = decl.indexOf("encoding")
    if (i < 0) return null
    i += "encoding".length
    while (i < decl.length && decl[i] == ' ') i++
    if (i >= decl.length || decl[i] != '=') return null
    i++
    while (i < decl.length && decl[i] == ' ') i++
    if (i >= decl.length || (decl[i] != '"' && decl[i] != '\'')) return null
    val end = decl.indexOf(decl[i], i + 1)
    if (end < 0) return null
    val cs = charsetOrNull(decl.substring(i + 1, end)) ?: return null
    return if (cs.name().startsWith("UTF-16") || cs.name().startsWith("UTF-32")) null else cs
}

/**
 * The feed's text: a byte order mark wins, then the charset of [contentType], then the XML prolog's encoding,
 * else UTF-8; an unknown name counts as not given. Malformed bytes become U+FFFD; nothing here throws.
 */
fun decodeFeedBytes(bytes: ByteArray, contentType: String?): String {
    fun b(i: Int) = if (i < bytes.size) bytes[i].toInt() and 0xFF else -1
    return when {
        b(0) == 0xEF && b(1) == 0xBB && b(2) == 0xBF -> String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        b(0) == 0xFE && b(1) == 0xFF -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        b(0) == 0xFF && b(1) == 0xFE -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        else -> String(bytes, headerCharset(contentType) ?: prologCharset(bytes) ?: Charsets.UTF_8)
    }
}

/** What one asked feed gave. [Read]: a scanned answer and its validator ([feedValidator]). */
sealed interface SourceFetch {
    data class Read(val scan: FeedScan, val validator: String?) : SourceFetch
    data object NotModified : SourceFetch
    data object Failed : SourceFetch
}

/** The new cache of a refresh, and whether every asked source failed ([offline]). */
data class NewsRefresh(val cache: NewsCache, val offline: Boolean)

/**
 * Folds the answers of one refresh into [old]. [results] holds every asked source (unfinished ones as
 * [SourceFetch.Failed]). A read with items replaces that source's items, validator and feed logo; `304` keeps all
 * of them; a failure keeps items and validator; a read without items (an HTML page, an empty feed) keeps the old
 * items and drops the validator. [NewsRefresh.offline]: no asked source answered with items or `304`; then
 * [NewsCache.fetchedMs] stays. Validators are kept for enabled sources only, logo states for listed ones.
 */
fun foldNewsRefresh(
    old: NewsCache,
    sources: List<NewsSource>,
    results: Map<String, SourceFetch>,
    attemptMs: Long,
    nowMs: Long,
): NewsRefresh {
    val byId = sources.associateBy { it.id }
    val enabled = sources.filter { it.enabled }.mapTo(HashSet()) { it.id }
    val known = knownFirstSeen(old)
    val fresh = HashMap<String, List<NewsItem>>()
    val validators = HashMap(old.validators.filterKeys { it in enabled })
    val logos = HashMap(old.logos.filterKeys { it in byId })
    var answered = false
    for ((id, r) in results) {
        val source = byId[id] ?: continue
        when (r) {
            is SourceFetch.Read -> {
                val items = toNewsItems(source, r.scan.items, nowMs, known)
                if (items.isEmpty()) {
                    validators.remove(id)
                } else {
                    answered = true
                    fresh[id] = items
                    if (id in enabled && r.validator != null) validators[id] = r.validator else validators.remove(id)
                    logos[id] = (logos[id] ?: SourceLogo()).copy(feedLogo = safeNewsUrl(r.scan.logo))
                }
            }
            SourceFetch.NotModified -> answered = true
            SourceFetch.Failed -> Unit
        }
    }
    val offline = results.isNotEmpty() && !answered
    val cache = NewsCache(
        offline = offline,
        fetchedMs = if (offline) old.fetchedMs else nowMs,
        attemptMs = attemptMs,
        items = mergeNews(old.items, fresh, sources, nowMs),
        validators = validators,
        logos = logos,
        seen = rememberSeen(known, fresh, fresh.keys, nowMs),
    )
    return NewsRefresh(cache, offline)
}

/**
 * The logo state of [source] after Task 5's loader tried [url]: the site icon address remembers ok or the failure
 * time, a failed feed logo becomes [SourceLogo.feedLogoRejected]; any other address changes nothing.
 */
fun reportedLogo(source: NewsSource, logo: SourceLogo?, url: String, ok: Boolean, nowMs: Long): SourceLogo {
    var state = logo ?: SourceLogo()
    if (url == siteIconUrl(source.url)) state = state.copy(siteIcon = if (ok) SiteIcon.Ok(url) else SiteIcon.Failed(nowMs))
    if (url == state.feedLogo && !ok) state = state.copy(feedLogoRejected = url)
    return state
}

/** A source as [hasNewSource] compares it: its id and the address it is asked at, so a moved feed is new. */
fun sourceKey(source: NewsSource): String = source.id + " " + (feedRequestUrl(source.url) ?: source.url)

/** The [sourceKey]s of the enabled sources; none with the news page off. */
fun enabledSourceKeys(newsEnabled: Boolean, sources: List<NewsSource>): Set<String> =
    if (!newsEnabled) emptySet() else sources.filter { it.enabled }.mapTo(HashSet(), ::sourceKey)

/** True when an enabled source's [sourceKey] is not in [before]: switched on, added, or its address changed. */
fun hasNewSource(sources: List<NewsSource>, before: Set<String>): Boolean =
    sources.any { it.enabled && sourceKey(it) !in before }

/**
 * The enabled sources counted as known when the cache is first read (the repository loads lazily, so the
 * settings may already hold a source switched on before): on a fresh install (no attempt yet) all of them, so a
 * switch-off asks nothing and the first page show loads everything; otherwise those with items in [cache] whose
 * validator, if any, was given for their current address. A source that always fails costs one extra refresh.
 */
fun knownAtLoad(cache: NewsCache, newsEnabled: Boolean, sources: List<NewsSource>): Set<String> {
    if (cache.attemptMs <= 0L) return enabledSourceKeys(newsEnabled, sources)
    if (!newsEnabled) return emptySet()
    val withItems = cache.items.mapTo(HashSet()) { it.sourceId }
    return sources.filter { s ->
        if (!s.enabled || s.id !in withItems) return@filter false
        val v = cache.validators[s.id] ?: return@filter true
        val url = feedRequestUrl(s.url)
        url != null && v.startsWith("$url ")
    }.mapTo(HashSet(), ::sourceKey)
}

/**
 * Whether the header says `offline`: the last finished refresh got no source to answer ([NewsCache.offline],
 * saved, so it holds after a restart); never without an enabled source ([anyEnabled]).
 */
fun newsOffline(cache: NewsCache, anyEnabled: Boolean): Boolean = anyEnabled && cache.offline

private fun utf8Length(s: String): Long {
    var n = 0L
    var i = 0
    while (i < s.length) {
        val c = s[i]
        n += when {
            c.code < 0x80 -> 1
            c.code < 0x800 -> 2
            Character.isHighSurrogate(c) && i + 1 < s.length && Character.isLowSurrogate(s[i + 1]) -> { i++; 4 }
            else -> 3
        }
        i++
    }
    return n
}

/**
 * [encodeNewsCache], at most [maxBytes] bytes of UTF-8 (the reader refuses a larger file): if it is larger, the
 * [NewsCache.seen] map is trimmed first (oldest entries), then the oldest items, then validators and logo states,
 * until it fits.
 */
fun encodeNewsCacheWithin(cache: NewsCache, maxBytes: Int): String {
    var c = cache
    var text = encodeNewsCache(c)
    var size = utf8Length(text)
    // Each step keeps a share that should fit (with 10 % room), at least one less, so it ends quickly.
    fun keep(count: Int): Int = minOf(count - 1, (count * (maxBytes * 0.9 / size)).toInt()).coerceAtLeast(0)
    while (size > maxBytes && c.seen.isNotEmpty()) {
        val n = keep(c.seen.size)
        c = c.copy(seen = c.seen.entries.sortedByDescending { it.value }.take(n).associate { it.key to it.value })
        text = encodeNewsCache(c); size = utf8Length(text)
    }
    while (size > maxBytes && c.items.isNotEmpty()) {
        val n = keep(c.items.size)
        c = c.copy(items = c.items.sortedByDescending { it.publishedMs }.take(n))
        text = encodeNewsCache(c); size = utf8Length(text)
    }
    if (size > maxBytes) {
        c = c.copy(validators = emptyMap(), logos = emptyMap())
        text = encodeNewsCache(c)
    }
    return text
}

/**
 * The repository's refresh gate: at most one refresh runs; a request while one runs ([queue]) is kept once and
 * started after it. [finish] must be called exactly once per successful [tryStart], on every way the run ends
 * (also a job cancelled before its body ran), and tells whether the queued request is due now.
 */
class NewsRefreshGate {
    private var isRunning = false
    private var queued = false

    val running: Boolean @Synchronized get() = isRunning

    /**
     * True when this caller may run. A [force]d run takes a queued request along; one that is not forced (a page
     * show, which may find nothing due) leaves it queued, so [finish] still asks for it.
     */
    @Synchronized fun tryStart(force: Boolean = true): Boolean {
        if (isRunning) return false
        isRunning = true
        if (force) queued = false
        return true
    }

    @Synchronized fun queue() { queued = true }

    /**
     * The queued request's own start after [finish] said it is due: starts like a forced [tryStart], or, when
     * another run (a page show) got in first, queues it again so that run's [finish] asks for it.
     */
    @Synchronized fun startOrQueue(): Boolean {
        if (tryStart(force = true)) return true
        queued = true
        return false
    }

    @Synchronized fun dropQueued() { queued = false }

    /** The run ended: the gate opens; true when a request came in meanwhile (asked once). */
    @Synchronized fun finish(): Boolean {
        isRunning = false
        return queued.also { queued = false }
    }
}
