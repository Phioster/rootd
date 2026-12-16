package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val GIB = 1024L * 1024 * 1024
private const val GB = 1_000_000_000L

class FormatTest {
    // 0.4.1: battery, ram and storage carry a unit, drawn small and dim after the value.
    @Test fun ram() {
        assertEquals(TileText("4.1", "gb", spoken = "4.1 gigabytes free"), ramTile((4.1 * GIB).toLong(), 12 * GIB))
        assertEquals(TileText("0.0", "gb", spoken = "0.0 gigabytes free"), ramTile(0, 0))
    }

    @Test fun storageIsFreeDecimalGigabytes() {
        val t = 256 * GB
        assertEquals(TileText("133", "gb", spoken = "133 gigabytes free"), storageTile(133 * GB + 999_999_999, t))
        assertEquals("10", storageTile(10 * GB, t).value)
        assertEquals("9.9", storageTile(10 * GB - 1, t).value)       // rounded down, never up to 10
        assertEquals("9.4", storageTile(9_499_999_999, t).value)
        assertEquals("0.1", storageTile(100_000_000, t).value)
        assertEquals("0", storageTile(99_999_999, t).value)
        assertEquals("0", storageTile(0, t).value)
        assertEquals("1024", storageTile(1024 * GB, 2048 * GB).value)
        assertEquals("256", storageTile(300 * GB, t).value)            // never more free than there is
        assertEquals(TileText("--", "gb", spoken = "storage unknown"), storageTile(5, 0))
        assertEquals(TileText("--", "gb", spoken = "storage unknown"), storageTile(-1, t))
        assertEquals(TileText("--", "gb", spoken = "storage unknown"), storageTile(5, -3))
    }

    @Test fun battery() {
        assertEquals(TileText("76", "%", spoken = "76 percent"), batteryTile(76, false))
        assertEquals(TileText("76", "%", "+", spoken = "76 percent, charging"), batteryTile(76, true))
        assertEquals(TileText("--", "%", spoken = "battery unknown"), batteryTile(-1, false))
        assertEquals(TileText("100", "%", "+", spoken = "100 percent, charging"), batteryTile(100, true))
    }

    @Test fun clockAndDate() { assertEquals("09:05", clockTile(9, 5)); assertEquals("mon 14.12", dateTile(1, 14, 12)); assertEquals("sun 03.01", dateTile(7, 3, 1)) }
    @Test fun tileLabels() {
        assertEquals(listOf("time", "date", "weather", "battery", "ram", "storage", "glenn"), TileId.values().map { tileLabel(it) })
    }

    @Test fun tileValueSizeShrinksLongValues() {
        assertEquals(18, tileValueSp("13:35"))
        assertEquals(18, tileValueSp("mon 14.12"))     // 9 characters still fit at full size
        assertEquals(15, tileValueSp("12° cloudy"))    // 10
        assertEquals(15, tileValueSp("-10° storm"))    // 10
        assertEquals(15, tileValueSp("12° drizzle"))   // 11
        assertEquals(13, tileValueSp("-12° drizzle"))  // 12
        assertEquals(13, tileValueSp("x".repeat(40)))
        assertEquals(18, tileValueSp(""))
    }

    @Test fun glennTileFullWordsKeepTheirSize() {
        assertEquals("9 waiting", claudeTileText(0, null, true, 9))
        assertEquals(9, claudeTileText(0, null, true, 9).length)
        assertEquals(18, tileValueSp("9 waiting"))
        assertEquals(15, tileValueSp("10 waiting"))
    }

    /** Clock, date, weather and claude have no unit: one span, the text itself, the size as before (pinned). */
    @Test fun tilesWithoutUnitRenderAsBefore() {
        for (s in listOf("09:05", "mon 14.12", "12° cloudy", "-12° drizzle", "1 waiting", "idle", "?", "setup", "")) {
            val t = TileText(s)
            assertFalse(t.hasUnit)
            assertEquals(listOf(TileSpan(s, TileSpanStyle.VALUE)), tileSpans(t))
            assertEquals(tileValueSp(s), tileValueSp(t))
            assertEquals(s, t.spoken)
        }
    }

    @Test fun spansOfTilesWithUnits() {
        assertEquals(
            listOf(TileSpan("37", TileSpanStyle.VALUE), TileSpan(" ", TileSpanStyle.UNIT_MONO), TileSpan("%", TileSpanStyle.UNIT_SANS)),
            tileSpans(batteryTile(37, false)),
        )
        assertEquals(
            listOf(
                TileSpan("37", TileSpanStyle.VALUE), TileSpan(" ", TileSpanStyle.UNIT_MONO),
                TileSpan("%", TileSpanStyle.UNIT_SANS), TileSpan(" +", TileSpanStyle.UNIT_MONO),
            ),
            tileSpans(batteryTile(37, true)),
        )
        assertEquals(listOf(TileSpan("133", TileSpanStyle.VALUE), TileSpan(" gb", TileSpanStyle.UNIT_MONO)), tileSpans(storageTile(133 * GB, 256 * GB)))
        assertTrue(batteryTile(37, false).hasUnit)
    }

    /** The longest realistic values keep the full size (9 characters fit a tile at 18 sp). */
    @Test fun longestValuesKeepFullSize() {
        assertEquals("100 % +", batteryTile(100, true).plain)
        assertEquals(18, tileValueSp(batteryTile(100, true)))
        assertEquals(18, tileValueSp(storageTile(1024 * GB, 2048 * GB)))
        assertEquals(18, tileValueSp(ramTile(64 * GIB, 64 * GIB)))
        assertEquals(10.8f, tileUnitSp(18), 0.001f)
        assertEquals(9f, tileUnitSp(15), 0.001f)
    }

    // --- 0.5.0 Task 7: target tiles and the prompt's lines after [tile] and [name]

    private fun lnk(uri: String = "https://bahn.de/x", name: String = "fahrplan") =
        Target(TargetKind.LINK, name = name, label = "bahn.de", uri = uri)
    private fun chat(name: String = "") =
        Target(TargetKind.SHORTCUT, name = name, label = "Mama", pkg = "com.whatsapp", shortcutId = "m1", source = "whatsapp", word = "chat")

    @Test fun drawnTilesSkipsATargetTileWithoutItsTarget() {
        val l = lnk()
        val s = RootdSettings().toggleTargetTile(l)
        assertEquals(s.tiles, drawnTiles(s))
        val gone = s.copy(targets = emptyList())
        assertEquals(RootdSettings().tiles, drawnTiles(gone))
        assertEquals(RootdSettings().tiles, drawnTiles(RootdSettings()))
    }

    @Test fun tileLines() {
        val c = chat()
        val before = RootdSettings()
        val on = before.toggleTargetTile(c)
        assertEquals("tile: Mama" to true, tileToggleLine(before, on, c))
        val named = before.nameTarget(c, "mama")
        assertEquals("tile: mama" to true, tileToggleLine(named, named.toggleTargetTile(c), c))
        assertEquals("tile removed: Mama" to true, tileToggleLine(on, on.toggleTargetTile(c), c))
        var full = RootdSettings()
        for (i in 0 until 6) full = full.toggleTargetTile(lnk("https://a.b/$i"))
        assertEquals("tiles full (6)" to false, tileToggleLine(full, full.toggleTargetTile(c), c))
        var list = RootdSettings()
        for (i in 0 until 100) list = list.addTarget(lnk("https://a.b/$i"))
        assertEquals("list is full (100)" to false, tileToggleLine(list, list.toggleTargetTile(c), c))
    }

    @Test fun nameLines() {
        val c = chat()
        val none = RootdSettings()
        val named = none.nameTarget(c, " mama ")
        assertEquals("named: mama" to true, nameLine(none, named, c, " mama "))
        assertEquals("name removed" to true, nameLine(named, named.nameTarget(c, ""), c, ""))
        assertNull(nameLine(none, none.nameTarget(c, "  "), c, "  ")) // nothing was named, nothing to say
        val l = lnk()
        val withLink = none.addTarget(l)
        assertNull(nameLine(withLink, withLink.nameTarget(l, ""), l, "")) // a link keeps its name
        assertEquals("named: zug" to true, nameLine(withLink, withLink.nameTarget(l, "zug"), l, "zug"))
        var list = RootdSettings()
        for (i in 0 until 100) list = list.addTarget(lnk("https://a.b/$i"))
        assertEquals("list is full (100)" to false, nameLine(list, list.nameTarget(c, "mama"), c, "mama"))
    }
}
