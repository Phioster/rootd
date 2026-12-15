package org.phioster.rootd

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.util.Log
import android.view.accessibility.AccessibilityEvent

/**
 * RootD's accessibility service, used only on the owner's request: the double tap on free space of a home page and
 * `:lock` lock the phone ([lock], `GLOBAL_ACTION_LOCK_SCREEN`), which keeps fingerprint and face unlock working
 * (unlike `DevicePolicyManager.lockNow`); `:shot` asks Android for its own screenshot ([screenshot]; Android takes
 * and stores it, RootD never sees it: `takeScreenshot()` is never called) and `:power` opens the power menu
 * ([powerMenu]). It asks for nothing (no window content, no gestures, no keys, no events: the
 * event mask is cleared at connection) and holds no state; RootD never depends on it (safe start and the crash
 * fallback do not touch it).
 */
class LockService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        runCatching { serviceInfo = serviceInfo.apply { eventTypes = 0 } }
        connected = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        if (connected === this) connected = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (connected === this) connected = null
        super.onDestroy()
    }

    companion object {
        @Volatile private var connected: LockService? = null

        /** The owner has switched the service on and Android has connected it in this process. */
        val isConnected: Boolean get() = connected != null

        /** Locks the phone and turns the display off; false when the service is not there or the call failed. Never throws. */
        fun lock(): Boolean = try {
            connected?.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) ?: false
        } catch (t: Throwable) {
            Log.w("LockService", "lock failed: $t")
            false
        }

        /** Android's own screenshot (`GLOBAL_ACTION_TAKE_SCREENSHOT`); false when not connected or failed. Never throws. */
        fun screenshot(): Boolean = try {
            connected?.performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) ?: false
        } catch (t: Throwable) {
            Log.w("LockService", "screenshot failed: $t")
            false
        }

        /** Android's power menu (`GLOBAL_ACTION_POWER_DIALOG`); false when not connected or failed. Never throws. */
        fun powerMenu(): Boolean = try {
            connected?.performGlobalAction(GLOBAL_ACTION_POWER_DIALOG) ?: false
        } catch (t: Throwable) {
            Log.w("LockService", "power menu failed: $t")
            false
        }
    }
}
