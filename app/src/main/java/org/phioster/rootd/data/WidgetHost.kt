package org.phioster.rootd.data

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.phioster.rootd.core.MAX_PROVIDER_LABEL
import org.phioster.rootd.core.cleanLabel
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

    /** Gives [widgetId] back to the service; an invalid or negative id (a `tap to restore` placeholder) never reaches it. */
    fun delete(widgetId: Int) {
        pendingIds.remove(widgetId)
        if (widgetId <= AppWidgetManager.INVALID_APPWIDGET_ID) return
        call("delete $widgetId") { host.deleteAppWidgetId(widgetId) }
    }

    fun info(widgetId: Int): AppWidgetProviderInfo? = call("read info of $widgetId") { manager?.getAppWidgetInfo(widgetId) }

    /** The installed widget providers of this user. */
    fun providers(): List<AppWidgetProviderInfo> =
        call("list providers") { manager?.getInstalledProvidersForProfile(Process.myUserHandle()) }.orEmpty()

    /**
     * The installed provider's own name ([AppWidgetProviderInfo.loadLabel]), cleaned and cut ([cleanLabel],
     * [MAX_PROVIDER_LABEL]); null when [provider] is malformed, not offered (its app is gone) or the service
     * fails. Reads the provider list: off the main thread.
     */
    fun providerLabel(provider: String): String? {
        val component = runCatching { ComponentName.unflattenFromString(provider) }.getOrNull() ?: return null
        val info = providers().firstOrNull { it.provider == component } ?: return null
        return call("read a provider's label") {
            cleanLabel(info.loadLabel(appContext.packageManager), MAX_PROVIDER_LABEL)
        }?.ifEmpty { null }
    }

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

    /**
     * Tells the provider the size its widget [widgetId] is shown at, in dp, as the widget's options (min and
     * max width and height, and the one size); no write when its options hold exactly that already. Straight
     * to the service, not through [AppWidgetHostView.updateAppWidgetSize], which takes the default widget padding off first: RootD shows
     * widgets without that padding ([RootdWidgetHostView]), so the provider gets the whole box. True when the
     * service took it.
     */
    fun reportSize(widgetId: Int, widthDp: Float, heightDp: Float): Boolean = call("report the size of $widgetId") {
        val m = manager ?: return@call null
        val options = m.getAppWidgetOptions(widgetId) ?: Bundle()
        val w = widthDp.toInt()
        val h = heightDp.toInt()
        val size = SizeF(widthDp, heightDp)
        // Already what the widget holds (a re-layout, a page coming back): no write, the provider is not woken.
        @Suppress("DEPRECATION")
        val held = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
        if (options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, -1) == w &&
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, -1) == w &&
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, -1) == h &&
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, -1) == h &&
            held == listOf(size)
        ) return@call Unit
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, w)
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, w)
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, h)
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, h)
        options.putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, arrayListOf(size))
        m.updateAppWidgetOptions(widgetId, options)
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
 * A widget's view without padding: Android puts its default widget padding (about 8 dp a side) on every
 * host view in setAppWidget; RootD's cells already keep the widget 11 dp inside its span, so the widget's
 * content fills that whole box instead, like in the Nothing launcher. Every padding set on it stays 0.
 *
 * It also tells when it fails: when its RemoteViews do not inflate or apply, Android shows its
 * error view instead; [failed] is true exactly while that error view is what it shows (a later good update
 * replaces it, and [onFailedChange] says so). An update that throws past Android's own handling counts too.
 */
class RootdWidgetHostView(context: Context) : AppWidgetHostView(context) {
    var failed = false
        private set
    var onFailedChange: ((Boolean) -> Unit)? = null
    private var errorView: View? = null
    private val main = Handler(Looper.getMainLooper())

    override fun setPadding(left: Int, top: Int, right: Int, bottom: Int) {
        super.setPadding(0, 0, 0, 0)
    }

    override fun setPaddingRelative(start: Int, top: Int, end: Int, bottom: Int) {
        super.setPaddingRelative(0, 0, 0, 0)
    }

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

/** [WidgetBinder] over [WidgetHost]: each call through the host's wrappers, so none throws. */
class HostBinder(private val host: WidgetHost) : WidgetBinder {
    override fun allocate(): Int? = host.allocateId().takeIf { it != AppWidgetManager.INVALID_APPWIDGET_ID }

    override fun isBound(widgetId: Int, provider: String): Boolean {
        val component = runCatching { ComponentName.unflattenFromString(provider) }.getOrNull() ?: return false
        return widgetId > 0 && host.info(widgetId)?.provider == component
    }

    override fun bindIfAllowed(widgetId: Int, provider: String): Boolean {
        val component = runCatching { ComponentName.unflattenFromString(provider) }.getOrNull() ?: return false
        return host.bindIfAllowed(widgetId, component)
    }

    override fun needsConfigure(widgetId: Int): Boolean = host.needsConfigure(widgetId)

    override fun settle(widgetId: Int) = host.settle(widgetId)

    override fun delete(widgetId: Int) = host.delete(widgetId)
}
