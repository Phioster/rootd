package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GridFillTest {
    @Test fun rowsFillTheFreeHeightExactly() {
        assertEquals(GridFill(8, 93.25f), gridFill(746f, 95f)) // the owner's widget page
        assertEquals(GridFill(7, 95f), gridFill(665f, 95f))
        assertEquals(GridFill(7, 100f), gridFill(700f, 95f))
    }

    @Test fun tooLittleRoomGivesNoRow() {
        assertEquals(0, gridFill(50f, 95f).rows)
        assertEquals(0, gridFill(-10f, 95f).rows)
        assertEquals(0, gridFill(300f, 0f).rows)
    }

    @Test fun sixtyPercentOfACellMakesOneRow() {
        val f = gridFill(60f, 95f)
        assertEquals(1, f.rows)
        assertEquals(60f, f.cellHeight, 0.001f)
    }

    @Test fun rowsTimesCellHeightIsTheFreeHeight() {
        for (h in listOf(600f, 640f, 746f, 812.5f)) {
            val f = gridFill(h, 95f)
            assertEquals(h, f.rows * f.cellHeight, 0.01f)
        }
    }

    @Test fun cellAtUsesWidthForXAndHeightForY() {
        // 95 wide, 93.25 high: y 186 is still row 1 (ends at 186.5), 187 is row 2; x 189 is column 1.
        assertEquals(Cell(1, 1), cellAt(189f, 186f, 95f, 93.25f, 8))
        assertEquals(Cell(1, 2), cellAt(189f, 187f, 95f, 93.25f, 8))
        assertEquals(Cell(3, 7), cellAt(379f, 745f, 95f, 93.25f, 8))
        assertNull(cellAt(10f, 746.5f, 95f, 93.25f, 8))
    }

    @Test fun dropCellUsesWidthForXAndHeightForY() {
        // A 2×3 widget dropped with its corner at (100, 150): nearest column 1, nearest row 150/93.25 ≈ 1.6 → 2.
        assertEquals(Cell(1, 2), dropCell(100f, 150f, 95f, 93.25f, 2, 3, 8))
        // Clamped so that the span stays inside the 8 rows.
        assertEquals(Cell(0, 5), dropCell(0f, 700f, 95f, 93.25f, 2, 3, 8))
        assertNull(dropCell(0f, 0f, 95f, 93.25f, 1, 9, 8))
    }

    @Test fun defaultSpanUsesCellHeightForRows() {
        // 2×2 min size 160×170 dp: with 95 dp square cells 170 + 22 needs 3 rows; with 100 dp high cells 2.
        assertEquals(CellSpan(2, 3), defaultSpan(160, 170, 0, 0, 95, 95, 11, 8))
        assertEquals(CellSpan(2, 2), defaultSpan(160, 170, 0, 0, 95, 100, 11, 8))
    }
}
