package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsImageFixRound1Test {
    /** The first picture as the old `nextPicture` gave it: a blocked address counts as a definite miss. */
    private fun nextPicture(
        item: NewsItem,
        source: NewsSource?,
        logo: SourceLogo?,
        nowMs: Long,
        blocked: (String, PictureKind) -> Boolean,
    ): Pair<String, PictureKind>? =
        firstPicture(pictureCandidates(item, source, logo, nowMs)) { u, k -> if (blocked(u, k)) MissState.DEFINITE else MissState.NONE }.pick

    private val now = 100L * 24 * 3_600_000L
    private val police = NewsSource("p", "P", "polizei", "https://p.example/rss", fallbackImage = "https://img.example/logo")
    private fun item(source: NewsSource, image: String?) =
        NewsItem(source.id, source.name, source.topic, "t", "https://s.example/a", now, image)

    // --- misses per kind

    @Test fun missesAreKeptPerKind() {
        val m = PictureMisses(maxEntries = 10)
        // too small as an own picture, still fine as the site icon
        m.record("https://s.example/apple-touch-icon.png", PictureKind.OWN, now, permanent = true)
        assertTrue(m.blocks("https://s.example/apple-touch-icon.png", PictureKind.OWN, now))
        assertFalse(m.blocks("https://s.example/apple-touch-icon.png", PictureKind.SITE_ICON, now))
    }

    @Test fun blockedIsAskedWithTheCandidatesKind() {
        val logo = SourceLogo(feedLogo = "https://s.example/logo.png")
        val asked = ArrayList<Pair<String, PictureKind>>()
        nextPicture(item(police, "https://s.example/own.jpg"), police, logo, now) { u, k -> asked += u to k; true }
        assertEquals(
            listOf(
                "https://s.example/own.jpg" to PictureKind.OWN,
                "https://img.example/logo" to PictureKind.SOURCE_DEFAULT,
                "https://s.example/logo.png" to PictureKind.FEED_LOGO,
                "https://p.example/apple-touch-icon.png" to PictureKind.SITE_ICON,
            ),
            asked,
        )
    }

    // --- decode plans: never more than 8 MB decoded

    private fun bytes(p: DecodePlan) = p.outW.toLong() * p.outH * 4

    @Test fun heroCropDecodesOnlyTheRegionUnderTwiceTheSlotAndUnder8Mb() {
        val p = decodePlan(PictureKind.OWN, 2327, 8000, jpeg = true, slotW = 1164, slotH = 480, crop = true)!!
        assertEquals(cropRect(2327, 8000, 1164, 480), p.region)
        assertTrue(p.outW < 2 * 1164 && p.outH < 2 * 480)
        assertTrue(bytes(p) <= PICTURE_MAX_DECODED_BYTES)
        // 2327×959 at 4 bytes is 8.9 MB: sampled once more, a little under the slot is allowed
        assertEquals(2, p.sample)
    }

    @Test fun thumbnailCropStaysUnderTwiceTheSlot() {
        val p = decodePlan(PictureKind.OWN, 1600, 800, jpeg = true, slotW = 240, slotH = 240, crop = true)!!
        assertEquals(PicRect(400, 0, 800, 800), p.region)
        assertEquals(2, p.sample)
        assertEquals(400, p.outW)
        assertEquals(400, p.outH)
    }

    @Test fun withoutARegionTheWholePictureIsSampledUnder8Mb() {
        val p = decodePlan(PictureKind.OWN, 2327, 8000, jpeg = true, slotW = 1164, slotH = 480, crop = false)!!
        assertNull(p.region)
        assertTrue(bytes(p) <= PICTURE_MAX_DECODED_BYTES)
        assertEquals(4, p.sample)
    }

    @Test fun fittedFallbacksAreSampledByTheLongerEdge() {
        val p = decodePlan(PictureKind.SOURCE_DEFAULT, 8000, 479, jpeg = true, slotW = 240, slotH = 240, crop = true)!!
        assertNull(p.region)
        assertTrue(p.outW < 2 * 240)
        assertTrue(bytes(p) < 1_000_000)
        val police = decodePlan(PictureKind.SOURCE_DEFAULT, 204, 65, jpeg = true, slotW = 240, slotH = 240, crop = true)!!
        assertEquals(1, police.sample)
        assertEquals(204, police.outW)
        assertEquals(65, police.outH)
    }

    @Test fun everyPlanStaysUnder8MbAndTwiceTheSlot() {
        val sizes = listOf(100, 101, 479, 1000, 2327, 4000, 7999, 8000)
        for (kind in PictureKind.values()) for (w in sizes) for (h in sizes) for ((sw, sh) in listOf(1164 to 480, 240 to 240)) {
            val p = decodePlan(kind, w, h, jpeg = true, slotW = sw, slotH = sh, crop = true) ?: continue
            assertTrue("$kind $w×$h", bytes(p) <= PICTURE_MAX_DECODED_BYTES)
            assertTrue("$kind $w×$h", p.outW <= 2 * sw && p.outH <= 2 * sh)
        }
    }

    @Test fun planRefusesWhatTheKindRefuses() {
        assertNull(decodePlan(PictureKind.OWN, 1, 1, jpeg = true, slotW = 240, slotH = 240, crop = true))
        assertNull(decodePlan(PictureKind.OWN, 20_000, 20_000, jpeg = true, slotW = 240, slotH = 240, crop = true))
        assertNull(decodePlan(PictureKind.FEED_LOGO, 100, 20, jpeg = true, slotW = 240, slotH = 240, crop = true))
        assertNull(decodePlan(PictureKind.OWN, 800, 800, jpeg = true, slotW = 0, slotH = 240, crop = true))
    }

    @Test fun nonJpegSourcesAreCappedAt16Megapixels() {
        assertTrue(pictureBoundsOk(PictureKind.OWN, 4000, 4000, jpeg = false))
        assertFalse(pictureBoundsOk(PictureKind.OWN, 4001, 4000, jpeg = false))
        assertTrue(pictureBoundsOk(PictureKind.OWN, 6000, 4000, jpeg = true))
        assertFalse(pictureBoundsOk(PictureKind.SITE_ICON, 8000, 2001, jpeg = false))
        assertNull(decodePlan(PictureKind.OWN, 6000, 4000, jpeg = false, slotW = 240, slotH = 240, crop = true))
    }

    // --- picture addresses

    @Test fun pictureAddressesAreHttpsWithARealHostName() {
        assertEquals("https://a.example/x.jpg", pictureRequestUrl("http://a.example/x.jpg"))
        assertEquals("https://a.example/x.jpg?w=1600&q=82", pictureRequestUrl("https://a.example/x.jpg?w=1600&q=82"))
        assertNull(pictureRequestUrl("https://127.0.0.1/x.jpg"))
        assertNull(pictureRequestUrl("http://192.168.1.1:8080/x.jpg"))
        assertNull(pictureRequestUrl("https://10.0.0.1"))
        assertNull(pictureRequestUrl("https://10.0.0.1?x=1"))
        assertNull(pictureRequestUrl("https://localhost/x.jpg"))
        assertNull(pictureRequestUrl("https://[::1]/x.jpg"))
        assertNull(pictureRequestUrl("ftp://a.example/x.jpg"))
        assertNull(pictureRequestUrl("javascript:alert(1)"))
        assertNull(pictureRequestUrl(null))
        assertEquals("https://1.example/x.jpg", pictureRequestUrl("https://1.example/x.jpg"))
    }

    // --- eviction: file count and temp files

    @Test fun evictionAlsoBoundsTheFileCountAndCountsPinnedBytes() {
        val files = listOf("a" to 1L, "b" to 2L, "c" to 3L)
        val sizes = mapOf("a" to 1L, "b" to 1L, "c" to 1L)
        assertEquals(listOf("a"), evictOrder(files, sizes, 100L, maxFiles = 2))
        assertEquals(listOf("a", "b"), evictOrder(files, sizes, 100L, maxFiles = 1))
        // temp files being written count toward the cap but are never in the list
        assertEquals(listOf("a", "b"), evictOrder(files, sizes, 100L, pinnedBytes = 99L))
        assertEquals(emptyList<String>(), evictOrder(files, sizes, 100L))
    }

    // --- the deny list of pictures whose decode never returned

    private val h1 = "a".repeat(64)
    private val h2 = "b".repeat(64)
    private val h3 = "c".repeat(64)

    @Test fun denyListKeepsOnlyHashesAtMostMaxTheOldestDropped() {
        assertEquals(listOf(h1, h2), parseDenyList("$h1\n../etc\n\n$h2\nZZ${"0".repeat(62)}\n"))
        assertEquals(emptyList<String>(), parseDenyList(""))
        assertEquals(listOf(h1), parseDenyList("$h1\n$h1\n"))
        assertEquals(listOf(h2, h3), addDenied(listOf(h1, h2), listOf(h3, h2), max = 2))
        assertEquals(listOf(h1, h2), addDenied(listOf(h1), listOf(h2, "nope"), max = 200))
        assertEquals(listOf(h1), addDenied(listOf(h1), listOf(h1), max = 200))
        val many = (0 until 300).map { it.toString().padStart(64, '0') }
        assertEquals(many.takeLast(200), parseDenyList(many.joinToString("\n")))
    }

    @Test fun markerNamesGiveTheirHash() {
        assertEquals(h1, markerHash("decoding-$h1"))
        assertNull(markerHash("decoding-../x"))
        assertNull(markerHash(h1))
        assertEquals("decoding-$h1", markerName(h1))
        assertTrue(isCacheEntryName(h1))
        assertFalse(isCacheEntryName("decoding-$h1"))
        assertFalse(isCacheEntryName("$h1.3.tmp"))
    }
}
