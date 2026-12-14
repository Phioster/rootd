package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetMathTest {
    @Test fun spanDpIsTheSpanLessTheInsetOnBothSides() {
        assertEquals(73f, spanDp(1, 95f, 11f), 0.001f)
        assertEquals(168f, spanDp(2, 95f, 11f), 0.001f)
        assertEquals(358f, spanDp(4, 95f, 11f), 0.001f)
        assertEquals(176.5f, spanDp(2, 99.25f, 11f), 0.001f)
    }

    @Test fun spanDpIsNeverNegativeAndZeroWithoutCells() {
        assertEquals(0f, spanDp(0, 95f, 11f), 0f)
        assertEquals(0f, spanDp(-1, 95f, 11f), 0f)
        assertEquals(0f, spanDp(1, 0f, 11f), 0f)
        assertEquals(0f, spanDp(1, 20f, 11f), 0f)
    }

    private fun w(id: Long, wid: Int) = WidgetItem(id, 0, 0, id.toInt(), 1, 1, wid, "p/c")

    @Test fun widgetIdsAreThoseOfTheWidgetItems() {
        val l = HomeLayout(listOf(w(1, 7), AppItem(2, 0, 1, 0, "a/b"), w(3, 9)), 4)
        assertEquals(setOf(7, 9), widgetIds(l))
        assertEquals(emptySet<Int>(), widgetIds(HomeLayout()))
    }

    @Test fun releasedWidgetIdsAreTheRemovedWidgetsIdsNoLongerUsed() {
        val a = w(1, 7)
        val b = w(2, 9)
        val app = AppItem(3, 0, 1, 0, "a/b")
        val old = HomeLayout(listOf(a, b, app), 4)
        val now = old.remove(1).remove(3)
        assertEquals(listOf(7), releasedWidgetIds(removedItems(old, now), now))
        assertEquals(emptyList<Int>(), releasedWidgetIds(listOf(app), now))
        // An id still used by another item (a broken file) is kept; each id given back once.
        val dup = HomeLayout(listOf(w(4, 9)), 5)
        assertEquals(emptyList<Int>(), releasedWidgetIds(listOf(b), dup))
        assertEquals(listOf(7), releasedWidgetIds(listOf(a, w(5, 7)), HomeLayout()))
    }

    @Test fun orphansAreHostIdsNeitherKeptNorPending() {
        assertEquals(listOf(3, 5), orphanWidgetIds(listOf(1, 2, 3, 4, 5, 3), keep = setOf(1, 2), pending = setOf(4)))
        assertEquals(emptyList<Int>(), orphanWidgetIds(emptyList(), setOf(1), emptySet()))
        assertEquals(emptyList<Int>(), orphanWidgetIds(listOf(1, 4), setOf(1), setOf(4)))
    }

    private val slop = 10f

    @Test fun aDragOnAWidgetWaitsWithinTwiceTheSlop() {
        assertEquals(WidgetDrag.Wait, widgetDragStep(5f, slop, childClaimed = false, graced = false))
        assertEquals(WidgetDrag.Wait, widgetDragStep(15f, slop, childClaimed = false, graced = false))
        assertEquals(WidgetDrag.Wait, widgetDragStep(20f, slop, childClaimed = false, graced = true))
    }

    @Test fun aChildThatClaimedPastTheSlopOwnsTheDrag() {
        assertEquals(WidgetDrag.ChildOwns, widgetDragStep(11f, slop, childClaimed = true, graced = false))
        assertEquals(WidgetDrag.ChildOwns, widgetDragStep(50f, slop, childClaimed = true, graced = true))
        // Not before the slop: a claim without movement still allows a long press.
        assertEquals(WidgetDrag.Wait, widgetDragStep(3f, slop, childClaimed = true, graced = false))
    }

    @Test fun pastTwiceTheSlopTheChildGetsOneMoreEventThenTheHomeTakesOver() {
        assertEquals(WidgetDrag.Grace, widgetDragStep(21f, slop, childClaimed = false, graced = false))
        assertEquals(WidgetDrag.Release, widgetDragStep(25f, slop, childClaimed = false, graced = true))
    }
}
