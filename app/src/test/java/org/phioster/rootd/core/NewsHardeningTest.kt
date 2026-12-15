package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The hardening pass before 0.4.0: the small items the reviews of the news page left for the end. */
class NewsHardeningTest {
    private val min = 60_000L
    private val hour = 60 * min
    private val day = 24 * hour
    private val now = 1_765_800_000_000L

    private fun src(id: String, topic: String = "tech") = NewsSource(id, id, topic, "https://$id.example/feed")
    private fun item(s: NewsSource, title: String, at: Long) =
        NewsItem(s.id, s.name, s.topic, title, "https://${s.id}.example/${title.replace(' ', '-')}", at, null, at)

    private fun noLoneSurrogate(s: String) {
        for ((i, c) in s.withIndex()) {
            if (c.isHighSurrogate()) assertTrue("lone high surrogate at $i", i + 1 < s.length && s[i + 1].isLowSurrogate())
            if (c.isLowSurrogate()) assertTrue("lone low surrogate at $i", i > 0 && s[i - 1].isHighSurrogate())
        }
    }

    // --- feed scanner ---

    private fun one(inner: String) = parseFeed(
        "<rss xmlns:media=\"m\"><channel><item><title>T</title><link>https://s/a/1.html</link>$inner</item></channel></rss>",
    ).single()

    @Test fun theTwentiethMediaEntryIsStillTaken() {
        val junk = "<media:content url=\"javascript:x\" medium=\"image\"/>".repeat(19)
        assertEquals("https://s/late.jpg", one("$junk<media:content url=\"https://s/late.jpg\" medium=\"image\"/>").image)
        val enc = "<enclosure url=\"ftp://s/x.jpg\" type=\"image/jpeg\"/>".repeat(19)
        assertEquals("https://s/late.jpg", one("$enc<enclosure url=\"https://s/late.jpg\" type=\"image/jpeg\"/>").image)
    }

    @Test fun aBareImageTypeIsAPicture() {
        assertEquals("https://s/m", one("<media:content url=\"https://s/m\" type=\"image\"/>").image)
        assertEquals("https://s/e", one("<enclosure url=\"https://s/e\" type=\"Image\"/>").image)
        assertNull(one("<media:content url=\"https://s/m\" type=\"imagery/x\"/>").image)
        assertNull(one("<enclosure url=\"https://s/e\" type=\"images\"/>").image)
    }

    // --- seen map: pruned only for sources read in this round ---

    @Test fun aFeedAbsentForFourDaysKeepsTheFirstSeenTimesOfItsUndatedItems() {
        val a = src("a"); val b = src("b")
        val undated = listOf(FeedItem("Ohne Datum", "https://a.example/u", 0, null))
        val start = now - 4 * day
        // Day 0: a is read, its undated item is seen for the first time.
        val first = toNewsItems(a, undated, start, emptyMap())
        var seen = rememberSeen(emptyMap(), mapOf("a" to first), setOf("a"), start)
        // Four days of rounds in which only b answers.
        for (d in 1..4) {
            val t = start + d * day
            val fromB = listOf(item(b, "b $d", t))
            seen = rememberSeen(seen, mapOf("b" to fromB), setOf("b"), t)
        }
        assertEquals(start, seen[seenKey("a", "https://a.example/u")])
        // a answers again with the same undated item: it keeps its first-seen time, so it is not new.
        val again = toNewsItems(a, undated, now, seen).single()
        assertEquals(start, again.firstSeenMs)
        assertEquals(start, again.publishedMs)
        assertEquals(emptyList<NewsItem>(), mergeNews(emptyList(), mapOf("a" to listOf(again)), listOf(a), now))
    }

    @Test fun aReadSourceStillLosesItsOldEntries() {
        val a = src("a")
        val old = mapOf(seenKey("a", "https://a.example/gone") to now - 4 * day, seenKey("a", "https://a.example/fresh") to now - day)
        val out = rememberSeen(old, mapOf("a" to listOf(item(a, "new", now))), setOf("a"), now)
        assertFalse(seenKey("a", "https://a.example/gone") in out)
        assertTrue(seenKey("a", "https://a.example/fresh") in out)
        // The id is matched as a whole: source "a" read says nothing about source "ab".
        val other = mapOf(seenKey("ab", "https://ab.example/x") to now - 4 * day)
        assertTrue(seenKey("ab", "https://ab.example/x") in rememberSeen(other, emptyMap(), setOf("a"), now))
    }

    @Test fun foldKeepsTheSeenEntriesOfASourceThatFailed() {
        val a = src("a"); val b = src("b")
        val key = seenKey("a", "https://a.example/u")
        val old = NewsCache(now - 4 * day, now - 4 * day, emptyList(), emptyMap(), seen = mapOf(key to now - 4 * day))
        val scan = FeedScan(listOf(FeedItem("B", "https://b.example/1", now - hour, null)), null)
        val out = foldNewsRefresh(old, listOf(a, b), mapOf("a" to SourceFetch.Failed, "b" to SourceFetch.Read(scan, null)), now, now).cache
        assertEquals(now - 4 * day, out.seen[key])
    }

    @Test fun seenTimesOfZeroOrLessAreDroppedWhenRead() {
        val c = NewsCache(now, now, emptyList(), emptyMap(), seen = mapOf("a x" to now, "a y" to 0L, "a z" to -5L))
        assertEquals(mapOf("a x" to now), decodeNewsCache(encodeNewsCache(c)).seen)
    }

    // --- merge does not rely on the caller's order ---

    @Test fun mergeSortsEachSourceBeforeTheCap() {
        val a = src("a")
        // 31 items, oldest first: the cap must keep the 30 newest, not the first 30.
        val ascending = (31 downTo 1).map { item(a, "item $it", now - it * min) }
        val out = mergeNews(emptyList(), mapOf("a" to ascending), listOf(a), now)
        assertEquals(30, out.size)
        assertEquals("item 1", out.first().title)
        assertFalse(out.any { it.title == "item 31" })
    }

    // --- labels ---

    @Test fun labelsAreNfcNormalised() {
        val (name, topic) = cleanSourceLabels("Café", "Küche")!!
        assertEquals("Café", name)
        assertEquals("küche", topic)
    }

    @Test fun cutsNeverSplitASurrogatePair() {
        val emoji = "😀"
        val name = cleanSourceLabels("x".repeat(39) + emoji + "y", "t")!!.first
        noLoneSurrogate(name)
        assertEquals("x".repeat(39), name)
        val fits = cleanSourceLabels("x".repeat(38) + emoji, "t")!!.first
        assertEquals("x".repeat(38) + emoji, fits)
        val title = "t".repeat(299) + emoji
        val c = NewsCache(now, now, listOf(NewsItem("a", "a", "tech", title, "https://a.example/1", now, null, now)), emptyMap())
        val back = decodeNewsCache(encodeNewsCache(c)).items.single().title
        noLoneSurrogate(back)
        assertEquals("t".repeat(299), back)
    }

    @Test fun theTopicAllIsRefused() {
        assertNull(cleanSourceLabels("Mine", "all"))
        assertNull(cleanSourceLabels("Mine", " ALL "))
        assertEquals(NewSourceResult.Invalid, newSource("Mine", "All", "https://mine.example/feed", DEFAULT_NEWS_SOURCES))
        assertEquals("allerlei", cleanSourceLabels("Mine", "allerlei")!!.second)
    }

    // --- picture redirects: only to https addresses with a real host name ---

    @Test fun aPictureRedirectGoesOnlyToAnHttpsName() {
        assertEquals("https://cdn.example.com/a.jpg", pictureRedirectUrl("https://cdn.example.com/a.jpg"))
        assertEquals("https://cdn.example.com:8443/a.jpg?w=1", pictureRedirectUrl("https://cdn.example.com:8443/a.jpg?w=1"))
        assertNull(pictureRedirectUrl("http://cdn.example.com/a.jpg"))
        assertNull(pictureRedirectUrl("https://10.0.0.1/a.jpg"))
        assertNull(pictureRedirectUrl("https://192.168.178.1:8080/a.jpg"))
        assertNull(pictureRedirectUrl("https://localhost/a.jpg"))
        assertNull(pictureRedirectUrl("https://intranet/a.jpg"))
        assertNull(pictureRedirectUrl("https://[::1]/a.jpg"))
        assertNull(pictureRedirectUrl("ftp://cdn.example.com/a.jpg"))
        assertNull(pictureRedirectUrl(null))
    }

    @Test fun numericHostsInAnyInetAtonFormAreRefused() {
        assertNull(pictureRedirectUrl("https://0x7f.1/a.jpg"))
        assertNull(pictureRedirectUrl("https://0X7F.0.0.1/a.jpg"))
        assertNull(pictureRedirectUrl("https://017.0.0.1/a.jpg"))
        assertNull(pictureRedirectUrl("https://2130706433/a.jpg"))
        assertNull(pictureRequestUrl("https://0x7f.1/a.jpg"))
        assertEquals("https://0xcafe.example/a.jpg", pictureRedirectUrl("https://0xcafe.example/a.jpg"))
        assertEquals("https://1.example/a.jpg", pictureRedirectUrl("https://1.example/a.jpg"))
    }

    @Test fun hostsThatOkHttpReadsAsAnIpAddressAreRefusedRawAndCanonical() {
        // Raw, as a server sends them in Location.
        assertNull(pictureRedirectUrl("https://127.0.0.1\\.x.com/"))
        assertNull(pictureRedirectUrl("https://%31%32%37.0.0.1/a.jpg"))
        // As OkHttp canonicalises them (backslash is a path separator, the host percent-decoded).
        assertNull(pictureRedirectUrl("https://127.0.0.1/.x.com/"))
        assertNull(pictureRedirectUrl("https://127.0.0.1/a.jpg"))
        // A percent sign in the path is fine.
        assertEquals("https://cdn.example.com/a%20b.jpg", pictureRedirectUrl("https://cdn.example.com/a%20b.jpg"))
    }

    @Test fun signedCdnAddressesUpTo8192CharactersMayBeRedirectedTo() {
        val base = "https://cdn.example.com/a.jpg?sig="
        val long = base + "x".repeat(8192 - base.length)
        assertEquals(long, pictureRedirectUrl(long))
        assertNull(pictureRedirectUrl(long + "x"))
        assertNull(pictureRedirectUrl("https://cdn.example.com/a b.jpg"))
    }

    @Test fun theNextHopResolvesRelativeLocations() {
        val from = "https://img.example.com/news/2026/pic.jpg?w=1"
        assertEquals("https://img.example.com/x/y.jpg", pictureRedirectHop(from, "/x/y.jpg", 0))
        assertEquals("https://img.example.com/news/2026/big.jpg", pictureRedirectHop(from, "big.jpg", 0))
        assertEquals("https://img.example.com/news/2026/pic.jpg?w=2", pictureRedirectHop(from, "?w=2", 0))
        assertEquals("https://cdn.example.net/p.jpg", pictureRedirectHop(from, "//cdn.example.net/p.jpg", 0))
        assertEquals("https://cdn.example.net/p.jpg", pictureRedirectHop(from, "https://cdn.example.net/p.jpg", 4))
        assertEquals("https://img.example.com:8443/z.jpg", pictureRedirectHop("https://img.example.com:8443/a", "/z.jpg", 0))
    }

    @Test fun theNextHopStopsAtFiveAndAtUnsafeTargets() {
        val from = "https://img.example.com/a.jpg"
        assertNull(pictureRedirectHop(from, "https://cdn.example.net/p.jpg", PICTURE_MAX_REDIRECTS))
        assertNull(pictureRedirectHop(from, "http://cdn.example.net/p.jpg", 0))
        assertNull(pictureRedirectHop(from, "https://10.0.0.1/p.jpg", 0))
        assertNull(pictureRedirectHop(from, "//intranet/p.jpg", 0))
        assertNull(pictureRedirectHop(from, null, 0))
        assertNull(pictureRedirectHop(from, "", 0))
        assertNull(pictureRedirectHop(from, "javascript:alert(1)", 0))
        assertEquals(5, PICTURE_MAX_REDIRECTS)
    }

    // --- refresh gate: a page show that is not due does not swallow a queued request ---

    @Test fun anUnforcedStartLeavesTheQueuedRequest() {
        val g = NewsRefreshGate()
        g.queue()
        assertTrue(g.tryStart(force = false))
        assertTrue(g.finish())
        assertFalse(g.finish())
    }

    @Test fun aQueuedRunThatCannotStartIsQueuedAgain() {
        // The run ended with a request queued; before its follow-up starts, a page show gets in first.
        val g = NewsRefreshGate()
        g.tryStart()
        g.queue()
        assertTrue(g.finish())
        assertTrue(g.tryStart(force = false))
        assertFalse(g.startOrQueue())
        assertTrue(g.finish()) // the page show's run ends: the request is still asked for
        assertTrue(g.startOrQueue())
        assertFalse(g.finish())
    }

    @Test fun aForcedStartStillTakesItAlong() {
        val g = NewsRefreshGate()
        g.queue()
        assertTrue(g.tryStart(force = true))
        assertFalse(g.finish())
    }
}
