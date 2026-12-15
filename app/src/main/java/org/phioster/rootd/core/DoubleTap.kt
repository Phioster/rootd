package org.phioster.rootd.core

/** What a double tap on free space of a home page does. */
enum class DoubleTapAction { NONE, LOCK, OPEN_ACCESS_SETTINGS }

/**
 * The double tap on free space of a home page (owner's request, 2026-12-15): nothing with the setting
 * `double tap locks` off; the lock (through RootD's accessibility service, so fingerprint and face unlock keep
 * working) when that service is connected; else Android's accessibility settings, where the owner switches it on
 * once.
 */
fun doubleTapAction(enabled: Boolean, serviceConnected: Boolean): DoubleTapAction = when {
    !enabled -> DoubleTapAction.NONE
    serviceConnected -> DoubleTapAction.LOCK
    else -> DoubleTapAction.OPEN_ACCESS_SETTINGS
}

/**
 * Whether a double tap may lock: every guard (no overlay, no home menu, not the edit mode, no `[from dock]` panel,
 * news closed) held at its FIRST press and still holds at the second release ([doubleTap]). A tap can change the
 * guards itself (in the edit mode a tap ends it), so the second release alone is not enough.
 *
 * Fed from the tap detector: [pressed] at the start of every press, [released] when it ended ([tap]: as a tap, not
 * a long press or a cancel). A press that starts within [windowMs] after the last tap's release, or while the
 * previous press has not reported its end yet, may be the second press of a double tap and keeps the value of the
 * first; only a press after a pause records anew. So it does not matter whether the second press's [pressed] runs
 * before or after [doubleTap]. [doubleTap] clears the value: further quick taps right after one never lock until
 * there is a pause. Main thread only.
 */
class DoubleTapGate(private val windowMs: Long) {
    private var lastTapUpMs: Long? = null
    private var pressing = false
    private var firstOk = false

    fun pressed(nowMs: Long, guardsOk: Boolean) {
        val up = lastTapUpMs
        val maybeSecond = pressing || (up != null && nowMs >= up && nowMs - up <= windowMs)
        if (!maybeSecond) firstOk = guardsOk
        pressing = true
    }

    fun released(nowMs: Long, tap: Boolean) {
        pressing = false
        if (tap) lastTapUpMs = nowMs
    }

    /** The double tap ended: true when it may lock (the guards held at the first press and hold [guardsOkNow]). */
    fun doubleTap(guardsOkNow: Boolean): Boolean = (firstOk && guardsOkNow).also { firstOk = false }
}
