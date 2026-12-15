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
    ) = NewsItem(s.id, s.name, s.topic, title, link, at, image, s.fallbackImage, at)

    // --- default sources ---

    @Test fun defaultSourcesAreTheTwentyOneRowsOfTheSpec() {
        val expected = listOf(
            Triple("lokal", "Kamenweb", "https://www.kamen-web.de/index.php?format=feed&type=rss"),
            Triple("lokal", "Ruhr Nachrichten Kamen", "https://www.ruhrnachrichten.de/kamen/feed/"),
            Triple("lokal", "Ruhr Nachrichten Unna", "https://www.ruhrnachrichten.de/unna/feed/"),
            Triple("lokal", "Ruhr Nachrichten Dortmund", "https://www.ruhrnachrichten.de/dortmund/feed/"),
            Triple("lokal", "Hellweger Anzeiger Kamen", "https://www.hellwegeranzeiger.de/kamen/feed/"),
            Triple("lokal", "Hellweger Anzeiger Unna", "https://www.hellwegeranzeiger.de/unna/feed/"),
            Triple("polizei", "Polizei Kreis Unna", "https://www.presseportal.de/rss/dienststelle_65856.rss2"),
            Triple("polizei", "Polizei Dortmund", "https://www.presseportal.de/rss/dienststelle_4971.rss2"),
            Triple("welt", "tagesschau", "https://www.tagesschau.de/index~rss2.xml"),
            Triple("welt", "Spiegel", "https://www.spiegel.de/schlagzeilen/index.rss"),
            Triple("tech", "heise", "https://www.heise.de/rss/heise-atom.xml"),
            Triple("tech", "golem", "https://rss.golem.de/rss.php?feed=RSS2.0"),
            Triple("tech", "t3n", "https://t3n.de/rss.xml"),
            Triple("tech", "Ars Technica", "https://feeds.arstechnica.com/arstechnica/index"),
            Triple("android", "Android Authority", "https://www.androidauthority.com/feed/"),
            Triple("android", "9to5Google", "https://9to5google.com/feed/"),
            Triple("android", "Caschys Blog", "https://stadt-bremerhaven.de/feed/"),
            Triple("ai", "The Decoder", "https://the-decoder.de/feed/"),
            Triple("ai", "The Verge", "https://www.theverge.com/rss/index.xml"),
            Triple("hardware", "Hackaday", "https://hackaday.com/blog/feed/"),
            Triple("games", "GameStar", "https://www.gamestar.de/news/rss/news.rss"),
        )
        assertEquals(21, DEFAULT_NEWS_SOURCES.size)
        assertEquals(expected, DEFAULT_NEWS_SOURCES.map { Triple(it.topic, it.name, it.url) })
        assertEquals(21, DEFAULT_NEWS_SOURCES.map { it.id }.toSet().size)
        assertEquals("ruhr-nachrichten-kamen", DEFAULT_NEWS_SOURCES[1].id)
        assertEquals("9to5google", DEFAULT_NEWS_SOURCES[15].id)
        assertTrue(DEFAULT_NEWS_SOURCES.all { it.topic in NEWS_TOPICS && it.enabled && !it.custom })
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
        val later = toNewsItems(s, feed, now, knownFirstSeen(listOf(first))).single()
        assertEquals(now - 2 * hour, later.publishedMs)
    }

    @Test fun futureDateIsClampedToSeenTime() {
        val s = src("a")
        val feed = listOf(
            FeedItem("far", "https://a.example/far", now + 3 * day, null),
            FeedItem("near", "https://a.example/near", now + 5 * min, null),
        )
        val out = toNewsItems(s, feed, now, emptyMap()).associateBy { it.title }
        assertEquals(now, out.getValue("far").publishedMs)
        assertEquals(now + 5 * min, out.getValue("near").publishedMs)
        val again = toNewsItems(s, feed, now + hour, knownFirstSeen(out.values.toList())).associateBy { it.title }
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

    @Test fun defaultPictureIsFilledOnlyWhenTheItemHasNone() {
        val s = src("p", fallback = "https://logo.example/l")
        val out = toNewsItems(
            s,
            listOf(FeedItem("a", "https://p.example/a", now, null), FeedItem("b", "https://p.example/b", now, "https://img.example/b.jpg")),
            now, emptyMap(),
        ).associateBy { it.title }
        assertEquals("https://logo.example/l", out.getValue("a").fallbackImage)
        assertNull(out.getValue("a").image)
        assertEquals("https://img.example/b.jpg", out.getValue("b").image)
        assertNull(out.getValue("b").fallbackImage)
        assertNull(toNewsItems(src("c"), listOf(FeedItem("a", "https://c.example/a", now, null)), now, emptyMap()).single().fallbackImage)
    }

    // --- mergeNews ---

    @Test fun freshReplacesFailedKeepsDisabledAndRemovedDisappear() {
        val a = src("a"); val b = src("b"); val c = src("c"); val d = src("d")
        val old = listOf(item(a, "a old"), item(b, "b old"), item(c, "c old"), item(d, "d old"))
        val sources = listOf(a, b, c.copy(enabled = false))
        val out = mergeNews(old, mapOf("a" to listOf(item(a, "a new"))), sources, now)
        assertEquals(setOf("a new", "b old"), out.map { it.title }.toSet())
    }

    @Test fun sortedNewestFirstTiesBySourceOrderThenTitle() {
        val a = src("a"); val b = src("b")
        val fresh = mapOf(
            "b" to listOf(item(b, "b2", at = now - hour), item(b, "b1", at = now - min)),
            "a" to listOf(item(a, "zz", at = now - hour), item(a, "aa", at = now - hour)),
        )
        val out = mergeNews(emptyList(), fresh, listOf(a, b), now)
        assertEquals(listOf("b1", "aa", "zz", "b2"), out.map { it.title })
        assertEquals(out, mergeNews(emptyList(), fresh, listOf(a, b), now))
    }

    @Test fun futureItemsSortAsNow() {
        val a = src("a")
        val out = mergeNews(emptyList(), mapOf("a" to listOf(item(a, "future", at = now + 2 * day), item(a, "recent", at = now - min))), listOf(a), now)
        assertEquals(listOf("future", "recent"), out.map { it.title })
        val later = mergeNews(emptyList(), mapOf("a" to listOf(item(a, "future", at = now + 2 * day), item(a, "fresh", at = now + 5 * min))), listOf(a), now + 10 * min)
        assertEquals(listOf("future", "fresh"), later.map { it.title })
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

    @Test fun ownPictureBeatsADefaultPicture() {
        val pol = src("pol", "polizei", fallback = "https://logo.example/l")
        val other = src("other", "polizei")
        val a = item(pol, "Unfall auf der A1")
        val b = item(other, "Unfall auf der A1", image = "https://img.example/u.jpg")
        val out = mergeNews(emptyList(), mapOf("pol" to listOf(a), "other" to listOf(b)), listOf(pol, other), now)
        assertEquals(listOf("other"), out.map { it.sourceId })
    }

    @Test fun sameTitleMoreThan48HoursApartStaysTwice() {
        val a = src("a"); val b = src("b")
        val out = mergeNews(
            emptyList(),
            mapOf("a" to listOf(item(a, "Wetter", at = now - hour)), "b" to listOf(item(b, "Wetter", at = now - 50 * hour))),
            listOf(a, b), now,
        )
        assertEquals(2, out.size)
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

    // --- newsShown, newsTopics ---

    @Test fun shownByTopicHidesOldAndUnknownTopicIsAll() {
        val t = src("t", "tech"); val w = src("w", "welt")
        val items = listOf(item(t, "tech now", at = now - hour), item(w, "welt now", at = now - hour), item(t, "tech old", at = now - 3 * day - min))
        assertEquals(listOf("tech now", "welt now"), newsShown(items, "all", now).map { it.title })
        assertEquals(listOf("tech now"), newsShown(items, "tech", now).map { it.title })
        assertEquals(listOf("tech now", "welt now"), newsShown(items, "gone", now).map { it.title })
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

    @Test fun safeNewsUrlTrimsAndAcceptsOnlyHttp() {
        assertEquals("https://a.example/x", safeNewsUrl("  https://a.example/x \n"))
        assertEquals("HTTP://a.example", safeNewsUrl("HTTP://a.example"))
        for (bad in listOf(null, "", "  ", "ftp://a.example", "javascript:alert(1)", "https://", "https:// a", "https://a b.example", "//a.example", "https://a.example/" + "x".repeat(2100))) {
            assertNull(bad, safeNewsUrl(bad))
        }
    }

    @Test fun feedCheckVerdicts() {
        val rss = """<?xml version="1.0"?><rss version="2.0"><channel><title>x</title><item><title>a</title><link>https://a.example/1</link></item></channel></rss>"""
        assertEquals(FeedCheck.OK, feedCheck("https://a.example/feed", rss, true))
        assertEquals(FeedCheck.NOT_A_FEED, feedCheck("https://a.example/", "<!DOCTYPE html><html><body>hi</body></html>", true))
        assertEquals(FeedCheck.UNREACHABLE, feedCheck("https://a.example/feed", null, false))
        assertEquals(FeedCheck.UNREACHABLE, feedCheck("https://a.example/feed", rss, false))
        assertEquals(FeedCheck.BAD_ADDRESS, feedCheck("ftp://a.example/feed", rss, true))
    }

    @Test fun newSourceRejectsBlankBadAndDuplicate() {
        assertNull(newSource(" ", "tech", "https://n.example/feed", DEFAULT_NEWS_SOURCES))
        assertNull(newSource("n", " ", "https://n.example/feed", DEFAULT_NEWS_SOURCES))
        assertNull(newSource("n", "tech", "ftp://n.example/feed", DEFAULT_NEWS_SOURCES))
        assertNull(newSource("heise again", "tech", "https://heise.de/rss/heise-atom.xml", DEFAULT_NEWS_SOURCES))
        val s = newSource(" My Feed ", " Zeug ", " https://n.example/feed ", DEFAULT_NEWS_SOURCES)!!
        assertEquals(NewsSource(s.id, "My Feed", "zeug", "https://n.example/feed", enabled = true, custom = true), s)
        assertNull(s.fallbackImage)
    }

    @Test fun customIdsAreUnique() {
        val first = newSource("heise", "tech", "https://n.example/1", DEFAULT_NEWS_SOURCES)!!
        val second = newSource("heise", "tech", "https://n.example/2", DEFAULT_NEWS_SOURCES + first)!!
        val ids = (DEFAULT_NEWS_SOURCES + first + second).map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertNotNull(newSource("!!!", "tech", "https://n.example/3", emptyList()))
    }

    private fun assertNotNull(v: Any?) = assertTrue(v != null)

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
                "p" to SourceLogo(null, SiteIcon.Failed(now - day)),
                "q" to SourceLogo(),
            ),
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
        for (t in listOf(null, "", "   ", "{", "[]", "null", """{"fetchedMs":"x","items":7,"validators":[1],"logos":"no"}""", garbage)) {
            assertEquals(empty, decodeNewsCache(t))
        }
    }

    @Test fun oneBrokenItemIsDroppedRestKept() {
        val c = sampleCache()
        val text = encodeNewsCache(c).replaceFirst("\"items\":[", "\"items\":[{\"title\":5},\"x\",{\"sourceId\":\"a\",\"title\":\"t\",\"link\":\"javascript:x\",\"publishedMs\":1},")
        assertEquals(c.items, decodeNewsCache(text).items)
    }

    @Test fun atMostNineHundredThirtyItemsAreRead() {
        val a = src("a")
        val many = (1..1000).map { item(a, "t$it", at = now - it) }
        assertEquals(21 * 30 + 300, decodeNewsCache(encodeNewsCache(NewsCache(now, now, many, emptyMap()))).items.size)
    }

    // --- logo fallback order ---

    @Test fun siteIconUrlIsHttpsOnTheFeedHost() {
        assertEquals("https://www.heise.de/apple-touch-icon.png", siteIconUrl("https://www.heise.de/rss/heise-atom.xml"))
        assertEquals("https://t3n.de/apple-touch-icon.png", siteIconUrl("http://T3N.de:8080/rss.xml?x=1"))
        assertEquals("https://a.example/apple-touch-icon.png", siteIconUrl("https://a.example?feed=1"))
        for (odd in listOf("", "ftp://a.example/feed", "https://user@a.example/feed", "https:///feed", "https://a_b/feed", "https://localhost/feed", "https://[::1]/feed", "nonsense")) {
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
        val odd = NewsSource("o", "o", "tech", "https://localhost/feed")
        assertNull(fallbackFor(odd, SourceLogo(), now))
    }
}
