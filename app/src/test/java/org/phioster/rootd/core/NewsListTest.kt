package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NewsListTest {
    private val now = 10L * 24 * 3_600_000L
    private val sources = listOf(
        NewsSource("a", "A", "tech", "https://a.example/feed"),
        NewsSource("b", "B", "welt", "https://b.example/feed"),
    )
    private fun item(id: String, topic: String, link: String, ageMs: Long = 60_000L) =
        NewsItem(id, id.uppercase(), topic, "title $link", link, now - ageMs, image = null)

    private fun model(
        items: List<NewsItem> = emptyList(),
        fetchedMs: Long = now - 60_000L,
        loading: Boolean = false,
        offline: Boolean = false,
        loaded: Boolean = true,
        topic: String = "all",
        src: List<NewsSource> = sources,
    ) = newsListModel(items, fetchedMs, loading, offline, loaded, topic, src, now, 0L)

    @Test fun rowsOfTheTopicWithoutEmptyLine() {
        val m = model(listOf(item("a", "tech", "https://a.example/1"), item("b", "welt", "https://b.example/1")), topic = "tech")
        assertEquals(listOf("https://a.example/1"), m.items.map { it.link })
        assertNull(m.empty)
    }

    @Test fun headerFromTheState() {
        assertEquals("updated 23:59", model(fetchedMs = now - 60_000L).header)
        assertEquals("loading…", model(loading = true).header)
        assertEquals("offline", model(fetchedMs = 0L, offline = true).header)
        assertEquals("loading…", model(loaded = false, fetchedMs = 0L).header)
        // Never empty: loaded, never fetched, not offline (a safe start, or before the first refresh).
        assertEquals("pull to load", model(fetchedMs = 0L).header)
    }

    @Test fun nothingCachedYetIsLoading() {
        assertEquals(NewsEmpty("loading…"), model(loaded = false, fetchedMs = 0L).empty)
        assertEquals(NewsEmpty("loading…"), model(loading = true, fetchedMs = 0L).empty)
    }

    @Test fun firstStartOfflineSaysNothingLoaded() {
        assertEquals(NewsEmpty("nothing loaded yet", "pull to retry"), model(fetchedMs = 0L, offline = true).empty)
        assertEquals(NewsEmpty("nothing loaded yet", "pull to retry"), model(fetchedMs = 0L).empty)
    }

    @Test fun allSourcesOff() {
        val off = sources.map { it.copy(enabled = false) }
        assertEquals(NewsEmpty("no sources enabled", "settings > news"), model(src = off).empty)
        assertEquals(NewsEmpty("no sources enabled", "settings > news"), model(src = off, loading = true, fetchedMs = 0L).empty)
    }

    @Test fun emptyTopicAndEmptyAll() {
        val items = listOf(item("b", "welt", "https://b.example/1"))
        assertEquals(NewsEmpty("nothing here right now"), model(items, topic = "tech").empty)
        assertEquals(NewsEmpty("nothing new in 3 days"), model(listOf(item("a", "tech", "https://a.example/1", ageMs = 4L * 86_400_000L))).empty)
    }

    @Test fun storedTopicWithoutSourceShowsAll() {
        assertEquals("all", newsSelectedTopic("games", sources))
        assertEquals("tech", newsSelectedTopic("tech", sources))
        assertEquals("all", newsSelectedTopic("all", sources))
        val m = model(listOf(item("a", "tech", "https://a.example/1"), item("b", "welt", "https://b.example/1")), topic = "games")
        assertEquals(2, m.items.size)
    }

    @Test fun keysAreNormalisedLinksAndAlwaysUnique() {
        val items = listOf(
            item("a", "tech", "https://www.a.example/1/"),
            item("b", "welt", "http://a.example/1"),
            item("b", "welt", "https://b.example/2"),
        )
        val keys = newsRowKeys(items)
        assertEquals("a.example/1", keys[0])
        assertEquals("b.example/2", keys[2])
        assertEquals(3, keys.toSet().size)
    }

    @Test fun heroOnlyFirstAndOnlyWithAPicture() {
        assertEquals(NewsRowKind.HERO, newsRowKind(0, hasPicture = true))
        assertEquals(NewsRowKind.TEXT, newsRowKind(0, hasPicture = false))
        assertEquals(NewsRowKind.THUMB, newsRowKind(1, hasPicture = true))
        assertEquals(NewsRowKind.TEXT, newsRowKind(5, hasPicture = false))
    }
}
