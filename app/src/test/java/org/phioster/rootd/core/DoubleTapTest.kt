package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner request: a double tap on free space of a home page locks the phone. */
class DoubleTapTest {
    @Test fun offDoesNothingWhateverTheService() {
        assertEquals(DoubleTapAction.NONE, doubleTapAction(enabled = false, serviceConnected = false))
        assertEquals(DoubleTapAction.NONE, doubleTapAction(enabled = false, serviceConnected = true))
    }

    @Test fun onLocksWhenTheServiceIsConnectedElseOpensTheAccessibilitySettings() {
        assertEquals(DoubleTapAction.LOCK, doubleTapAction(enabled = true, serviceConnected = true))
        assertEquals(DoubleTapAction.OPEN_ACCESS_SETTINGS, doubleTapAction(enabled = true, serviceConnected = false))
    }

    @Test fun theSettingIsOnByDefaultAndInFilesWithoutIt() {
        assertTrue(RootdSettings().doubleTapLocks)
        assertTrue(decodeSettings("""{"paletteId":"amber"}""").doubleTapLocks)
        assertTrue(decodeSettings("""{"doubleTapLocks":"yes"}""").doubleTapLocks)
    }

    @Test fun theSettingSurvivesARoundTrip() {
        val off = RootdSettings(doubleTapLocks = false)
        assertFalse(decodeSettings(encodeSettings(off)).doubleTapLocks)
        assertEquals(off, decodeSettings(encodeSettings(off)))
        assertTrue(decodeSettings(encodeSettings(RootdSettings())).doubleTapLocks)
    }
}
