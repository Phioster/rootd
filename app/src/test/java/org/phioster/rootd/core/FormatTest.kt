package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Test

private const val GIB = 1024L * 1024 * 1024

class FormatTest {
    @Test fun ram() { assertEquals("4.1G", ramTile((4.1 * GIB).toLong(), 12 * GIB)); assertEquals("0.0G", ramTile(0, 0)) }
    @Test fun storage() { assertEquals("61%", storageTile(61, 100)); assertEquals("--%", storageTile(5, 0)); assertEquals("100%", storageTile(200, 100)) }
    @Test fun battery() { assertEquals("76%", batteryTile(76, false)); assertEquals("76%+", batteryTile(76, true)); assertEquals("--%", batteryTile(-1, false)) }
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
}
