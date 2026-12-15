package org.phioster.rootd.data

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import org.phioster.rootd.core.TermuxOutcome
import org.phioster.rootd.core.termuxResultUri

/**
 * Runs `rootd-claude` through Termux's `RUN_COMMAND` service. Every call into Termux is wrapped: a service
 * that cannot be started (no permission, Termux missing, RootD in the background on Android 12+) becomes an
 * outcome or `false`, never an exception. [scope] is the app scope; the bridge itself keeps no work running.
 */
class TermuxBridge(context: Context, @Suppress("unused") private val scope: CoroutineScope) {
    private val app = context.applicationContext

    val installed: Boolean get() = isInstalled(app)
    val permissionGranted: Boolean
        get() = app.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    /**
     * Never throws. Background runs return the outcome or timedOut=true after [timeoutMs]. [script] is the
     * executable Termux runs (an absolute path); `rootd-claude` unless another is named.
     */
    suspend fun run(args: List<String>, timeoutMs: Long = 8_000, script: String = SCRIPT): TermuxOutcome {
        val answer = CompletableDeferred<TermuxOutcome>()
        val id = TermuxResults.table.add { answer.complete(it) }
        var pending: PendingIntent? = null
        try {
            pending = PendingIntent.getBroadcast(
                app, id,
                Intent(app, TermuxResultReceiver::class.java).setData(Uri.parse(termuxResultUri(TermuxResults.token, id))),
                PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_MUTABLE, // Termux fills in the result
            )
            TermuxResults.pending[id] = pending
            val sent = startService(commandIntent(args, background = true, script = script).putExtra(EXTRA_PENDING_INTENT, pending))
            if (sent != null) return sent
            // A result that comes after this is dropped: the number is no longer in the table.
            return withTimeoutOrNull(timeoutMs) { answer.await() }
                ?: TermuxOutcome(exitCode = null, err = null, errmsg = null, stdout = null, timedOut = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "termux run failed", e)
            return notSent(e)
        } finally {
            TermuxResults.table.remove(id)
            TermuxResults.pending.remove(id)
            runCatching { pending?.cancel() }
        }
    }

    /** Foreground terminal session (opens Termux). False when the service could not be started. */
    fun openTerminal(args: List<String>): Boolean = try {
        startService(commandIntent(args, background = false).putExtra(EXTRA_SESSION_ACTION, SESSION_NEW_AND_OPEN)) == null
    } catch (e: Exception) {
        Log.w(TAG, "termux terminal failed", e)
        false
    }

    private fun commandIntent(args: List<String>, background: Boolean, script: String = SCRIPT) = Intent(ACTION_RUN_COMMAND)
        .setComponent(ComponentName(TERMUX_PACKAGE, RUN_COMMAND_SERVICE))
        .putExtra(EXTRA_COMMAND_PATH, script)
        .putExtra(EXTRA_ARGUMENTS, args.toTypedArray())
        .putExtra(EXTRA_WORKDIR, TERMUX_HOME)
        .putExtra(EXTRA_BACKGROUND, background)

    /** Null when Termux took the intent, else the failure as an outcome. */
    private fun startService(intent: Intent): TermuxOutcome? = try {
        if (app.startService(intent) == null) {
            TermuxOutcome(exitCode = null, err = ERR_NOT_SENT, errmsg = "termux run command service not found", stdout = null, timedOut = false)
        } else {
            null
        }
    } catch (e: SecurityException) {
        notSent(e)
    } catch (e: IllegalStateException) {
        notSent(e) // background start not allowed
    } catch (e: Exception) {
        notSent(e)
    }

    /** The message names the exception's class, so Android's background-start refusals can be told apart. */
    private fun notSent(e: Exception) = TermuxOutcome(
        exitCode = null, err = ERR_NOT_SENT, errmsg = "${e.javaClass.simpleName}: ${e.message.orEmpty()}", stdout = null, timedOut = false,
    )

    companion object {
        private const val TAG = "TermuxBridge"
        const val PERMISSION = "com.termux.permission.RUN_COMMAND"
        const val TERMUX_PACKAGE = "com.termux"
        const val SCRIPT = "/data/data/com.termux/files/home/.local/bin/rootd-claude"
        const val TERMUX_HOME = "/data/data/com.termux/files/home"
        /** The device-chores script (`:wifi restart`, plan 5); not installed before 0.5.0. */
        const val SYS_SCRIPT = "/data/data/com.termux/files/home/.local/bin/rootd-sys"
        /** Termux's `$PREFIX/bin`, for running one of its binaries directly (the spike's `termux-wifi-enable`). */
        const val TERMUX_BIN = "/data/data/com.termux/files/usr/bin"

        /**
         * `err` of an outcome whose intent never reached Termux. Not -1: Termux reports success as -1
         * (`Errno.ERRNO_SUCCESS` = `Activity.RESULT_OK`).
         */
        const val ERR_NOT_SENT = -2

        // TermuxConstants.TERMUX_APP.RUN_COMMAND_SERVICE (checked against termux-app master).
        private const val RUN_COMMAND_SERVICE = "com.termux.app.RunCommandService"
        private const val ACTION_RUN_COMMAND = "com.termux.RUN_COMMAND"
        private const val EXTRA_COMMAND_PATH = "com.termux.RUN_COMMAND_PATH"
        private const val EXTRA_ARGUMENTS = "com.termux.RUN_COMMAND_ARGUMENTS"
        private const val EXTRA_WORKDIR = "com.termux.RUN_COMMAND_WORKDIR"
        private const val EXTRA_BACKGROUND = "com.termux.RUN_COMMAND_BACKGROUND"
        private const val EXTRA_SESSION_ACTION = "com.termux.RUN_COMMAND_SESSION_ACTION"
        private const val EXTRA_PENDING_INTENT = "com.termux.RUN_COMMAND_PENDING_INTENT"
        /** VALUE_EXTRA_SESSION_ACTION_SWITCH_TO_NEW_SESSION_AND_OPEN_ACTIVITY, read by Termux as a String. */
        private const val SESSION_NEW_AND_OPEN = "0"

        /** Cheap and safe from anywhere (also before the repository exists): false only when the package is unknown. */
        fun isInstalled(context: Context): Boolean = try {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(TERMUX_PACKAGE, 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        } catch (e: Exception) {
            Log.w(TAG, "could not look up termux", e)
            true
        }
    }
}
