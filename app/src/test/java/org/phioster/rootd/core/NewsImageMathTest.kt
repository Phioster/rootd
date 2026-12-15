package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsImageMathTest {
    /** The first picture as the old `nextPicture` gave it: a blocked address counts as a definite miss. */
    private fun nextPicture(
        item: NewsItem,
        source: NewsSource?,
        logo: SourceLogo?,
        nowMs: Long,
        blocked: (String, PictureKind) -> Boolean,
    ): Pair<String, PictureKind>? =
        firstPicture(pictureCandidates(item, source, logo, nowMs)) { u, k -> if (blocked(u, k)) MissState.DEFINITE else MissState.NONE }.pick

    // --- sampleSize

    @Test fun sampleSizeKeepsTheDecodedPictureAtLeastAsLargeAsWanted() {
        assertEquals(1, sampleSize(400, 400, 240, 240))
        assertEquals(2, sampleSize(600, 600, 240, 240))
        assertEquals(4, sampleSize(1000, 1000, 250, 250))
        assertEquals(2, sampleSize(1600, 800, 240, 240))
        // The limiting edge decides: a banner keeps its short edge at least as large as wanted.
        assertEquals(2, sampleSize(4000, 1000, 1164, 480))
    }

    @Test fun sampleSizeIsOneForASmallerSourceOrOddSizes() {
        assertEquals(1, sampleSize(204, 65, 240, 240))
        assertEquals(1, sampleSize(1, 1, 240, 240))
        assertEquals(1, sampleSize(0, 0, 240, 240))
        assertEquals(1, sampleSize(-5, 100, 240, 240))
        assertEquals(1, sampleSize(1000, 1000, 0, 0))
        assertEquals(1, sampleSize(1000, 1000, -1, 240))
    }

    @Test fun sampleSizeIsAPowerOfTwoAndBoundedForHugeSources() {
        val s = sampleSize(Int.MAX_VALUE, Int.MAX_VALUE, 1, 1)
        assertTrue(s >= 1 && (s and (s - 1)) == 0)
        assertEquals(64, sampleSize(20_000, 20_000, 240, 240))
        for (w in listOf(1, 7, 99, 100, 640, 1600, 8000)) for (want in listOf(1, 48, 240, 480)) {
            val v = sampleSize(w, w, want, want)
            assertTrue(v >= 1 && (v and (v - 1)) == 0)
            assertTrue(w < want || w / v >= want)
        }
    }

    // --- isUsablePicture and the rules per kind

    @Test fun usablePictureNeedsTwoEdgesOf100AndASaneShape() {
        assertTrue(isUsablePicture(100, 100))
        assertTrue(isUsablePicture(1600, 800))
        assertTrue(isUsablePicture(400, 100))
        assertFalse(isUsablePicture(1, 1))
        assertFalse(isUsablePicture(99, 400))
        assertFalse(isUsablePicture(401, 100))
        assertFalse(isUsablePicture(100, 401))
        assertFalse(isUsablePicture(20_000, 20_000))
        assertFalse(isUsablePicture(0, 0))
        assertFalse(isUsablePicture(-100, -100))
        assertTrue(isUsablePicture(8000, 3000))
        assertFalse(isUsablePicture(8000, 3001))
    }

    @Test fun boundsRulesPerKind() {
        // own: the 100 px rule
        assertFalse(pictureBoundsOk(PictureKind.OWN, 99, 400))
        assertTrue(pictureBoundsOk(PictureKind.OWN, 400, 300))
        // the explicit default picture (204×65 police logo) and the site icon are exempt
        assertTrue(pictureBoundsOk(PictureKind.SOURCE_DEFAULT, 204, 65))
        assertTrue(pictureBoundsOk(PictureKind.SITE_ICON, 57, 57))
        assertTrue(pictureBoundsOk(PictureKind.SITE_ICON, 16, 16))
        // the feed's logo needs 48 px on its shorter edge
        assertTrue(pictureBoundsOk(PictureKind.FEED_LOGO, 144, 48))
        assertFalse(pictureBoundsOk(PictureKind.FEED_LOGO, 144, 47))
        // absurd bounds are refused for every kind
        for (k in PictureKind.values()) {
            assertFalse(pictureBoundsOk(k, 0, 10))
            assertFalse(pictureBoundsOk(k, 10, -1))
            assertFalse(pictureBoundsOk(k, 8001, 100))
            assertFalse(pictureBoundsOk(k, 20_000, 20_000))
            assertFalse(pictureBoundsOk(k, Int.MAX_VALUE, Int.MAX_VALUE))
        }
    }

    // --- cacheFileName

    @Test fun cacheFileNameIsSha256HexWithoutPathCharacters() {
        val a = cacheFileName("https://a.example/x.jpg")
        assertEquals(64, a.length)
        assertTrue(a.all { it in '0'..'9' || it in 'a'..'f' })
        assertEquals(a, cacheFileName("https://a.example/x.jpg"))
        assertTrue(a != cacheFileName("https://a.example/y.jpg"))
        val evil = cacheFileName("https://a.example/../../etc/passwd")
        assertTrue(evil.all { it in '0'..'9' || it in 'a'..'f' })
        assertEquals(64, cacheFileName("https://a.example/" + "x".repeat(2000)).length)
        // sha-256 of the empty text
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", cacheFileName(""))
    }

    // --- evictOrder

    @Test fun evictionDropsTheOldestUntilUnderTheCap() {
        val files = listOf("new" to 300L, "old" to 100L, "mid" to 200L)
        val sizes = mapOf("new" to 10L, "old" to 10L, "mid" to 10L)
        assertEquals(emptyList<String>(), evictOrder(files, sizes, 30L))
        assertEquals(listOf("old"), evictOrder(files, sizes, 25L))
        assertEquals(listOf("old", "mid"), evictOrder(files, sizes, 10L))
        assertEquals(listOf("old", "mid", "new"), evictOrder(files, sizes, 0L))
    }

    @Test fun evictionKeepsTheNewestAndCountsMissingSizesAsZero() {
        val files = listOf("a" to 1L, "b" to 2L, "c" to 3L)
        val sizes = mapOf("a" to 20_000_000L, "b" to 15_000_000L, "c" to 5_000_000L)
        val gone = evictOrder(files, sizes, 30_000_000L)
        assertEquals(listOf("a"), gone)
        assertEquals(listOf("a"), evictOrder(files, mapOf("a" to 40L), 30L))
        assertEquals(emptyList<String>(), evictOrder(emptyList(), emptyMap(), 0L))
    }

    @Test fun evictionTiesGoByName() {
        val files = listOf("b" to 5L, "a" to 5L)
        assertEquals(listOf("a"), evictOrder(files, mapOf("a" to 10L, "b" to 10L), 10L))
    }

    // --- rectangles

    @Test fun cropTakesTheCentreWithTheBoxShape() {
        assertEquals(PicRect(400, 0, 800, 800), cropRect(1600, 800, 240, 240))
        assertEquals(PicRect(0, 100, 400, 200), cropRect(400, 400, 200, 100))
        assertEquals(PicRect(0, 0, 300, 300), cropRect(300, 300, 80, 80))
        assertEquals(PicRect(0, 0, 0, 0), cropRect(0, 300, 80, 80))
        assertEquals(PicRect(0, 0, 300, 300), cropRect(300, 300, 0, 80))
    }

    @Test fun fitShowsTheWholePictureCentredInTheBox() {
        // the 204×65 police logo in a 240 px square: a wide strip in the middle
        assertEquals(PicRect(0, 82, 240, 76), fitRect(204, 65, 240, 240))
        assertEquals(PicRect(60, 0, 120, 240), fitRect(100, 200, 240, 240))
        assertEquals(PicRect(0, 0, 240, 240), fitRect(57, 57, 240, 240))
        assertEquals(PicRect(0, 0, 0, 0), fitRect(0, 0, 240, 240))
        assertEquals(PicRect(0, 0, 0, 0), fitRect(57, 57, 0, 240))
    }

    // --- which rows may load

    @Test fun rowsInViewAndUpToThreeAheadMayLoad() {
        assertTrue(picturesMayLoad(5, 5, 9))
        assertTrue(picturesMayLoad(9, 5, 9))
        assertTrue(picturesMayLoad(12, 5, 9))
        assertFalse(picturesMayLoad(13, 5, 9))
        assertFalse(picturesMayLoad(4, 5, 9))
        assertFalse(picturesMayLoad(0, 0, -1))
        assertFalse(picturesMayLoad(-1, 0, 5))
    }

    // --- row kind and the order of pictures

    @Test fun onlyAnOwnPictureMakesTheTopRowAHero() {
        assertEquals(NewsRowKind.HERO, pictureRowKind(0, PictureKind.OWN))
        assertEquals(NewsRowKind.THUMB, pictureRowKind(0, PictureKind.SOURCE_DEFAULT))
        assertEquals(NewsRowKind.THUMB, pictureRowKind(0, PictureKind.SITE_ICON))
        assertEquals(NewsRowKind.THUMB, pictureRowKind(3, PictureKind.OWN))
        assertEquals(NewsRowKind.THUMB, pictureRowKind(3, PictureKind.FEED_LOGO))
        assertEquals(NewsRowKind.TEXT, pictureRowKind(0, null))
        assertEquals(NewsRowKind.TEXT, pictureRowKind(3, null))
    }

    private val now = 100L * 24 * 3_600_000L
    private val police = NewsSource("p", "P", "polizei", "https://p.example/rss", fallbackImage = "https://img.example/logo")
    private val plain = NewsSource("s", "S", "tech", "https://s.example/feed")
    private fun item(source: NewsSource, image: String?) =
        NewsItem(source.id, source.name, source.topic, "t", "https://s.example/a", now, image)

    @Test fun ownPictureFirstThenTheFallbackChain() {
        val logo = SourceLogo(feedLogo = "https://s.example/logo.png")
        assertEquals("https://s.example/own.jpg" to PictureKind.OWN,
            nextPicture(item(plain, "https://s.example/own.jpg"), plain, logo, now) { _, _ -> false })
        assertEquals("https://img.example/logo" to PictureKind.SOURCE_DEFAULT,
            nextPicture(item(police, null), police, logo, now) { _, _ -> false })
        assertEquals("https://s.example/logo.png" to PictureKind.FEED_LOGO,
            nextPicture(item(plain, null), plain, logo, now) { _, _ -> false })
        assertEquals("https://s.example/apple-touch-icon.png" to PictureKind.SITE_ICON,
            nextPicture(item(plain, null), plain, null, now) { _, _ -> false })
    }

    @Test fun blockedAddressesGiveTheNextCandidateUntilNone() {
        val logo = SourceLogo(feedLogo = "https://s.example/logo.png")
        val own = item(plain, "https://s.example/own.jpg")
        assertEquals("https://s.example/logo.png" to PictureKind.FEED_LOGO,
            nextPicture(own, plain, logo, now) { u, _ -> u == "https://s.example/own.jpg" })
        assertEquals("https://s.example/apple-touch-icon.png" to PictureKind.SITE_ICON,
            nextPicture(own, plain, logo, now) { u, _ -> u != "https://s.example/apple-touch-icon.png" })
        assertNull(nextPicture(own, plain, logo, now) { _, _ -> true })
        // a source unknown to the settings: only the own picture
        assertNull(nextPicture(item(plain, null), null, logo, now) { _, _ -> false })
        // a failed site icon is not asked again for 7 days
        assertNull(nextPicture(item(plain, null), plain, SourceLogo(siteIcon = SiteIcon.Failed(now - 1000)), now) { _, _ -> false })
    }

    // --- remembered misses

    private val own = PictureKind.OWN

    @Test fun aFailureBlocksTenMinutesAnUnusablePictureForTheProcess() {
        val m = PictureMisses(maxEntries = 10)
        m.record("a", own, now, permanent = false)
        m.record("b", own, now, permanent = true)
        assertTrue(m.blocks("a", own, now + PICTURE_RETRY_MS - 1))
        assertFalse(m.blocks("a", own, now + PICTURE_RETRY_MS))
        assertTrue(m.blocks("b", own, now + 1000 * PICTURE_RETRY_MS))
        assertFalse(m.blocks("c", own, now))
        // the clock went back: the failure no longer blocks
        m.record("d", own, now, permanent = false)
        assertFalse(m.blocks("d", own, now - 1))
    }

    @Test fun missesAreBoundedTheLeastRecentlyUsedGoesFirst() {
        val m = PictureMisses(maxEntries = 3)
        m.record("a", own, now, permanent = true)
        m.record("b", own, now, permanent = true)
        m.record("c", own, now, permanent = true)
        assertTrue(m.blocks("a", own, now)) // touches a
        m.record("d", own, now, permanent = true)
        assertFalse(m.blocks("b", own, now))
        assertTrue(m.blocks("a", own, now))
        assertTrue(m.blocks("c", own, now))
        assertTrue(m.blocks("d", own, now))
    }

    @Test fun aSuccessForgetsTheMiss() {
        val m = PictureMisses(maxEntries = 3)
        m.record("a", own, now, permanent = false)
        m.forget("a", own)
        assertFalse(m.blocks("a", own, now))
    }
}
