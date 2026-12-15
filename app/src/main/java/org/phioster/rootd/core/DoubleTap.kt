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
