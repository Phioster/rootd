package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetSpanTest {
    // This phone: cell 95 dp, inset 11 dp; spanFor needs min + 22 dp, in whole cells of 95 dp.

    @Test fun defaultSpanOfTheOwnersWidgets() {
        // 219 + 22 = 241 -> 3 cells; 40 + 22 = 62 -> 1 cell.
        assertEquals(CellSpan(3, 1), defaultSpan(219, 40, 0, 0, 95, 11, 7))
        // 160 + 22 = 182 -> 2; 110 + 22 = 132 -> 2.
        assertEquals(CellSpan(2, 2), defaultSpan(160, 110, 0, 0, 95, 11, 7))
        assertEquals(CellSpan(1, 1), defaultSpan(40, 40, 0, 0, 95, 11, 7))
    }

    @Test fun defaultSpanOfNoMinimumIsOneCell() {
        assertEquals(CellSpan(1, 1), defaultSpan(0, 0, 0, 0, 95, 11, 7))
    }

    @Test fun defaultSpanIsClampedToFourColumnsAndThePagesRows() {
        // 5 cells wide: 450 + 22 = 472 -> 5 -> 4; 700 + 22 = 722 -> 8 rows -> 7.
        assertEquals(5, spanFor(450, 95, 11))
        assertEquals(CellSpan(4, 7), defaultSpan(450, 700, 0, 0, 95, 11, 7))
        // A page without rows still gives a span of at least 1.
        assertEquals(CellSpan(1, 1), defaultSpan(40, 300, 0, 0, 95, 11, 0))
    }

    @Test fun defaultSpanPrefersTheTargetCellsPerAxis() {
        assertEquals(CellSpan(2, 3), defaultSpan(219, 40, 2, 3, 95, 11, 7))
        assertEquals(CellSpan(2, 1), defaultSpan(219, 40, 2, 0, 95, 11, 7))
        assertEquals(CellSpan(3, 2), defaultSpan(219, 40, 0, 2, 95, 11, 7))
        // Target cells are clamped like any span.
        assertEquals(CellSpan(4, 5), defaultSpan(0, 0, 6, 9, 95, 11, 5))
    }

    @Test fun spanRangeFromTheResizeMinimum() {
        assertEquals(1..4, spanRange(40, 219, 0, 95, 11, 4))
        assertEquals(2..4, spanRange(160, 40, 0, 95, 11, 4))
    }

    @Test fun spanRangeFallsBackToTheMinimumSize() {
        assertEquals(3..4, spanRange(0, 219, 0, 95, 11, 4))
        assertEquals(1..7, spanRange(0, 0, 0, 95, 11, 7))
    }

    @Test fun spanRangeMaximumIsTheLargestSpanShownWithinIt() {
        // A span shows span * 95 - 22 dp: 2 cells = 168 dp, 3 cells = 263 dp.
        assertEquals(1..2, spanRange(40, 40, 168, 95, 11, 4))
        assertEquals(1..2, spanRange(40, 40, 262, 95, 11, 7))
        assertEquals(1..3, spanRange(40, 40, 263, 95, 11, 7))
        assertEquals(1..4, spanRange(40, 40, 2000, 95, 11, 4))
    }

    @Test fun spanRangeNeverEmpty() {
        // Maximum below the minimum: the minimum wins.
        assertEquals(3..3, spanRange(219, 0, 100, 95, 11, 4))
        // Minimum beyond the grid: the grid wins.
        assertEquals(4..4, spanRange(450, 0, 0, 95, 11, 4))
        assertEquals(1..1, spanRange(40, 0, 0, 95, 11, 0))
    }

    private val all = 1..4

    @Test fun rightAndBottomHandlesMoveOnlyTheirEdge() {
        val s = SpanRect(0, 1, 2, 2)
        assertEquals(SpanRect(0, 1, 3, 2), resizedRect(s, ResizeEdge.Right, 1, all, 6))
        assertEquals(SpanRect(0, 1, 1, 2), resizedRect(s, ResizeEdge.Right, -1, all, 6))
        assertEquals(SpanRect(0, 1, 2, 4), resizedRect(s, ResizeEdge.Bottom, 2, 1..6, 6))
    }

    @Test fun leftAndTopHandlesKeepTheOppositeEdge() {
        val s = SpanRect(1, 2, 2, 2)
        assertEquals(SpanRect(0, 2, 3, 2), resizedRect(s, ResizeEdge.Left, -1, all, 6))
        assertEquals(SpanRect(2, 2, 1, 2), resizedRect(s, ResizeEdge.Left, 1, all, 6))
        assertEquals(SpanRect(1, 0, 2, 4), resizedRect(s, ResizeEdge.Top, -2, 1..6, 6))
        assertEquals(SpanRect(1, 3, 2, 1), resizedRect(s, ResizeEdge.Top, 1, 1..6, 6))
    }

    @Test fun resizeStopsAtTheGridEdges() {
        val s = SpanRect(1, 1, 2, 2)
        assertEquals(SpanRect(1, 1, 3, 2), resizedRect(s, ResizeEdge.Right, 5, all, 6))
        assertEquals(SpanRect(0, 1, 3, 2), resizedRect(s, ResizeEdge.Left, -5, all, 6))
        assertEquals(SpanRect(1, 0, 2, 3), resizedRect(s, ResizeEdge.Top, -5, 1..9, 6))
        assertEquals(SpanRect(1, 1, 2, 5), resizedRect(s, ResizeEdge.Bottom, 9, 1..9, 6))
    }

    @Test fun resizeStaysInTheWidgetsRange() {
        val s = SpanRect(0, 0, 3, 2)
        assertEquals(SpanRect(0, 0, 2, 2), resizedRect(s, ResizeEdge.Right, -3, 2..4, 6))
        assertEquals(SpanRect(1, 0, 2, 2), resizedRect(s, ResizeEdge.Left, 3, 2..3, 6))
        assertEquals(SpanRect(0, 0, 3, 3), resizedRect(s, ResizeEdge.Bottom, 4, 1..3, 6))
    }

    @Test fun theCurrentSpanStaysReachableOutsideTheRange() {
        // Placed at 1 wide although the widget now asks for 2..4: no move keeps it, a grow goes into range.
        val s = SpanRect(0, 0, 1, 1)
        assertEquals(s, resizedRect(s, ResizeEdge.Right, 0, 2..4, 6))
        assertEquals(s, resizedRect(s, ResizeEdge.Right, -1, 2..4, 6))
        assertEquals(SpanRect(0, 0, 2, 1), resizedRect(s, ResizeEdge.Right, 1, 2..4, 6))
        // A range beyond the grid's room: no grow.
        val r = SpanRect(2, 0, 2, 1)
        assertEquals(r, resizedRect(r, ResizeEdge.Right, 1, 3..4, 6))
    }

    @Test fun widgetSectionsSortedByAppThenWidgetLabel() {
        fun c(pkg: String, app: String, label: String) = WidgetChoice(pkg, app, label, "$pkg/$label", 0, 0, 0, 0)
        val sections = widgetSections(
            listOf(
                c("b.pkg", "sanctumd", "shortcut"),
                c("a.pkg", "Clock", "world"),
                c("b.pkg", "sanctumd", "Downloads"),
                c("a.pkg", "Clock", "alarm"),
                c("c.pkg", "calendar", "agenda"),
            )
        )
        assertEquals(listOf("calendar", "Clock", "sanctumd"), sections.map { it.appLabel })
        assertEquals(listOf("alarm", "world"), sections[1].choices.map { it.label })
        assertEquals(listOf("Downloads", "shortcut"), sections[2].choices.map { it.label })
    }

    @Test fun widgetSectionsKeepAppsWithTheSameLabelApart() {
        val sections = widgetSections(
            listOf(
                WidgetChoice("x.two", "notes", "b", "x.two/b", 0, 0, 0, 0),
                WidgetChoice("x.one", "notes", "a", "x.one/a", 0, 0, 0, 0),
            )
        )
        assertEquals(listOf("x.one", "x.two"), sections.map { it.packageName })
    }
}
