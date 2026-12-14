package org.phioster.rootd.crash

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Process
import android.os.SystemClock
import java.io.File
import kotlin.system.exitProcess
import org.phioster.rootd.core.CrashState
import org.phioster.rootd.core.afterCrashInProcess

private const val PREFS = "crash"
private const val KEY_QUICK = "quick_crashes"
private const val KEY_BYPASS = "bypass"
private const val KEY_CRASH_NEXT = "crash_next_start"
private const val KEY_PERMS_ASKED = "all_permissions_asked"
private const val KEY_TERMUX_PERM_ASKED = "termux_permission_asked"
private const val KEY_TERMUX_PERM_DENIED = "termux_permission_denied"
private const val MAX_TRACE_BYTES = 64 * 1024

fun crashPrefs(context: Context): SharedPreferences =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

fun readCrashState(context: Context): CrashState {
    val p = crashPrefs(context)
    return CrashState(p.getInt(KEY_QUICK, 0), p.getBoolean(KEY_BYPASS, false))
}

/** Synchronous on purpose: the crash path kills the process right after. */
fun saveCrashState(context: Context, state: CrashState, clearCrashNext: Boolean = false) {
    crashPrefs(context).edit().apply {
        putInt(KEY_QUICK, state.quickCrashes)
        putBoolean(KEY_BYPASS, state.bypass)
        if (clearCrashNext) remove(KEY_CRASH_NEXT)
    }.commit()
}

fun crashOnNextStartRequested(context: Context): Boolean =
    crashPrefs(context).getBoolean(KEY_CRASH_NEXT, false)

fun clearCrashOnNextStart(context: Context) {
    crashPrefs(context).edit().remove(KEY_CRASH_NEXT).commit()
}

/** Returns true exactly once: the first time it is called it marks all runtime permissions as asked. */
fun markPermissionsAsked(context: Context): Boolean = markOnce(context, KEY_PERMS_ASKED)

/**
 * Like [markPermissionsAsked] for Termux's RUN_COMMAND permission (0.3.0), with its own mark: an install that
 * asked for the others before 0.3.0 still gets this one asked once.
 */
fun markTermuxPermissionAsked(context: Context): Boolean = markOnce(context, KEY_TERMUX_PERM_ASKED)

/** The Termux permission was denied once (either request); with no rationale Android will not ask again. */
fun markTermuxPermissionDenied(context: Context) {
    crashPrefs(context).edit().putBoolean(KEY_TERMUX_PERM_DENIED, true).apply()
}

fun termuxPermissionDeniedBefore(context: Context): Boolean = crashPrefs(context).getBoolean(KEY_TERMUX_PERM_DENIED, false)

private fun markOnce(context: Context, key: String): Boolean {
    val p = crashPrefs(context)
    if (p.getBoolean(key, false)) return false
    p.edit().putBoolean(key, true).apply()
    return true
}

object CrashHandler {
    @Volatile private var app: Application? = null

    /**
     * [inForeground] says whether an activity of ours is on screen or being created; only then is the
     * fallback launcher opened. A crash in the background just records the crash and ends the process,
     * so it never pulls the user out of the app they are using.
     * [firstActivityAtMs]: the process's first activity creation (elapsedRealtime), null while none was created;
     * the quick-crash window is measured from it, and a process without one does no bookkeeping
     * ([afterCrashInProcess]). [cancelPending] withdraws the answers still owed to this process (Termux's
     * result PendingIntents), so none of them starts a fresh process after this one died.
     */
    fun install(app: Application, firstActivityAtMs: () -> Long?, inForeground: () -> Boolean, cancelPending: () -> Unit) {
        this.app = app
        Thread.setDefaultUncaughtExceptionHandler { _, error ->
            runCatching {
                val state = afterCrashInProcess(readCrashState(app), firstActivityAtMs(), SystemClock.elapsedRealtime())
                if (state != null) saveCrashState(app, state)
            }
            runCatching {
                val bytes = error.stackTraceToString().encodeToByteArray()
                File(app.filesDir, "last-crash.txt").writeBytes(bytes.copyOf(minOf(bytes.size, MAX_TRACE_BYTES)))
            }
            runCatching { cancelPending() }
            runCatching { if (inForeground()) launchFallback(app) }
            runCatching { Process.killProcess(Process.myPid()) }
            runCatching { exitProcess(10) }
        }
    }

    internal fun appOrNull(): Application? = app
}

/** Test trigger for the release APK (wired to `:crash` / `:crashloop` in task 7). */
fun triggerCrash(loop: Boolean) {
    if (loop) {
        CrashHandler.appOrNull()?.let { crashPrefs(it).edit().putBoolean(KEY_CRASH_NEXT, true).commit() }
    }
    throw IllegalStateException("manual crash")
}
