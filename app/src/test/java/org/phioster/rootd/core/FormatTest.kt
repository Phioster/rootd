package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        assertEquals(listOf("time", "date", "weather", "battery", "ram", "storage", "claude"), TileId.values().map { tileLabel(it) })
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

    /** Clock, date, weather and claude have no unit: one span, the text itself, the size as before (pinned). */
    @Test fun tilesWithoutUnitRenderAsBefore() {
        for (s in listOf("09:05", "mon 14.12", "12° cloudy", "-12° drizzle", "1 wait", "idle", "?", "setup", "")) {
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
}
