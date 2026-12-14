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

    @Test fun slowReleaseSnapsToTheNearestPage() {
        assertEquals(2, settlePage(2, 0.4f, 0f, fling, 5))
        assertEquals(3, settlePage(2, 0.6f, 0f, fling, 5))
        assertEquals(1, settlePage(2, -0.6f, 0f, fling, 5))
        assertEquals(2, settlePage(2, -0.4f, 50f, fling, 5)) // below the fling speed
    }

    @Test fun flingLeftGoesToTheNextPage() {
        assertEquals(3, settlePage(2, 0.1f, -150f, fling, 5))
        assertEquals(2, settlePage(2, -0.1f, -150f, fling, 5)) // already pulled back past the page: to it
    }

    @Test fun flingRightGoesToThePreviousPage() {
        assertEquals(1, settlePage(2, -0.1f, 150f, fling, 5))
        assertEquals(2, settlePage(2, 0.1f, 150f, fling, 5))
    }

    @Test fun flingWithoutAnyMoveStays() {
        assertEquals(2, settlePage(2, 0f, -150f, fling, 5))
        assertEquals(2, settlePage(2, 0f, 150f, fling, 5))
    }

    @Test fun clampedToThePages() {
        assertEquals(4, settlePage(4, 0.3f, -500f, fling, 5))
        assertEquals(0, settlePage(0, -0.3f, 500f, fling, 5))
        assertEquals(0, settlePage(0, 0.9f, 0f, fling, 1))
        assertEquals(0, settlePage(3, 0f, 0f, fling, 0))
    }
}
