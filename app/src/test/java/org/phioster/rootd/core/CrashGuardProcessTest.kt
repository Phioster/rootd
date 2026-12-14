package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C1 (0.3.0 final wave): the guard's clock starts at the process's first activity creation, not at process
 * start. A process Android started only for a broadcast (a late Termux answer) never created an activity and
 * does no crash bookkeeping at all.
 */
class CrashGuardProcessTest {
    @Test fun receiverOnlyProcessCountsNoCrash() {
        assertNull(afterCrashInProcess(CrashState(1, false), firstActivityAtMs = null, crashedAtMs = 3_000))
        assertNull(afterCrashInProcess(CrashState(), firstActivityAtMs = null, crashedAtMs = 60_000))
    }

    @Test fun receiverOnlyProcessNeverResetsTheCounter() {
        assertFalse(healthyRunDue(firstActivityAtMs = null, nowMs = 10_000))
        assertFalse(healthyRunDue(firstActivityAtMs = null, nowMs = 600_000))
    }

    @Test fun quickWindowIsMeasuredFromTheFirstActivityNotFromProcessStart() {
        // Process born at 0 for the receiver; Home pressed at 60 s creates the activity; it crashes 3 s later.
        assertEquals(CrashState(1, false), afterCrashInProcess(CrashState(), firstActivityAtMs = 60_000, crashedAtMs = 63_000))
        assertEquals(CrashState(2, true), afterCrashInProcess(CrashState(1, false), 60_000, 69_999))
    }

    @Test fun crashAtOrAfterTheWindowFromTheFirstActivityIsNotQuick() {
        assertEquals(CrashState(0, false), afterCrashInProcess(CrashState(1, false), 60_000, 70_000))
        assertEquals(CrashState(0, true), afterCrashInProcess(CrashState(1, true), 60_000, 120_000))
    }

    @Test fun healthyRunIsDueOnlyAWindowAfterTheFirstActivity() {
        assertFalse(healthyRunDue(firstActivityAtMs = 60_000, nowMs = 69_999))
        assertTrue(healthyRunDue(firstActivityAtMs = 60_000, nowMs = 70_000))
        assertTrue(healthyRunDue(firstActivityAtMs = 0, nowMs = QUICK_CRASH_WINDOW_MS))
    }
}
