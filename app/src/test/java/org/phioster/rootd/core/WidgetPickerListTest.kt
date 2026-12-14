package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetPickerListTest {
    private fun c(pkg: String, app: String, label: String) = WidgetChoice(pkg, app, label, "$pkg/$label", 0, 0, 0, 0)

    private val sections = widgetSections(
        listOf(
            c("s.pkg", "sanctumd", "shortcut"),
            c("k.pkg", "Clock", "world"),
            c("s.pkg", "sanctumd", "Downloads"),
            c("k.pkg", "Clock", "alarm"),
            c("s.pkg", "sanctumd", "battery"),
            c("w.pkg", "weather", "now"),
            c("n.two", "notes", "b"),
            c("n.one", "notes", "a"),
            c("a.pkg", "Agenda", "Day"),
        )
    )

    @Test fun oneRowPerAppSortedByLabelCaseIgnoredSameLabelsApart() {
        assertEquals(
            listOf("Agenda", "Clock", "notes", "notes", "sanctumd", "weather"),
            sections.map { it.appLabel },
        )
        assertEquals(listOf("n.one", "n.two"), sections.filter { it.appLabel == "notes" }.map { it.packageName })
    }

    @Test fun widgetsOfAnAppSortedByLabelCaseIgnored() {
        assertEquals(listOf("battery", "Downloads", "shortcut"), sections[4].choices.map { it.label })
    }

    @Test fun countsAndTheSingleWidget() {
        assertEquals(listOf(1, 2, 1, 1, 3, 1), sections.map { it.count })
        assertEquals("now", sections[5].single?.label)
        assertNull(sections[4].single)
        assertEquals("1 widget", widgetCountLabel(1))
        assertEquals("3 widgets", widgetCountLabel(3))
    }

    @Test fun atMostOneAppOpen() {
        assertEquals("k.pkg", toggledSection(null, "k.pkg"))
        assertEquals("s.pkg", toggledSection("k.pkg", "s.pkg"))
        assertNull(toggledSection("k.pkg", "k.pkg"))
    }
}
