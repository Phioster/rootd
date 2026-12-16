package org.phioster.rootd.ui.home

import android.annotation.SuppressLint
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.content.pm.PackageManager
import android.util.Log
import org.phioster.rootd.core.GLENN_ACTION_NEW
import org.phioster.rootd.core.GLENN_ACTION_OPEN
import org.phioster.rootd.core.GLENN_EXTRA_CREATE
import org.phioster.rootd.core.GLENN_EXTRA_CWD
import org.phioster.rootd.core.GLENN_EXTRA_SESSION_ID
import org.phioster.rootd.core.GLENN_EXTRA_TITLE
import org.phioster.rootd.core.GLENN_PACKAGE
import org.phioster.rootd.core.GlennHandOver
import org.phioster.rootd.core.GlennLaunch
import org.phioster.rootd.core.GlennLookup
import org.phioster.rootd.core.glennLaunchLine
import org.phioster.rootd.core.glennLaunchResult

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

/**
 * Hands a row or a new project over to Glenn Code (7.19): the intent goes by package and action (never by an
 * explicit component, so a Glenn Code older than 0.2.0, which lacks the action, does not resolve). The outcome is
 * decided by [glennLaunchResult]; returns the line to say, null when it was sent. A refusal says its line and asks
 * Android nothing. Never another app instead. Every Android call is wrapped; the log names only the outcome and
 * an exception's class.
 */
@Suppress("DEPRECATION") // getPackageInfo(String, Int) and resolveActivity(Intent, Int): minSdk 31
internal fun handOverToGlenn(context: Context, handOver: GlennHandOver): String? {
    val intent = when (handOver) {
        is GlennHandOver.Refused -> return handOver.line
        is GlennHandOver.Open -> Intent(GLENN_ACTION_OPEN).apply {
            putExtra(GLENN_EXTRA_SESSION_ID, handOver.sessionId)
            handOver.cwd?.let { putExtra(GLENN_EXTRA_CWD, it) }
            handOver.title?.let { putExtra(GLENN_EXTRA_TITLE, it) }
        }
        is GlennHandOver.New -> Intent(GLENN_ACTION_NEW).apply {
            putExtra(GLENN_EXTRA_CWD, handOver.cwd)
            handOver.title?.let { putExtra(GLENN_EXTRA_TITLE, it) }
            putExtra(GLENN_EXTRA_CREATE, handOver.create)
        }
    }
    intent.setPackage(GLENN_PACKAGE).addCategory(Intent.CATEGORY_DEFAULT).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    var failure: Throwable? = null
    val lookup = runCatching { context.packageManager.getPackageInfo(GLENN_PACKAGE, 0) }.fold(
        onSuccess = { GlennLookup.FOUND },
        onFailure = {
            if (it is PackageManager.NameNotFoundException) {
                GlennLookup.MISSING
            } else {
                failure = it
                GlennLookup.FAILED
            }
        },
    )
    val result = glennLaunchResult(
        lookup = lookup,
        resolves = {
            runCatching { context.packageManager.resolveActivity(intent, 0) != null }
                .onFailure { failure = it }
                .getOrDefault(false)
        },
        start = { runCatching { context.startActivity(intent) }.onFailure { failure = it }.isSuccess },
    )
    if (result != GlennLaunch.SENT) {
        Log.w("HomeScreen", "glenn hand-over: $result" + (failure?.let { " (${it.javaClass.simpleName})" } ?: ""))
    }
    return glennLaunchLine(result)
}

/** RootD's own page in the system settings (permissions); false when it will not open. */
internal fun openAppDetails(context: Context): Boolean {
    val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatching { context.startActivity(details) }
        .onFailure { Log.w("HomeScreen", "could not open the app details", it) }
        .isSuccess
}
