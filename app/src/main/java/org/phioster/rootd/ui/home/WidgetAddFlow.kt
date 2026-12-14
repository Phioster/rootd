package org.phioster.rootd.ui.home

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.phioster.rootd.core.Rows
import org.phioster.rootd.core.addWidget
import org.phioster.rootd.core.widgetIds
import org.phioster.rootd.data.LayoutStore
import org.phioster.rootd.data.WidgetHost

/**
 * A widget the add flow placed, for the home screen to show: the pager goes to [page] (it may be a new
 * one); with [selectId] the edit mode comes (back) on with that item selected. A flow that fails leaves the
 * pager where it is (the owner never left it).
 */
data class WidgetAddOutcome(val page: Int, val selectId: Long?)

/**
 * Adding one widget: allocate an id, bind it (silently where allowed, else through the system's consent
 * dialog), run its configure screen when it needs one, then place it in the layout. One flow at a time.
 * Every flow ends with exactly one of [WidgetHost.settle] (placed) or [WidgetHost.delete] (abandoned);
 * [WidgetHost.keepListening] is on exactly while a bind or configure screen of a flow is in front.
 *
 * The pending add lives in [pending] and is kept in the activity's saved state, so it survives the activity
 * being recreated under a system dialog. Results: the consent dialog through the Activity Result API; the
 * configure screen (started by the widget host itself, see [WidgetHost.startConfigure]) through the
 * activity's onActivityResult, forwarded to [onActivityResult].
 *
 * A flow whose id is in [WidgetHost.pendingIds] is live (this process allocated it). One restored after the
 * process died is not: it still takes its result when one comes, but holds no pending id until then (so the
 * orphan release at start may reclaim the id; then the result finds no widget and nothing is added), and a
 * new add replaces it. Created in the activity's onCreate (normal starts only); main thread only.
 */
class WidgetAddFlow(
    private val activity: ComponentActivity,
    private val host: WidgetHost,
    private val store: LayoutStore,
) {
    enum class Stage { Bind, Configure, Place }

    /** The add under way: what [start] was given, and what it waits for. */
    data class Pending(
        val widgetId: Int,
        val provider: ComponentName,
        val spanX: Int,
        val spanY: Int,
        val fromPage: Int,
        val select: Boolean,
        val stage: Stage,
    )

    private var pending: Pending? = null

    /** The last widget placed, until the home screen took it ([consumeOutcome]). */
    var outcome by mutableStateOf<WidgetAddOutcome?>(null)
        private set

    /** The rows of the pages, from the home screen once its grid is measured; null before. */
    private var rows: Rows? = null

    private val bindLauncher = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        onBindResult(it)
    }

    init {
        activity.savedStateRegistry.consumeRestoredStateForKey(STATE_KEY)?.let { restore(it) }
        activity.savedStateRegistry.registerSavedStateProvider(STATE_KEY) { save() }
    }

    /**
     * Adds the widget of [provider] at [spanX]×[spanY] cells from [fromPage] on; [select]: comes up selected
     * in the edit mode. Ignored while another flow is under way.
     */
    fun start(provider: ComponentName, spanX: Int, spanY: Int, fromPage: Int, select: Boolean) {
        val old = pending
        if (old != null) {
            if (old.widgetId in host.pendingIds) return
            // Left over from a process that died: replaced, its id given back.
            Log.i(TAG, "dropping a restored add of ${old.widgetId}")
            pending = null
            release(old.widgetId)
        }
        val id = host.allocateId()
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val p = Pending(id, provider, spanX, spanY, fromPage, select, Stage.Bind)
        pending = p
        if (host.bindIfAllowed(id, provider)) {
            afterBind(p)
            return
        }
        host.keepListening = true
        val launched = runCatching { bindLauncher.launch(host.bindIntent(id, provider)) }
            .onFailure { Log.w(TAG, "could not ask to bind $id", it) }
            .isSuccess
        if (!launched) fail(p)
    }

    /** The home screen's rows; a flow that waited for them to place its widget places it now. */
    fun setRows(value: Rows) {
        rows = value
        val p = pending
        if (p != null && p.stage == Stage.Place) place(p)
    }

    fun consumeOutcome() {
        outcome = null
    }

    /** From the activity's onActivityResult; true when it was this flow's (the configure screen's) result. */
    fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?): Boolean {
        if (requestCode != CONFIGURE_REQUEST) return false
        val p = pending
        if (p == null || p.stage != Stage.Configure) {
            Log.w(TAG, "a configure result without a configure under way")
            return true
        }
        if (!accepted(p, resultCode, data)) {
            fail(p)
            return true
        }
        place(p)
        return true
    }

    private fun onBindResult(result: ActivityResult) {
        val p = pending
        if (p == null || p.stage != Stage.Bind) {
            Log.w(TAG, "a bind result without a bind under way")
            return
        }
        if (!accepted(p, result.resultCode, result.data)) {
            fail(p)
            return
        }
        afterBind(p)
    }

    /** RESULT_OK with this flow's widget id; a flow restored from a dead process becomes live again here. */
    private fun accepted(p: Pending, resultCode: Int, data: Intent?): Boolean {
        val id = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (resultCode != Activity.RESULT_OK || id != p.widgetId) {
            Log.i(TAG, "add of ${p.widgetId} ended at ${p.stage}: result $resultCode, id $id")
            return false
        }
        host.pendingIds.add(p.widgetId)
        return true
    }

    private fun afterBind(p: Pending) {
        if (!bound(p)) {
            fail(p)
            return
        }
        if (!host.needsConfigure(p.widgetId)) {
            place(p)
            return
        }
        val next = p.copy(stage = Stage.Configure)
        pending = next
        host.keepListening = true
        if (!host.startConfigure(activity, p.widgetId, CONFIGURE_REQUEST)) fail(next)
    }

    /** The id is bound to the provider the flow was started for (not gone, not another one). */
    private fun bound(p: Pending): Boolean {
        val info = host.info(p.widgetId)
        val ok = info != null && info.provider == p.provider
        if (!ok) Log.w(TAG, "widget ${p.widgetId} is not bound to ${p.provider.flattenToShortString()}")
        return ok
    }

    /** Into the layout from the page the flow started on, then settled; waits for the rows if they are not known. */
    private fun place(p: Pending) {
        val r = rows
        if (r == null) {
            pending = p.copy(stage = Stage.Place)
            host.keepListening = false
            return
        }
        host.keepListening = false
        if (p.widgetId in widgetIds(store.layout.value)) {
            // A restored flow that had placed it already, before its process died.
            pending = null
            host.settle(p.widgetId)
            return
        }
        if (!bound(p)) {
            fail(p)
            return
        }
        pending = null
        var landedPage = p.fromPage
        var newId = -1L
        store.update { l ->
            l.addWidget(p.widgetId, p.provider.flattenToString(), p.spanX, p.spanY, p.fromPage, r).also {
                val item = it.items.last()
                landedPage = item.page
                newId = item.id
            }
        }
        host.settle(p.widgetId)
        outcome = WidgetAddOutcome(landedPage, if (p.select) newId else null)
    }

    private fun fail(p: Pending) {
        pending = null
        host.keepListening = false
        release(p.widgetId)
    }

    /** Gives the id back, unless the layout holds it (a stale restored flow must never take a placed widget). */
    private fun release(widgetId: Int) {
        if (widgetId in widgetIds(store.layout.value)) host.settle(widgetId) else host.delete(widgetId)
    }

    private fun save(): Bundle = Bundle().apply {
        val p = pending ?: return@apply
        putInt("id", p.widgetId)
        putString("provider", p.provider.flattenToString())
        putInt("sx", p.spanX)
        putInt("sy", p.spanY)
        putInt("page", p.fromPage)
        putBoolean("select", p.select)
        putString("stage", p.stage.name)
    }

    private fun restore(b: Bundle) {
        if (!b.containsKey("id")) return
        val provider = b.getString("provider")?.let(ComponentName::unflattenFromString) ?: return
        val stage = Stage.entries.firstOrNull { it.name == b.getString("stage") } ?: return
        pending = Pending(
            b.getInt("id"), provider, b.getInt("sx", 1), b.getInt("sy", 1), b.getInt("page"),
            b.getBoolean("select"), stage,
        )
    }

    private companion object {
        const val TAG = "WidgetAddFlow"
        const val STATE_KEY = "rootd.widgetAdd"
        const val CONFIGURE_REQUEST = 2
    }
}
