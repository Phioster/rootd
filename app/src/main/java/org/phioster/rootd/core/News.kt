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

private fun default(id: String, topic: String, name: String, url: String, fallbackImage: String? = null) =
    NewsSource(id, name, topic, url, fallbackImage = fallbackImage)

/** The start list of spec 7.15, verbatim. The ids are stored in settings: never change one. */
val DEFAULT_NEWS_SOURCES: List<NewsSource> = listOf(
    default("kamenweb", "lokal", "Kamenweb", "https://www.kamen-web.de/index.php?format=feed&type=rss"),
    default("ruhr-nachrichten-kamen", "lokal", "Ruhr Nachrichten Kamen", "https://www.ruhrnachrichten.de/kamen/feed/"),
    default("ruhr-nachrichten-unna", "lokal", "Ruhr Nachrichten Unna", "https://www.ruhrnachrichten.de/unna/feed/"),
    default("ruhr-nachrichten-dortmund", "lokal", "Ruhr Nachrichten Dortmund", "https://www.ruhrnachrichten.de/dortmund/feed/"),
    default("hellweger-anzeiger-kamen", "lokal", "Hellweger Anzeiger Kamen", "https://www.hellwegeranzeiger.de/kamen/feed/"),
    default("hellweger-anzeiger-unna", "lokal", "Hellweger Anzeiger Unna", "https://www.hellwegeranzeiger.de/unna/feed/"),
    default(
        "polizei-kreis-unna", "polizei", "Polizei Kreis Unna", "https://www.presseportal.de/rss/dienststelle_65856.rss2",
        "https://cache.pressmailing.net/thumbnail/big/0f919d5c-58c7-47c1-afcc-f390d8f43e4a/logo",
    ),
    default(
        "polizei-dortmund", "polizei", "Polizei Dortmund", "https://www.presseportal.de/rss/dienststelle_4971.rss2",
        "https://cache.pressmailing.net/thumbnail/big/524aa9bc-98d5-4cd8-b05c-298c700011d2/logo",
    ),
    default("tagesschau", "welt", "tagesschau", "https://www.tagesschau.de/index~rss2.xml"),
    default("spiegel", "welt", "Spiegel", "https://www.spiegel.de/schlagzeilen/index.rss"),
    default("heise", "tech", "heise", "https://www.heise.de/rss/heise-atom.xml"),
    default("golem", "tech", "golem", "https://rss.golem.de/rss.php?feed=RSS2.0"),
    default("t3n", "tech", "t3n", "https://t3n.de/rss.xml"),
    default("ars-technica", "tech", "Ars Technica", "https://feeds.arstechnica.com/arstechnica/index"),
    default("android-authority", "android", "Android Authority", "https://www.androidauthority.com/feed/"),
    default("9to5google", "android", "9to5Google", "https://9to5google.com/feed/"),
    default("caschys-blog", "android", "Caschys Blog", "https://stadt-bremerhaven.de/feed/"),
    default("the-decoder", "ai", "The Decoder", "https://the-decoder.de/feed/"),
    default("the-verge", "ai", "The Verge", "https://www.theverge.com/rss/index.xml"),
    default("hackaday", "hardware", "Hackaday", "https://hackaday.com/blog/feed/"),
    default("gamestar", "games", "GameStar", "https://www.gamestar.de/news/rss/news.rss"),
)

/**
 * One headline of the page. [publishedMs] is the time to sort and age by: an undated or far-future item has
 * the time it was first seen, [firstSeenMs]. The picture for an item without its own [image] is decided only by
 * [fallbackFor] (source default, feed logo, site icon); the item itself carries no fallback.
 */
data class NewsItem(
    val sourceId: String,
    val source: String,
    val topic: String,
    val title: String,
    val link: String,
    val publishedMs: Long,
    val image: String?,
    val firstSeenMs: Long = 0L,
)

/** What the site icon of a source turned out to be; a failure is tried again after [SITE_ICON_RETRY_MS]. */
sealed interface SiteIcon {
    data object Unknown : SiteIcon
    data class Ok(val url: String) : SiteIcon
    data class Failed(val atMs: Long) : SiteIcon
}

/**
 * The remembered logo state of one source: the feed's own logo (last scan), the feed logo address that failed
 * or was too small ([feedLogoRejected]; a new address is tried again), and the site icon's result.
 */
data class SourceLogo(
    val feedLogo: String? = null,
    val siteIcon: SiteIcon = SiteIcon.Unknown,
    val feedLogoRejected: String? = null,
)

/**
 * The saved last state. [validators]: source id -> ETag or Last-Modified line; [logos]: source id -> logo state;
 * [seen]: [seenKey] -> first-seen time of every item fetched (also those that lost de-duplication), so an
 * undated item never comes back as new. Build it with [rememberSeen]. [offline]: the last finished refresh got
 * no source to answer (set only by `foldNewsRefresh`; an attempt that did not finish leaves it as it was).
 */
data class NewsCache(
    val fetchedMs: Long,
    val attemptMs: Long,
    val items: List<NewsItem>,
    val validators: Map<String, String>,
    val logos: Map<String, SourceLogo> = emptyMap(),
    val seen: Map<String, Long> = emptyMap(),
    val offline: Boolean = false,
)

const val NEWS_PER_SOURCE = 30
const val NEWS_REFRESH_MS = 15 * 60_000L
const val NEWS_MAX_AGE_MS = 3 * 24 * 3_600_000L
const val SITE_ICON_RETRY_MS = 7 * 24 * 3_600_000L
const val MAX_CUSTOM_FEEDS = 40
/** Longest validator, logo address or seen key the cache file keeps; longer ones are dropped when read. */
const val NEWS_MAX_STORED_TEXT = 2048
/** A cache file larger than this is not read at all (the caller checks the size before [decodeNewsCache]). */
const val NEWS_CACHE_MAX_BYTES = 2_000_000
private const val FUTURE_SLACK_MS = 10 * 60_000L
private const val SAME_TITLE_WINDOW_MS = 48 * 3_600_000L
private const val SAME_TITLE_MIN_LENGTH = 20
private const val MAX_SEEN = 2000
private const val MAX_URL = NEWS_MAX_STORED_TEXT
private const val MAX_TITLE = 300
private const val MAX_FEED_NAME = 40
private const val MAX_TOPIC = 16

/** The lowercase host of an `http`/`https` address, or null without a real host (empty labels, user info, bad port). */
internal fun urlHost(u: String): String? {
    val rest = when {
        u.startsWith("https://", ignoreCase = true) -> u.substring(8)
        u.startsWith("http://", ignoreCase = true) -> u.substring(7)
        else -> return null
    }
    val end = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }.let { if (it < 0) rest.length else it }
    val authority = rest.substring(0, end)
    if ('@' in authority) return null
    val host = authority.substringBefore(':').lowercase(Locale.ROOT)
    if (':' in authority && authority.substringAfter(':').let { p -> p.isEmpty() || !p.all { it in '0'..'9' } }) return null
    if (!host.contains('.') || host.split('.').any { it.isEmpty() }) return null
    return host
}

/** The host of a source's address as the settings show it (without `www.`); the address itself when it has none. */
fun newsSourceHost(url: String): String = urlHost(url.trim())?.removePrefix("www.") ?: url

/** A trimmed `http`/`https` address with a real host and no blanks or control characters, else null. */
fun safeNewsUrl(url: String?): String? {
    val u = url?.trim() ?: return null
    if (u.isEmpty() || u.length > MAX_URL) return null
    if (u.any { it.isWhitespace() || it.isISOControl() }) return null
    return if (urlHost(u) == null) null else u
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

/** The key of an item in [NewsCache.seen] and in `known` of [toNewsItems]. */
fun seenKey(sourceId: String, link: String): String = sourceId + " " + normalizeLink(link)

/** The first-seen times the cache knows: its [NewsCache.seen] map and its items. */
fun knownFirstSeen(cache: NewsCache): Map<String, Long> {
    val out = HashMap(cache.seen)
    for (i in cache.items) if (i.firstSeenMs > 0) {
        val k = seenKey(i.sourceId, i.link)
        out[k] = minOf(out[k] ?: Long.MAX_VALUE, i.firstSeenMs)
    }
    return out
}

/**
 * The new [NewsCache.seen]: every [fresh] item (also those de-duplication drops later), plus the old entries;
 * an old entry of a source in [read] (its feed was read in this round) is dropped when it is more than 3 days
 * old, those of other sources (failed, `304`, switched off) stay, so their undated items are not new when they
 * come back. At most 2000, the newest kept.
 */
fun rememberSeen(old: Map<String, Long>, fresh: Map<String, List<NewsItem>>, read: Set<String>, nowMs: Long): Map<String, Long> {
    val out = LinkedHashMap<String, Long>()
    for (items in fresh.values) for (i in items) if (i.firstSeenMs > 0) out[seenKey(i.sourceId, i.link)] = i.firstSeenMs
    // A key is "<source id> <link>" (seenKey) and ids hold no blank: the prefix "<id> " names exactly that source.
    val readPrefixes = read.map { "$it " }
    fun ofReadSource(k: String) = readPrefixes.any { k.startsWith(it) }
    val rest = old.filter { (k, v) -> k !in out && (nowMs - v <= NEWS_MAX_AGE_MS || !ofReadSource(k)) }
        .entries.sortedByDescending { it.value }
    for ((k, v) in rest) {
        if (out.size >= MAX_SEEN) break
        out[k] = v
    }
    return out
}

/**
 * The scanned [items] of [source] as news items, newest first (equal times keep the feed's order), at most
 * [NEWS_PER_SOURCE]. The first-seen time is the one in [known] ([seenKey]), never later than [seenMs]; an item
 * without a date, or dated more than 10 minutes after [seenMs], takes it as its time, so it neither sticks on
 * top nor vanishes. Items without a safe link or a title are dropped.
 */
fun toNewsItems(source: NewsSource, items: List<FeedItem>, seenMs: Long, known: Map<String, Long>): List<NewsItem> =
    items.mapNotNull { f ->
        val link = safeNewsUrl(f.link) ?: return@mapNotNull null
        if (f.title.isBlank()) return@mapNotNull null
        val firstSeen = minOf(known[seenKey(source.id, link)] ?: seenMs, seenMs)
        val at = if (f.publishedMs <= 0 || f.publishedMs > seenMs + FUTURE_SLACK_MS) firstSeen else f.publishedMs
        NewsItem(source.id, source.name, source.topic, f.title, link, at, safeNewsUrl(f.image), firstSeen)
    }.sortedByDescending { it.publishedMs }.take(NEWS_PER_SOURCE)

/** The time an item counts as: a date in the future counts as [nowMs]. */
private fun effectiveMs(publishedMs: Long, nowMs: Long) = if (publishedMs > nowMs) nowMs else publishedMs

private class Ranked(val item: NewsItem, val order: Int, val position: Int, val at: Long)

/**
 * The new list. Contract for the repository: per enabled source, [fresh] holds the items of a feed that was
 * read; a source absent from [fresh] (failed, or answered 304 not modified) keeps its [old] items, and an empty
 * list is treated the same. Items of disabled or removed sources are gone, so are items older than 3 days.
 * One copy per article: the same link, or (between different sources) the same headline of at least 20
 * characters within 48 h; the copy with its own picture wins, else the earlier source. Newest first, ties by
 * source order, then the position in the source's list (the feed's order), then title.
 */
fun mergeNews(old: List<NewsItem>, fresh: Map<String, List<NewsItem>>, sources: List<NewsSource>, nowMs: Long): List<NewsItem> {
    val enabled = sources.filter { it.enabled }.distinctBy { it.id }
    val oldBySource = old.groupBy { it.sourceId }
    val all = enabled.withIndex().flatMap { (order, s) ->
        val items = fresh[s.id]?.takeIf { it.isNotEmpty() } ?: oldBySource[s.id].orEmpty()
        // Sorted here, newest first (stable: equal times keep the given order), so the cap keeps the newest.
        items.sortedByDescending { it.publishedMs }.take(NEWS_PER_SOURCE).mapIndexedNotNull { position, it ->
            val at = effectiveMs(it.publishedMs, nowMs)
            if (nowMs - at > NEWS_MAX_AGE_MS) null
            else Ranked(it.copy(sourceId = s.id, source = s.name, topic = s.topic), order, position, at)
        }
    }
    val byPreference = all.sortedWith(
        compareBy<Ranked> { if (it.item.image != null) 0 else 1 }
            .thenBy { it.order }
            .thenByDescending { it.at }
            .thenBy { it.position },
    )
    val links = HashSet<String>()
    val titles = HashMap<String, MutableList<Ranked>>()
    val kept = ArrayList<Ranked>()
    for (r in byPreference) {
        val link = normalizeLink(r.item.link)
        if (link in links) continue
        val title = normalizeTitle(r.item.title).takeIf { it.length >= SAME_TITLE_MIN_LENGTH }
        val twins = title?.let { titles[it] }
        if (twins != null && twins.any { it.item.sourceId != r.item.sourceId && kotlin.math.abs(it.at - r.at) <= SAME_TITLE_WINDOW_MS }) continue
        links += link
        if (title != null) titles.getOrPut(title) { ArrayList() } += r
        kept += r
    }
    return kept.sortedWith(
        compareByDescending<Ranked> { it.at }.thenBy { it.order }.thenBy { it.position }.thenBy { it.item.title },
    ).map { it.item }
}

/**
 * The rows for [topic], without items older than 3 days. `all`, or a topic that no enabled source of [sources]
 * has any more (see [newsTopics]), shows every item; an existing topic shows only its items, so an empty list
 * means "nothing in this topic right now".
 */
fun newsShown(items: List<NewsItem>, topic: String, sources: List<NewsSource>, nowMs: Long, hideAds: Boolean = false): List<NewsItem> {
    val strict = topic != "all" && topic in newsTopics(sources)
    return items.filter {
        (!strict || it.topic == topic) && nowMs - it.publishedMs <= NEWS_MAX_AGE_MS && !(hideAds && isHiddenAd(it))
    }
}

/**
 * How publishers mark advertising at the start of a title (`hide ads`, 0.4.1), compared in lowercase after
 * trimming. A marker is the word with its punctuation, so `Anzeigetafel`, `Anzeigen gegen …` or `Anzeige
 * erstattet` are no ads.
 */
val NEWS_AD_MARKERS: List<String> = listOf(
    "anzeige:", "anzeige |", "anzeige -", "anzeige –", "[anzeige]", "(anzeige)",
    "werbung:", "[werbung]", "sponsored:", "[sponsored]", "sponsored post", "gesponsert:",
    "advertorial", "promoted:", "[ad]", "partnerinhalt",
)

/** The title starts with one of [NEWS_AD_MARKERS] (the feeds' categories are not kept, so the title only). */
fun isMarkedAd(title: String): Boolean {
    val t = title.trim().lowercase(java.util.Locale.ROOT)
    return NEWS_AD_MARKERS.any { t.startsWith(it) }
}

/** An ad [newsShown] leaves out: marked by its title, except from police sources (there `Anzeige` is a complaint). */
private fun isHiddenAd(item: NewsItem): Boolean = item.topic != "polizei" && isMarkedAd(item.title)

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

/** The header's right side: `loading…`, `offline 23:10`, `updated 23:10`; `` before the first state, `offline` without one. */
fun newsHeader(loading: Boolean, offline: Boolean, fetchedMs: Long, zoneOffsetMs: Long): String {
    if (loading) return "loading…"
    if (fetchedMs <= 0) return if (offline) "offline" else ""
    val minutes = Math.floorMod(fetchedMs + zoneOffsetMs, 86_400_000L) / 60_000L
    val time = String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60)
    return (if (offline) "offline " else "updated ") + time
}

enum class FeedCheck { OK, NOT_A_FEED, UNREACHABLE, BAD_ADDRESS }

/** The verdict of `[+ feed]`'s one fetch of [url]: a feed counts only when it yields at least one item. */
fun feedCheck(url: String, body: String?, httpOk: Boolean): FeedCheck = when {
    safeNewsUrl(url) == null -> FeedCheck.BAD_ADDRESS
    !httpOk || body == null -> FeedCheck.UNREACHABLE
    runCatching { scanFeed(body).items.isEmpty() }.getOrDefault(true) -> FeedCheck.NOT_A_FEED
    else -> FeedCheck.OK
}

/** At most [max] characters of [s], one less when the cut would split a surrogate pair. */
private fun takeWhole(s: String, max: Int): String {
    if (s.length <= max) return s
    val end = if (max > 0 && s[max - 1].isHighSurrogate()) max - 1 else max
    return s.substring(0, end)
}

private fun cleanText(raw: String): String {
    val nfc = java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFC)
    val sb = StringBuilder(nfc.length)
    for (c in nfc) sb.append(if (c.isISOControl() || c.isWhitespace()) ' ' else c)
    return sb.toString().replace(Regex(" +"), " ").trim()
}

/**
 * A custom source's name and topic as kept: NFC-normalised, control characters and line breaks as blanks, blanks
 * folded, trimmed; the name at most 40 characters (never half a surrogate pair); the topic lowercase, blanks as
 * `-`, only letters, digits and `-`, at most 16 characters. Null when either is empty afterwards, or when the
 * topic is `all` (the topic row's own button). Used by [newSource] and by settings decoding.
 */
fun cleanSourceLabels(name: String, topic: String): Pair<String, String>? {
    val n = takeWhole(cleanText(name), MAX_FEED_NAME).trimEnd()
    val t = cleanSourceTopic(topic)
    return if (n.isEmpty() || t.isEmpty() || t == "all") null else n to t
}

/** A topic cleaned as [cleanSourceLabels] keeps it, without refusing anything (may be empty or `all`). */
fun cleanSourceTopic(topic: String): String =
    cleanText(topic).lowercase(Locale.ROOT).replace(' ', '-')
        .filter { it.isLetterOrDigit() || it == '-' }.take(MAX_TOPIC).trim('-')

/** What `[+ feed]` gets back from [newSource]. */
sealed interface NewSourceResult {
    data class Added(val source: NewsSource) : NewSourceResult
    /** Name or topic empty after cleaning, or the address is not `http`/`https` with a real host. */
    data object Invalid : NewSourceResult
    /** The address is already one of the sources. */
    data object Duplicate : NewSourceResult
    /** There are already [MAX_CUSTOM_FEEDS] custom feeds (`too many feeds`). */
    data object TooMany : NewSourceResult
}

/** A custom source with id `custom-<slug>`, made unique against [existing]; see [NewSourceResult] for refusals. */
fun newSource(name: String, topic: String, url: String, existing: List<NewsSource>): NewSourceResult {
    val (n, t) = cleanSourceLabels(name, topic) ?: return NewSourceResult.Invalid
    val u = safeNewsUrl(url) ?: return NewSourceResult.Invalid
    val key = normalizeLink(u)
    if (existing.any { normalizeLink(it.url) == key }) return NewSourceResult.Duplicate
    if (existing.count { it.custom } >= MAX_CUSTOM_FEEDS) return NewSourceResult.TooMany
    val base = "custom-" + slug(n).ifEmpty { "feed" }
    val ids = existing.map { it.id }.toSet()
    var id = base
    var i = 2
    while (id in ids) id = "$base-${i++}"
    return NewSourceResult.Added(NewsSource(id, n, t, u, enabled = true, custom = true))
}

/** `https://<host of the feed address>/apple-touch-icon.png` (IDN hosts in ASCII), or null for anything odd. */
fun siteIconUrl(feedUrl: String): String? {
    val u = safeNewsUrl(feedUrl) ?: return null
    val raw = urlHost(u) ?: return null
    val host = runCatching { java.net.IDN.toASCII(raw).lowercase(Locale.ROOT) }.getOrNull() ?: return null
    if (host.isEmpty() || host.split('.').any { it.isEmpty() }) return null
    if (!host.all { it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '-' }) return null
    if (host.split('.').all { label -> label.all { it in '0'..'9' } }) return null
    return "https://$host/apple-touch-icon.png"
}

/** Whether the site icon should be fetched (again): never tried, or failed 7 days ago or more (or the clock went back). */
fun siteIconDue(icon: SiteIcon, nowMs: Long): Boolean = when (icon) {
    SiteIcon.Unknown -> true
    is SiteIcon.Ok -> false
    is SiteIcon.Failed -> icon.atMs > nowMs || nowMs - icon.atMs >= SITE_ICON_RETRY_MS
}

/**
 * The only place that decides the picture for an item of [source] without its own (spec 7.15): the source's
 * default picture, else the feed's logo (unless remembered as rejected), else the site icon (the remembered
 * one, or its address when a fetch is due); null for a text row. [rejected] are addresses that failed or were
 * too small after decoding in this process; the next candidate is used.
 */
fun fallbackFor(source: NewsSource, logo: SourceLogo?, nowMs: Long, rejected: Set<String> = emptySet()): String? {
    val state = logo ?: SourceLogo()
    val feedLogo = safeNewsUrl(state.feedLogo)?.takeIf { it != state.feedLogoRejected }
    val icon = when (val s = state.siteIcon) {
        is SiteIcon.Ok -> safeNewsUrl(s.url)
        else -> if (siteIconDue(s, nowMs)) siteIconUrl(source.url) else null
    }
    return listOf(safeNewsUrl(source.fallbackImage), feedLogo, icon).firstOrNull { it != null && it !in rejected }
}

// --- cache codec ---

private const val CACHE_VERSION = 1

fun encodeNewsCache(c: NewsCache): String = JSONObject().apply {
    put("v", CACHE_VERSION)
    put("fetchedMs", c.fetchedMs)
    put("attemptMs", c.attemptMs)
    put("offline", c.offline)
    put("items", JSONArray().apply {
        for (i in c.items) put(JSONObject().apply {
            put("sourceId", i.sourceId); put("source", i.source); put("topic", i.topic)
            put("title", i.title); put("link", i.link); put("publishedMs", i.publishedMs)
            i.image?.let { put("image", it) }
            put("firstSeenMs", i.firstSeenMs)
        })
    })
    put("validators", JSONObject().apply { for ((k, v) in c.validators) put(k, v) })
    put("logos", JSONObject().apply {
        for ((k, l) in c.logos) put(k, JSONObject().apply {
            l.feedLogo?.let { put("feedLogo", it) }
            l.feedLogoRejected?.let { put("feedLogoRejected", it) }
            when (val s = l.siteIcon) {
                SiteIcon.Unknown -> Unit
                is SiteIcon.Ok -> put("siteIcon", s.url)
                is SiteIcon.Failed -> put("siteIconFailedMs", s.atMs)
            }
        })
    })
    put("seen", JSONObject().apply { for ((k, v) in c.seen) put(k, v) })
}.toString()

private val EMPTY_CACHE = NewsCache(0, 0, emptyList(), emptyMap())
/** As many items as every source can bring: the defaults and [MAX_CUSTOM_FEEDS] custom feeds, [NEWS_PER_SOURCE] each. */
private val MAX_CACHED_ITEMS = (DEFAULT_NEWS_SOURCES.size + MAX_CUSTOM_FEEDS) * NEWS_PER_SOURCE
private const val MAX_ENTRIES = 200

private fun JSONObject.long(name: String): Long? = (opt(name) as? Number)?.toLong()
private fun JSONObject.text(name: String): String? = (opt(name) as? String)?.takeIf { it.length <= MAX_URL }

private fun decodeItem(o: JSONObject): NewsItem? {
    val sourceId = o.text("sourceId")?.takeIf { it.isNotBlank() } ?: return null
    val title = (o.opt("title") as? String)?.takeIf { it.isNotBlank() }?.let { takeWhole(it, MAX_TITLE) } ?: return null
    val link = safeNewsUrl(o.text("link")) ?: return null
    val published = o.long("publishedMs") ?: return null
    return NewsItem(
        sourceId, o.text("source") ?: sourceId, o.text("topic") ?: "", title, link, published,
        safeNewsUrl(o.text("image")), o.long("firstSeenMs") ?: 0L,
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
    return SourceLogo(safeNewsUrl(o.text("feedLogo")), icon, safeNewsUrl(o.text("feedLogoRejected")))
}

private fun <T> JSONObject.entries(name: String, max: Int, value: (Any?) -> T?): Map<String, T> {
    val obj = opt(name) as? JSONObject ?: return emptyMap()
    val out = LinkedHashMap<String, T>()
    for (k in obj.keys()) {
        if (out.size >= max) break
        if (k.length > MAX_URL) continue
        runCatching { value(obj.opt(k)) }.getOrNull()?.let { out[k] = it }
    }
    return out
}

/**
 * Reads a saved state tolerantly: anything broken, or another version, gives an empty cache; a broken item or
 * entry is dropped. The caller refuses a file larger than [NEWS_CACHE_MAX_BYTES] before calling this.
 */
fun decodeNewsCache(text: String?): NewsCache {
    if (text.isNullOrBlank()) return EMPTY_CACHE
    val o = runCatching { JSONObject(text) }.getOrNull() ?: return EMPTY_CACHE
    if ((o.opt("v") as? Number)?.toInt() != CACHE_VERSION) return EMPTY_CACHE
    val items = runCatching {
        val arr = o.opt("items") as? JSONArray
        val out = ArrayList<NewsItem>()
        if (arr != null) for (i in 0 until arr.length()) {
            if (out.size >= MAX_CACHED_ITEMS) break
            runCatching { (arr.opt(i) as? JSONObject)?.let(::decodeItem) }.getOrNull()?.let { out += it }
        }
        out
    }.getOrNull().orEmpty()
    return NewsCache(
        fetchedMs = runCatching { o.long("fetchedMs") }.getOrNull() ?: 0L,
        attemptMs = runCatching { o.long("attemptMs") }.getOrNull() ?: 0L,
        items = items,
        validators = runCatching { o.entries("validators", MAX_ENTRIES) { (it as? String)?.takeIf { v -> v.length <= MAX_URL } } }
            .getOrNull().orEmpty(),
        logos = runCatching { o.entries("logos", MAX_ENTRIES) { (it as? JSONObject)?.let(::decodeLogo) } }.getOrNull().orEmpty(),
        seen = runCatching { o.entries("seen", MAX_SEEN) { (it as? Number)?.toLong()?.takeIf { v -> v > 0 } } }.getOrNull().orEmpty(),
        offline = runCatching { o.opt("offline") as? Boolean }.getOrNull() ?: false,
    )
}
