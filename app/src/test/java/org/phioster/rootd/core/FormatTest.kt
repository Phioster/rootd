package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Test

private const val GIB = 1024L * 1024 * 1024

class FormatTest {
    @Test fun ram() { assertEquals("RAM 4.1G", ramTile((4.1 * GIB).toLong(), 12 * GIB)); assertEquals("RAM 0.0G", ramTile(0, 0)) }
    @Test fun storage() { assertEquals("SD 61%", storageTile(61, 100)); assertEquals("SD --%", storageTile(5, 0)); assertEquals("SD 100%", storageTile(200, 100)) }
    @Test fun battery() { assertEquals("BAT 76%", batteryTile(76, false)); assertEquals("BAT 76%+", batteryTile(76, true)); assertEquals("BAT --%", batteryTile(-1, false)) }
    @Test fun clockAndDate() { assertEquals("09:05", clockTile(9, 5)); assertEquals("mon 14.12.", dateTile(1, 14, 12)); assertEquals("sun 03.01.", dateTile(7, 3, 1)) }
}
