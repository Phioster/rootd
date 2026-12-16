package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pure decisions behind a `tap to restore` cell (Task 6): which provider a tap adds, where it lands, its fallback name. */
class RestoreCellTest {
    private fun w(id: Long, wid: Int, provider: String = "a.b/.W", page: Int = 0, col: Int = 0, row: Int = 0, sx: Int = 1, sy: Int = 1) =
        WidgetItem(id, page, col, row, sx, sy, wid, provider)

    private fun layout(vararg items: GridItem) = HomeLayout(items.toList(), 100)
    private val all: (String) -> Boolean = { true }

    @Test fun restoreTargetIsTheProviderOfAPlaceholder() {
        assertEquals("a.b/.W", restoreTarget(w(1, -1), all))
    }

    @Test fun restoreTargetRefusesARealWidget() {
        assertNull(restoreTarget(w(1, 7), all))
    }

    @Test fun restoreTargetRefusesAMalformedProvider() {
        assertNull(restoreTarget(w(1, -1, provider = "nothing"), all))
        assertNull(restoreTarget(w(1, -1, provider = "a.b/"), all))
        assertNull(restoreTarget(w(1, -1, provider = "bad pkg/.W"), all))
    }

    @Test fun restoreTargetRefusesAProviderNoLongerOffered() {
        // The app of the widget is gone (or no longer offers it): `widget not added`, the cell stays for `remove`.
        assertNull(restoreTarget(w(1, -1, provider = "gone.pkg/.W")) { it != "gone.pkg/.W" })
    }

    @Test fun restoredAtKeepsPlaceAndSpanAndTellsThePage() {
        val l = layout(w(3, 8), w(4, -2, page = 2, col = 1, row = 3, sx = 2, sy = 3))
        val r = l.restoredAt(4, 61)!!
        assertEquals(2, r.page)
        val item = r.layout.items.first { it.id == 4L } as WidgetItem
        assertEquals(61, item.widgetId)
        assertEquals(2, item.page); assertEquals(1, item.col); assertEquals(3, item.row)
        assertEquals(2, item.spanX); assertEquals(3, item.spanY)
        assertEquals(l.items.size, r.layout.items.size)
        assertEquals(l.items.first { it.id == 3L }, r.layout.items.first { it.id == 3L })
    }

    @Test fun restoredAtRefusesWhenTheCellWentOrMovedOn() {
        val l = layout(w(4, -1), w(5, 8, row = 2))
        assertNull(l.restoredAt(99, 61))                 // removed meanwhile
        assertNull(l.boundAt(4, 61)!!.restoredAt(4, 62)) // already restored by another flow
        assertNull(l.restoredAt(4, 8))                   // id already on the home screen
        assertNull(l.restoredAt(4, 0))
        assertNull(l.restoredAt(4, -5))
    }

    @Test fun restoredAtRefusesACellOfAnotherProvider() {
        // A backup restore replaced the layout while the flow ran: the same item id is another widget now.
        val l = layout(w(4, -1, provider = "x.y/.Other"))
        assertNull(l.restoredAt(4, 61) { it == "a.b/.W" })
        assertEquals(61, (l.restoredAt(4, 61) { it == "x.y/.Other" }!!.layout.items.single() as WidgetItem).widgetId)
    }

    @Test fun stillAwaitingOnlyForTheSameWaitingCell() {
        val cell = w(4, -1)
        val l = layout(cell, w(5, 8, row = 2))
        assertTrue(l.stillAwaiting(cell))
        // A quick second tap: the first one bound the cell silently, it was not drawn again yet.
        assertFalse(l.boundAt(4, 61)!!.stillAwaiting(cell))
        assertFalse(layout(w(5, 8, row = 2)).stillAwaiting(cell))                   // removed meanwhile
        assertFalse(layout(w(4, -1, provider = "x.y/.Other")).stillAwaiting(cell))  // layout replaced
        assertTrue(layout(w(4, -3, col = 2)).stillAwaiting(cell))                   // moved, still waiting
    }

    @Test fun fallbackLabelIsThePackagesLastSegment() {
        assertEquals("clock", restoreFallbackLabel("com.example.clock/.Widget"))
        assertEquals("clock", restoreFallbackLabel("clock/.Widget"))
        assertEquals("clock", restoreFallbackLabel("com.example.clock"))
        assertEquals("", restoreFallbackLabel(""))
        assertEquals("ab", restoreFallbackLabel("x.a\u202Eb/.W"))
    }
}
