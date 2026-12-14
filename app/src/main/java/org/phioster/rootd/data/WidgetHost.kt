package org.phioster.rootd.data

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.phioster.rootd.core.orphanWidgetIds

/**
 * RootD's side of Android's widget service: ids, binding, configuring, views. Every call into
 * [AppWidgetManager] and [AppWidgetHost] is wrapped; a provider that throws (too large a transaction, a
 * security or argument error) leaves a log line and a neutral result, never an exception. Created lazily,
 * on a normal start only (never on the crash-forward path).
 */
class WidgetHost(context: Context) {
    private val appContext = context.applicationContext
    private val manager: AppWidgetManager? =
        call("get the widget manager") { AppWidgetManager.getInstance(appContext) }
    private val host = Host(appContext)

    /** Main thread only. */
    private var listening = false

    /**
     * Set while a bind or configure activity of an add flow is in front: then [stopListening] does nothing,
     * so the host still hears the widget's first update when the result comes back.
     */
    var keepListening = false

    /**
     * Ids allocated by [allocateId] and not yet placed: [releaseOrphans] never deletes them. Left by [settle]
     * (the widget is in the layout, or the flow gave up) and by [delete]. Safe from any thread.
     */
    val pendingIds: MutableSet<Int> = Collections.newSetFromMap(ConcurrentHashMap())

    private val changes = MutableStateFlow(0)

    /** Counts up whenever a provider changed (its package updated) or the set of providers did. */
    val providerChanges: StateFlow<Int> = changes.asStateFlow()

    /** Idempotent; main thread. */
    fun startListening() {
        if (listening) return
        call("start listening") { host.startListening() } ?: return
        listening = true
    }

    /** Idempotent; skipped while [keepListening]. Main thread. */
    fun stopListening() {
        if (!listening || keepListening) return
        call("stop listening") { host.stopListening() }
        listening = false
    }

    val isListening: Boolean get() = listening

    /**
     * A fresh id of this host, already in [pendingIds] (so no orphan release can take it); the add flow calls
     * [settle] or [delete] when done with it. [AppWidgetManager.INVALID_APPWIDGET_ID] when the service refuses.
     */
    fun allocateId(): Int {
        val id = call("allocate an id") { host.allocateAppWidgetId() } ?: return AppWidgetManager.INVALID_APPWIDGET_ID
        pendingIds.add(id)
        return id
    }

    /** The add flow is done with [widgetId] (placed in the layout, which keeps it from now on): no longer pending. */
    fun settle(widgetId: Int) {
        pendingIds.remove(widgetId)
    }

    fun delete(widgetId: Int) {
        pendingIds.remove(widgetId)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        call("delete $widgetId") { host.deleteAppWidgetId(widgetId) }
    }

    fun info(widgetId: Int): AppWidgetProviderInfo? = call("read info of $widgetId") { manager?.getAppWidgetInfo(widgetId) }

    /** The installed widget providers of this user. */
    fun providers(): List<AppWidgetProviderInfo> =
        call("list providers") { manager?.getInstalledProvidersForProfile(Process.myUserHandle()) }.orEmpty()

    /** Binds without asking only where the user once allowed RootD to; false otherwise (then [bindIntent]). */
    fun bindIfAllowed(widgetId: Int, provider: ComponentName): Boolean =
        call("bind $widgetId") { manager?.bindAppWidgetIdIfAllowed(widgetId, provider) } == true

    /** The system's consent dialog for binding [provider] to [widgetId] (start it for a result). */
    fun bindIntent(widgetId: Int, provider: ComponentName): Intent =
        Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, Process.myUserHandle())

    /** The widget has a configure activity that has to run before it is placed (not an optional one). */
    fun needsConfigure(widgetId: Int): Boolean {
        val info = info(widgetId) ?: return false
        if (info.configure == null) return false
        return info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL == 0
    }

    /**
     * Starts the widget's configure activity for a result to [activity]. True when it was started; false (and a
     * log line) when it could not be, then no result will come.
     */
    fun startConfigure(activity: Activity, widgetId: Int, requestCode: Int): Boolean =
        call("configure $widgetId") {
            host.startAppWidgetConfigureActivityForResult(activity, widgetId, 0, requestCode, null)
        } != null

    /** A view showing the widget; null when its provider is gone or the service fails. */
    fun createView(context: Context, widgetId: Int): AppWidgetHostView? {
        val info = info(widgetId) ?: return null
        return call("create the view of $widgetId") { host.createView(context, widgetId, info) }
    }

    /** Deletes this host's ids that are neither in [keep] (the layout) nor in [pendingIds]. Any thread. */
    fun releaseOrphans(keep: Set<Int>) {
        val ids = call("list the host's ids") { host.appWidgetIds }?.toList() ?: return
        for (id in orphanWidgetIds(ids, keep, pendingIds.toSet())) {
            Log.i(TAG, "releasing orphan widget id $id")
            delete(id)
        }
    }

    private fun <T> call(what: String, block: () -> T): T? =
        runCatching(block).onFailure { Log.w(TAG, "could not $what", it) }.getOrNull()

    /** Hands out [RootdWidgetHostView]s and tells about provider changes; callbacks come on the main thread. */
    private inner class Host(context: Context) : AppWidgetHost(context, HOST_ID) {
        override fun onCreateView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?): AppWidgetHostView =
            RootdWidgetHostView(context)

        // The package of a shown widget was updated: the default refreshes its view in place (same view,
        // new content); the count lets cells that showed `widget unavailable` try again.
        override fun onProviderChanged(appWidgetId: Int, appWidget: AppWidgetProviderInfo?) {
            call("refresh the provider of $appWidgetId") { super.onProviderChanged(appWidgetId, appWidget) }
            changes.value++
        }

        override fun onProvidersChanged() {
            call("handle changed providers") { super.onProvidersChanged() }
            changes.value++
        }
    }

    companion object {
        const val HOST_ID = 1
        private const val TAG = "WidgetHost"
    }
}

/**
 * A widget's view that tells when it fails: when its RemoteViews do not inflate or apply, Android shows its
 * error view instead; [failed] is true exactly while that error view is what it shows (a later good update
 * replaces it, and [onFailedChange] says so). An update that throws past Android's own handling counts too.
 */
class RootdWidgetHostView(context: Context) : AppWidgetHostView(context) {
    var failed = false
        private set
    var onFailedChange: ((Boolean) -> Unit)? = null
    private var errorView: View? = null
    private val main = Handler(Looper.getMainLooper())

    override fun getErrorView(): View {
        val v = super.getErrorView()
        errorView = v
        // Also reached outside updateAppWidget (a re-apply after a colour change): look once it is shown.
        main.post { updateFailed() }
        return v
    }

    override fun updateAppWidget(remoteViews: RemoteViews?) {
        try {
            super.updateAppWidget(remoteViews)
            updateFailed()
        } catch (e: Exception) {
            Log.w("RootdWidgetHostView", "widget $appWidgetId failed to update", e)
            setFailed(true)
        }
    }

    private fun updateFailed() {
        val shown = if (childCount > 0) getChildAt(0) else null
        setFailed(shown != null && shown === errorView)
    }

    private fun setFailed(value: Boolean) {
        if (failed == value) return
        failed = value
        onFailedChange?.invoke(value)
    }
}
