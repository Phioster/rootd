package org.phioster.rootd.core

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * A feed the news page reads (spec 7.15). Default sources can be switched off but not removed; only
 * [custom] ones can. [fallbackImage] is the source's default picture for items without their own.
 */
data class NewsSource(
    val id: String,
    val name: String,
    val topic: String,
    val url: String,
    val enabled: Boolean = true,
    val custom: Boolean = false,
    val fallbackImage: String? = null,
)

/** The topic row's order; topics of custom sources that are not in here come last. */
val NEWS_TOPICS: List<String> = listOf("lokal", "polizei", "welt", "tech", "android", "ai", "hardware", "games")

private fun slug(name: String): String =
    name.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "-").trim('-')

private fun default(topic: String, name: String, url: String, fallbackImage: String? = null) =
    NewsSource(slug(name), name, topic, url, fallbackImage = fallbackImage)

/** The start list of spec 7.15, verbatim; ids are the lowercase slug of the name. */
val DEFAULT_NEWS_SOURCES: List<NewsSource> = listOf(
    default("lokal", "Kamenweb", "https://www.kamen-web.de/index.php?format=feed&type=rss"),
    default("lokal", "Ruhr Nachrichten Kamen", "https://www.ruhrnachrichten.de/kamen/feed/"),
    default("lokal", "Ruhr Nachrichten Unna", "https://www.ruhrnachrichten.de/unna/feed/"),
    default("lokal", "Ruhr Nachrichten Dortmund", "https://www.ruhrnachrichten.de/dortmund/feed/"),
    default("lokal", "Hellweger Anzeiger Kamen", "https://www.hellwegeranzeiger.de/kamen/feed/"),
    default("lokal", "Hellweger Anzeiger Unna", "https://www.hellwegeranzeiger.de/unna/feed/"),
    default(
        "polizei", "Polizei Kreis Unna", "https://www.presseportal.de/rss/dienststelle_65856.rss2",
        "https://cache.pressmailing.net/thumbnail/big/0f919d5c-58c7-47c1-afcc-f390d8f43e4a/logo",
    ),
    default(
        "polizei", "Polizei Dortmund", "https://www.presseportal.de/rss/dienststelle_4971.rss2",
        "https://cache.pressmailing.net/thumbnail/big/524aa9bc-98d5-4cd8-b05c-298c700011d2/logo",
    ),
    default("welt", "tagesschau", "https://www.tagesschau.de/index~rss2.xml"),
    default("welt", "Spiegel", "https://www.spiegel.de/schlagzeilen/index.rss"),
    default("tech", "heise", "https://www.heise.de/rss/heise-atom.xml"),
    default("tech", "golem", "https://rss.golem.de/rss.php?feed=RSS2.0"),
    default("tech", "t3n", "https://t3n.de/rss.xml"),
    default("tech", "Ars Technica", "https://feeds.arstechnica.com/arstechnica/index"),
    default("android", "Android Authority", "https://www.androidauthority.com/feed/"),
    default("android", "9to5Google", "https://9to5google.com/feed/"),
    default("android", "Caschys Blog", "https://stadt-bremerhaven.de/feed/"),
    default("ai", "The Decoder", "https://the-decoder.de/feed/"),
    default("ai", "The Verge", "https://www.theverge.com/rss/index.xml"),
    default("hardware", "Hackaday", "https://hackaday.com/blog/feed/"),
    default("games", "GameStar", "https://www.gamestar.de/news/rss/news.rss"),
)

/**
 * One headline of the page. [publishedMs] is the time to sort and age by (an undated or far-future item has
 * the time it was first seen, [firstSeenMs]). [fallbackImage] is the source's default picture, set only when
 * the item has no [image] of its own; it is drawn fitted in the thumbnail slot, never as hero.
 */
data class NewsItem(
    val sourceId: String,
    val source: String,
    val topic: String,
    val title: String,
    val link: String,
    val publishedMs: Long,
    val image: String?,
    val fallbackImage: String? = null,
    val firstSeenMs: Long = 0L,
)

/** What the site icon of a source turned out to be; a failure is tried again after [SITE_ICON_RETRY_MS]. */
sealed interface SiteIcon {
    data object Unknown : SiteIcon
    data class Ok(val url: String) : SiteIcon
    data class Failed(val atMs: Long) : SiteIcon
}

/** The remembered logo state of one source: the feed's own logo (last scan) and the site icon's result. */
data class SourceLogo(val feedLogo: String? = null, val siteIcon: SiteIcon = SiteIcon.Unknown)

/** The saved last state. [validators]: source id -> ETag or Last-Modified line; [logos]: source id -> logo state. */
data class NewsCache(
    val fetchedMs: Long,
    val attemptMs: Long,
    val items: List<NewsItem>,
    val validators: Map<String, String>,
    val logos: Map<String, SourceLogo> = emptyMap(),
)

const val NEWS_PER_SOURCE = 30
const val NEWS_REFRESH_MS = 15 * 60_000L
const val NEWS_MAX_AGE_MS = 3 * 24 * 3_600_000L
const val SITE_ICON_RETRY_MS = 7 * 24 * 3_600_000L
private const val FUTURE_SLACK_MS = 10 * 60_000L
private const val SAME_TITLE_WINDOW_MS = 48 * 3_600_000L
private const val MAX_CACHED_ITEMS = 21 * NEWS_PER_SOURCE + 300
private const val MAX_URL = 2048

/** A trimmed `http`/`https` address with a host and no blanks or control characters, else null. */
fun safeNewsUrl(url: String?): String? {
    val u = url?.trim() ?: return null
    if (u.isEmpty() || u.length > MAX_URL) return null
    val rest = when {
        u.startsWith("https://", ignoreCase = true) -> u.substring(8)
        u.startsWith("http://", ignoreCase = true) -> u.substring(7)
        else -> return null
    }
    if (rest.isEmpty() || rest[0] == '/' || rest[0] == '?' || rest[0] == '#') return null
    if (u.any { it.isWhitespace() || it.isISOControl() }) return null
    return u
}

/** A link reduced for comparing: no scheme, no `www.`, no fragment, no `utm_*`/`ref` parameter, no trailing slash. */
fun normalizeLink(link: String): String {
    var u = link.trim().substringBefore('#')
    u = when {
        u.startsWith("https://", ignoreCase = true) -> u.substring(8)
        u.startsWith("http://", ignoreCase = true) -> u.substring(7)
        else -> u
    }
    val query = u.substringAfter('?', "")
    val beforeQuery = u.substringBefore('?')
    val host = beforeQuery.substringBefore('/').lowercase(Locale.ROOT).removePrefix("www.")
    val path = beforeQuery.substring(beforeQuery.substringBefore('/').length).trimEnd('/')
    val params = query.split('&').filter { p ->
        val name = p.substringBefore('=').lowercase(Locale.ROOT)
        p.isNotEmpty() && !name.startsWith("utm_") && name != "ref"
    }
    return host + path + if (params.isEmpty()) "" else "?" + params.joinToString("&")
}

/** A headline reduced for comparing: lowercase, everything but letters and digits as single blanks. */
fun normalizeTitle(title: String): String {
    val sb = StringBuilder(title.length)
    var blank = true
    for (c in title.lowercase(Locale.ROOT)) {
        if (c.isLetterOrDigit()) {
            sb.append(c); blank = false
        } else if (!blank) {
            sb.append(' '); blank = true
        }
    }
    return sb.toString().trimEnd()
}

/** Normalised link -> first-seen time of the cached items, the `known` of [toNewsItems]. */
fun knownFirstSeen(items: List<NewsItem>): Map<String, Long> =
    items.filter { it.firstSeenMs > 0 }.associate { normalizeLink(it.link) to it.firstSeenMs }

/**
 * The scanned [items] of [source] as news items, newest first, at most [NEWS_PER_SOURCE]. An item without a
 * date, or dated more than 10 minutes after [seenMs], takes the time it was first seen ([known], else [seenMs]),
 * so it neither sticks on top nor vanishes. Items without a safe link or title are dropped.
 */
fun toNewsItems(source: NewsSource, items: List<FeedItem>, seenMs: Long, known: Map<String, Long>): List<NewsItem> =
    items.mapNotNull { f ->
        val link = safeNewsUrl(f.link) ?: return@mapNotNull null
        if (f.title.isBlank()) return@mapNotNull null
        val firstSeen = known[normalizeLink(link)] ?: seenMs
        val at = if (f.publishedMs <= 0 || f.publishedMs > seenMs + FUTURE_SLACK_MS) firstSeen else f.publishedMs
        val image = safeNewsUrl(f.image)
        NewsItem(
            source.id, source.name, source.topic, f.title, link, at, image,
            if (image == null) safeNewsUrl(source.fallbackImage) else null, firstSeen,
        )
    }.sortedByDescending { it.publishedMs }.take(NEWS_PER_SOURCE)

/** The time an item counts as: a date in the future counts as [nowMs]. */
private fun effectiveMs(publishedMs: Long, nowMs: Long) = if (publishedMs > nowMs) nowMs else publishedMs

/**
 * The new list: per enabled source its [fresh] items, or its [old] ones when it has none in [fresh] (failed);
 * items of disabled or removed sources are gone. One copy per article (same link, or same headline within
 * 48 h): the copy with its own picture wins, else the earlier source. Newest first, ties by source order
 * then title.
 */
fun mergeNews(old: List<NewsItem>, fresh: Map<String, List<NewsItem>>, sources: List<NewsSource>, nowMs: Long): List<NewsItem> {
    val enabled = sources.filter { it.enabled }.distinctBy { it.id }
    val order = enabled.withIndex().associate { (i, s) -> s.id to i }
    val oldBySource = old.groupBy { it.sourceId }
    val all = enabled.flatMap { s ->
        val items = fresh[s.id] ?: oldBySource[s.id].orEmpty()
        items.take(NEWS_PER_SOURCE).map {
            it.copy(
                sourceId = s.id, source = s.name, topic = s.topic,
                fallbackImage = if (it.image == null) safeNewsUrl(s.fallbackImage) else null,
            )
        }
    }
    val byPreference = all.sortedWith(
        compareBy<NewsItem> { if (it.image != null) 0 else 1 }
            .thenBy { order.getValue(it.sourceId) }
            .thenByDescending { effectiveMs(it.publishedMs, nowMs) }
            .thenBy { it.title },
    )
    val links = HashSet<String>()
    val titles = HashMap<String, MutableList<Long>>()
    val kept = ArrayList<NewsItem>()
    for (item in byPreference) {
        val link = normalizeLink(item.link)
        val title = normalizeTitle(item.title)
        val at = effectiveMs(item.publishedMs, nowMs)
        if (link in links) continue
        val seen = titles[title]
        if (title.isNotEmpty() && seen != null && seen.any { kotlin.math.abs(it - at) <= SAME_TITLE_WINDOW_MS }) continue
        links += link
        if (title.isNotEmpty()) titles.getOrPut(title) { ArrayList() } += at
        kept += item
    }
    return kept.sortedWith(
        compareByDescending<NewsItem> { effectiveMs(it.publishedMs, nowMs) }
            .thenBy { order.getValue(it.sourceId) }
            .thenBy { it.title },
    )
}

/** The rows for [topic] (`all`, or a topic no item has, shows everything), without items older than 3 days. */
fun newsShown(items: List<NewsItem>, topic: String, nowMs: Long): List<NewsItem> {
    val all = topic == "all" || items.none { it.topic == topic }
    return items.filter { (all || it.topic == topic) && nowMs - it.publishedMs <= NEWS_MAX_AGE_MS }
}

/** `all`, then each topic with an enabled source: [NEWS_TOPICS] order first, other topics as they appear. */
fun newsTopics(sources: List<NewsSource>): List<String> {
    val used = sources.filter { it.enabled }.map { it.topic }.distinct()
    return listOf("all") + NEWS_TOPICS.filter { it in used } + used.filter { it !in NEWS_TOPICS && it != "all" }
}

/** `now`, `12 min`, `3 h`, `2 d`; a time in the future is `now`. */
fun newsAge(publishedMs: Long, nowMs: Long): String {
    val d = nowMs - publishedMs
    return when {
        d < 60_000L -> "now"
        d < 3_600_000L -> "${d / 60_000L} min"
        d < 86_400_000L -> "${d / 3_600_000L} h"
        else -> "${d / 86_400_000L} d"
    }
}

/** True when the last attempt is 15 minutes old or more, never happened, or lies in the future (clock went back). */
fun shouldRefreshNews(attemptMs: Long, nowMs: Long): Boolean =
    attemptMs <= 0 || attemptMs > nowMs || nowMs - attemptMs >= NEWS_REFRESH_MS

/** The header's right side: `loading…`, `offline 23:10`, `updated 23:10`; `` before the first state. */
fun newsHeader(loading: Boolean, offline: Boolean, fetchedMs: Long, zoneOffsetMs: Long): String {
    if (loading) return "loading…"
    if (fetchedMs <= 0) return if (offline) "offline" else ""
    val minutes = Math.floorMod(fetchedMs + zoneOffsetMs, 86_400_000L) / 60_000L
    val time = String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60)
    return (if (offline) "offline " else "updated ") + time
}

enum class FeedCheck { OK, NOT_A_FEED, UNREACHABLE, BAD_ADDRESS }

/** The verdict of `[+ feed]`'s one fetch of [url]: [body] is the response text, [httpOk] its status. */
fun feedCheck(url: String, body: String?, httpOk: Boolean): FeedCheck = when {
    safeNewsUrl(url) == null -> FeedCheck.BAD_ADDRESS
    !httpOk || body == null -> FeedCheck.UNREACHABLE
    !looksLikeFeed(body) -> FeedCheck.NOT_A_FEED
    else -> FeedCheck.OK
}

/**
 * A custom source, or null when the name or topic is blank, the address is not `http`/`https` or is already
 * one of [existing]. Its id is `custom-<slug>`, made unique against [existing].
 */
fun newSource(name: String, topic: String, url: String, existing: List<NewsSource>): NewsSource? {
    val n = name.trim()
    val t = topic.trim().lowercase(Locale.ROOT)
    val u = safeNewsUrl(url) ?: return null
    if (n.isEmpty() || t.isEmpty()) return null
    val key = normalizeLink(u)
    if (existing.any { normalizeLink(it.url) == key }) return null
    val base = "custom-" + slug(n).ifEmpty { "feed" }
    val ids = existing.map { it.id }.toSet()
    var id = base
    var i = 2
    while (id in ids) id = "$base-${i++}"
    return NewsSource(id, n, t, u, enabled = true, custom = true)
}

/** `https://<host of the feed address>/apple-touch-icon.png`, or null for anything odd. */
fun siteIconUrl(feedUrl: String): String? {
    val u = safeNewsUrl(feedUrl) ?: return null
    val rest = u.substringAfter("://")
    val authority = rest.substring(0, rest.indexOfFirst { it == '/' || it == '?' || it == '#' }.let { if (it < 0) rest.length else it })
    if ('@' in authority) return null
    val host = authority.substringBefore(':').lowercase(Locale.ROOT)
    if (!host.contains('.') || host.startsWith('.') || host.endsWith('.')) return null
    if (!host.all { it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '-' }) return null
    return "https://$host/apple-touch-icon.png"
}

/** Whether the site icon should be fetched (again): never tried, or failed 7 days ago or more (or the clock went back). */
fun siteIconDue(icon: SiteIcon, nowMs: Long): Boolean = when (icon) {
    SiteIcon.Unknown -> true
    is SiteIcon.Ok -> false
    is SiteIcon.Failed -> icon.atMs > nowMs || nowMs - icon.atMs >= SITE_ICON_RETRY_MS
}

/**
 * The picture for an item of [source] without its own (spec 7.15): the source's default picture, else the
 * feed's logo, else the site icon (the remembered one, or its address when a fetch is due); null for a text row.
 * [rejected] are addresses that failed or were too small after decoding; the next candidate is used.
 */
fun fallbackFor(source: NewsSource, logo: SourceLogo?, nowMs: Long, rejected: Set<String> = emptySet()): String? {
    val state = logo ?: SourceLogo()
    val icon = when (val s = state.siteIcon) {
        is SiteIcon.Ok -> safeNewsUrl(s.url)
        else -> if (siteIconDue(s, nowMs)) siteIconUrl(source.url) else null
    }
    return listOf(safeNewsUrl(source.fallbackImage), safeNewsUrl(state.feedLogo), icon)
        .firstOrNull { it != null && it !in rejected }
}

// --- cache codec ---

fun encodeNewsCache(c: NewsCache): String = JSONObject().apply {
    put("fetchedMs", c.fetchedMs)
    put("attemptMs", c.attemptMs)
    put("items", JSONArray().apply {
        for (i in c.items) put(JSONObject().apply {
            put("sourceId", i.sourceId); put("source", i.source); put("topic", i.topic)
            put("title", i.title); put("link", i.link); put("publishedMs", i.publishedMs)
            i.image?.let { put("image", it) }
            i.fallbackImage?.let { put("fallbackImage", it) }
            put("firstSeenMs", i.firstSeenMs)
        })
    })
    put("validators", JSONObject().apply { for ((k, v) in c.validators) put(k, v) })
    put("logos", JSONObject().apply {
        for ((k, l) in c.logos) put(k, JSONObject().apply {
            l.feedLogo?.let { put("feedLogo", it) }
            when (val s = l.siteIcon) {
                SiteIcon.Unknown -> Unit
                is SiteIcon.Ok -> put("siteIcon", s.url)
                is SiteIcon.Failed -> put("siteIconFailedMs", s.atMs)
            }
        })
    })
}.toString()

private val EMPTY_CACHE = NewsCache(0, 0, emptyList(), emptyMap())
private const val MAX_VALIDATORS = 200
private const val MAX_VALIDATOR_LENGTH = 512

private fun JSONObject.long(name: String): Long? = (opt(name) as? Number)?.toLong()
private fun JSONObject.text(name: String): String? = opt(name) as? String

private fun decodeItem(o: JSONObject): NewsItem? {
    val sourceId = o.text("sourceId")?.takeIf { it.isNotBlank() } ?: return null
    val title = o.text("title")?.takeIf { it.isNotBlank() } ?: return null
    val link = safeNewsUrl(o.text("link")) ?: return null
    val published = o.long("publishedMs") ?: return null
    return NewsItem(
        sourceId, o.text("source") ?: sourceId, o.text("topic") ?: "", title, link, published,
        safeNewsUrl(o.text("image")), safeNewsUrl(o.text("fallbackImage")), o.long("firstSeenMs") ?: 0L,
    )
}

private fun decodeLogo(o: JSONObject): SourceLogo {
    val ok = safeNewsUrl(o.text("siteIcon"))
    val failed = o.long("siteIconFailedMs")
    val icon = when {
        ok != null -> SiteIcon.Ok(ok)
        failed != null -> SiteIcon.Failed(failed)
        else -> SiteIcon.Unknown
    }
    return SourceLogo(safeNewsUrl(o.text("feedLogo")), icon)
}

/** Reads a saved state tolerantly: anything broken gives an empty cache, a broken item or entry is dropped. */
fun decodeNewsCache(text: String?): NewsCache {
    if (text.isNullOrBlank()) return EMPTY_CACHE
    val o = runCatching { JSONObject(text) }.getOrNull() ?: return EMPTY_CACHE
    val items = runCatching {
        val arr = o.opt("items") as? JSONArray
        val out = ArrayList<NewsItem>()
        if (arr != null) for (i in 0 until arr.length()) {
            if (out.size >= MAX_CACHED_ITEMS) break
            runCatching { (arr.opt(i) as? JSONObject)?.let(::decodeItem) }.getOrNull()?.let { out += it }
        }
        out
    }.getOrNull().orEmpty()
    val validators = runCatching {
        val v = o.opt("validators") as? JSONObject
        v?.keys()?.asSequence()?.take(MAX_VALIDATORS)?.mapNotNull { k ->
            (v.opt(k) as? String)?.takeIf { it.length <= MAX_VALIDATOR_LENGTH }?.let { k to it }
        }?.toMap()
    }.getOrNull().orEmpty()
    val logos = runCatching {
        val l = o.opt("logos") as? JSONObject
        l?.keys()?.asSequence()?.take(MAX_VALIDATORS)?.mapNotNull { k ->
            runCatching { (l.opt(k) as? JSONObject)?.let(::decodeLogo) }.getOrNull()?.let { k to it }
        }?.toMap()
    }.getOrNull().orEmpty()
    return NewsCache(
        fetchedMs = runCatching { o.long("fetchedMs") }.getOrNull() ?: 0L,
        attemptMs = runCatching { o.long("attemptMs") }.getOrNull() ?: 0L,
        items = items,
        validators = validators,
        logos = logos,
    )
}
