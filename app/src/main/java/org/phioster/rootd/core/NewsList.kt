package org.phioster.rootd.core

/** How a row of the news list is laid out: the big picture on top, a square one on the right, or text only. */
enum class NewsRowKind { HERO, THUMB, TEXT }

/** The first row takes the hero layout only when it has a picture; any other row with a picture a thumbnail. */
fun newsRowKind(index: Int, hasPicture: Boolean): NewsRowKind = when {
    !hasPicture -> NewsRowKind.TEXT
    index == 0 -> NewsRowKind.HERO
    else -> NewsRowKind.THUMB
}

/** The one dim line the page shows instead of rows, with an optional second [hint] line. */
data class NewsEmpty(val line: String, val hint: String? = null)

/** What the news page shows: the header's right side, the rows with their stable [keys], or an [empty] line. */
data class NewsListModel(
    val header: String,
    val items: List<NewsItem>,
    val keys: List<String>,
    val empty: NewsEmpty?,
)

/** The topic chip to highlight: [topic] when an enabled source has it, else `all` (as [newsShown] decides). */
fun newsSelectedTopic(topic: String, sources: List<NewsSource>): String =
    if (topic in newsTopics(sources)) topic else "all"

/**
 * List keys from the normalised links ([normalizeLink]); a key already taken gets `#n` added, so a feed that
 * slips a duplicate past the merge can never break the list.
 */
fun newsRowKeys(items: List<NewsItem>): List<String> {
    val taken = HashSet<String>()
    return items.map { item ->
        val base = normalizeLink(item.link)
        var key = base
        var n = 1
        while (!taken.add(key)) key = "$base#${n++}"
        key
    }
}

/**
 * The page for one state of the repository (its fields passed one by one). Empty lines, first match wins:
 * every source off `no sources enabled` / `settings > news`; nothing read yet or the first load running
 * `loading…`; nothing ever loaded `nothing loaded yet` / `pull to retry`; a topic without items
 * `nothing here right now`; `all` without items `nothing new in 3 days`.
 */
fun newsListModel(
    items: List<NewsItem>,
    fetchedMs: Long,
    loading: Boolean,
    offline: Boolean,
    loaded: Boolean,
    topic: String,
    sources: List<NewsSource>,
    nowMs: Long,
    zoneOffsetMs: Long,
): NewsListModel {
    // Never empty: before any state `loading…`, loaded but never fetched (and not offline) `pull to load`.
    val header = if (!loaded) "loading…" else newsHeader(loading, offline, fetchedMs, zoneOffsetMs).ifEmpty { "pull to load" }
    val anyEnabled = sources.any { it.enabled }
    val rows = if (anyEnabled && loaded) newsShown(items, topic, sources, nowMs) else emptyList()
    val empty = when {
        !anyEnabled -> NewsEmpty("no sources enabled", "settings > news")
        rows.isNotEmpty() -> null
        !loaded || (loading && fetchedMs <= 0L) -> NewsEmpty("loading…")
        fetchedMs <= 0L -> NewsEmpty("nothing loaded yet", "pull to retry")
        newsSelectedTopic(topic, sources) != "all" -> NewsEmpty("nothing here right now")
        else -> NewsEmpty("nothing new in 3 days")
    }
    return NewsListModel(header, rows, newsRowKeys(rows), empty)
}
