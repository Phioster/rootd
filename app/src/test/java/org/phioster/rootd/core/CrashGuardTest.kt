package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashGuardTest {
    @Test fun slowCrashNeverBypasses() {
        var s = CrashState()
        repeat(5) { s = afterCrash(s, startedAtMs = 0, crashedAtMs = 60_000) }
        assertEquals(CrashState(0, false), s)
    }
    @Test fun twoQuickCrashesBypass() {
        var s = afterCrash(CrashState(), 0, 3_000); assertEquals(CrashState(1, false), s)
        s = afterCrash(s, 0, 9_999); assertEquals(CrashState(2, true), s)
    }
    @Test fun exactlyAtWindowIsNotQuick() = assertEquals(CrashState(0, false), afterCrash(CrashState(1), 0, 10_000))
    @Test fun healthyRunResetsCounterButNotBypass() {
        assertEquals(CrashState(0, false), afterHealthyRun(CrashState(1, false)))
        assertEquals(CrashState(0, true), afterHealthyRun(CrashState(2, true)))
    }
    @Test fun retryClearsEverything() = assertEquals(CrashState(), afterRetry(CrashState(2, true)))
    @Test fun bypassForwardsOnlyWithFallback() {
        assertEquals(StartDecision.FORWARD_TO_FALLBACK, decideStart(CrashState(2, true), true))
        assertEquals(StartDecision.RUN, decideStart(CrashState(2, true), false))
        assertEquals(StartDecision.RUN, decideStart(CrashState(1, false), true))
    }
    @Test fun clockGoingBackwardsCountsAsQuickNotCrash() = assertEquals(CrashState(1, false), afterCrash(CrashState(), 5_000, 1_000))
    @Test fun fallbackPrefersNothingThenOthersNeverSelf() {
        val self = "org.phioster.rootd"
        assertEquals("com.nothing.launcher" to "L", pickFallback(listOf(self to "M", "x.other" to "O", "com.nothing.launcher" to "L"), self))
        assertEquals("x.other" to "O", pickFallback(listOf(self to "M", "x.other" to "O"), self))
        assertNull(pickFallback(listOf(self to "M"), self))
        assertNull(pickFallback(emptyList(), self))
    }
    @Test fun stubHomesAreRecognised() {
        assertTrue(isStubHome("com.android.settings", "com.android.settings.FallbackHome"))
        assertTrue(isStubHome("com.android.settings", "com.android.settings.Settings"))
        assertTrue(isStubHome("x.oem", "x.oem.FallbackHome"))
        assertFalse(isStubHome("com.nothing.launcher", "com.nothing.launcher.Launcher"))
    }
    @Test fun stubHomesAreNeverPicked() {
        val self = "org.phioster.rootd"
        assertNull(pickFallback(listOf(self to "M", "com.android.settings" to "com.android.settings.FallbackHome"), self))
        assertNull(pickFallback(listOf("x.oem" to "x.oem.FallbackHome"), self))
        assertEquals(
            "x.other" to "O",
            pickFallback(listOf("com.android.settings" to "com.android.settings.FallbackHome", "x.other" to "O"), self),
        )
    }

    // I3: a start right after a crash, or a retry out of the bypass, creates no widget views.
    @Test fun widgetsPauseAfterAQuickCrash() {
        assertTrue(widgetsPausedAtStart(CrashState(1, false), retried = false))
        assertTrue(widgetsPausedAtStart(CrashState(2, true), retried = true))
    }
    @Test fun widgetsPauseOnARetryOutOfTheBypass() {
        // The forwarded process lived past the window: the counter is 0 again, the bypass still set.
        assertTrue(widgetsPausedAtStart(CrashState(0, true), retried = true))
    }
    @Test fun widgetsLoadOnANormalStart() {
        assertFalse(widgetsPausedAtStart(CrashState(), retried = false))
        assertFalse(widgetsPausedAtStart(CrashState(), retried = true))
        // A healthy run reset the counter; a bypass without fallback alone does not pause.
        assertFalse(widgetsPausedAtStart(CrashState(0, true), retried = false))
    }
}
