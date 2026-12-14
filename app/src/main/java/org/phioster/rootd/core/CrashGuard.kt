package org.phioster.rootd.core

const val QUICK_CRASH_WINDOW_MS = 10_000L   // a crash within 10 s of start counts as "quick"
const val LOOP_THRESHOLD = 2                // this many quick crashes in a row = crash loop
const val NOTHING_LAUNCHER = "com.nothing.launcher"
private const val SETTINGS_PACKAGE = "com.android.settings"

data class CrashState(val quickCrashes: Int = 0, val bypass: Boolean = false)

enum class StartDecision { RUN, FORWARD_TO_FALLBACK }

/** A clock that went backwards gives a negative uptime, which counts as quick. */
fun afterCrash(state: CrashState, startedAtMs: Long, crashedAtMs: Long): CrashState {
    if (crashedAtMs - startedAtMs >= QUICK_CRASH_WINDOW_MS) return state.copy(quickCrashes = 0)
    val quick = state.quickCrashes + 1
    return CrashState(quick, state.bypass || quick >= LOOP_THRESHOLD)
}

fun afterHealthyRun(state: CrashState): CrashState = state.copy(quickCrashes = 0)

/**
 * The guard's clock in a process: it starts at the process's first activity creation ([firstActivityAtMs]),
 * not at process start. A process that never created an activity (Android started it only for a broadcast,
 * e.g. Termux's late answer) gives null: no bookkeeping at all. Otherwise as [afterCrash].
 */
fun afterCrashInProcess(state: CrashState, firstActivityAtMs: Long?, crashedAtMs: Long): CrashState? =
    firstActivityAtMs?.let { afterCrash(state, it, crashedAtMs) }

/** The healthy-run reset ([afterHealthyRun]) is due only [QUICK_CRASH_WINDOW_MS] after the first activity creation. */
fun healthyRunDue(firstActivityAtMs: Long?, nowMs: Long): Boolean =
    firstActivityAtMs != null && nowMs - firstActivityAtMs >= QUICK_CRASH_WINDOW_MS

fun afterRetry(state: CrashState): CrashState = CrashState()

fun decideStart(state: CrashState, fallbackAvailable: Boolean): StartDecision =
    if (state.bypass && fallbackAvailable) StartDecision.FORWARD_TO_FALLBACK else StartDecision.RUN

/**
 * Home activities that are no launcher: the Settings `FallbackHome` (shown while the device is locked
 * after boot) finishes itself right away, so forwarding there would loop straight back to us.
 */
fun isStubHome(packageName: String, className: String): Boolean =
    packageName == SETTINGS_PACKAGE || className.endsWith("FallbackHome")

/** Picks the launcher to fall back to: the Nothing launcher, else the first one that isn't us; never a stub. */
fun pickFallback(homeActivities: List<Pair<String, String>>, self: String): Pair<String, String>? {
    val usable = homeActivities.filterNot { (pkg, cls) -> isStubHome(pkg, cls) }
    return usable.firstOrNull { it.first == NOTHING_LAUNCHER }
        ?: usable.firstOrNull { it.first != self }
}

/**
 * Safe start: whether this start creates no widget views (every widget cell shows `widget paused` until the
 * owner taps `[load widgets]`). [before] is the crash state as this start found it, before a retry cleared
 * it; [retried] = this start is the owner's retry (the notification's `[retry rootd]` or the RootD icon).
 * Paused right after a quick crash, and on a retry out of the bypass (by then a healthy run of the forwarding
 * process may have reset the counter). A clean run past [QUICK_CRASH_WINDOW_MS] ([afterHealthyRun]) makes
 * the next start normal again.
 */
fun widgetsPausedAtStart(before: CrashState, retried: Boolean): Boolean =
    before.quickCrashes > 0 || (retried && before.bypass)
