package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsFetchTest {
    private val min = 60_000L
    private val hour = 60 * min
    private val day = 24 * hour
    private val now = 1_765_800_000_000L

    private fun src(id: String, enabled: Boolean = true, url: String = "https://$id.example/feed") =
        NewsSource(id, id, "tech", url, enabled)

    private fun item(s: NewsSource, title: String, at: Long = now - hour) =
        NewsItem(s.id, s.name, s.topic, title, "https://${s.id}.example/${title.replace(' ', '-')}", at, null, at)

    private fun cache(items: List<NewsItem> = emptyList(), validators: Map<String, String> = emptyMap(),
                      logos: Map<String, SourceLogo> = emptyMap(), fetchedMs: Long = 0L) =
        NewsCache(fetchedMs, 0L, items, validators, logos)

    private fun feed(vararg titles: String, logo: String? = null) = FeedScan(
        titles.map { FeedItem(it, "https://x.example/${it.replace(' ', '-')}", now - 2 * hour, null) }, logo,
    )

    // --- request address ---

    @Test fun httpsAddressStaysAsItIs() =
        assertEquals("https://a.example/feed?x=1", feedRequestUrl(" https://a.example/feed?x=1 "))

    @Test fun httpAddressIsAskedAsHttps() {
        assertEquals("https://a.example/feed", feedRequestUrl("http://a.example/feed"))
        assertEquals("https://a.example/feed", feedRequestUrl("HTTP://a.example/feed"))
    }

    @Test fun otherAddressesAreNotAsked() {
        assertNull(feedRequestUrl("ftp://a.example/feed"))
        assertNull(feedRequestUrl("javascript:alert(1)"))
        assertNull(feedRequestUrl("https://a b.example/feed"))
        assertNull(feedRequestUrl(null))
    }

    // --- plan ---

    @Test fun planAsksEnabledSourcesInOrder() {
        val plan = newsFetchPlan(true, listOf(src("b"), src("a", enabled = false), src("c")), cache())
        assertEquals(listOf("b", "c"), plan.map { it.sourceId })
        assertEquals("https://b.example/feed", plan[0].url)
    }

    @Test fun planIsEmptyWhenNewsIsOff() =
        assertTrue(newsFetchPlan(false, listOf(src("a")), cache()).isEmpty())

    @Test fun planIsEmptyWithoutEnabledSource() =
        assertTrue(newsFetchPlan(true, listOf(src("a", enabled = false)), cache()).isEmpty())

    @Test fun planSkipsBadAddressesAndDuplicateIds() {
        val plan = newsFetchPlan(true, listOf(src("a"), src("a", url = "https://other.example/"), src("b", url = "file:///x")), cache())
        assertEquals(listOf("a"), plan.map { it.sourceId })
    }

    @Test fun planSendsTheValidatorWhenTheCacheHoldsItemsOfTheSource() {
        val a = src("a")
        val plan = newsFetchPlan(true, listOf(a), cache(listOf(item(a, "one")), mapOf("a" to "etag:\"x1\"")))
        assertEquals("If-None-Match" to "\"x1\"", plan.single().conditional)
    }

    @Test fun planSendsNoValidatorWithoutItemsOfTheSource() {
        // A 304 would keep nothing: a re-enabled source or a lost cache must get the full feed.
        val plan = newsFetchPlan(true, listOf(src("a")), cache(validators = mapOf("a" to "etag:\"x1\"")))
        assertNull(plan.single().conditional)
    }

    // --- validators ---

    @Test fun etagIsPreferred() {
        val v = feedValidator("\"abc\"", "Tue, 15 Dec 2026 07:00:00 GMT")
        assertEquals("If-None-Match" to "\"abc\"", conditionalHeader(v))
    }

    @Test fun weakEtagIsKept() =
        assertEquals("If-None-Match" to "W/\"abc\"", conditionalHeader(feedValidator(" W/\"abc\" ", null)))

    @Test fun lastModifiedWithoutEtag() =
        assertEquals(
            "If-Modified-Since" to "Tue, 15 Dec 2026 07:00:00 GMT",
            conditionalHeader(feedValidator(null, "Tue, 15 Dec 2026 07:00:00 GMT")),
        )

    @Test fun neitherGivesNoValidator() {
        assertNull(feedValidator(null, null))
        assertNull(feedValidator("  ", ""))
    }

    @Test fun unsafeHeaderValuesAreDropped() {
        assertNull(feedValidator("\"a\nb\"", null))
        assertNull(feedValidator("\"ä\"", null))
        assertNull(feedValidator("x".repeat(513), null))
        assertEquals("If-Modified-Since" to "Mon", conditionalHeader(feedValidator("bad\u0000", "Mon")))
    }

    @Test fun brokenStoredValidatorsGiveNoHeader() {
        assertNull(conditionalHeader(null))
        assertNull(conditionalHeader(""))
        assertNull(conditionalHeader("etag:"))
        assertNull(conditionalHeader("other:x"))
        assertNull(conditionalHeader("etag:a\r\nX-Evil: 1"))
        assertNull(conditionalHeader("since:ü"))
    }

    // --- status ---

    @Test fun statusClassification() {
        assertEquals(FeedStatus.BODY, feedStatus(200, conditional = false))
        assertEquals(FeedStatus.BODY, feedStatus(203, conditional = true))
        assertEquals(FeedStatus.NOT_MODIFIED, feedStatus(304, conditional = true))
        assertEquals(FeedStatus.FAILED, feedStatus(304, conditional = false))
        assertEquals(FeedStatus.FAILED, feedStatus(403, conditional = true))
        assertEquals(FeedStatus.FAILED, feedStatus(500, conditional = false))
        assertEquals(FeedStatus.FAILED, feedStatus(301, conditional = false))
        assertEquals(FeedStatus.FAILED, feedStatus(-1, conditional = false))
    }

    // --- charset ---

    private fun latin1(s: String) = s.toByteArray(Charsets.ISO_8859_1)

    @Test fun headerCharsetWins() {
        val bytes = latin1("<?xml version=\"1.0\" encoding=\"UTF-8\"?><rss>Kühe</rss>")
        assertEquals("<?xml version=\"1.0\" encoding=\"UTF-8\"?><rss>Kühe</rss>",
            decodeFeedBytes(bytes, "application/rss+xml; charset=ISO-8859-1"))
    }

    @Test fun quotedHeaderCharset() =
        assertEquals("<rss>Kühe</rss>", decodeFeedBytes(latin1("<rss>Kühe</rss>"), "text/xml;charset=\"iso-8859-1\""))

    @Test fun prologEncodingWithoutHeaderCharset() {
        val text = "<?xml version='1.0' encoding='ISO-8859-1'?><rss>Straße</rss>"
        assertEquals(text, decodeFeedBytes(latin1(text), "application/xml"))
        assertEquals(text, decodeFeedBytes(latin1(text), null))
    }

    @Test fun prologAfterLeadingBlanks() {
        val text = "\n  <?xml version=\"1.0\" encoding = \"iso-8859-1\" ?><rss>Öl</rss>"
        assertEquals(text, decodeFeedBytes(latin1(text), null))
    }

    @Test fun utf8WithoutAnyDeclaration() =
        assertEquals("<rss>Kühe €</rss>", decodeFeedBytes("<rss>Kühe €</rss>".toByteArray(Charsets.UTF_8), null))

    @Test fun unknownHeaderCharsetFallsToPrologThenUtf8() {
        val text = "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?><rss>Kühe</rss>"
        assertEquals(text, decodeFeedBytes(latin1(text), "text/xml; charset=klingon-9"))
        val utf = "<rss>Kühe</rss>"
        assertEquals(utf, decodeFeedBytes(utf.toByteArray(Charsets.UTF_8), "text/xml; charset=klingon-9"))
        assertEquals(utf, decodeFeedBytes(utf.toByteArray(Charsets.UTF_8), "text/xml; charset=\"\""))
        assertEquals(utf, decodeFeedBytes(utf.toByteArray(Charsets.UTF_8), "text/xml; charset=a b;;;="))
    }

    @Test fun unknownPrologEncodingIsUtf8() {
        val text = "<?xml version=\"1.0\" encoding=\"no such thing\"?><rss>Kühe</rss>"
        assertEquals(text, decodeFeedBytes(text.toByteArray(Charsets.UTF_8), null))
    }

    @Test fun prologClaimingUtf16IsIgnored() {
        // A prolog readable as ASCII cannot be UTF-16: decoding it so would give garbage.
        val text = "<?xml version=\"1.0\" encoding=\"UTF-16\"?><rss>Kühe</rss>"
        assertEquals(text, decodeFeedBytes(text.toByteArray(Charsets.UTF_8), null))
    }

    @Test fun prologBeyond200BytesIsNotRead() {
        val text = " ".repeat(200) + "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?><rss>x</rss>"
        assertEquals(text, decodeFeedBytes(text.toByteArray(Charsets.UTF_8), null))
    }

    @Test fun latin1IsReadAsWindows1252() {
        // golem declares ISO-8859-1 but its quotes are cp1252 bytes, as browsers read them.
        val bytes = byteArrayOf(0x84.toByte(), 'a'.code.toByte(), 0x93.toByte(), 0xE4.toByte())
        assertEquals("„a“ä", decodeFeedBytes(bytes, "text/xml; charset=ISO-8859-1"))
    }

    @Test fun utf8BomIsDroppedAndWins() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "<rss>Kühe</rss>".toByteArray(Charsets.UTF_8)
        assertEquals("<rss>Kühe</rss>", decodeFeedBytes(bytes, "text/xml; charset=ISO-8859-1"))
    }

    @Test fun utf16BomIsHonoured() {
        val bytes = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + "<rss>ü</rss>".toByteArray(Charsets.UTF_16BE)
        assertEquals("<rss>ü</rss>", decodeFeedBytes(bytes, null))
    }

    @Test fun brokenBytesNeverThrow() {
        val bytes = ByteArray(1000) { (it * 37).toByte() }
        decodeFeedBytes(bytes, null)
        decodeFeedBytes(bytes, "text/xml; charset=UTF-8")
        decodeFeedBytes(ByteArray(0), null)
        decodeFeedBytes(latin1("<?xml encoding=\"UTF-8"), "")
        decodeFeedBytes(latin1("<?xml encoding="), ";;charset")
    }

    @Test fun cutMultiByteCharacterAtTheEnd() {
        val bytes = "<rss>ü".toByteArray(Charsets.UTF_8).let { it.copyOf(it.size - 1) }
        assertTrue(decodeFeedBytes(bytes, null).startsWith("<rss>"))
    }

    // --- fold ---

    @Test fun readSourceReplacesItsItemsAndOthersStay() {
        val a = src("a"); val b = src("b")
        val old = cache(listOf(item(a, "old a"), item(b, "old b")), fetchedMs = now - day)
        val r = foldNewsRefresh(old, listOf(a, b), mapOf("a" to SourceFetch.Read(feed("new a"), "etag:\"1\""), "b" to SourceFetch.Failed), now, now)
        assertEquals(setOf("new a", "old b"), r.cache.items.map { it.title }.toSet())
        assertEquals("a", r.cache.items.first { it.title == "new a" }.sourceId)
        assertFalse(r.offline)
        assertEquals(now, r.cache.fetchedMs)
        assertEquals(now, r.cache.attemptMs)
        assertEquals("etag:\"1\"", r.cache.validators["a"])
    }

    @Test fun notModifiedKeepsOldItemsAndValidator() {
        val a = src("a")
        val old = cache(listOf(item(a, "old a")), mapOf("a" to "etag:\"1\""))
        val r = foldNewsRefresh(old, listOf(a), mapOf("a" to SourceFetch.NotModified), now, now)
        assertEquals(listOf("old a"), r.cache.items.map { it.title })
        assertEquals("etag:\"1\"", r.cache.validators["a"])
        assertFalse(r.offline)
        assertEquals(now, r.cache.fetchedMs)
    }

    @Test fun everyAskedSourceFailedIsOffline() {
        val a = src("a"); val b = src("b")
        val old = cache(listOf(item(a, "old a")), mapOf("a" to "etag:\"1\""), fetchedMs = now - day)
        val r = foldNewsRefresh(old, listOf(a, b), mapOf("a" to SourceFetch.Failed, "b" to SourceFetch.Failed), now, now)
        assertTrue(r.offline)
        assertEquals(now - day, r.cache.fetchedMs)
        assertEquals(now, r.cache.attemptMs)
        assertEquals(listOf("old a"), r.cache.items.map { it.title })
        assertEquals("etag:\"1\"", r.cache.validators["a"])
    }

    @Test fun aPageThatIsNotAFeedCountsAsFailed() {
        // A captive portal answers 200 with HTML: no items, the old ones stay, and that is offline.
        val a = src("a")
        val old = cache(listOf(item(a, "old a")), mapOf("a" to "etag:\"1\""))
        val r = foldNewsRefresh(old, listOf(a), mapOf("a" to SourceFetch.Read(FeedScan(emptyList(), null), "etag:\"portal\"")), now, now)
        assertTrue(r.offline)
        assertEquals(listOf("old a"), r.cache.items.map { it.title })
        assertNull(r.cache.validators["a"])
    }

    @Test fun readWithoutValidatorDropsTheOldOne() {
        val a = src("a")
        val r = foldNewsRefresh(cache(validators = mapOf("a" to "etag:\"1\"")), listOf(a), mapOf("a" to SourceFetch.Read(feed("x"), null)), now, now)
        assertNull(r.cache.validators["a"])
    }

    @Test fun disabledAndRemovedSourcesLoseItemsAndValidators() {
        val a = src("a"); val b = src("b", enabled = false)
        val old = cache(listOf(item(a, "old a"), item(b, "old b"), item(src("gone"), "old gone")),
            mapOf("a" to "etag:1", "b" to "etag:2", "gone" to "etag:3"),
            logos = mapOf("b" to SourceLogo(feedLogo = "https://b.example/l.png"), "gone" to SourceLogo(feedLogo = "https://g.example/l.png")))
        val r = foldNewsRefresh(old, listOf(a, b), mapOf("a" to SourceFetch.NotModified), now, now)
        assertEquals(listOf("old a"), r.cache.items.map { it.title })
        assertEquals(setOf("a"), r.cache.validators.keys)
        assertEquals(setOf("b"), r.cache.logos.keys) // a disabled source keeps its logo state
    }

    @Test fun readStoresTheFeedLogoAndKeepsTheSiteIcon() {
        val a = src("a")
        val old = cache(logos = mapOf("a" to SourceLogo("https://a.example/old.png", SiteIcon.Failed(now - day), "https://a.example/old.png")))
        val r = foldNewsRefresh(old, listOf(a), mapOf("a" to SourceFetch.Read(feed("x", logo = "https://a.example/new.png"), null)), now, now)
        assertEquals(SourceLogo("https://a.example/new.png", SiteIcon.Failed(now - day), "https://a.example/old.png"), r.cache.logos["a"])
    }

    @Test fun unsafeFeedLogoIsNotStored() {
        val a = src("a")
        val r = foldNewsRefresh(cache(), listOf(a), mapOf("a" to SourceFetch.Read(feed("x", logo = "javascript:x"), null)), now, now)
        assertNull(r.cache.logos["a"]?.feedLogo)
    }

    @Test fun firstSeenTimesSurviveAndAreRemembered() {
        val a = src("a")
        val undated = FeedScan(listOf(FeedItem("undated", "https://a.example/u", 0L, null)), null)
        val first = foldNewsRefresh(cache(), listOf(a), mapOf("a" to SourceFetch.Read(undated, null)), now - hour, now - hour)
        val second = foldNewsRefresh(first.cache, listOf(a), mapOf("a" to SourceFetch.Read(undated, null)), now, now)
        assertEquals(now - hour, second.cache.items.single().publishedMs)
        assertEquals(now - hour, second.cache.seen[seenKey("a", "https://a.example/u")])
    }

    @Test fun resultOfASourceRemovedMeanwhileIsIgnored() {
        val a = src("a")
        val r = foldNewsRefresh(cache(), listOf(a), mapOf("a" to SourceFetch.Failed, "zombie" to SourceFetch.Read(feed("z"), "etag:z")), now, now)
        assertTrue(r.cache.items.isEmpty())
        assertTrue(r.cache.validators.isEmpty())
    }

    @Test fun foldedCacheSurvivesTheCodec() {
        val a = src("a")
        val r = foldNewsRefresh(cache(), listOf(a), mapOf("a" to SourceFetch.Read(feed("one", "two", logo = "https://a.example/l.png"), "since:Mon")), now, now)
        assertEquals(r.cache, decodeNewsCache(encodeNewsCache(r.cache)))
    }

    // --- logo reports ---

    @Test fun siteIconOkAndFailedAreRemembered() {
        val a = src("a")
        val icon = siteIconUrl(a.url)!!
        assertEquals(SiteIcon.Ok(icon), reportedLogo(a, null, icon, ok = true, nowMs = now).siteIcon)
        assertEquals(SiteIcon.Failed(now), reportedLogo(a, SourceLogo(), icon, ok = false, nowMs = now).siteIcon)
    }

    @Test fun failedFeedLogoIsRejected() {
        val a = src("a")
        val logo = SourceLogo(feedLogo = "https://a.example/l.png")
        assertEquals("https://a.example/l.png", reportedLogo(a, logo, "https://a.example/l.png", ok = false, nowMs = now).feedLogoRejected)
        assertEquals(logo, reportedLogo(a, logo, "https://a.example/l.png", ok = true, nowMs = now))
    }

    @Test fun otherAddressesChangeNothing() {
        val a = src("a")
        val logo = SourceLogo(feedLogo = "https://a.example/l.png")
        assertEquals(logo, reportedLogo(a, logo, "https://elsewhere.example/x.png", ok = false, nowMs = now))
        assertEquals(SourceLogo(), reportedLogo(a, null, "https://elsewhere.example/x.png", ok = true, nowMs = now))
    }

    // --- new sources ---

    @Test fun knownIdsComeFromTheCache() {
        val a = src("a")
        val c = cache(listOf(item(a, "x")), mapOf("b" to "etag:1"), mapOf("c" to SourceLogo()))
        assertEquals(setOf("a", "b", "c"), knownSourceIds(c))
    }

    @Test fun anEnabledSourceNotKnownIsNew() {
        assertTrue(hasNewSource(listOf(src("a"), src("b")), setOf("a")))
        assertFalse(hasNewSource(listOf(src("a"), src("b", enabled = false)), setOf("a")))
        assertFalse(hasNewSource(listOf(src("a")), setOf("a", "x")))
        assertFalse(hasNewSource(emptyList(), emptySet()))
    }
}
