package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsImageFixRound2Test {
    private val now = 100L * 24 * 3_600_000L

    // --- JPEG cap 24 MP

    @Test fun jpegIsCappedAt24Megapixels() {
        assertTrue(pictureBoundsOk(PictureKind.OWN, 6000, 4000, jpeg = true))
        assertFalse(pictureBoundsOk(PictureKind.OWN, 6000, 4001, jpeg = true))
        assertFalse(pictureBoundsOk(PictureKind.OWN, 8000, 5000, jpeg = true))
        assertTrue(isUsablePicture(8000, 3000))
        assertFalse(isUsablePicture(8000, 3001))
    }

    // --- the upper bounds, swept

    @Test fun everyPlanStaysUnder8MbForEveryFormatAndPath() {
        val sizes = listOf(1, 47, 48, 99, 100, 101, 479, 1000, 2327, 4000, 7999, 8000)
        val slots = listOf(1164 to 480, 240 to 240)
        for (kind in PictureKind.values()) for (w in sizes) for (h in sizes) for ((sw, sh) in slots)
            for (jpeg in listOf(true, false)) for (crop in listOf(true, false)) {
                val p = decodePlan(kind, w, h, jpeg, sw, sh, crop) ?: continue
                val what = "$kind $w×$h jpeg=$jpeg crop=$crop slot $sw×$sh"
                assertTrue(what, p.outW.toLong() * p.outH * 4 <= PICTURE_MAX_DECODED_BYTES)
                assertTrue(what, p.outW >= 1 && p.outH >= 1 && p.sample >= 1)
                // a crop region, and every fitted fallback, ends below twice the slot
                if (p.region != null || kind != PictureKind.OWN) assertTrue(what, p.outW <= 2 * sw && p.outH <= 2 * sh)
            }
    }

    @Test fun ownPicturesUnder100AreNeverPlanned() {
        for (e in listOf(1, 48, 99)) {
            assertEquals(null, decodePlan(PictureKind.OWN, e, 400, jpeg = true, slotW = 240, slotH = 240, crop = true))
            assertEquals(null, decodePlan(PictureKind.OWN, 400, e, jpeg = false, slotW = 240, slotH = 240, crop = false))
        }
    }

    // --- N1: a held bitmap and the slot it is drawn in

    @Test fun aHeldBitmapIsUsedOnlyForItsOwnSlotSize() {
        assertEquals(HeldPicture.USE, heldPicture(heldHero = true, slotHero = true))
        assertEquals(HeldPicture.USE, heldPicture(heldHero = false, slotHero = false))
        // a thumbnail crop stretched over the hero: never drawn, loaded at the hero's size
        assertEquals(HeldPicture.RELOAD, heldPicture(heldHero = false, slotHero = true))
        // a hero bitmap in a thumbnail: drawn meanwhile, but loaded at the thumbnail's size
        assertEquals(HeldPicture.DRAW_AND_RELOAD, heldPicture(heldHero = true, slotHero = false))
        assertEquals(HeldPicture.RELOAD, heldPicture(heldHero = null, slotHero = false))
    }

    // --- N2 and item 4: what a chain's tries mean

    @Test fun aChainEndsOnAPictureOrOnTheDisk() {
        assertTrue(chainStops(PictureTry.OK))
        assertTrue(chainStops(PictureTry.DISK))
        assertFalse(chainStops(PictureTry.GONE))
        assertFalse(chainStops(PictureTry.UNAVAILABLE))
    }

    @Test fun onlyDefiniteResultsAreKeptForTheProcess() {
        assertTrue(keepForProcess(listOf(PictureTry.OK)))
        assertTrue(keepForProcess(listOf(PictureTry.GONE, PictureTry.GONE, PictureTry.OK)))
        assertTrue(keepForProcess(listOf(PictureTry.GONE)))
        assertTrue(keepForProcess(emptyList()))
        assertFalse(keepForProcess(listOf(PictureTry.UNAVAILABLE, PictureTry.OK)))
        assertFalse(keepForProcess(listOf(PictureTry.GONE, PictureTry.UNAVAILABLE)))
        assertFalse(keepForProcess(listOf(PictureTry.DISK)))
    }

    @Test fun clearingTransientMissesKeepsTheUnusableOnes() {
        val m = PictureMisses(maxEntries = 10)
        m.record("a", PictureKind.OWN, now, permanent = false)
        m.record("b", PictureKind.OWN, now, permanent = true)
        m.clearTransient()
        assertFalse(m.blocks("a", PictureKind.OWN, now))
        assertTrue(m.blocks("b", PictureKind.OWN, now))
    }

    // --- item 6: when the picture pause after a safe start may lift by itself

    @Test fun thePausesEndsAfterTheCrashWindowWithoutPausedWidgets() {
        assertEquals(QUICK_CRASH_WINDOW_MS - 4_000L, picturePauseLeftMs(firstActivityAtMs = 1_000L, nowMs = 5_000L, widgetsPaused = false))
        assertEquals(0L, picturePauseLeftMs(firstActivityAtMs = 1_000L, nowMs = 1_000L + QUICK_CRASH_WINDOW_MS, widgetsPaused = false))
        assertEquals(0L, picturePauseLeftMs(firstActivityAtMs = 1_000L, nowMs = 100_000L, widgetsPaused = false))
        // paused widgets: only `[load widgets]` lifts it
        assertEquals(null, picturePauseLeftMs(firstActivityAtMs = 1_000L, nowMs = 100_000L, widgetsPaused = true))
        // no activity yet: not now
        assertEquals(null, picturePauseLeftMs(firstActivityAtMs = null, nowMs = 100_000L, widgetsPaused = false))
    }
}
