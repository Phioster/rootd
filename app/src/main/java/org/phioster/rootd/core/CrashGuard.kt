package org.phioster.rootd.core

const val QUICK_CRASH_WINDOW_MS = 10_000L   // a crash within 10 s of start counts as "quick"
const val LOOP_THRESHOLD = 2                // this many quick crashes in a row = crash loop
const val NOTHING_LAUNCHER = "com.nothing.launcher"

data class CrashState(val quickCrashes: Int = 0, val bypass: Boolean = false)

enum class StartDecision { RUN, FORWARD_TO_FALLBACK }

/** A clock that went backwards gives a negative uptime, which counts as quick. */
fun afterCrash(state: CrashState, startedAtMs: Long, crashedAtMs: Long): CrashState {
    if (crashedAtMs - startedAtMs >= QUICK_CRASH_WINDOW_MS) return state.copy(quickCrashes = 0)
    val quick = state.quickCrashes + 1
    return CrashState(quick, state.bypass || quick >= LOOP_THRESHOLD)
}

fun afterHealthyRun(state: CrashState): CrashState = state.copy(quickCrashes = 0)

fun afterRetry(state: CrashState): CrashState = CrashState()

fun decideStart(state: CrashState, fallbackAvailable: Boolean): StartDecision =
    if (state.bypass && fallbackAvailable) StartDecision.FORWARD_TO_FALLBACK else StartDecision.RUN

/** Picks the launcher to fall back to: the Nothing launcher, else the first one that isn't us. */
fun pickFallback(homeActivities: List<Pair<String, String>>, self: String): Pair<String, String>? =
    homeActivities.firstOrNull { it.first == NOTHING_LAUNCHER }
        ?: homeActivities.firstOrNull { it.first != self }
