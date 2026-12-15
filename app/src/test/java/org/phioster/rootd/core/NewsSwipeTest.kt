package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsSwipeTest {
    private fun starts(
        enabled: Boolean = true,
        page: Int = 0,
        fraction: Float = 0f,
        dx: Float = 20f,
        edit: Boolean = false,
        overlay: Boolean = false,
        shown: Float = 0f,
    ) = newsDragStarts(enabled, page, fraction, dx, edit, overlay, shown)

    @Test fun rightwardPullOnPageOneAtRestOpens() {
        assertTrue(starts())
    }

    @Test fun pageOffNeverStarts() {
        assertFalse(starts(enabled = false))
        assertFalse(starts(enabled = false, shown = 1f, dx = -20f))
    }

    @Test fun onlyFromPageOne() {
        assertFalse(starts(page = 1))
        assertFalse(starts(page = 3))
    }

    @Test fun onlyWithThePagerAtRest() {
        assertFalse(starts(fraction = 0.2f))
        assertFalse(starts(fraction = -0.01f))
    }

    @Test fun onlyRightwards() {
        assertFalse(starts(dx = -20f))
        assertFalse(starts(dx = 0f))
    }

    @Test fun neverInTheEditMode() {
        assertFalse(starts(edit = true))
        assertFalse(starts(edit = true, shown = 1f, dx = -20f))
    }

    @Test fun neverWithAnOverlayOpen() {
        assertFalse(starts(overlay = true))
        assertFalse(starts(overlay = true, shown = 1f, dx = -20f))
    }

    @Test fun leftwardDragOnTheOpenLayerBelongsToIt() {
        assertTrue(starts(shown = 1f, dx = -20f))
        assertTrue(starts(shown = 0.4f, dx = -20f))
    }

    @Test fun theOpenLayerIgnoresTheRestOfTheHomeRules() {
        // Open: page and pager position do not matter any more (the pager is pushed aside).
        assertTrue(starts(shown = 1f, dx = -20f, page = 2, fraction = 0.3f))
        // Fully open, a pull further right does nothing.
        assertFalse(starts(shown = 1f, dx = 20f))
        // Half way (settling), the finger may catch it in either direction.
        assertTrue(starts(shown = 0.5f, dx = 20f))
    }

    @Test fun settleOpensPastHalf() {
        assertTrue(settleNews(0.6f, 0f, 100f, wasOpen = false))
        assertFalse(settleNews(0.4f, 0f, 100f, wasOpen = true))
    }

    @Test fun settleFollowsAFling() {
        assertTrue(settleNews(0.1f, 150f, 100f, wasOpen = false))
        assertFalse(settleNews(0.9f, -150f, 100f, wasOpen = true))
    }

    @Test fun slowReleaseGoesToTheNearerEnd() {
        assertTrue(settleNews(0.9f, -50f, 100f, wasOpen = false))
        assertFalse(settleNews(0.1f, 50f, 100f, wasOpen = true))
        assertEquals(true, settleNews(0.5f, 0f, 100f, wasOpen = true))
        assertEquals(false, settleNews(0.5f, 0f, 100f, wasOpen = false))
    }
}
