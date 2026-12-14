package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GridDragTest {
    private val cell = 100f

    @Test fun cellAtFindsTheCellUnderAPoint() {
        assertEquals(Cell(0, 0), cellAt(0f, 0f, cell, 5))
        assertEquals(Cell(2, 3), cellAt(250f, 399f, cell, 5))
        assertEquals(Cell(3, 4), cellAt(399f, 499f, cell, 5))
    }

    @Test fun cellAtOutsideTheGridIsNull() {
        assertNull(cellAt(-1f, 10f, cell, 5))
        assertNull(cellAt(10f, -1f, cell, 5))
        assertNull(cellAt(400f, 10f, cell, 5)) // right of the 4th column
        assertNull(cellAt(10f, 500f, cell, 5)) // below the last row
        assertNull(cellAt(10f, 10f, 0f, 5))
        assertNull(cellAt(10f, 10f, cell, 0))
    }

    @Test fun dropCellSnapsTheTopLeftToTheNearestCell() {
        assertEquals(Cell(0, 0), dropCell(0f, 0f, cell, 1, 1, 5))
        assertEquals(Cell(1, 2), dropCell(149f, 151f, cell, 1, 1, 5))
        assertEquals(Cell(2, 2), dropCell(151f, 249f, cell, 1, 1, 5))
    }

    @Test fun dropCellIsClampedSoTheSpanStaysInTheGrid() {
        assertEquals(Cell(0, 0), dropCell(-300f, -300f, cell, 1, 1, 5))
        assertEquals(Cell(3, 4), dropCell(900f, 900f, cell, 1, 1, 5))
        assertEquals(Cell(2, 2), dropCell(390f, 390f, cell, 2, 3, 5)) // 2x3 at most at col 2, row 2
    }

    @Test fun dropCellIsNullWhenTheSpanDoesNotFitAtAll() {
        assertNull(dropCell(0f, 0f, cell, 1, 3, 2))
        assertNull(dropCell(0f, 0f, cell, 5, 1, 5))
        assertNull(dropCell(0f, 0f, 0f, 1, 1, 5))
    }

    @Test fun itemAtFindsAnItemByAnyOfItsCells() {
        val w = WidgetItem(2, 1, 1, 1, 2, 2, 7, "x/.W")
        val l = HomeLayout(listOf(AppItem(1, 0, 0, 0, "a/.M"), w), 3)
        assertEquals(1L, l.itemAt(0, 0, 0)?.id)
        assertEquals(w, l.itemAt(1, 2, 2))
        assertNull(l.itemAt(1, 0, 0))
        assertNull(l.itemAt(0, 1, 1)) // the widget is on page 1
    }

    @Test fun aNewPageIsOfferedUnlessTheItemIsAloneOnTheLastPage() {
        val l = HomeLayout(listOf(AppItem(1, 0, 0, 0, "a/.M"), AppItem(2, 1, 0, 0, "b/.M")), 3)
        assertTrue(l.canOpenPageWith(1))
        assertFalse(l.canOpenPageWith(2))
        val two = l.copy(items = l.items + AppItem(3, 1, 1, 0, "c/.M"))
        assertTrue(two.canOpenPageWith(2))
        assertFalse(l.canOpenPageWith(99))
        // Agrees with move: where it is offered, move to page == pageCount is accepted.
        assertEquals(3, l.move(1, 2, 0, 0) { 5 }?.pageCount) // page 0 always stays
        assertNull(l.move(2, 2, 0, 0) { 5 })
    }

    @Test fun edgeSideIsWithinTheEdgeDistance() {
        assertEquals(-1, edgeSide(0f, 1000f, 60f))
        assertEquals(-1, edgeSide(59f, 1000f, 60f))
        assertEquals(0, edgeSide(60f, 1000f, 60f))
        assertEquals(0, edgeSide(500f, 1000f, 60f))
        assertEquals(0, edgeSide(940f, 1000f, 60f))
        assertEquals(1, edgeSide(941f, 1000f, 60f))
        assertEquals(1, edgeSide(1200f, 1000f, 60f))
        assertEquals(0, edgeSide(10f, 0f, 60f)) // width not known yet
    }

    @Test fun edgeTargetIsTheNeighbourPageWithinBounds() {
        assertEquals(1, edgeTarget(-1, 2, 3))
        assertEquals(3, edgeTarget(1, 2, 3))
        assertNull(edgeTarget(-1, 0, 3))
        assertNull(edgeTarget(1, 3, 3))
        assertNull(edgeTarget(0, 1, 3))
    }

    @Test fun removedItemsAreTheOnesWhoseIdIsGone() {
        val a = AppItem(1, 0, 0, 0, "a/.M")
        val b = AppItem(2, 0, 1, 0, "b/.M")
        val old = HomeLayout(listOf(a, b), 3)
        assertEquals(listOf(b), removedItems(old, old.remove(2)))
        assertEquals(emptyList<GridItem>(), removedItems(old, old.move(2, 0, 2, 0) { 5 }!!))
        assertEquals(listOf(a, b), removedItems(old, HomeLayout()))
    }

    @Test fun aDropIsAcceptedOnAFreeSpanOfAnExistingPage() {
        val l = HomeLayout(listOf(AppItem(1, 0, 0, 0, "a/.M"), AppItem(2, 0, 1, 0, "b/.M")), 3)
        assertTrue(l.acceptsDrop(1, 0, 2, 0) { 5 })
        assertTrue(l.acceptsDrop(1, 0, 0, 0) { 5 }) // its own cell
        assertFalse(l.acceptsDrop(1, 0, 1, 0) { 5 }) // taken by b
        assertFalse(l.acceptsDrop(1, 0, 0, 5) { 5 }) // below the last row
        assertFalse(l.acceptsDrop(99, 0, 2, 0) { 5 }) // unknown item
    }

    @Test fun aDropOnTheExtraPageOnlyWhereANewPageIsOffered() {
        val l = HomeLayout(listOf(AppItem(1, 0, 0, 0, "a/.M"), AppItem(2, 1, 0, 0, "b/.M")), 3)
        assertTrue(l.acceptsDrop(1, 2, 0, 0) { 5 })
        assertFalse(l.acceptsDrop(2, 2, 0, 0) { 5 }) // alone on the last page
        assertFalse(l.acceptsDrop(1, 3, 0, 0) { 5 }) // more than one beyond the last
        assertFalse(l.acceptsDrop(1, -1, 0, 0) { 5 })
    }

    @Test fun acceptsDropAgreesWithMove() {
        val l = HomeLayout(
            listOf(AppItem(1, 0, 0, 0, "a/.M"), WidgetItem(2, 0, 1, 0, 2, 2, 7, "x/.W"), AppItem(3, 1, 3, 2, "c/.M")), 4,
        )
        val rows: Rows = { if (it == 0) 3 else 4 }
        for (id in listOf(1L, 2L, 3L)) for (page in -1..3) for (col in -1..4) for (row in -1..4) {
            assertEquals("$id $page $col $row", l.move(id, page, col, row, rows) != null, l.acceptsDrop(id, page, col, row, rows))
        }
    }

    @Test fun theOnlyItemOnPageZeroMayOpenPageOne() {
        val l = HomeLayout(listOf(WidgetItem(1, 0, 0, 0, 2, 2, 7, "x/.W")), 2)
        assertTrue(l.canOpenPageWith(1))
        assertTrue(l.acceptsDrop(1, 1, 0, 0) { 5 })
        val moved = l.move(1, 1, 0, 0) { 5 }
        assertEquals(2, moved?.pageCount)
        assertEquals(1, moved?.items?.single()?.page)
        assertEquals(0, moved!!.itemsOn(0).size) // page 0 stays, empty
        // From there it is alone on the last page after page 0: no further new page.
        assertFalse(moved.canOpenPageWith(1))
        assertNull(moved.move(1, 2, 0, 0) { 5 })
    }

    @Test fun acceptsDropAgreesWithMoveForALoneItemOnPageZero() {
        val rows: Rows = { if (it == 0) 3 else 4 }
        val layouts = listOf(
            HomeLayout(listOf(AppItem(1, 0, 1, 1, "a/.M")), 2),
            HomeLayout(listOf(WidgetItem(1, 0, 0, 0, 4, 2, 7, "x/.W")), 2),
            HomeLayout(listOf(AppItem(1, 1, 0, 0, "a/.M")), 2), // empty page 0, alone on page 1
        )
        for (l in layouts) for (page in -1..3) for (col in -1..4) for (row in -1..4) {
            assertEquals("$l $page $col $row", l.move(1, page, col, row, rows) != null, l.acceptsDrop(1, page, col, row, rows))
        }
    }
}
