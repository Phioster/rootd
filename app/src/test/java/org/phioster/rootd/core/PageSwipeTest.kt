package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PageSwipeTest {
    private val slop = 10f
    private val fling = 100f

    @Test fun noAxisWithinTheSlop() {
        assertNull(dragAxis(0f, 0f, slop))
        assertNull(dragAxis(6f, -7f, slop))
        assertNull(dragAxis(10f, 0f, slop)) // exactly the slop is not past it
    }

    @Test fun largerComponentPastTheSlopWins() {
        assertEquals(DragAxis.Horizontal, dragAxis(11f, 0f, slop))
        assertEquals(DragAxis.Horizontal, dragAxis(-9f, 5f, slop))
        assertEquals(DragAxis.Vertical, dragAxis(0f, -11f, slop))
        assertEquals(DragAxis.Vertical, dragAxis(4f, 9.5f, slop))
    }

    @Test fun exactDiagonalIsVertical() {
        assertEquals(DragAxis.Vertical, dragAxis(8f, 8f, slop))
        assertEquals(DragAxis.Vertical, dragAxis(-8f, 8f, slop))
    }

    // settlePage(position, start, …) without the timing (width 0): the drags begin at rest on page 2 (12 % goes).
    private fun settle(page: Int, fraction: Float, v: Float, count: Int) = settlePage(page + fraction, page.toFloat(), v, fling, count, widthPx = 0f, elapsedMs = 0L)

    @Test fun slowReleaseGoesPastTwelvePercent() {
        assertEquals(3, settle(2, 0.4f, 0f, 5))   // was: back to 2 (nearest page)
        assertEquals(3, settle(2, 0.6f, 0f, 5))
        assertEquals(1, settle(2, -0.6f, 0f, 5))
        assertEquals(1, settle(2, -0.4f, 50f, 5)) // below the fling speed, past a quarter
        assertEquals(3, settle(2, 0.2f, 0f, 5))
        assertEquals(2, settle(2, 0.1f, 0f, 5))
    }

    @Test fun flingLeftGoesToTheNextPage() {
        assertEquals(3, settle(2, 0.1f, -150f, 5))
        assertEquals(2, settle(2, -0.1f, -150f, 5)) // already pulled back past the page: to it
    }

    @Test fun flingRightGoesToThePreviousPage() {
        assertEquals(1, settle(2, -0.1f, 150f, 5))
        assertEquals(2, settle(2, 0.1f, 150f, 5))
    }

    @Test fun flingWithoutAnyMoveStays() {
        assertEquals(2, settle(2, 0f, -150f, 5))
        assertEquals(2, settle(2, 0f, 150f, 5))
    }

    @Test fun clampedToThePages() {
        assertEquals(4, settle(4, 0.3f, -500f, 5))
        assertEquals(0, settle(0, -0.3f, 500f, 5))
        assertEquals(0, settle(0, 0.9f, 0f, 1))
        assertEquals(0, settle(3, 0f, 0f, 0))
    }
}
