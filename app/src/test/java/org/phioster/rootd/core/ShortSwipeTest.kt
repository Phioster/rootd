package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Owner decision 2026-12-15 after his screen recording: a short thumb flick that ends nearly at rest must turn the
// page. A release goes when (1) it is flung faster than 400 dp/s that way, or (2) it travelled 12 % of the width,
// or (3) it travelled 6 % and the whole drag averaged more than 400 dp/s. Pages and news alike.
class ShortSwipeTest {
    private val fling = SWIPE_FLING_DP_PER_S // density 1: dp == px
    private val width = 412f

    private fun page(start: Float, travel: Float, ms: Long, v: Float = 0f, count: Int = 5) =
        settlePage(start + travel, startPosition = start, velocityX = v, flingThreshold = fling, pageCount = count,
            widthPx = width, elapsedMs = ms)

    private fun news(start: Float, travel: Float, ms: Long, v: Float = 0f, wasOpen: Boolean = start >= 1f) =
        settleNews(start + travel, startShown = start, velocityX = v, flingThreshold = fling, wasOpen = wasOpen,
            widthPx = width, elapsedMs = ms)

    @Test fun theNumbers() {
        assertEquals(400f, SWIPE_FLING_DP_PER_S); assertEquals(0.12f, SWIPE_GO_FRACTION); assertEquals(0.06f, SWIPE_FLICK_FRACTION)
    }

    // Pager: position grows towards the next page (finger leftwards, velocity negative); the owner swipes rightwards.
    @Test fun theRecordingsSwipeGoes() {
        assertEquals(1, page(2f, -0.20f, 90, v = 100f))   // 20 %, 90 ms, ends nearly at rest
        assertEquals(3, page(2f, 0.20f, 90, v = -100f))
    }
    @Test fun theRecordingsSwipeOpensTheNews() = assertTrue(news(0f, 0.20f, 90, v = 100f))
    @Test fun tenPercentSlowStays() {
        assertEquals(2, page(2f, -0.10f, 1000)); assertFalse(news(0f, 0.10f, 1000))
    }
    @Test fun thirteenPercentSlowGoes() {
        assertEquals(1, page(2f, -0.13f, 2000)); assertTrue(news(0f, 0.13f, 2000))
    }
    @Test fun fivePercentInTwentyMsStays() {
        assertEquals(2, page(2f, -0.05f, 20)); assertFalse(news(0f, 0.05f, 20))
    }
    @Test fun eightPercentInSixtyMsGoes() {
        assertEquals(1, page(2f, -0.08f, 60)); assertTrue(news(0f, 0.08f, 60))
        assertFalse(news(1f, -0.08f, 60))                  // closing the same way
    }
    @Test fun thirtyThenBackToFourStays() {
        assertEquals(2, page(2f, -0.04f, 300)); assertFalse(news(0f, 0.04f, 300)); assertTrue(news(1f, -0.04f, 300))
    }
    @Test fun aFlingStillWinsBothWays() {
        assertEquals(1, page(2f, -0.03f, 500, v = 450f))
        assertEquals(2, page(2f, 0.20f, 90, v = 450f))     // flung back against 20 % forward: back to the start
        assertTrue(news(0f, 0.03f, 500, v = 450f)); assertFalse(news(0f, 0.20f, 90, v = -450f))
    }
    @Test fun netTravelTheOtherWayGoesTheOtherWay() {
        assertEquals(3, page(2f, 0.13f, 1000))
    }
    @Test fun alwaysInRange() {
        assertEquals(0, page(0f, -0.3f, 90)); assertEquals(4, page(4f, 0.3f, 90))
        assertEquals(0, page(0f, 0.3f, 90, count = 1)); assertEquals(0, page(3f, 0f, 90, count = 0))
        assertEquals(0, page(0f, 0.08f, 0, count = 0))     // zero time never divides
    }
    @Test fun aDragBegunMidSnapEndsOnAPage() {
        for (s in listOf(1.4f, 1.6f, 1.9f, 2.1f)) for (t in listOf(-0.3f, -0.13f, -0.05f, 0f, 0.05f, 0.13f, 0.3f)) {
            val p = page(s, t, 90)
            assertTrue("$s $t -> $p", p in 0..4)
        }
        assertEquals(1, page(1.4f, 0.05f, 1000)); assertEquals(2, page(1.4f, 0.13f, 1000)); assertEquals(0, page(1.4f, -0.13f, 1000))
    }
    @Test fun pagerAndNewsAgreeAtEveryBoundary() {
        for (t in listOf(0f, 0.04f, 0.059f, 0.06f, 0.08f, 0.119f, 0.12f, 0.2f, 0.5f)) for (ms in listOf(20L, 60L, 90L, 300L, 1000L)) {
            val pageGoes = page(1f, -t, ms) == 0
            assertEquals("$t $ms", pageGoes, news(0f, t, ms))
            assertEquals("$t $ms", pageGoes, swipeGoes(t, width, ms, fling))
        }
    }

    // Who owns a rightward pull: unchanged (only at rest on page 1 for the news).
    private fun owner(page: Int, fraction: Float, dx: Float) = homeDragOwner(
        DragAxis.Horizontal, dx, newsEnabled = true, page = page, pageFraction = fraction, editActive = false,
        newsBlocked = false, pagingBlocked = false, newsShown = 0f,
    )
    @Test fun rightwardOnPageOneOnlyAtRestOpensTheNews() {
        assertEquals(HomeDragOwner.NEWS, owner(0, 0f, 20f))
        assertEquals(HomeDragOwner.PAGER, owner(0, 0.3f, 20f))
    }

    // ---- re-review M1: after a widget hand-over the first applied move is a lump (everything since the down
    // minus one slop) at nearly no time; rule 3's speed counts only what came after that first move.
    private fun pageAfterLump(lumpDp: Float, moreDp: Float, ms: Long, w: Float = width, thr: Float = fling, density: Float = 1f) =
        settlePage(
            position = 2f - (lumpDp + moreDp) * density / w, startPosition = 2f, velocityX = 0f, flingThreshold = thr,
            pageCount = 5, widthPx = w, elapsedMs = ms, flickFrom = 2f - lumpDp * density / w,
        )

    @Test fun aLumpAfterAWidgetHandOverDoesNotMakeAFlick() {
        assertEquals(2, pageAfterLump(12f, 21f, 85))   // ≈ 247 dp/s after the lump: stays
        assertEquals(1, pageAfterLump(12f, 40f, 85))   // goes
        assertEquals(2, pageAfterLump(30f, 0f, 85))    // only the first event: no time base, rule 3 off
        // The lump would have made it a flick: 35 dp in 70 ms ≈ 500 dp/s, but only 21 dp in 70 ms ≈ 300 after it.
        assertEquals(2, pageAfterLump(14f, 21f, 70))
        assertFalse(settleNews(35f / width, 0f, 0f, fling, false, width, 70, flickFrom = 14f / width))
        assertTrue(settleNews(35f / width, 0f, 0f, fling, false, width, 70))   // without the lump known: a flick
        assertFalse(settleNews(12f / width, 0f, 0f, fling, false, width, 85, flickFrom = 12f / width))
        assertFalse(settleNews(33f / width, 0f, 0f, fling, false, width, 85, flickFrom = 12f / width))
    }

    // ---- re-review M2: the same at density 3 (px), and 8 % in 90 ms (≈ 366 dp/s) stays.
    @Test fun densityThree() {
        val w = 1236f; val thr = 1200f
        fun p3(travel: Float, ms: Long, v: Float = 0f) =
            settlePage(2f - travel, 2f, v, thr, 5, widthPx = w, elapsedMs = ms)
        assertEquals(1, p3(0.20f, 90, v = 300f))        // the recording's flick (100 dp/s at the release)
        assertEquals(1, p3(0.08f, 60))                  // ≈ 549 dp/s
        assertEquals(2, p3(0.08f, 90))                  // ≈ 366 dp/s
        assertEquals(2, p3(0.059f, 20))                 // under 6 %
        assertEquals(1, p3(0.12f, 5000))                // 12 % slow
        assertEquals(2, pageAfterLump(12f, 21f, 85, w, thr, density = 3f))
        assertEquals(1, pageAfterLump(12f, 40f, 85, w, thr, density = 3f))
    }
    @Test fun eightPercentInNinetyMsStays() {
        assertEquals(2, page(2f, -0.08f, 90)); assertFalse(news(0f, 0.08f, 90))
    }
}
