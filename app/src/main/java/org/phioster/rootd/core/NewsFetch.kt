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
 * source, since a `304` keeps the old items and there would be none.
 */
fun newsFetchPlan(newsEnabled: Boolean, sources: List<NewsSource>, cache: NewsCache): List<FeedRequest> {
    if (!newsEnabled) return emptyList()
    val withItems = cache.items.mapTo(HashSet()) { it.sourceId }
    return sources.filter { it.enabled }.distinctBy { it.id }.mapNotNull { s ->
        val url = feedRequestUrl(s.url) ?: return@mapNotNull null
        FeedRequest(s.id, url, if (s.id in withItems) conditionalHeader(cache.validators[s.id]) else null)
    }
}

private fun headerSafe(v: String?): String? =
    v?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_VALIDATOR && it.all { c -> c in ' '..'~' } }

/** What [NewsCache.validators] keeps of an answer: its `ETag`, else its `Last-Modified`; null without a usable one. */
fun feedValidator(etag: String?, lastModified: String?): String? =
    headerSafe(etag)?.let { ETAG + it } ?: headerSafe(lastModified)?.let { SINCE + it }

/** The conditional request header for a stored validator (`If-None-Match` or `If-Modified-Since`); null for anything odd. */
fun conditionalHeader(validator: String?): Pair<String, String>? {
    val v = validator ?: return null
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
        fetchedMs = if (offline) old.fetchedMs else nowMs,
        attemptMs = attemptMs,
        items = mergeNews(old.items, fresh, sources, nowMs),
        validators = validators,
        logos = logos,
        seen = rememberSeen(known, fresh, nowMs),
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

/** The source ids [cache] knows anything of (items, validator, logo state): asked before. */
fun knownSourceIds(cache: NewsCache): Set<String> =
    cache.items.mapTo(HashSet()) { it.sourceId } + cache.validators.keys + cache.logos.keys

/** True when an enabled source is not in [known]: switched on or added since. */
fun hasNewSource(sources: List<NewsSource>, known: Set<String>): Boolean =
    sources.any { it.enabled && it.id !in known }
