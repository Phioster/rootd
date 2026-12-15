package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsTest {
    private val min = 60_000L
    private val hour = 60 * min
    private val day = 24 * hour
    private val now = 1_765_800_000_000L

    private fun src(id: String, topic: String = "tech", enabled: Boolean = true, fallback: String? = null) =
        NewsSource(id, id, topic, "https://$id.example/feed", enabled, fallbackImage = fallback)

    private fun item(
        s: NewsSource,
        title: String,
        link: String = "https://${s.id}.example/${title.replace(' ', '-')}",
        at: Long = now - hour,
        image: String? = null,
    ) = NewsItem(s.id, s.name, s.topic, title, link, at, image, at)

    private fun added(r: NewSourceResult) = (r as NewSourceResult.Added).source

    // --- default sources ---

    @Test fun defaultSourcesAreTheTwentyOneRowsOfTheSpec() {
        val expected = listOf(
            listOf("kamenweb", "lokal", "Kamenweb", "https://www.kamen-web.de/index.php?format=feed&type=rss"),
            listOf("ruhr-nachrichten-kamen", "lokal", "Ruhr Nachrichten Kamen", "https://www.ruhrnachrichten.de/kamen/feed/"),
            listOf("ruhr-nachrichten-unna", "lokal", "Ruhr Nachrichten Unna", "https://www.ruhrnachrichten.de/unna/feed/"),
            listOf("ruhr-nachrichten-dortmund", "lokal", "Ruhr Nachrichten Dortmund", "https://www.ruhrnachrichten.de/dortmund/feed/"),
            listOf("hellweger-anzeiger-kamen", "lokal", "Hellweger Anzeiger Kamen", "https://www.hellwegeranzeiger.de/kamen/feed/"),
            listOf("hellweger-anzeiger-unna", "lokal", "Hellweger Anzeiger Unna", "https://www.hellwegeranzeiger.de/unna/feed/"),
            listOf("polizei-kreis-unna", "polizei", "Polizei Kreis Unna", "https://www.presseportal.de/rss/dienststelle_65856.rss2"),
            listOf("polizei-dortmund", "polizei", "Polizei Dortmund", "https://www.presseportal.de/rss/dienststelle_4971.rss2"),
            listOf("tagesschau", "welt", "tagesschau", "https://www.tagesschau.de/index~rss2.xml"),
            listOf("spiegel", "welt", "Spiegel", "https://www.spiegel.de/schlagzeilen/index.rss"),
            listOf("heise", "tech", "heise", "https://www.heise.de/rss/heise-atom.xml"),
            listOf("golem", "tech", "golem", "https://rss.golem.de/rss.php?feed=RSS2.0"),
            listOf("t3n", "tech", "t3n", "https://t3n.de/rss.xml"),
            listOf("ars-technica", "tech", "Ars Technica", "https://feeds.arstechnica.com/arstechnica/index"),
            listOf("android-authority", "android", "Android Authority", "https://www.androidauthority.com/feed/"),
            listOf("9to5google", "android", "9to5Google", "https://9to5google.com/feed/"),
            listOf("caschys-blog", "android", "Caschys Blog", "https://stadt-bremerhaven.de/feed/"),
            listOf("the-decoder", "ai", "The Decoder", "https://the-decoder.de/feed/"),
            listOf("the-verge", "ai", "The Verge", "https://www.theverge.com/rss/index.xml"),
            listOf("hackaday", "hardware", "Hackaday", "https://hackaday.com/blog/feed/"),
            listOf("gamestar", "games", "GameStar", "https://www.gamestar.de/news/rss/news.rss"),
        )
        assertEquals(expected, DEFAULT_NEWS_SOURCES.map { listOf(it.id, it.topic, it.name, it.url) })
        assertTrue(DEFAULT_NEWS_SOURCES.all { it.topic in NEWS_TOPICS && it.enabled && !it.custom && safeNewsUrl(it.url) == it.url })
        assertEquals(listOf("lokal", "polizei", "welt", "tech", "android", "ai", "hardware", "games"), NEWS_TOPICS)
    }

    @Test fun onlyThePoliceSourcesHaveADefaultPicture() {
        val withPicture = DEFAULT_NEWS_SOURCES.filter { it.fallbackImage != null }.associate { it.name to it.fallbackImage }
        assertEquals(
            mapOf(
                "Polizei Kreis Unna" to "https://cache.pressmailing.net/thumbnail/big/0f919d5c-58c7-47c1-afcc-f390d8f43e4a/logo",
                "Polizei Dortmund" to "https://cache.pressmailing.net/thumbnail/big/524aa9bc-98d5-4cd8-b05c-298c700011d2/logo",
            ),
            withPicture,
        )
    }

    // --- toNewsItems ---

    @Test fun undatedItemTakesFirstSeenTimeAndKeepsIt() {
        val s = src("a")
        val feed = listOf(FeedItem("t", "https://a.example/x", 0, null))
        val first = toNewsItems(s, feed, now - 2 * hour, emptyMap()).single()
        assertEquals(now - 2 * hour, first.publishedMs)
        assertEquals(now - 2 * hour, first.firstSeenMs)
        val cache = NewsCache(now, now, listOf(first), emptyMap())
        val later = toNewsItems(s, feed, now, knownFirstSeen(cache)).single()
        assertEquals(now - 2 * hour, later.publishedMs)
    }

    @Test fun firstSeenFromTheCacheIsNeverLaterThanNow() {
        val s = src("a")
        val feed = listOf(FeedItem("t", "https://a.example/x", 0, null))
        val out = toNewsItems(s, feed, now, mapOf(seenKey("a", "https://a.example/x") to now + 5 * day)).single()
        assertEquals(now, out.firstSeenMs); assertEquals(now, out.publishedMs)
    }

    @Test fun futureDateIsClampedToSeenTime() {
        val s = src("a")
        val feed = listOf(
            FeedItem("far", "https://a.example/far", now + 3 * day, null),
            FeedItem("near", "https://a.example/near", now + 5 * min, null),
        )
        val out = toNewsItems(s, feed, now, emptyMap())
        val byTitle = out.associateBy { it.title }
        assertEquals(now, byTitle.getValue("far").publishedMs)
        assertEquals(now + 5 * min, byTitle.getValue("near").publishedMs)
        val again = toNewsItems(s, feed, now + hour, knownFirstSeen(NewsCache(now, now, out, emptyMap()))).associateBy { it.title }
        assertEquals(now, again.getValue("far").publishedMs)
    }

    @Test fun unsafeLinksAreDroppedAndAtMostThirtyNewestFirst() {
        val s = src("a")
        val feed = (1..40).map { FeedItem("t$it", "https://a.example/$it", now - it * min, null) } +
            FeedItem("bad", "javascript:alert(1)", now, null) + FeedItem("ftp", "ftp://a.example/x", now, null)
        val out = toNewsItems(s, feed, now, emptyMap())
        assertEquals(30, out.size)
        assertEquals((1..30).map { "t$it" }, out.map { it.title })
        assertTrue(out.all { it.sourceId == "a" && it.source == "a" && it.topic == "tech" })
    }

    @Test fun undatedItemsKeepTheFeedOrder() {
        val s = src("a")
        val feed = listOf("zulu", "alpha", "mike").map { FeedItem(it, "https://a.example/$it", 0, null) }
        val items = toNewsItems(s, feed, now, emptyMap())
        assertEquals(listOf("zulu", "alpha", "mike"), items.map { it.title })
        assertEquals(listOf("zulu", "alpha", "mike"), mergeNews(emptyList(), mapOf("a" to items), listOf(s), now).map { it.title })
    }

    // --- mergeNews ---

    @Test fun freshReplacesFailedKeepsDisabledAndRemovedDisappear() {
        val a = src("a"); val b = src("b"); val c = src("c"); val d = src("d")
        val old = listOf(item(a, "a old"), item(b, "b old"), item(c, "c old"), item(d, "d old"))
        val sources = listOf(a, b, c.copy(enabled = false))
        val out = mergeNews(old, mapOf("a" to listOf(item(a, "a new"))), sources, now)
        assertEquals(setOf("a new", "b old"), out.map { it.title }.toSet())
    }

    @Test fun anEmptyFreshListKeepsTheOldItems() {
        val a = src("a")
        assertEquals(listOf("a old"), mergeNews(listOf(item(a, "a old")), mapOf("a" to emptyList()), listOf(a), now).map { it.title })
    }

    @Test fun itemsOlderThanThreeDaysAreDropped() {
        val a = src("a")
        val old = listOf(item(a, "recent", at = now - day), item(a, "ancient", at = now - 3 * day - min))
        assertEquals(listOf("recent"), mergeNews(old, emptyMap(), listOf(a), now).map { it.title })
    }

    @Test fun anOldCopyDoesNotBeatAFreshOne() {
        val a = src("a"); val b = src("b")
        val title = "Stadtrat beschließt neuen Haushalt"
        val out = mergeNews(
            emptyList(),
            mapOf(
                "a" to listOf(item(a, title, "https://a.example/x", now - 3 * day - hour, image = "https://img.example/1.jpg")),
                "b" to listOf(item(b, title, "https://b.example/x", now - 2 * day - 2 * hour)),
            ),
            listOf(a, b), now,
        )
        assertEquals(listOf("b"), out.map { it.sourceId })
    }

    @Test fun sortedNewestFirstTiesBySourceOrderThenTitle() {
        val a = src("a"); val b = src("b")
        val fresh = mapOf(
            "b" to listOf(item(b, "b1", at = now - min), item(b, "b2", at = now - hour)),
            "a" to listOf(item(a, "aa", at = now - hour), item(a, "zz", at = now - hour)),
        )
        val out = mergeNews(emptyList(), fresh, listOf(a, b), now)
        assertEquals(listOf("b1", "aa", "zz", "b2"), out.map { it.title })
        assertEquals(out, mergeNews(emptyList(), fresh, listOf(a, b), now))
    }

    @Test fun stableAcrossTwoRefreshesWithPartlyNewItems() {
        val a = src("a"); val b = src("b")
        fun feedA(vararg t: String) = t.map { FeedItem(it, "https://a.example/$it", 0, null) }
        val feedB = listOf(FeedItem("dated", "https://b.example/d", now - 90 * min, null))
        val first = mergeNews(
            emptyList(),
            mapOf("a" to toNewsItems(a, feedA("one", "two"), now - hour, emptyMap()), "b" to toNewsItems(b, feedB, now - hour, emptyMap())),
            listOf(a, b), now - hour,
        )
        assertEquals(listOf("one", "two", "dated"), first.map { it.title })
        val cache = NewsCache(now - hour, now - hour, first, emptyMap())
        val second = mergeNews(
            first,
            mapOf("a" to toNewsItems(a, feedA("zero", "one", "two"), now, knownFirstSeen(cache))),
            listOf(a, b), now,
        )
        assertEquals(listOf("zero", "one", "two", "dated"), second.map { it.title })
        assertEquals(first.first { it.title == "one" }, second.first { it.title == "one" })
    }

    @Test fun futureItemsSortAsNow() {
        val a = src("a")
        val out = mergeNews(emptyList(), mapOf("a" to listOf(item(a, "future", at = now + 2 * day), item(a, "recent", at = now - min))), listOf(a), now)
        assertEquals(listOf("future", "recent"), out.map { it.title })
    }

    @Test fun sameHeadlineFromTwoLocalPapersAppearsOnce() {
        val rn = NewsSource("ruhr-nachrichten-kamen", "ruhr nachrichten kamen", "lokal", "https://www.ruhrnachrichten.de/kamen/feed/")
        val ha = NewsSource("hellweger-anzeiger-kamen", "hellweger anzeiger kamen", "lokal", "https://www.hellwegeranzeiger.de/kamen/feed/")
        val title = "Neue Ampel an der Bahnhofstraße: Was sich ändert"
        val fromRn = item(rn, title, "https://www.ruhrnachrichten.de/kamen/neue-ampel-w123/", now - hour)
        val fromHa = item(ha, "neue ampel an der bahnhofstraße - was sich ändert!", "https://www.hellwegeranzeiger.de/kamen/neue-ampel-w123/", now - 2 * hour)
        val sources = listOf(rn, ha)
        val noPic = mergeNews(emptyList(), mapOf(rn.id to listOf(fromRn), ha.id to listOf(fromHa)), sources, now)
        assertEquals(listOf(rn.id), noPic.map { it.sourceId })
        val haPic = mergeNews(emptyList(), mapOf(rn.id to listOf(fromRn), ha.id to listOf(fromHa.copy(image = "https://img.example/a.jpg"))), sources, now)
        assertEquals(listOf(ha.id), haPic.map { it.sourceId })
    }

    @Test fun ownPictureBeatsASourceWithADefaultPicture() {
        val pol = src("pol", "polizei", fallback = "https://logo.example/l")
        val other = src("other", "polizei")
        val a = item(pol, "Unfall auf der A1 bei Kamen")
        val b = item(other, "Unfall auf der A1 bei Kamen", image = "https://img.example/u.jpg")
        val out = mergeNews(emptyList(), mapOf("pol" to listOf(a), "other" to listOf(b)), listOf(pol, other), now)
        assertEquals(listOf("other"), out.map { it.sourceId })
    }

    @Test fun sameTitleIsOneItemOnlyAcrossSourcesForLongTitles() {
        val a = src("a"); val b = src("b")
        val sameSource = mergeNews(emptyList(), mapOf("a" to listOf(item(a, "Polizeibericht vom Wochenende", "https://a.example/1"), item(a, "Polizeibericht vom Wochenende", "https://a.example/2"))), listOf(a), now)
        assertEquals(2, sameSource.size)
        val short = mergeNews(emptyList(), mapOf("a" to listOf(item(a, "Kurz notiert")), "b" to listOf(item(b, "Kurz notiert"))), listOf(a, b), now)
        assertEquals(2, short.size)
        val farApart = mergeNews(
            emptyList(),
            mapOf("a" to listOf(item(a, "Wetter am Wochenende wird mild", at = now - hour)), "b" to listOf(item(b, "Wetter am Wochenende wird mild", at = now - 50 * hour))),
            listOf(a, b), now,
        )
        assertEquals(2, farApart.size)
    }

    @Test fun sameLinkIsOneItemWhateverTheTitle() {
        val a = src("a"); val b = src("b")
        val out = mergeNews(
            emptyList(),
            mapOf(
                "a" to listOf(item(a, "One", "http://www.x.example/story/?utm_source=rss&id=4#top")),
                "b" to listOf(item(b, "Two", "https://x.example/story?id=4&ref=feed")),
            ),
            listOf(a, b), now,
        )
        assertEquals(listOf("One"), out.map { it.title })
    }

    @Test fun normalizeLinkAndTitle() {
        assertEquals(normalizeLink("https://x.example/a?b=1"), normalizeLink("HTTP://WWW.X.example/a/?utm_medium=x&b=1&ref=y#frag"))
        assertNotEquals(normalizeLink("https://x.example/a?b=1"), normalizeLink("https://x.example/a?b=2"))
        assertNotEquals(normalizeLink("https://x.example/A"), normalizeLink("https://x.example/a"))
        assertEquals("über 3 tore", normalizeTitle("  Über   3 Tore!!! "))
        assertEquals(normalizeTitle("A–b, c"), normalizeTitle("a b c"))
    }

    // --- seen map ---

    @Test fun anUndatedLoserOfDeduplicationDoesNotComeBackAsNew() {
        val a = src("a"); val b = src("b")
        val title = "Sperrung der Unnaer Straße ab Montag"
        val fromA = toNewsItems(a, listOf(FeedItem(title, "https://a.example/s", now - 5 * hour, "https://img.example/s.jpg")), now - 5 * hour, emptyMap())
        val fromB = toNewsItems(b, listOf(FeedItem(title, "https://b.example/s", 0, null)), now - 5 * hour, emptyMap())
        val fresh = mapOf("a" to fromA, "b" to fromB)
        val merged = mergeNews(emptyList(), fresh, listOf(a, b), now - 5 * hour)
        assertEquals(listOf("a"), merged.map { it.sourceId })
        val cache = NewsCache(now - 5 * hour, now - 5 * hour, merged, emptyMap(), seen = rememberSeen(emptyMap(), fresh, fresh.keys, now - 5 * hour))
        val again = toNewsItems(b, listOf(FeedItem(title, "https://b.example/s", 0, null)), now, knownFirstSeen(cache)).single()
        assertEquals(now - 5 * hour, again.publishedMs)
    }

    @Test fun rememberSeenPrunesOldEntriesAndIsBounded() {
        val a = src("a")
        val fresh = mapOf("a" to listOf(item(a, "kept", "https://a.example/k", now - 10 * day)))
        val old = mapOf("x https://x.example/1" to now - day, "x https://x.example/2" to now - 4 * day)
        val out = rememberSeen(old, fresh, setOf("a", "x"), now)
        assertEquals(setOf(seenKey("a", "https://a.example/k"), "x https://x.example/1"), out.keys)
        val many = (1..3000).associate { "x $it" to now - it }
        assertEquals(2000, rememberSeen(many, emptyMap(), emptySet(), now).size)
        assertTrue("x 1" in rememberSeen(many, emptyMap(), emptySet(), now))
    }

    // --- newsShown, newsTopics ---

    @Test fun shownByTopicHidesOldAndOnlyARemovedTopicIsAll() {
        val t = src("t", "tech"); val w = src("w", "welt"); val g = src("g", "games")
        val sources = listOf(t, w, g)
        val items = listOf(item(t, "tech now", at = now - hour), item(w, "welt now", at = now - hour), item(t, "tech old", at = now - 3 * day - min))
        assertEquals(listOf("tech now", "welt now"), newsShown(items, "all", sources, now).map { it.title })
        assertEquals(listOf("tech now"), newsShown(items, "tech", sources, now).map { it.title })
        assertEquals(emptyList<String>(), newsShown(items, "games", sources, now).map { it.title })
        assertEquals(listOf("tech now", "welt now"), newsShown(items, "gone", sources, now).map { it.title })
        assertEquals(listOf("tech now", "welt now"), newsShown(items, "games", listOf(t, w, g.copy(enabled = false)), now).map { it.title })
    }

    @Test fun topicsAreAllPlusEnabledInOrderCustomLast() {
        val sources = listOf(
            src("x", "zeug").copy(custom = true), src("g", "games"), src("l", "lokal"), src("h", "hardware", enabled = false),
            src("y", "abc").copy(custom = true), src("l2", "lokal"),
        )
        assertEquals(listOf("all", "lokal", "games", "zeug", "abc"), newsTopics(sources))
        assertEquals(listOf("all"), newsTopics(emptyList()))
        assertEquals(listOf("all") + NEWS_TOPICS, newsTopics(DEFAULT_NEWS_SOURCES))
    }

    // --- age, refresh rule, header ---

    @Test fun ageTexts() {
        assertEquals("now", newsAge(now, now)); assertEquals("now", newsAge(now - 59_999, now))
        assertEquals("1 min", newsAge(now - min, now)); assertEquals("59 min", newsAge(now - hour + 1, now))
        assertEquals("1 h", newsAge(now - hour, now)); assertEquals("23 h", newsAge(now - day + 1, now))
        assertEquals("1 d", newsAge(now - day, now)); assertEquals("2 d", newsAge(now - 2 * day - hour, now))
        assertEquals("now", newsAge(now + day, now))
    }

    @Test fun refreshAfterFifteenMinutes() {
        assertFalse(shouldRefreshNews(now - 14 * min, now))
        assertTrue(shouldRefreshNews(now - 15 * min, now))
        assertTrue(shouldRefreshNews(now + min, now))
        assertTrue(shouldRefreshNews(0, now))
    }

    @Test fun headerStates() {
        val at = 23 * hour + 10 * min - 2 * hour // 21:10 UTC, 23:10 at +2 h
        assertEquals("loading…", newsHeader(loading = true, offline = false, fetchedMs = at, zoneOffsetMs = 2 * hour))
        assertEquals("offline 23:10", newsHeader(loading = false, offline = true, fetchedMs = at, zoneOffsetMs = 2 * hour))
        assertEquals("updated 23:10", newsHeader(loading = false, offline = false, fetchedMs = at, zoneOffsetMs = 2 * hour))
        assertEquals("", newsHeader(loading = false, offline = false, fetchedMs = 0, zoneOffsetMs = 2 * hour))
        assertEquals("offline", newsHeader(loading = false, offline = true, fetchedMs = 0, zoneOffsetMs = 0))
    }

    // --- addresses, feed check, new source ---

    @Test fun safeNewsUrlTrimsAndAcceptsOnlyHttpWithARealHost() {
        assertEquals("https://a.example/x", safeNewsUrl("  https://a.example/x \n"))
        assertEquals("HTTP://a.example", safeNewsUrl("HTTP://a.example"))
        assertEquals("https://a.example:8443/x?y#z", safeNewsUrl("https://a.example:8443/x?y#z"))
        assertEquals("http://192.168.1.2/feed", safeNewsUrl("http://192.168.1.2/feed"))
        for (bad in listOf(
            null, "", "  ", "ftp://a.example", "javascript:alert(1)", "https://", "https:// a", "https://a b.example", "//a.example",
            "https://a.example/" + "x".repeat(2100), "https://localhost/x", "https://a..b/x", "https://.a.example/", "https://a.example./",
            "https://user:pw@a.example/x", "https://:80/x", "https://a.example:/x", "https://a.example:8o/x",
        )) {
            assertNull(bad, safeNewsUrl(bad))
        }
    }

    private val rss = """<?xml version="1.0"?><rss version="2.0"><channel><title>x</title><item><title>a</title><link>https://a.example/1</link></item></channel></rss>"""

    @Test fun feedCheckVerdicts() {
        assertEquals(FeedCheck.OK, feedCheck("https://a.example/feed", rss, true))
        assertEquals(FeedCheck.NOT_A_FEED, feedCheck("https://a.example/", "<!DOCTYPE html><html><body>hi</body></html>", true))
        assertEquals(FeedCheck.NOT_A_FEED, feedCheck("https://a.example/feed", """<rss version="2.0"><channel><title>x</title></channel></rss>""", true))
        assertEquals(FeedCheck.UNREACHABLE, feedCheck("https://a.example/feed", null, false))
        assertEquals(FeedCheck.UNREACHABLE, feedCheck("https://a.example/feed", rss, false))
        assertEquals(FeedCheck.BAD_ADDRESS, feedCheck("ftp://a.example/feed", rss, true))
    }

    @Test fun newSourceRejectsBlankBadDuplicateAndTooMany() {
        assertEquals(NewSourceResult.Invalid, newSource(" ", "tech", "https://n.example/feed", DEFAULT_NEWS_SOURCES))
        assertEquals(NewSourceResult.Invalid, newSource("n", " \n", "https://n.example/feed", DEFAULT_NEWS_SOURCES))
        assertEquals(NewSourceResult.Invalid, newSource("n", "!!!", "https://n.example/feed", DEFAULT_NEWS_SOURCES))
        assertEquals(NewSourceResult.Invalid, newSource("n", "tech", "ftp://n.example/feed", DEFAULT_NEWS_SOURCES))
        assertEquals(NewSourceResult.Duplicate, newSource("heise again", "tech", "https://heise.de/rss/heise-atom.xml", DEFAULT_NEWS_SOURCES))
        val s = added(newSource(" My\tFeed\n ", " Zeug ", " https://n.example/feed ", DEFAULT_NEWS_SOURCES))
        assertEquals(NewsSource(s.id, "My Feed", "zeug", "https://n.example/feed", enabled = true, custom = true), s)
        assertNull(s.fallbackImage)
        var list = DEFAULT_NEWS_SOURCES
        repeat(40) { list = list + added(newSource("f$it", "x", "https://f$it.example/feed", list)) }
        assertEquals(NewSourceResult.TooMany, newSource("one more", "x", "https://more.example/feed", list))
    }

    @Test fun labelsAreCleaned() {
        assertEquals("A B" to "my-stuff", cleanSourceLabels(" A\u0000\n  B ", " My  Stuff!? "))
        assertEquals("x".repeat(40) to "a".repeat(16), cleanSourceLabels("x".repeat(60), "a".repeat(30)))
        assertEquals("küche", cleanSourceLabels("n", "Küche")!!.second)
        assertNull(cleanSourceLabels("\u0001\n", "t")); assertNull(cleanSourceLabels("n", "?!"))
    }

    @Test fun customIdsAreUnique() {
        val first = added(newSource("heise", "tech", "https://n.example/1", DEFAULT_NEWS_SOURCES))
        val second = added(newSource("heise", "tech", "https://n.example/2", DEFAULT_NEWS_SOURCES + first))
        val ids = (DEFAULT_NEWS_SOURCES + first + second).map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals("custom-feed", added(newSource("!!!", "tech", "https://n.example/3", emptyList())).id)
    }

    // --- cache codec ---

    private fun sampleCache(): NewsCache {
        val a = src("a"); val p = src("p", "polizei", fallback = "https://logo.example/p")
        return NewsCache(
            fetchedMs = now - min,
            attemptMs = now,
            items = listOf(item(a, "Ä \"quoted\" \n line", "https://a.example/q?x=1&y=ä", image = "https://img.example/1.jpg"), item(p, "polizei")),
            validators = mapOf("a" to "W/\"etag-1\"", "p" to "Mon, 15 Dec 2026 10:00:00 GMT"),
            logos = mapOf(
                "a" to SourceLogo("https://a.example/logo.png", SiteIcon.Ok("https://a.example/apple-touch-icon.png")),
                "p" to SourceLogo(null, SiteIcon.Failed(now - day), "https://p.example/tiny.png"),
                "q" to SourceLogo(),
            ),
            seen = mapOf(seenKey("a", "https://a.example/old") to now - day),
        )
    }

    @Test fun cacheRoundTrip() {
        val c = sampleCache()
        assertEquals(c, decodeNewsCache(encodeNewsCache(c)))
    }

    @Test fun brokenCachesGiveAnEmptyCache() {
        val empty = NewsCache(0, 0, emptyList(), emptyMap())
        val garbage = StringBuilder().apply { repeat(600_000) { append("{\"a\":[") } }.toString() + "x".repeat(2_000_000)
        assertTrue(garbage.length > 5_000_000)
        for (t in listOf(null, "", "   ", "{", "[]", "null", """{"v":1,"fetchedMs":"x","items":7,"validators":[1],"logos":"no","seen":3}""", garbage)) {
            assertEquals(empty, decodeNewsCache(t))
        }
        assertEquals(2_000_000, NEWS_CACHE_MAX_BYTES)
    }

    @Test fun anotherVersionGivesAnEmptyCache() {
        val text = encodeNewsCache(sampleCache())
        assertEquals(NewsCache(0, 0, emptyList(), emptyMap()), decodeNewsCache(text.replace("\"v\":1", "\"v\":2")))
        assertEquals(NewsCache(0, 0, emptyList(), emptyMap()), decodeNewsCache(text.replace("\"v\":1", "\"w\":1")))
    }

    @Test fun oneBrokenItemIsDroppedRestKept() {
        val c = sampleCache()
        val text = encodeNewsCache(c).replaceFirst("\"items\":[", "\"items\":[{\"title\":5},\"x\",{\"sourceId\":\"a\",\"title\":\"t\",\"link\":\"javascript:x\",\"publishedMs\":1},")
        assertEquals(c.items, decodeNewsCache(text).items)
    }

    @Test fun longStringsAreCappedOnDecode() {
        val a = src("a")
        val c = NewsCache(
            now, now, listOf(item(a, "t".repeat(5000), "https://a.example/1")),
            mapOf("a" to "e".repeat(3000), "b" to "ok"),
            mapOf("a" to SourceLogo("https://a.example/" + "l".repeat(3000))),
        )
        val back = decodeNewsCache(encodeNewsCache(c))
        assertEquals(300, back.items.single().title.length)
        assertEquals(mapOf("b" to "ok"), back.validators)
        assertNull(back.logos.getValue("a").feedLogo)
    }

    @Test fun atMostEighteenHundredThirtyItemsAreRead() {
        val a = src("a")
        val many = (1..2000).map { item(a, "t$it", at = now - it) }
        assertEquals((21 + 40) * 30, decodeNewsCache(encodeNewsCache(NewsCache(now, now, many, emptyMap()))).items.size)
    }

    // --- logo fallback order ---

    @Test fun siteIconUrlIsHttpsOnTheFeedHost() {
        assertEquals("https://www.heise.de/apple-touch-icon.png", siteIconUrl("https://www.heise.de/rss/heise-atom.xml"))
        assertEquals("https://t3n.de/apple-touch-icon.png", siteIconUrl("http://T3N.de:8080/rss.xml?x=1"))
        assertEquals("https://a.example/apple-touch-icon.png", siteIconUrl("https://a.example?feed=1"))
        assertEquals("https://xn--bcher-kva.de/apple-touch-icon.png", siteIconUrl("https://bücher.de/feed"))
        for (odd in listOf(
            "", "ftp://a.example/feed", "https://user@a.example/feed", "https:///feed", "https://a_b/feed", "https://a_b.example/feed",
            "https://localhost/feed", "https://[::1]/feed", "nonsense", "https://192.168.1.2/feed", "https://a..b/feed", "https://:80/x",
        )) {
            assertNull(odd, siteIconUrl(odd))
        }
    }

    @Test fun fallbackOrderExplicitThenFeedLogoThenSiteIcon() {
        val pol = src("pol", fallback = "https://logo.example/p")
        val plain = src("plain")
        val logo = SourceLogo("https://plain.example/logo.png", SiteIcon.Unknown)
        assertEquals("https://logo.example/p", fallbackFor(pol, logo, now))
        assertEquals("https://plain.example/logo.png", fallbackFor(pol, logo, now, setOf("https://logo.example/p")))
        assertEquals("https://plain.example/logo.png", fallbackFor(plain, logo, now))
        assertEquals("https://plain.example/apple-touch-icon.png", fallbackFor(plain, logo, now, setOf("https://plain.example/logo.png")))
        assertEquals("https://plain.example/apple-touch-icon.png", fallbackFor(plain, null, now))
        assertEquals(
            "https://cdn.example/icon.png",
            fallbackFor(plain, SourceLogo(null, SiteIcon.Ok("https://cdn.example/icon.png")), now),
        )
        assertNull(fallbackFor(plain, SourceLogo(null, SiteIcon.Ok("https://cdn.example/icon.png")), now, setOf("https://cdn.example/icon.png")))
    }

    @Test fun aRememberedRejectedFeedLogoIsSkippedUntilItChanges() {
        val plain = src("plain")
        val rejected = SourceLogo("https://plain.example/logo.png", SiteIcon.Unknown, feedLogoRejected = "https://plain.example/logo.png")
        assertEquals("https://plain.example/apple-touch-icon.png", fallbackFor(plain, rejected, now))
        assertEquals("https://plain.example/new.png", fallbackFor(plain, rejected.copy(feedLogo = "https://plain.example/new.png"), now))
    }

    @Test fun failedSiteIconIsRetriedAfterSevenDays() {
        val plain = src("plain")
        assertNull(fallbackFor(plain, SourceLogo(null, SiteIcon.Failed(now - 7 * day + 1)), now))
        assertEquals("https://plain.example/apple-touch-icon.png", fallbackFor(plain, SourceLogo(null, SiteIcon.Failed(now - 7 * day)), now))
        assertEquals("https://plain.example/apple-touch-icon.png", fallbackFor(plain, SourceLogo(null, SiteIcon.Failed(now + day)), now))
        assertFalse(siteIconDue(SiteIcon.Failed(now - day), now))
        assertTrue(siteIconDue(SiteIcon.Unknown, now))
        assertFalse(siteIconDue(SiteIcon.Ok("https://x.example/i.png"), now))
    }

    @Test fun oddFeedAddressHasNoSiteIcon() {
        val odd = NewsSource("o", "o", "tech", "https://192.168.1.2/feed")
        assertNull(fallbackFor(odd, SourceLogo(), now))
    }
}
