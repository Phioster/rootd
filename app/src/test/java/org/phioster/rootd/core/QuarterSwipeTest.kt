package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Owner decision 2026-12-15 (device test): a quarter of the width is enough; the news use the page fling speed;
// a rightward pull on page 1 while it still snaps into place opens the news.
class QuarterSwipeTest {
    private val fling = SWIPE_FLING_DP_PER_S // thresholds in dp/s; the tests pass dp/s as "px" with density 1
    private fun page(start: Float, travel: Float, v: Float = 0f, count: Int = 5) =
        settlePage(start + travel, startPosition = start, velocityX = v, flingThreshold = fling, pageCount = count)

    @Test fun oneConstantForPagesAndNews() = assertEquals(400f, SWIPE_FLING_DP_PER_S)

    // Pager: position grows towards the next page (finger leftwards, velocity negative).
    @Test fun twentyPercentSlowStays() {
        assertEquals(2, page(2f, 0.20f)); assertEquals(2, page(2f, -0.20f))
    }
    @Test fun thirtyPercentSlowGoes() {
        assertEquals(3, page(2f, 0.30f)); assertEquals(1, page(2f, -0.30f))
        assertEquals(3, page(2f, 0.25f)); assertEquals(1, page(2f, -0.25f))
    }
    @Test fun tenPercentFastGoes() {
        assertEquals(3, page(2f, 0.10f, v = -450f)); assertEquals(1, page(2f, -0.10f, v = 450f))
    }
    @Test fun draggedBackStays() {
        // 30 % then back to 10 %: what counts is where it is at the release, slowly or flung back.
        assertEquals(2, page(2f, 0.10f)); assertEquals(2, page(2f, 0.10f, v = 450f))
        assertEquals(2, page(2f, -0.10f, v = -450f))
    }
    @Test fun clampedToThePages() {
        assertEquals(4, page(4f, 0.3f)); assertEquals(0, page(0f, -0.3f)); assertEquals(0, page(3f, 0f, count = 0))
    }
    @Test fun caughtWhileSnappingAndLetGoStaysWhereItWasGoing() {
        assertEquals(1, page(1.4f, 0.05f)); assertEquals(1, page(1.4f, 0.2f)); assertEquals(2, page(1.4f, 0.3f))
    }

    // News: shown 0 = closed, 1 = open; rightward finger opens (velocity positive).
    private fun news(start: Float, travel: Float, v: Float = 0f, wasOpen: Boolean = start >= 1f) =
        settleNews(start + travel, startShown = start, velocityX = v, flingThreshold = fling, wasOpen = wasOpen)

    @Test fun newsQuarterRule() {
        assertFalse(news(0f, 0.20f)); assertTrue(news(0f, 0.30f)); assertTrue(news(0f, 0.25f))
        assertTrue(news(1f, -0.20f)); assertFalse(news(1f, -0.30f))
        assertTrue(news(0f, 0.10f, v = 450f)); assertFalse(news(1f, -0.10f, v = -450f))
        assertFalse(news(0f, 0.10f)) // 30 % then back to 10 %
        assertFalse(news(0f, 0.10f, v = -450f))
    }
    @Test fun newsCaughtWhileSettlingKeepsItsWay() {
        assertFalse(news(0.5f, 0.05f, wasOpen = false)); assertTrue(news(0.5f, -0.05f, wasOpen = true))
    }

    @Test fun pagerAndNewsAgreeOnTheDistance() {
        // The same travel goes or stays the same way for both (one rule, swipeGoes).
        for (t in listOf(0.0f, 0.1f, 0.24f, 0.25f, 0.26f, 0.5f, 0.9f)) {
            val pageGoes = page(1f, -t) == 0           // rightward on page 2 towards page 1
            val newsGoes = news(0f, t)                   // rightward on page 1 into the news
            assertEquals("travel $t", pageGoes, newsGoes)
            assertEquals("travel $t", swipeGoes(t), newsGoes)
        }
    }

    // c (not done): the owner decision gets only the page and its fraction, not where a running snap is heading;
    // a rightward pull at page 1 + 0.3 may be a snap back to page 1 or one on its way to page 2. Pinned as it is.
    private fun owner(page: Int, fraction: Float, dx: Float) = homeDragOwner(
        DragAxis.Horizontal, dx, newsEnabled = true, page = page, pageFraction = fraction, editActive = false,
        newsBlocked = false, pagingBlocked = false, newsShown = 0f,
    )
    @Test fun rightwardOnPageOneOnlyAtRestOpensTheNews() {
        assertEquals(HomeDragOwner.NEWS, owner(0, 0f, 20f))
        assertEquals(HomeDragOwner.PAGER, owner(0, 0.3f, 20f))
        assertEquals(HomeDragOwner.PAGER, owner(0, 0.3f, -20f))
    }
}
