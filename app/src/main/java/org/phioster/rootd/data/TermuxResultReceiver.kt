package org.phioster.rootd.data

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import org.phioster.rootd.core.ResultTable
import org.phioster.rootd.core.TermuxOutcome
import org.phioster.rootd.core.termuxResultId

/** Process-wide: the runs waiting for Termux's answer, and this process's token in their result URIs. */
internal object TermuxResults {
    val token: String = UUID.randomUUID().toString().replace("-", "")
    val table = ResultTable<TermuxOutcome>()

    /** The result `PendingIntent`s handed to Termux and not yet answered or given up, by request number. */
    val pending = ConcurrentHashMap<Int, PendingIntent>()

    /**
     * Called by the crash handler: withdraws every result still owed to this process, so Termux's answer cannot
     * start a fresh RootD process for the receiver after this one died (C1). Never throws.
     */
    fun cancelPending() {
        for (p in pending.values) runCatching { p.cancel() }
        pending.clear()
    }
}

/**
 * Receives Termux's answer to a background run through the `PendingIntent` that [TermuxBridge.run] passed.
 * Not exported: only that `PendingIntent` (sent by Termux in RootD's name) reaches it. An answer whose run is
 * no longer waiting — timed out, or made by a process that has died since (other token) — is dropped.
 * Touches nothing of [org.phioster.rootd.RootdApp], so a late answer that starts a fresh process does no work.
 */
class TermuxResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = termuxResultId(intent.dataString, TermuxResults.token) ?: return
        val outcome = try {
            val result = intent.getBundleExtra(RESULT_BUNDLE)
            if (result == null) {
                TermuxOutcome(exitCode = null, err = null, errmsg = "termux sent no result", stdout = null, timedOut = false)
            } else {
                TermuxOutcome(
                    exitCode = if (result.containsKey(RESULT_EXIT_CODE)) result.getInt(RESULT_EXIT_CODE) else null,
                    err = if (result.containsKey(RESULT_ERR)) result.getInt(RESULT_ERR) else null,
                    errmsg = result.getString(RESULT_ERRMSG),
                    stdout = result.getString(RESULT_STDOUT),
                    timedOut = false,
                )
            }
        } catch (e: Exception) {
            Log.w("TermuxResult", "unreadable termux result", e)
            TermuxOutcome(exitCode = null, err = null, errmsg = "unreadable termux result", stdout = null, timedOut = false)
        }
        try {
            TermuxResults.table.complete(id, outcome)
        } catch (e: Exception) {
            Log.w("TermuxResult", "result delivery failed", e)
        }
    }

    private companion object {
        // TermuxConstants.TERMUX_APP.TERMUX_SERVICE.EXTRA_PLUGIN_RESULT_BUNDLE and its keys.
        const val RESULT_BUNDLE = "result"
        const val RESULT_STDOUT = "stdout"
        const val RESULT_EXIT_CODE = "exitCode"
        const val RESULT_ERR = "err"
        const val RESULT_ERRMSG = "errmsg"
    }
}
