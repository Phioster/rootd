package org.phioster.rootd.ui.home

import android.annotation.SuppressLint
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import org.phioster.rootd.data.TermuxBridge

/** Hidden API, reached by reflection; needs EXPAND_STATUS_BAR. Fails quietly where it is blocked. */
@SuppressLint("WrongConstant")
internal fun expandNotifications(context: Context) {
    runCatching {
        val statusBar = context.getSystemService("statusbar") ?: return
        statusBar.javaClass.getMethod("expandNotificationsPanel").invoke(statusBar)
    }.onFailure { Log.w("HomeScreen", "could not expand notifications", it) }
}

internal fun webSearch(context: Context, query: String) {
    val search = Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(search) }.onFailure {
        val url = "https://www.google.com/search?q=" + Uri.encode(query)
        val view = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(view) }
            .onFailure { Log.w("HomeScreen", "no app for web search", it) }
    }
}

private const val CLAUDE_APP_PACKAGE = "com.anthropic.claude"

/** Brings the Claude app to the front through its launch intent; false when it is not installed or will not start. */
internal fun openClaudeApp(context: Context): Boolean {
    val launch = runCatching { context.packageManager.getLaunchIntentForPackage(CLAUDE_APP_PACKAGE) }.getOrNull()
        ?: return false
    return runCatching { context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { Log.w("HomeScreen", "could not open the claude app", it) }
        .isSuccess
}

/**
 * Brings Termux to the front through its plain launch intent (no new terminal session, no command): it shows the
 * terminal that was last active there. False when it is not installed or will not start.
 */
internal fun openTermuxApp(context: Context): Boolean {
    val launch = runCatching { context.packageManager.getLaunchIntentForPackage(TermuxBridge.TERMUX_PACKAGE) }.getOrNull()
        ?: return false
    return runCatching { context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { Log.w("HomeScreen", "could not open termux", it) }
        .isSuccess
}

/** RootD's own page in the system settings (permissions); false when it will not open. */
internal fun openAppDetails(context: Context): Boolean {
    val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatching { context.startActivity(details) }
        .onFailure { Log.w("HomeScreen", "could not open the app details", it) }
        .isSuccess
}
