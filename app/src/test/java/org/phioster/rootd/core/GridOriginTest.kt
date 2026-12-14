package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Test

class GridOriginTest {
    @Test fun rowsAreWholeCellsBetweenTopAndBottom() {
        assertEquals(7, gridRows(freeTopPx = 54f, bottomLimitPx = 800f, cellPx = 95f))
        assertEquals(2, gridRows(0f, 200f, 100f)) // exactly two cells, float noise tolerated
        assertEquals(2, gridRows(0f, 199.95f, 100f))
        assertEquals(0, gridRows(500f, 400f, 100f))
        assertEquals(0, gridRows(0f, 400f, 0f))
    }

    @Test fun lastRowEndsAtTheBottomLimitAndTheRestGoesOnTop() {
        // The owner's screen: 7 rows of 95 under the tiles at 54, dock at 800: the 81 spare go above row 0.
        val top = gridTopPx(freeTopPx = 54f, bottomLimitPx = 800f, cellPx = 95f)
        assertEquals(135f, top, 0.001f)
        assertEquals(800f, top + 7 * 95f, 0.001f)
    }

    @Test fun originNeverAboveTheFreeTop() {
        assertEquals(0f, gridTopPx(0f, 300f, 100f), 0.001f)
        assertEquals(0.05f, gridTopPx(0f, 200.05f, 100f), 0.001f)
    }

    @Test fun noRoomKeepsTheFreeTop() {
        assertEquals(500f, gridTopPx(500f, 400f, 100f), 0.001f)
        assertEquals(20f, gridTopPx(20f, 400f, 0f), 0.001f)
    }
}
