package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsTest {
    @Test fun roundTrip() {
        val s = RootdSettings("tron", listOf("a/A", "b/B"), setOf("c/C"), listOf(TileId.RAM, TileId.CLOCK), 0.5f, false)
        assertEquals(s, decodeSettings(encodeSettings(s)))
    }

    @Test fun garbageGivesDefaults() {
        for (t in listOf(null, "", "   ", "{", "[1,2]", "null", "{\"dock\":")) assertEquals(RootdSettings(), decodeSettings(t))
    }

    @Test fun wrongTypesFallBackPerField() {
        val s = decodeSettings("""{"paletteId":"amber","dock":"oops","tileAlpha":"x","drawerIcons":7,"tiles":["RAM","NOPE"]}""")
        assertEquals("amber", s.paletteId); assertEquals(emptyList<String>(), s.dock)
        assertEquals(0.72f, s.tileAlpha); assertEquals(true, s.drawerIcons); assertEquals(listOf(TileId.RAM), s.tiles)
    }

    @Test fun clampsAndDedupes() {
        val s = decodeSettings("""{"tileAlpha":9,"dock":["a","a","b","c","d","e","f"]}""")
        assertEquals(1f, s.tileAlpha); assertEquals(listOf("a", "b", "c", "d", "e"), s.dock)
    }

    @Test fun pruneDropsUninstalledDockAndHidden() {
        val s = RootdSettings(dock = listOf("a", "gone", "b"), hidden = setOf("gone", "b")).withDockPruned(setOf("a", "b"))
        assertEquals(listOf("a", "b"), s.dock); assertEquals(setOf("b"), s.hidden)
    }

    @Test fun toggleDockAddsRemovesAndStopsAtFive() {
        var s = RootdSettings().toggleDock("a"); assertEquals(listOf("a"), s.dock)
        s = s.toggleDock("a"); assertEquals(emptyList<String>(), s.dock)
        s = RootdSettings(dock = listOf("1", "2", "3", "4", "5")).toggleDock("6"); assertEquals(5, s.dock.size)
    }
}
