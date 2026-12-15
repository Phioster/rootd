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

    // --- fix round 1: the guards must hold at the first press and still at the second release

    private val window = 300L

    /** Drives a [DoubleTapGate] as `detectTapGestures` does: press, release, and for the second tap the double tap. */
    private class Hand(val gate: DoubleTapGate) {
        var now = 1_000L
        fun tap(guardsOk: Boolean) {
            gate.pressed(now, guardsOk)
            now += 60
            gate.released(now, tap = true)
            now += 80
        }
        /** The second tap; [pressFirst]: its onPress body runs before onDoubleTap (else after). */
        fun second(guardsAtPress: Boolean, guardsAtUp: Boolean, pressFirst: Boolean): Boolean {
            val locks: Boolean
            if (pressFirst) {
                gate.pressed(now, guardsAtPress)
                now += 60
                locks = gate.doubleTap(guardsAtUp)
            } else {
                now += 60
                locks = gate.doubleTap(guardsAtUp)
                gate.pressed(now - 60 + 5, guardsAtPress)
            }
            gate.released(now, tap = true)
            now += 80
            return locks
        }
    }

    @Test fun aPlainDoubleTapOnFreeSpaceLocksInEitherCallbackOrder() {
        for (order in listOf(true, false)) {
            val h = Hand(DoubleTapGate(window))
            h.tap(guardsOk = true)
            assertTrue("$order", h.second(guardsAtPress = true, guardsAtUp = true, pressFirst = order))
        }
    }

    @Test fun editModeWithNothingSelectedADoubleTapEndsTheEditModeOnlyNoLock() {
        for (order in listOf(true, false)) {
            val h = Hand(DoubleTapGate(window))
            h.tap(guardsOk = false) // in the edit mode; its release ends the edit mode
            assertFalse("$order", h.second(guardsAtPress = true, guardsAtUp = true, pressFirst = order))
        }
    }

    @Test fun editModeWithASelectionFourQuickTapsNeverLock() {
        for (order in listOf(true, false)) {
            val h = Hand(DoubleTapGate(window))
            h.tap(guardsOk = false) // deselects
            assertFalse(h.second(guardsAtPress = false, guardsAtUp = true, pressFirst = order)) // ends the edit mode
            h.tap(guardsOk = true) // a new gesture, but right after: still counts as the same run of taps
            assertFalse("$order", h.second(guardsAtPress = true, guardsAtUp = true, pressFirst = order))
        }
    }

    @Test fun aGuardThatComesUpBetweenTheTapsStopsTheLock() {
        val h = Hand(DoubleTapGate(window))
        h.tap(guardsOk = true)
        assertFalse(h.second(guardsAtPress = true, guardsAtUp = false, pressFirst = true)) // e.g. a menu opened
        val g = Hand(DoubleTapGate(window))
        g.tap(guardsOk = false) // e.g. the [from dock] panel was open at the first press and closed at its end
        assertFalse(g.second(guardsAtPress = true, guardsAtUp = true, pressFirst = false))
    }

    @Test fun aSecondPressReportedBeforeTheFirstReleaseKeepsTheFirstValue() {
        val gate = DoubleTapGate(window)
        gate.pressed(1_000, guardsOk = false) // in the edit mode
        gate.pressed(1_150, guardsOk = true) // its release was not reported yet; the edit mode has ended
        gate.released(1_100, tap = true)
        assertFalse(gate.doubleTap(guardsOkNow = true))
    }

    @Test fun aCancelledOrLongPressIsNoTapToCountFrom() {
        val gate = DoubleTapGate(window)
        gate.pressed(1_000, guardsOk = false)
        gate.released(1_500, tap = false) // a long press
        gate.pressed(1_600, guardsOk = true) // a new first press
        gate.released(1_660, tap = true)
        gate.pressed(1_740, guardsOk = true)
        assertTrue(gate.doubleTap(guardsOkNow = true))
    }

    @Test fun aLaterDoubleTapAfterAPauseLocksAgain() {
        val h = Hand(DoubleTapGate(window))
        h.tap(guardsOk = false)
        assertFalse(h.second(guardsAtPress = true, guardsAtUp = true, pressFirst = true))
        h.now += 2_000
        h.tap(guardsOk = true)
        assertTrue(h.second(guardsAtPress = true, guardsAtUp = true, pressFirst = true))
    }
}
