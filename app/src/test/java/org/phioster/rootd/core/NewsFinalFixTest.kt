package org.phioster.rootd.core

import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 0.4.0 final fix wave: the news pause at a page show, the cache cap, the format whitelist, the pictures' walks, old files. */
class NewsFinalFixTest {
    private val t0 = 100L * 24 * 3_600_000L

    private fun <T> runNow(block: suspend () -> T): T {
        var out: Result<T>? = null
        block.startCoroutine(Continuation(EmptyCoroutineContext) { out = it })
        return out!!.getOrThrow()
    }

    // --- I1: one news pause for feeds and pictures, read at the page show

    @Test fun theNewsPauseAtAPageShowEndsWhenTheWindowIsOverOrWasNeverOn() {
        var asked = 0
        assertFalse(newsPausedAt(false) { asked++; null })
        assertEquals(0, asked) // no safe start: nothing to look up
        assertTrue(newsPausedAt(true) { null }) // widgets paused: only `[load widgets]` lifts it
        assertTrue(newsPausedAt(true) { 4_000L })
        assertFalse(newsPausedAt(true) { 0L })
    }

    @Test fun afterASafeStartWithoutPausedWidgetsALaterPageShowRefreshesAgain() {
        val first = t0
        // shown 2 s after the start: still paused
        assertTrue(newsPausedAt(true) { picturePauseLeftMs(first, first + 2_000L, widgetsPaused = false) })
        // shown again after the crash window: the feeds may refresh, the pictures load
        assertFalse(newsPausedAt(true) { picturePauseLeftMs(first, first + QUICK_CRASH_WINDOW_MS, widgetsPaused = false) })
        // with widgets paused it stays until `[load widgets]` clears the flag
        assertTrue(newsPausedAt(true) { picturePauseLeftMs(first, first + 60 * 60_000L, widgetsPaused = true) })
        assertFalse(newsPausedAt(false) { picturePauseLeftMs(first, first + 60 * 60_000L, widgetsPaused = true) })
    }

    // --- M4: the cache keeps what 21 defaults and 40 custom feeds can bring

    private fun many(sources: Int, perSource: Int, titleLength: Int = 40, linkLength: Int = 0): List<NewsItem> =
        (0 until sources).flatMap { s ->
            (0 until perSource).map { n ->
                NewsItem(
                    "src$s", "Source $s", "tech", "t$s-$n " + "x".repeat(titleLength),
                    "https://s$s.example/a/$n" + "/p".repeat(linkLength / 2), t0 - (s * perSource + n) * 1_000L,
                    if (n % 2 == 0) "https://s$s.example/img/$n.jpg" else null, t0 - 5_000L,
                )
            }
        }

    @Test fun sixtyOneSourcesWithThirtyItemsEachComeBackWhole() {
        assertEquals(61, DEFAULT_NEWS_SOURCES.size + MAX_CUSTOM_FEEDS)
        val items = many(61, NEWS_PER_SOURCE)
        assertEquals(1_830, items.size)
        val c = NewsCache(t0, t0, items, mapOf("src0" to "etag:\"a\""))
        val text = encodeNewsCacheWithin(c, NEWS_CACHE_MAX_BYTES)
        assertTrue(text.toByteArray(Charsets.UTF_8).size <= NEWS_CACHE_MAX_BYTES)
        assertEquals(items, decodeNewsCache(text).items)
    }

    @Test fun aCacheOverTwoMegabytesIsTrimmedToTheNewestAndReadBackWhole() {
        val items = many(61, NEWS_PER_SOURCE, titleLength = 250, linkLength = 1_500)
        val c = NewsCache(t0, t0, items, emptyMap(), seen = items.associate { seenKey(it.sourceId, it.link) to it.firstSeenMs })
        val text = encodeNewsCacheWithin(c, NEWS_CACHE_MAX_BYTES)
        assertTrue(text.toByteArray(Charsets.UTF_8).size <= NEWS_CACHE_MAX_BYTES)
        val back = decodeNewsCache(text).items
        assertTrue(back.size in 1 until items.size)
        // every item written is read: the cap at reading cuts nothing the size limit let through
        assertEquals(items.sortedByDescending { it.publishedMs }.take(back.size), back)
    }

    // --- M5: only the picture formats RootD expects are decoded

    @Test fun onlyKnownPictureFormatsAreDecoded() {
        for (m in listOf("image/jpeg", "image/png", "image/webp", "image/gif", "image/heif", "image/avif")) {
            assertTrue(m, pictureFormatAllowed(m))
        }
        for (m in listOf(null, "", "image/bmp", "image/x-ico", "image/vnd.wap.wbmp", "image/x-adobe-dng", "image/svg+xml", "text/html")) {
            assertFalse("$m", pictureFormatAllowed(m))
        }
    }

    // --- ledger: no empty box when the shown picture is gone from disk while offline; the visit read at the top

    private val source = NewsSource("s", "S", "tech", "https://s.example/feed")
    private val ownUrl = "https://s.example/own.jpg"
    private val logoUrl = "https://s.example/logo.png"
    private val iconUrl = "https://s.example/apple-touch-icon.png"
    private val logo = SourceLogo(feedLogo = logoUrl)
    private val withOwn = NewsItem("s", "S", "tech", "t", "https://s.example/a", t0, ownUrl)
    private val own = PictureChoice(ownUrl, PictureKind.OWN)
    private val feedLogo = PictureChoice(logoUrl, PictureKind.FEED_LOGO)
    private val text = PictureChoice(null, null)
    private val candidates = pictureCandidates(withOwn, source, logo, t0)

    /** A loader as `NewsImages.fetch` answers: memory or disk ([files]), a remembered miss, then the network. */
    private inner class Process {
        val visits = PictureVisits(now = { t0 })
        var online = false
        val files = HashSet<String>()
        val asked = ArrayList<String>()

        suspend fun fetch(url: String, kind: PictureKind): PictureTry {
            if (url in files) return PictureTry.OK
            blockedTry(visits.misses.state(url, kind, t0))?.let { return it }
            asked += url
            if (online) {
                files += url
                visits.misses.forget(url, kind)
                return PictureTry.OK
            }
            visits.misses.record(url, kind, t0, permanent = false)
            return PictureTry.UNAVAILABLE
        }

        /** The page shown: a visit, then the row's load; what it draws from now on. */
        fun visit(): PictureChoice {
            visits.newVisit()
            return load()
        }

        fun load(): PictureChoice = runNow { visits.load("k", withOwn.image, candidates, ::fetch) }
    }

    @Test fun aShownPictureEvictedWhileOfflineGivesWayToTheLogoFromDiskThenComesBack() {
        val p = Process()
        p.online = true
        assertEquals(own, p.visit()) // final
        p.online = false
        p.files.clear()
        p.files += logoUrl // the logo is still on disk
        assertEquals(feedLogo, p.visit()) // no empty box: the next candidate there is
        assertEquals(feedLogo, p.visits.shown("k", withOwn.image, candidates))
        assertEquals(feedLogo, p.load()) // scrolled back within the visit: unchanged, nothing asked again
        p.online = true
        assertEquals(own, p.visit()) // not final: the next visit tries again, one change
        val asked = p.asked.size
        p.files.clear()
        p.files += ownUrl
        assertEquals(own, p.visit()) // final again: nothing asked
        assertEquals(asked, p.asked.size)
    }

    @Test fun aShownPictureEvictedWhileOfflineWithNothingOnDiskIsATextRowUntilTheNextVisit() {
        val p = Process()
        p.online = true
        assertEquals(own, p.visit())
        p.online = false
        p.files.clear()
        assertEquals(text, p.visit())
        p.online = true
        assertEquals(own, p.visit())
    }

    @Test fun aRowWhosePictureCouldNotBeShownTakesTheChainsEndAndIsNotFinal() {
        val p = PictureChoice(logoUrl, PictureKind.FEED_LOGO)
        val i = CandidateEnd.INCONCLUSIVE
        val r = retriedRow(p, candidates, ChainEnd(null, null, false, listOf(i, i, i)), prevShown = false)
        assertEquals(text, r.choice)
        assertFalse(r.final)
        val icon = retriedRow(p, candidates, ChainEnd(iconUrl, PictureKind.SITE_ICON, false, listOf(i, i, CandidateEnd.PICTURE)), prevShown = false)
        assertEquals(PictureChoice(iconUrl, PictureKind.SITE_ICON), icon.choice)
        assertFalse(icon.final)
        // shown: as before, it stays
        assertEquals(p, retriedRow(p, candidates, ChainEnd(null, null, false, listOf(i, i, i))).choice)
    }

    @Test fun aVisitStartingDuringALoadStillRunsTheRowAgainInIt() {
        val p = Process()
        p.visits.newVisit()
        // offline: as the row's chain ends, the page is shown again (a new visit starts, the misses are cleared)
        val first = runNow {
            p.visits.load("k", withOwn.image, candidates) { url, kind ->
                p.fetch(url, kind).also { if (url == iconUrl) p.visits.newVisit() }
            }
        }
        assertEquals(text, first)
        val asked = p.asked.size
        p.online = true
        // the row's load in the new visit runs the chain: the row counts for the visit its load started in
        assertEquals(own, p.load())
        assertEquals(asked + 1, p.asked.size)
    }

    // --- old files: what the earlier test build (067cfc3) wrote decodes at HEAD with every field

    @Test fun aNewsFileOfTheEarlierTestBuildDecodesWhole() {
        val text = """{"v":1,"fetchedMs":1765785600000,"attemptMs":1765785660000,"offline":true,"items":[""" +
            """{"sourceId":"heise","source":"heise","topic":"tech","title":"Neues Pixel: \"Pro\" mit 7 Jahren Updates","link":"https:\/\/www.heise.de\/news\/neues-pixel-1.html","publishedMs":1765782000000,"image":"https:\/\/www.heise.de\/img\/pixel.jpg","firstSeenMs":1765785600000},""" +
            """{"sourceId":"c-blog-example-feed","source":"my blog","topic":"blog","title":"Ohne Bild – äöü ß","link":"https:\/\/blog.example\/post?id=7&x=1","publishedMs":1765700000000,"firstSeenMs":1765700000000}],""" +
            """"validators":{"heise":"etag:\"abc-123\"","c-blog-example-feed":"since:Mon, 15 Dec 2025 08:00:00 GMT"},""" +
            """"logos":{"heise":{"feedLogo":"https:\/\/www.heise.de\/logo.png","feedLogoRejected":"https:\/\/www.heise.de\/tiny.png","siteIcon":"https:\/\/www.heise.de\/apple-touch-icon.png"},""" +
            """"golem":{"siteIconFailedMs":1765780000000},"t3n":{}},""" +
            """"seen":{"heise https:\/\/www.heise.de\/news\/neues-pixel-1.html":1765785600000,"golem https:\/\/golem.de\/x":1765700000000}}"""
        val c = decodeNewsCache(text)
        assertEquals(1765785600000L, c.fetchedMs)
        assertEquals(1765785660000L, c.attemptMs)
        assertTrue(c.offline)
        assertEquals(
            listOf(
                NewsItem(
                    "heise", "heise", "tech", "Neues Pixel: \"Pro\" mit 7 Jahren Updates", "https://www.heise.de/news/neues-pixel-1.html",
                    1765782000000L, "https://www.heise.de/img/pixel.jpg", 1765785600000L,
                ),
                NewsItem(
                    "c-blog-example-feed", "my blog", "blog", "Ohne Bild – äöü ß", "https://blog.example/post?id=7&x=1",
                    1765700000000L, null, 1765700000000L,
                ),
            ),
            c.items,
        )
        assertEquals(mapOf("heise" to "etag:\"abc-123\"", "c-blog-example-feed" to "since:Mon, 15 Dec 2025 08:00:00 GMT"), c.validators)
        assertEquals(
            mapOf(
                "heise" to SourceLogo(
                    "https://www.heise.de/logo.png", SiteIcon.Ok("https://www.heise.de/apple-touch-icon.png"), "https://www.heise.de/tiny.png",
                ),
                "golem" to SourceLogo(null, SiteIcon.Failed(1765780000000L), null),
                "t3n" to SourceLogo(),
            ),
            c.logos,
        )
        assertEquals(
            mapOf("heise https://www.heise.de/news/neues-pixel-1.html" to 1765785600000L, "golem https://golem.de/x" to 1765700000000L),
            c.seen,
        )
        // and written again at HEAD, it reads the same
        assertEquals(c, decodeNewsCache(encodeNewsCache(c)))
    }

    @Test fun aSettingsFileOfTheEarlierTestBuildDecodesWhole() {
        val text =
        """{"paletteId":"amber","dock":["org.example.mail","org.example.chat"],"hidden":["org.example.game"],"tiles":["CLOCK","DATE","WEATHER","BATTERY","CLAUDE"],"tileAlpha":0.699999988079071,"drawerIcons":false,"homeCardDismissed":true,"tintIcons":false,"backgroundMode":"oled","claudePins":["p:\/data\/data\/com.termux\/files\/home\/rootd"],"claudeFolders":["\/data\/data\/com.termux\/files\/home\/rootd","\/data\/data\/com.termux\/files\/home\/sanctumd"],"claudeTileOffered":true,"newsEnabled":false,"newsSources":[""" +
            """{"id":"heise","name":"heise","topic":"tech","url":"https:\/\/www.heise.de\/rss\/heise-atom.xml","enabled":true,"custom":false},""" +
            """{"id":"kamenweb","name":"Kamenweb","topic":"lokal","url":"https:\/\/www.kamen-web.de\/index.php?format=feed&type=rss","enabled":true,"custom":false},""" +
            """{"id":"ruhr-nachrichten-kamen","name":"Ruhr Nachrichten Kamen","topic":"lokal","url":"https:\/\/www.ruhrnachrichten.de\/kamen\/feed\/","enabled":true,"custom":false},""" +
            """{"id":"ruhr-nachrichten-unna","name":"Ruhr Nachrichten Unna","topic":"lokal","url":"https:\/\/www.ruhrnachrichten.de\/unna\/feed\/","enabled":true,"custom":false},""" +
            """{"id":"ruhr-nachrichten-dortmund","name":"Ruhr Nachrichten Dortmund","topic":"lokal","url":"https:\/\/www.ruhrnachrichten.de\/dortmund\/feed\/","enabled":true,"custom":false},""" +
            """{"id":"hellweger-anzeiger-kamen","name":"Hellweger Anzeiger Kamen","topic":"lokal","url":"https:\/\/www.hellwegeranzeiger.de\/kamen\/feed\/","enabled":true,"custom":false},""" +
            """{"id":"hellweger-anzeiger-unna","name":"Hellweger Anzeiger Unna","topic":"lokal","url":"https:\/\/www.hellwegeranzeiger.de\/unna\/feed\/","enabled":true,"custom":false},""" +
            """{"id":"polizei-kreis-unna","name":"Polizei Kreis Unna","topic":"polizei","url":"https:\/\/www.presseportal.de\/rss\/dienststelle_65856.rss2","enabled":true,"custom":false},""" +
            """{"id":"polizei-dortmund","name":"Polizei Dortmund","topic":"polizei","url":"https:\/\/www.presseportal.de\/rss\/dienststelle_4971.rss2","enabled":true,"custom":false},""" +
            """{"id":"tagesschau","name":"tagesschau","topic":"welt","url":"https:\/\/www.tagesschau.de\/index~rss2.xml","enabled":true,"custom":false},""" +
            """{"id":"spiegel","name":"Spiegel","topic":"welt","url":"https:\/\/www.spiegel.de\/schlagzeilen\/index.rss","enabled":false,"custom":false},""" +
            """{"id":"golem","name":"golem","topic":"tech","url":"https:\/\/rss.golem.de\/rss.php?feed=RSS2.0","enabled":false,"custom":false},""" +
            """{"id":"t3n","name":"t3n","topic":"tech","url":"https:\/\/t3n.de\/rss.xml","enabled":true,"custom":false},""" +
            """{"id":"ars-technica","name":"Ars Technica","topic":"tech","url":"https:\/\/feeds.arstechnica.com\/arstechnica\/index","enabled":true,"custom":false},""" +
            """{"id":"android-authority","name":"Android Authority","topic":"android","url":"https:\/\/www.androidauthority.com\/feed\/","enabled":true,"custom":false},""" +
            """{"id":"9to5google","name":"9to5Google","topic":"android","url":"https:\/\/9to5google.com\/feed\/","enabled":true,"custom":false},""" +
            """{"id":"caschys-blog","name":"Caschys Blog","topic":"android","url":"https:\/\/stadt-bremerhaven.de\/feed\/","enabled":true,"custom":false},""" +
            """{"id":"the-decoder","name":"The Decoder","topic":"ai","url":"https:\/\/the-decoder.de\/feed\/","enabled":true,"custom":false},""" +
            """{"id":"the-verge","name":"The Verge","topic":"ai","url":"https:\/\/www.theverge.com\/rss\/index.xml","enabled":true,"custom":false},""" +
            """{"id":"hackaday","name":"Hackaday","topic":"hardware","url":"https:\/\/hackaday.com\/blog\/feed\/","enabled":true,"custom":false},""" +
            """{"id":"gamestar","name":"GameStar","topic":"games","url":"https:\/\/www.gamestar.de\/news\/rss\/news.rss","enabled":true,"custom":false},""" +
            """{"id":"c-blog-example-feed","name":"my blog","topic":"blog","url":"https:\/\/blog.example\/feed.xml","enabled":true,"custom":true},""" +
            """{"id":"c-news-example-rss","name":"Lokales Extra","topic":"lokal","url":"https:\/\/news.example\/rss?x=1&y=2","enabled":false,"custom":true}],"newsTopic":"tech"}"""
        val s = decodeSettings(text)
        assertEquals("amber", s.paletteId)
        assertEquals(listOf("org.example.mail", "org.example.chat"), s.dock)
        assertEquals(setOf("org.example.game"), s.hidden)
        assertEquals(listOf(TileId.CLOCK, TileId.DATE, TileId.WEATHER, TileId.BATTERY, TileId.CLAUDE), s.tiles)
        assertEquals(0.7f, s.tileAlpha)
        assertFalse(s.drawerIcons)
        assertTrue(s.homeCardDismissed)
        assertFalse(s.tintIcons)
        assertEquals(BackgroundMode.OLED, s.backgroundMode)
        assertEquals(listOf("p:/data/data/com.termux/files/home/rootd"), s.claudePins)
        assertEquals(listOf("/data/data/com.termux/files/home/rootd", "/data/data/com.termux/files/home/sanctumd"), s.claudeFolders)
        assertTrue(s.claudeTileOffered)
        assertFalse(s.newsEnabled)
        assertEquals("tech", s.newsTopic)
        assertTrue(s.doubleTapLocks) // not in that build's files: on
        val defaults = DEFAULT_NEWS_SOURCES.associateBy { it.id }
        val expected = listOf(defaults.getValue("heise")) +
            DEFAULT_NEWS_SOURCES.filter { it.id != "heise" }.map { if (it.id == "spiegel" || it.id == "golem") it.copy(enabled = false) else it } +
            NewsSource("c-blog-example-feed", "my blog", "blog", "https://blog.example/feed.xml", enabled = true, custom = true) +
            NewsSource("c-news-example-rss", "Lokales Extra", "lokal", "https://news.example/rss?x=1&y=2", enabled = false, custom = true)
        assertEquals(expected, s.newsSources)
        // the default with its source picture keeps it from the table
        assertEquals(defaults.getValue("polizei-dortmund").fallbackImage, s.newsSources.first { it.id == "polizei-dortmund" }.fallbackImage)
        assertEquals(s, decodeSettings(encodeSettings(s)))
    }
}
