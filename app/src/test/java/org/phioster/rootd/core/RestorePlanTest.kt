package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RestorePlanTest {
    private fun w(id: Long, wid: Int, provider: String = "a.b/.W", page: Int = 0, col: Int = 0, row: Int = 0, sx: Int = 1, sy: Int = 1) =
        WidgetItem(id, page, col, row, sx, sy, wid, provider)

    private fun app(id: Long, key: String, page: Int = 0, col: Int = 0, row: Int = 0) = AppItem(id, page, col, row, key)
    private fun layout(vararg items: GridItem) = HomeLayout(items.toList(), 100)
    private val all: (String) -> Boolean = { true }
    private val live: (Int, String) -> Boolean = { _, _ -> true }

    @Test fun keepsWidgetStillOnHome() {
        val state = layout(app(9, "a/.A"), w(1, 7, page = 1, col = 2, sx = 2, sy = 2))
        val current = layout(w(5, 7, page = 0))
        val plan = widgetRestorePlan(state, current, all, live)
        assertEquals(mapOf(1L to WidgetStep.Keep), plan)
        val body = restoredBody(StateBody(RootdSettings(), state), plan, emptyMap(), null)
        val item = body.layout.items.filterIsInstance<WidgetItem>().single()
        assertEquals(7, item.widgetId)
        assertEquals(1, item.page); assertEquals(2, item.col); assertEquals(2, item.spanX); assertEquals(2, item.spanY)
    }

    @Test fun sameIdOtherProviderIsRebound() {
        val plan = widgetRestorePlan(layout(w(1, 7)), layout(w(5, 7, provider = "x.y/.Z")), all, live)
        assertEquals(WidgetStep.Rebind, plan[1L])
    }

    @Test fun deletedWidgetIsRebound() {
        assertEquals(WidgetStep.Rebind, widgetRestorePlan(layout(w(1, 7)), HomeLayout(), all, live)[1L])
    }

    @Test fun uninstalledAppDrops() {
        val plan = widgetRestorePlan(layout(w(1, 7)), HomeLayout(), { it != "a.b" }, live)
        assertEquals(WidgetStep.Drop, plan[1L])
    }

    @Test fun badProvidersDrop() {
        for (p in listOf("", "nopkg", "a b/.W", "/x", "a.b/")) {
            assertEquals(p, WidgetStep.Drop, widgetRestorePlan(layout(w(1, 7, provider = p)), HomeLayout(), all, live)[1L])
        }
        assertEquals("a.b", providerPackage("a.b/.W"))
        assertNull(providerPackage("a.b/"))
    }

    @Test fun negativeIdIsNeverKept() {
        val plan = widgetRestorePlan(layout(w(1, -1)), layout(w(1, -1)), all, live)
        assertEquals(WidgetStep.Rebind, plan[1L])
    }

    @Test fun oneIdTwiceKeepsOnlyTheFirst() {
        val plan = widgetRestorePlan(layout(w(1, 7), w(2, 7, row = 1)), layout(w(5, 7)), all, live)
        assertEquals(WidgetStep.Keep, plan[1L])
        assertEquals(WidgetStep.Rebind, plan[2L])
    }

    @Test fun deadIdInTheLayoutIsRebound() {
        // On the home screen as `widget unavailable` (the service lost it): bound anew, not kept dead.
        var asked = emptyList<Pair<Int, String>>()
        val plan = widgetRestorePlan(layout(w(1, 7)), layout(w(5, 7)), all) { id, p -> asked = asked + (id to p); false }
        assertEquals(WidgetStep.Rebind, plan[1L])
        assertEquals(listOf(7 to "a.b/.W"), asked)
    }

    @Test fun aliveIsAskedOnlyForKeepCandidates() {
        val plan = widgetRestorePlan(layout(w(1, 7), w(2, 8, row = 1)), layout(w(5, 7)), all) { id, _ ->
            assertEquals(7, id); true
        }
        assertEquals(WidgetStep.Keep, plan[1L])
        assertEquals(WidgetStep.Rebind, plan[2L])
    }

    @Test fun appItemsHaveNoEntry() {
        val plan = widgetRestorePlan(layout(app(1, "a/.A"), w(2, 7, row = 1)), HomeLayout(), all, live)
        assertEquals(setOf(2L), plan.keys)
    }

    @Test fun boundIdIsUsedAtTheStatesPlace() {
        val state = layout(app(9, "a/.A"), w(1, 7, page = 1, col = 1, sx = 3, sy = 2))
        val body = restoredBody(StateBody(RootdSettings(), state), mapOf(1L to WidgetStep.Rebind), mapOf(1L to 31), null)
        val item = body.layout.items.filterIsInstance<WidgetItem>().single()
        assertEquals(31, item.widgetId)
        assertEquals(1, item.page); assertEquals(1, item.col); assertEquals(3, item.spanX); assertEquals(2, item.spanY)
    }

    @Test fun unboundGetPlaceholdersInItemOrder() {
        val state = layout(w(1, 7), w(2, 8, row = 1))
        val plan = mapOf(1L to WidgetStep.Rebind, 2L to WidgetStep.Rebind)
        val body = restoredBody(StateBody(RootdSettings(), state), plan, emptyMap(), null)
        assertEquals(listOf(-1, -2), body.layout.items.map { (it as WidgetItem).widgetId })
        assertTrue(body.layout.items.all { (it as WidgetItem).awaitingRestore })
    }

    @Test fun droppingTheOnlyItemOfAPageCompacts() {
        val state = layout(app(1, "a/.A"), w(2, 7, page = 1))
        val body = restoredBody(StateBody(RootdSettings(), state), mapOf(2L to WidgetStep.Drop), emptyMap(), null)
        assertEquals(1, body.layout.pageCount)
        assertEquals(1, body.layout.items.size)
    }

    @Test fun installedKeysPruneAppsDockAndHidden() {
        val settings = RootdSettings(dock = listOf("a/.A", "b/.B"), hidden = setOf("b/.B", "a/.A"))
        val state = layout(app(1, "a/.A"), app(2, "b/.B", col = 1))
        val body = restoredBody(StateBody(settings, state), emptyMap(), emptyMap(), setOf("a/.A"))
        assertEquals(listOf("a/.A"), body.layout.items.map { (it as AppItem).appKey })
        assertEquals(listOf("a/.A"), body.settings.dock)
        assertEquals(setOf("a/.A"), body.settings.hidden)
        assertEquals(settings.copy(dock = listOf("a/.A"), hidden = setOf("a/.A")), body.settings)
    }

    @Test fun nullInstalledKeysPruneNothingAndSettingsStay() {
        val settings = RootdSettings(paletteId = "amber", dock = listOf("b/.B"), hidden = setOf("c/.C"))
        val state = layout(app(1, "b/.B"))
        val body = restoredBody(StateBody(settings, state), emptyMap(), emptyMap(), null)
        assertEquals(settings, body.settings)
        assertEquals(state, body.layout)
    }

    @Test fun replacedWidgetsAreTheOldOnesNoLongerUsed() {
        val old = layout(w(1, 7), w(2, 9, row = 1), w(3, -1, row = 2))
        val next = layout(w(1, 7), w(4, -2, row = 1))
        assertEquals(listOf(9), replacedWidgets(old, next).map { it.widgetId })
        assertEquals(emptyList<WidgetItem>(), replacedWidgets(old, old))
    }

    @Test fun placeholdersAreNoWidgetIds() {
        val l = layout(w(1, 7), w(2, -1, row = 1))
        assertEquals(setOf(7), widgetIds(l))
        assertEquals(emptyList<Int>(), releasedWidgetIds(listOf(w(2, -1)), HomeLayout()))
        assertEquals(listOf(7), releasedWidgetIds(listOf(w(1, 7), w(2, -1)), HomeLayout()))
    }

    @Test fun repairedKeepsTwoPlaceholders() {
        val l = layout(w(1, -1), w(2, -2, row = 1))
        val r = l.repaired { 4 }
        assertEquals(2, r.items.size)
    }

    @Test fun uninstalledWidgetIdsDropsAPlaceholderOfAMissingPackage() {
        val l = layout(w(1, -1, provider = "gone.pkg/.W"), w(2, -2, provider = "here.pkg/.W", row = 1))
        val ids = l.uninstalledWidgetIds({ false }, { it == "here.pkg" })
        assertEquals(setOf(-1), ids)
        assertEquals(listOf(-2), l.pruneWidgets(ids).items.map { (it as WidgetItem).widgetId })
    }

    @Test fun boundAtFillsAnAwaitingItem() {
        val l = layout(w(4, -1, page = 1, col = 1, row = 2, sx = 2, sy = 2), w(5, 8, row = 3))
        val b = l.boundAt(4, 55)!!
        val item = b.items.first { it.id == 4L } as WidgetItem
        assertEquals(55, item.widgetId)
        assertEquals(1, item.page); assertEquals(1, item.col); assertEquals(2, item.row)
        assertEquals(2, item.spanX); assertEquals(2, item.spanY)
        assertFalse(item.awaitingRestore)
    }

    @Test fun boundAtRefusesWhatIsNotPossible() {
        val l = layout(w(4, -1), w(5, 8, row = 3))
        assertNull(l.boundAt(5, 55))
        assertNull(l.boundAt(99, 55))
        assertNull(l.boundAt(4, 8))
        assertNull(l.boundAt(4, 0))
        assertNull(l.boundAt(4, -3))
    }
}
