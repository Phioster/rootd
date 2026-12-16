package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLayoutTest {
    private val rows5: Rows = { 5 }

    private fun at(l: HomeLayout) = l.items.map { Triple(it.page, it.col, it.row) }

    private fun apps(n: Int, rows: Rows = rows5): HomeLayout =
        (1..n).fold(HomeLayout()) { l, i -> l.addApp("p$i/.M", 0, rows) }

    @Test fun firstFreeOnEmptyLayoutIsOrigin() {
        assertEquals(Triple(0, 0, 0), HomeLayout().firstFree(0, 1, 1, rows5))
    }

    @Test fun firstFreeSkipsOccupiedCellsRowByRow() {
        assertEquals(
            listOf(Triple(0, 0, 0), Triple(0, 1, 0), Triple(0, 2, 0), Triple(0, 3, 0), Triple(0, 0, 1)),
            at(apps(5)),
        )
    }

    @Test fun wideItemNeverCrossesTheRightEdge() {
        val l = HomeLayout(listOf(AppItem(1, 0, 2, 0, "a/.M")), 2).addWidget(7, "x/.W", 3, 1, 0, rows5)
        assertEquals(Triple(0, 0, 1), (l.items.last().let { Triple(it.page, it.col, it.row) }))
    }

    @Test fun fullPageOpensANewPage() {
        val l = apps(5) { 1 }
        assertEquals(Triple(1, 0, 0), at(l).last())
        assertEquals(2, l.pageCount)
    }

    @Test fun spanLargerThanPageRowsGoesNowhereOnThatPage() {
        val rows: Rows = { if (it == 0) 1 else 5 }
        val l = HomeLayout().addWidget(1, "x/.W", 2, 3, 0, rows)
        assertEquals(Triple(1, 0, 0), l.items.single().let { Triple(it.page, it.col, it.row) })
    }

    @Test fun spanThatFitsNowhereIsClamped() {
        val l = HomeLayout().addWidget(1, "x/.W", 6, 9, 0, rows5)
        val w = l.items.single() as WidgetItem
        assertEquals(4 to 5, w.spanX to w.spanY)
        val tiny = HomeLayout().addWidget(1, "x/.W", 2, 3, 0) { 0 }.items.single() as WidgetItem
        assertEquals(2 to 1, tiny.spanX to tiny.spanY)
    }

    @Test fun moveOntoOccupiedCellIsRefused() {
        assertNull(apps(2).move(2, 0, 0, 0, rows5))
    }

    @Test fun moveOutsideGridIsRefused() {
        val l = HomeLayout().addWidget(1, "x/.W", 2, 2, 0, rows5)
        assertNull(l.move(1, 0, 3, 0, rows5))
        assertNull(l.move(1, 0, 0, 4, rows5))
        assertNull(l.move(1, 0, -1, 0, rows5))
        assertNull(l.move(1, 0, 0, -1, rows5))
        assertNull(l.move(1, -1, 0, 0, rows5))
        assertNull(l.move(99, 0, 0, 0, rows5))
    }

    @Test fun moveOntoItselfOverlapIsAllowed() {
        val l = HomeLayout().addWidget(1, "x/.W", 2, 2, 0, rows5)
        val m = l.move(1, 0, 1, 1, rows5)
        assertNotNull(m)
        assertEquals(Triple(0, 1, 1), m!!.items.single().let { Triple(it.page, it.col, it.row) })
    }

    @Test fun moveToPageBeyondLastCreatesIt() {
        val l = apps(2)
        val m = l.move(2, 1, 0, 0, rows5)!!
        assertEquals(2, m.pageCount)
        assertEquals(1, m.items.first { it.id == 2L }.page)
        assertNull(l.move(2, 2, 0, 0, rows5))
    }

    @Test fun movingTheOnlyItemOfALaterLastPageToANewPageIsRefused() {
        // Not on page 0: page 0 always stays, so its only item going to page 1 is a real move.
        assertEquals(2, apps(1).move(1, 1, 0, 0, rows5)?.pageCount)
        val l = apps(4) { 1 }.addApp("z/.M", 0) { 1 }
        assertEquals(1, l.items.last().page)
        assertNull(l.move(5, 2, 0, 0, rows5))
    }

    @Test fun moveOfTheOnlyItemOfAMiddlePageRenumbers() {
        val l = HomeLayout(
            listOf(AppItem(1, 0, 0, 0, "a/.M"), AppItem(2, 1, 0, 0, "b/.M"), AppItem(3, 2, 0, 0, "c/.M")), 4,
        )
        val m = l.move(2, 2, 1, 0, rows5)!!
        assertEquals(2, m.pageCount)
        assertEquals(Triple(1, 1, 0), m.items.first { it.id == 2L }.let { Triple(it.page, it.col, it.row) })
        assertEquals(Triple(1, 0, 0), m.items.first { it.id == 3L }.let { Triple(it.page, it.col, it.row) })
    }

    @Test fun resizeRefusedWhenItWouldOverlapOrLeaveGrid() {
        val l = HomeLayout().addWidget(1, "x/.W", 1, 1, 0, rows5).addApp("a/.M", 0, rows5)
        assertNull(l.resize(1, 0, 0, 2, 1, rows5))
        assertNull(l.resize(1, 3, 0, 2, 1, rows5))
        assertNull(l.resize(1, 0, 4, 1, 2, rows5))
        assertNull(l.resize(2, 1, 0, 1, 1, rows5))
    }

    @Test fun resizeAcceptedOtherwise() {
        val l = HomeLayout().addWidget(1, "x/.W", 1, 1, 0, rows5).addApp("a/.M", 0, rows5)
        val r = l.resize(1, 0, 1, 2, 3, rows5)!!
        val w = r.items.first { it.id == 1L }
        assertEquals(listOf(0, 1, 2, 3), listOf(w.col, w.row, w.spanX, w.spanY))
    }

    @Test fun removeDropsEmptyPagesAndRenumbers() {
        val l = HomeLayout(
            listOf(AppItem(1, 0, 0, 0, "a/.M"), AppItem(2, 1, 0, 0, "b/.M"), AppItem(3, 2, 0, 0, "c/.M")), 4,
        )
        val r = l.remove(2)
        assertEquals(3L, r.items.last().id)
        assertEquals(1, r.items.last().page)
        assertEquals(2, r.pageCount)
        val empty = l.remove(1).remove(2).remove(3)
        assertEquals(1, empty.pageCount)
        val onlyLater = HomeLayout(listOf(AppItem(1, 0, 0, 0, "a/.M"), AppItem(2, 1, 0, 0, "b/.M")), 3).remove(1)
        assertEquals(1, onlyLater.items.single().page)  // page 0 stays, even empty
        assertEquals(2, onlyLater.pageCount)
    }

    @Test fun nextIdNeverGoesBack() {
        val l = apps(3).remove(3).addApp("n/.M", 0, rows5)
        assertEquals(4L, l.items.last().id)
        assertEquals(5L, l.nextId)
    }

    @Test fun prunePackagesRemovesAppsAndWidgetsOfThatPackageOnly() {
        val l = HomeLayout(
            listOf(
                AppItem(1, 0, 0, 0, "a.b/.Main"), AppItem(2, 0, 1, 0, "a.bc/.Main"),
                WidgetItem(3, 0, 0, 1, 2, 1, 5, "a.b/a.b.W"), WidgetItem(4, 0, 2, 1, 2, 1, 6, "a.bc/a.bc.W"),
            ), 5,
        )
        assertEquals(listOf(2L, 4L), l.prunePackages("a.b").items.map { it.id })
    }

    @Test fun pruneAppsKeepsWidgetsAndInstalledApps() {
        val l = HomeLayout(listOf(AppItem(1, 0, 0, 0, "a/.M"), AppItem(2, 1, 0, 0, "b/.M"), WidgetItem(3, 1, 1, 0, 1, 1, 1, "w/.W")), 4)
        val p = l.pruneApps(setOf("b/.M"))
        assertEquals(listOf(2L, 3L), p.items.map { it.id })
        assertEquals(2, p.pageCount)
        assertEquals(1, l.pruneApps(emptySet()).items.single().page)
    }

    @Test fun repairedMovesItemsThatNoLongerFit() {
        val l = HomeLayout(listOf(AppItem(1, 0, 0, 0, "a/.M"), AppItem(2, 0, 1, 4, "b/.M")), 3)
        val r = l.repaired { 3 }
        assertEquals(listOf(1L, 2L), r.items.map { it.id })
        assertEquals(Triple(0, 1, 0), r.items[1].let { Triple(it.page, it.col, it.row) })
        val dup = HomeLayout(listOf(AppItem(1, 0, 0, 0, "a/.M"), AppItem(2, 0, 0, 0, "b/.M")), 3).repaired(rows5)
        assertEquals(Triple(0, 0, 0), at(dup)[0])
        assertEquals(Triple(0, 1, 0), at(dup)[1])
    }

    @Test fun repairedTerminatesWhenNoPageHasRows() {
        val l = HomeLayout(listOf(AppItem(1, 0, 0, 0, "a/.M"), AppItem(2, 0, 0, 0, "b/.M")), 3)
        assertEquals(l, l.repaired { 0 })
        assertEquals(l.items.map { it.id }, l.repaired { -1 }.items.map { it.id })
    }

    @Test fun repairedClampsAndRenumbers() {
        val l = HomeLayout(listOf(AppItem(1, 0, 0, 0, "a/.M"), WidgetItem(2, 3, 0, 0, 2, 9, 1, "w/.W")), 3)
        val r = l.repaired { 4 }
        val w = r.items[1] as WidgetItem
        assertEquals(1, w.page)
        assertEquals(4, w.spanY)
        assertEquals(2, r.pageCount)
    }

    @Test fun repairedKeepsAConsistentLayout() {
        val l = apps(6)
        assertEquals(l, l.repaired(rows5))
    }

    @Test fun decodeDropsBrokenEntriesAndKeepsTheRest() {
        val json = """{"nextId":2,"items":[
            {"type":"app","id":1,"page":0,"col":0,"row":0,"app":"a/.M"},
            {"type":"app","id":2,"page":0,"col":1,"row":0},
            {"type":"app","id":3,"page":"0","col":1,"row":0,"app":"b/.M"},
            {"type":"folder","id":4,"page":0,"col":1,"row":0,"app":"b/.M"},
            {"type":"widget","id":5,"page":0,"col":0,"row":1,"sx":0,"sy":1,"wid":1,"provider":"w/.W"},
            {"type":"app","id":1,"page":0,"col":2,"row":0,"app":"dup/.M"},
            {"type":"app","id":6,"page":-1,"col":0,"row":0,"app":"c/.M"},
            {"type":"app","id":7,"page":0,"col":4,"row":0,"app":"c/.M"},
            {"type":"widget","id":8,"page":0,"col":3,"row":0,"sx":2,"sy":1,"wid":1,"provider":"w/.W"},
            {"type":"app","id":9,"page":0,"col":2,"row":0,"app":""},
            {"type":"widget","id":10,"page":0,"col":0,"row":2,"sx":2,"sy":1,"wid":1,"provider":""},
            "junk", 5,
            {"type":"widget","id":11,"page":0,"col":0,"row":3,"sx":2,"sy":2,"wid":3,"provider":"w/.W"}
        ]}"""
        val l = decodeLayout(json)
        assertEquals(listOf(1L, 11L), l.items.map { it.id })
        assertEquals("a/.M", (l.items[0] as AppItem).appKey)
        assertEquals(12L, l.nextId)
    }

    @Test fun decodeDropsPlacesAndSpansThatOverflowOrExceedTheBounds() {
        val json = """{"nextId":20,"items":[
            {"type":"widget","id":1,"page":0,"col":2147483000,"row":0,"sx":2000,"sy":1,"wid":1,"provider":"w/.W"},
            {"type":"widget","id":2,"page":0,"col":0,"row":2147483000,"sx":1,"sy":2000,"wid":2,"provider":"w/.W"},
            {"type":"widget","id":3,"page":0,"col":-1,"row":0,"sx":1,"sy":1,"wid":3,"provider":"w/.W"},
            {"type":"widget","id":4,"page":0,"col":0,"row":-1,"sx":1,"sy":1,"wid":4,"provider":"w/.W"},
            {"type":"widget","id":5,"page":0,"col":0,"row":0,"sx":-3,"sy":1,"wid":5,"provider":"w/.W"},
            {"type":"widget","id":6,"page":0,"col":0,"row":0,"sx":1,"sy":-3,"wid":6,"provider":"w/.W"},
            {"type":"app","id":7,"page":-2,"col":0,"row":0,"app":"a/.M"},
            {"type":"app","id":8,"page":101,"col":0,"row":0,"app":"a/.M"},
            {"type":"app","id":9,"page":0,"col":0,"row":1001,"app":"a/.M"},
            {"type":"widget","id":10,"page":0,"col":0,"row":0,"sx":1,"sy":101,"wid":10,"provider":"w/.W"},
            {"type":"app","id":11,"page":0,"col":2147483647,"row":0,"app":"a/.M"},
            {"type":"widget","id":12,"page":0,"col":3,"row":1000,"sx":1,"sy":100,"wid":12,"provider":"w/.W"},
            {"type":"app","id":13,"page":100,"col":0,"row":0,"app":"a/.M"}
        ]}"""
        val l = decodeLayout(json)
        assertEquals(listOf(12L, 13L), l.items.map { it.id })
        // At the bounds: kept, and a repair for real rows moves the misfit into the grid.
        val fixed = l.repaired(rows5)
        for (it in fixed.items) assertTrue(fixed.isFree(it.page, it.col, it.row, it.spanX, it.spanY, rows5, ignoreId = it.id))
        assertTrue(fixed.items.all { it.spanY <= 5 && it.row + it.spanY <= 5 })
    }

    @Test fun isFreeRefusesPlacesWhoseSumsWouldOverflow() {
        assertFalse(HomeLayout().isFree(0, 2147483000, 0, 2000, 1, rows5))
        assertFalse(HomeLayout().isFree(0, 0, 2147483000, 1, 2000, rows5))
        assertFalse(HomeLayout().isFree(0, 1, 0, Int.MAX_VALUE, 1, rows5))
        assertTrue(HomeLayout().isFree(0, 3, 4, 1, 1, rows5))
    }

    @Test fun decodeOfNullEmptyOrGarbageIsEmptyLayout() {
        assertEquals(HomeLayout(), decodeLayout(null))
        assertEquals(HomeLayout(), decodeLayout(""))
        assertEquals(HomeLayout(), decodeLayout("not json"))
        assertEquals(HomeLayout(), decodeLayout("[1,2]"))
        assertEquals(HomeLayout(), decodeLayout("""{"items":"x","nextId":"y"}"""))
    }

    @Test fun decodeRenumbersEmptyPages() {
        val l = decodeLayout("""{"items":[{"type":"app","id":1,"page":3,"col":0,"row":0,"app":"a/.M"}]}""")
        assertEquals(1, l.items.single().page)
    }

    @Test fun encodeDecodeRoundTrip() {
        val l = apps(3).addWidget(42, "w.x/w.x.W", 2, 2, 0, rows5).addApp("z/.M", 0, { 1 })
        assertEquals(l, decodeLayout(encodeLayout(l)))
    }

    @Test fun nextIdAfterDecodeIsGreaterThanEveryId() {
        val l = decodeLayout("""{"nextId":1,"items":[{"type":"app","id":9,"page":0,"col":0,"row":0,"app":"a/.M"}]}""")
        assertTrue(l.nextId > 9)
    }

    @Test fun spanForCoversMinimum() {
        assertEquals(1, spanFor(73, 95, 11))
        assertEquals(2, spanFor(74, 95, 11))
        assertEquals(1, spanFor(0, 95, 11))
        assertEquals(2, spanFor(168, 95, 11))
    }

    @Test fun repairedDropsLaterItemsWithADuplicateWidgetId() {
        val l = HomeLayout(
            listOf(
                WidgetItem(1, 0, 0, 0, 2, 2, 7, "a/.W"),
                WidgetItem(2, 0, 2, 0, 2, 2, 7, "a/.W"),
                WidgetItem(3, 0, 0, 2, 1, 1, 8, "b/.W"),
                AppItem(4, 0, 1, 2, "c/.M"),
            ),
            5,
        )
        val r = l.repaired(rows5)
        assertEquals(listOf(1L, 3L, 4L), r.items.map { it.id })
        assertEquals(5L, r.nextId)
    }

    @Test fun uninstalledWidgetIdsNeedNoInfoAndNoPackage() {
        val l = HomeLayout(
            listOf(
                WidgetItem(1, 0, 0, 0, 1, 1, 7, "gone.pkg/.W"), // no info, package gone: pruned
                WidgetItem(2, 0, 1, 0, 1, 1, 8, "off.pkg/.W"), // no info, package still there (disabled, loading)
                WidgetItem(3, 0, 2, 0, 1, 1, 9, "fine.pkg/.W"), // info: shown
                AppItem(4, 0, 3, 0, "gone.pkg/.M"), // apps are for pruneApps
            ),
            5,
        )
        val ids = l.uninstalledWidgetIds(hasInfo = { it == 9 }, isInstalled = { it != "gone.pkg" })
        assertEquals(setOf(7), ids)
    }

    @Test fun pruneWidgetsRemovesThoseIdsAndEmptiedPages() {
        val l = HomeLayout(
            listOf(AppItem(1, 0, 0, 0, "a/.M"), WidgetItem(2, 1, 0, 0, 1, 1, 7, "x/.W"), AppItem(3, 2, 0, 0, "b/.M")),
            4,
        )
        val r = l.pruneWidgets(setOf(7))
        assertEquals(listOf(1L, 3L), r.items.map { it.id })
        assertEquals(listOf(0, 1), r.items.map { it.page })
        assertEquals(l, l.pruneWidgets(emptySet()))
    }

    @Test fun prunePackagesRenumbersThePagesItEmptied() {
        val l = HomeLayout(
            listOf(AppItem(1, 0, 0, 0, "k/.M"), WidgetItem(2, 1, 0, 0, 1, 1, 7, "gone/.W"), AppItem(3, 2, 0, 0, "k/.N")),
            4,
        )
        assertEquals(listOf(0, 1), l.prunePackages("gone").items.map { it.page })
    }

    @Test fun firstFreeStartsAtTheGivenPage() {
        val l = HomeLayout(listOf(AppItem(1, 0, 0, 0, "a/.M"), AppItem(2, 1, 0, 0, "b/.M")), 3)
        assertEquals(Triple(1, 1, 0), l.firstFree(1, 1, 1, rows5))
        assertEquals(Triple(0, 1, 0), l.firstFree(0, 1, 1, rows5))
    }

    @Test fun nothingIsFreeOnAPageWithoutRows() {
        assertTrue(!HomeLayout().isFree(0, 0, 0, 1, 1, { 0 }))
        assertTrue(!HomeLayout().isFree(0, 0, 0, 1, 1, { -1 }))
    }

    @Test fun anEmptyPageZeroWithItemsOnPageOneSurvivesRepairAndDecode() {
        val l = HomeLayout(listOf(WidgetItem(1, 0, 0, 0, 2, 2, 7, "x/.W")), 2).move(1, 1, 0, 0, rows5)!!
        assertEquals(listOf(1), l.items.map { it.page })
        assertEquals(l, l.repaired(rows5))
        assertEquals(l, decodeLayout(encodeLayout(l)))
        // Moved back, page 1 is empty again and goes.
        assertEquals(1, l.move(1, 0, 0, 0, rows5)?.pageCount)
    }

    // Final fix wave, I1: an item that fits never moves; only misfits go to free cells.
    @Test fun repairedNeverMovesAValidItemForAnEarlierMisfit() {
        val l = HomeLayout(listOf(AppItem(1, 0, 0, 6, "a/.M"), AppItem(2, 0, 0, 0, "b/.M")), 3)
        val r = l.repaired { 6 }
        assertEquals(listOf(1L, 2L), r.items.map { it.id })
        assertEquals(Triple(0, 0, 0), r.items.first { it.id == 2L }.let { Triple(it.page, it.col, it.row) })
        assertEquals(Triple(0, 1, 0), r.items.first { it.id == 1L }.let { Triple(it.page, it.col, it.row) })
    }

    @Test fun repairedKeepsEveryFittingItemBeforePlacingMisfits() {
        // The misfit widget (row 4, 2 high, 4 rows) must not take the cells of the apps listed after it.
        val l = HomeLayout(
            listOf(
                WidgetItem(1, 0, 0, 3, 2, 2, 7, "w/.W"),
                AppItem(2, 0, 0, 0, "a/.M"), AppItem(3, 0, 1, 0, "b/.M"), AppItem(4, 0, 2, 0, "c/.M"),
            ),
            5,
        )
        val r = l.repaired { 4 }
        assertEquals(listOf(Triple(0, 0, 0), Triple(0, 1, 0), Triple(0, 2, 0)), at(r).drop(1))
        assertEquals(Triple(0, 0, 1), at(r)[0])
    }

    @Test fun rowsGrowingBackAfterAnUnwrittenShrinkShowTheOriginalLayout() {
        val stored = HomeLayout(
            listOf(AppItem(1, 0, 0, 0, "a/.M"), WidgetItem(2, 0, 0, 4, 3, 2, 7, "w/.W"), AppItem(3, 0, 3, 5, "b/.M")),
            4,
        )
        val shrunk = stored.repaired { 5 }
        assertTrue(shrunk != stored)
        // Only the view was repaired; the stored layout with its rows back is shown unchanged.
        assertEquals(stored, stored.repaired { 6 })
    }

    @Test fun editedAppliesTheChangeToTheRepairedView() {
        val stored = HomeLayout(listOf(AppItem(1, 0, 0, 5, "a/.M"), AppItem(2, 0, 0, 0, "b/.M")), 3)
        val rows: Rows = { 5 }
        assertEquals(stored.repaired(rows).remove(2), stored.edited(rows) { it.remove(2) })
        assertEquals(Triple(0, 1, 0), stored.edited(rows) { it.remove(2) }.items.single().let { Triple(it.page, it.col, it.row) })
    }

    @Test fun editedThatChangesNothingKeepsTheStoredLayout() {
        val stored = HomeLayout(listOf(AppItem(1, 0, 0, 5, "a/.M"), AppItem(2, 0, 0, 0, "b/.M")), 3)
        assertEquals(stored, stored.edited({ 5 }) { it })
        assertEquals(stored, stored.edited({ 5 }) { it.move(2, 0, 9, 9, { 5 }) ?: it })
    }

    @Test fun editedWithoutRowsChangesTheStoredLayoutAsIs() {
        val stored = HomeLayout(listOf(AppItem(1, 0, 0, 5, "a/.M")), 2)
        assertEquals(stored.addApp("b/.M", 0, rows5), stored.edited(null) { it.addApp("b/.M", 0, rows5) })
    }

    // I2: what counts as a layout file at all.
    @Test fun aUsableLayoutDocumentIsAJsonObject() {
        assertTrue(isLayoutDocument("{}"))
        assertTrue(isLayoutDocument("""{"items":"x","nextId":"y"}"""))
        assertTrue(isLayoutDocument(encodeLayout(apps(2))))
        assertTrue(!isLayoutDocument(""))
        assertTrue(!isLayoutDocument("   \n"))
        assertTrue(!isLayoutDocument("not json"))
        assertTrue(!isLayoutDocument("[1,2]"))
        assertTrue(!isLayoutDocument(encodeLayout(apps(2)).dropLast(3)))
    }
}
