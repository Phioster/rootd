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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.phioster.rootd.core.Rows
import org.phioster.rootd.core.WidgetItem
import org.phioster.rootd.core.WidgetResult
import org.phioster.rootd.core.configureFlowOf
import org.phioster.rootd.core.configureRequestCode
import org.phioster.rootd.core.RestoredAt
import org.phioster.rootd.core.restoreTarget
import org.phioster.rootd.core.restoredAt
import org.phioster.rootd.core.stillAwaiting
import org.phioster.rootd.core.sameConfigureFlow
import org.phioster.rootd.core.widgetResult
import org.phioster.rootd.core.addWidget
import org.phioster.rootd.core.widgetIds
import org.phioster.rootd.data.LayoutStore
import org.phioster.rootd.data.WidgetHost

/**
 * How an add flow ended, for the home screen to show: the pager goes to [page] (where the widget landed,
 * maybe a new page; after a failure the page the flow started on). With [editMode] (the add started in the
 * edit mode) the edit mode comes (back) on, with [selectId] selected (the new widget; null after a failure).
 * A failed add from the home menu gives no outcome: the pager stays where the owner left it, and the prompt
 * says `widget not added` ([WidgetAddFlow.failures]) unless the owner cancelled it himself.
 */
data class WidgetAddOutcome(val page: Int, val selectId: Long?, val editMode: Boolean)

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
 * A result is decided by [widgetResult]: an id that is present and another than the flow's is ignored; a
 * missing id counts as the flow's own. Every flow has its own number ([Pending.flow]), and its configure
 * screen is started with a request code that carries it ([configureRequestCode]): a configure result that
 * comes late from a flow abandoned since is ignored, even without an id. A new add while a flow still waits for its bind or configure screen
 * abandons that flow (RootD is in front again, so its screen is gone): `+ widget` never stays dead.
 *
 * A flow whose id is in [WidgetHost.pendingIds] is live (this process allocated it). One restored after the
 * process died is not: it still takes its result when one comes, but holds no pending id until then (so the
 * orphan release at start may reclaim the id; then the result finds no widget and nothing is added). Created in the activity's onCreate (normal starts only); main thread only.
 */
class WidgetAddFlow(
    private val activity: ComponentActivity,
    private val host: WidgetHost,
    private val store: LayoutStore,
) {
    enum class Stage { Bind, Configure, Place }

    /**
     * The add under way: what [start] was given, its number, and what it waits for. With [replace] it is the
     * add for a `tap to restore` cell ([restoreAt]): its widget goes into that item's place, not a free one.
     */
    data class Pending(
        val flow: Int,
        val widgetId: Int,
        val provider: ComponentName,
        val spanX: Int,
        val spanY: Int,
        val fromPage: Int,
        val select: Boolean,
        val stage: Stage,
        val replace: Long? = null,
    )

    private var pending: Pending? = null

    /** The number the next flow gets; kept with [pending] in the saved state. */
    private var nextFlow = 0

    /** The last flow's end the home screen has to show, until it took it ([consumeOutcome]). */
    var outcome by mutableStateOf<WidgetAddOutcome?>(null)
        private set

    /**
     * Counts up when an add started from the home menu failed without the owner cancelling it (no id, the
     * bind could not be asked for or did not hold, the provider went, the configure screen did not start);
     * the home screen shows `widget not added`. A bind dialog left with Back or a cancelled configure screen
     * does not count.
     */
    var failures by mutableIntStateOf(0)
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
     * in the edit mode. Ignored only while another flow is about to place its widget; one still waiting for
     * a bind or configure screen (or left over from a process that died) is abandoned first.
     */
    fun start(provider: ComponentName, spanX: Int, spanY: Int, fromPage: Int, select: Boolean) =
        begin(provider, spanX, spanY, fromPage, select, replace = null)

    /**
     * The normal add flow (bind, consent dialog, configure screen) for the place of `tap to restore` cell
     * [item]: on success the item keeps its place and span and gets the new widget id; a cancel or a failure
     * leaves the cell as it was and gives the id back. A provider that is malformed or no longer offered counts
     * as a failure (`widget not added`) without a flow. A tap on a cell that no longer waits (a quick second tap
     * after the first one restored it silently, before the cell was drawn again) does nothing.
     */
    fun restoreAt(item: WidgetItem) {
        if (!store.layout.value.stillAwaiting(item)) {
            Log.i(TAG, "item ${item.id} no longer waits for a widget")
            return
        }
        val provider = restoreTarget(item) { flat ->
            val component = runCatching { ComponentName.unflattenFromString(flat) }.getOrNull()
            component != null && host.providers().any { it.provider == component }
        }?.let { runCatching { ComponentName.unflattenFromString(it) }.getOrNull() }
        if (provider == null) {
            Log.i(TAG, "no provider to restore item ${item.id}")
            failures++
            return
        }
        begin(provider, item.spanX, item.spanY, item.page, select = false, replace = item.id)
    }

    private fun begin(provider: ComponentName, spanX: Int, spanY: Int, fromPage: Int, select: Boolean, replace: Long?) {
        val old = pending
        if (old != null) {
            if (old.stage == Stage.Place && old.widgetId in host.pendingIds) return
            Log.i(TAG, "abandoning the add of ${old.widgetId} at ${old.stage} for a new one")
            fail(old, report = false)
        }
        val id = host.allocateId()
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) {
            if (select) outcome = WidgetAddOutcome(fromPage, null, editMode = true) else failures++
            return
        }
        val p = Pending(nextFlow++, id, provider, spanX, spanY, fromPage, select, Stage.Bind, replace)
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
        if (configureFlowOf(requestCode) == null) return false
        val p = pending
        if (p == null || p.stage != Stage.Configure) {
            Log.w(TAG, "a configure result without a configure under way")
            return true
        }
        when (decide(p, resultCode, data, sameFlow = sameConfigureFlow(requestCode, p.flow))) {
            WidgetResult.Accept -> place(p)
            WidgetResult.Fail -> fail(p, cancelled = true)
            WidgetResult.Ignore -> Unit
        }
        return true
    }

    private fun onBindResult(result: ActivityResult) {
        val p = pending
        if (p == null || p.stage != Stage.Bind) {
            Log.w(TAG, "a bind result without a bind under way")
            return
        }
        when (decide(p, result.resultCode, result.data)) {
            WidgetResult.Accept -> afterBind(p)
            WidgetResult.Fail -> fail(p, cancelled = true)
            WidgetResult.Ignore -> Unit
        }
    }

    /**
     * [widgetResult] for this flow. Accepted, a flow restored from a dead process becomes live again (it can
     * finish now); [bound] checks the widget itself afterwards.
     */
    private fun decide(p: Pending, resultCode: Int, data: Intent?, sameFlow: Boolean = true): WidgetResult {
        val id = data?.let {
            if (it.hasExtra(AppWidgetManager.EXTRA_APPWIDGET_ID)) {
                it.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            } else null
        }
        val decision = widgetResult(
            resultCode == Activity.RESULT_OK, id, p.widgetId, AppWidgetManager.INVALID_APPWIDGET_ID, sameFlow,
        )
        when (decision) {
            WidgetResult.Accept -> host.pendingIds.add(p.widgetId)
            WidgetResult.Fail -> Log.i(TAG, "add of ${p.widgetId} ended at ${p.stage}: result $resultCode, id $id")
            WidgetResult.Ignore -> Log.w(
                TAG, "ignoring a ${p.stage} result for widget $id of another flow (the add under way is ${p.widgetId})",
            )
        }
        return decision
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
        if (!host.startConfigure(activity, p.widgetId, configureRequestCode(p.flow))) fail(next)
    }

    /** The id is bound to the provider the flow was started for (not gone, not another one). */
    private fun bound(p: Pending): Boolean {
        val info = host.info(p.widgetId)
        val ok = info != null && info.provider == p.provider
        if (!ok) Log.w(TAG, "widget ${p.widgetId} is not bound to ${p.provider.flattenToShortString()}")
        return ok
    }

    /**
     * Into the layout from the page the flow started on, then settled; waits for the rows if they are not known.
     * A flow for a `tap to restore` cell needs no rows: [placeReplacing].
     */
    private fun place(p: Pending) {
        if (p.replace != null) {
            placeReplacing(p, p.replace)
            return
        }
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
        // An edit like the home screen's own: made on the layout as shown for these rows (LayoutStore.edit).
        store.edit(r) { l ->
            l.addWidget(p.widgetId, p.provider.flattenToString(), p.spanX, p.spanY, p.fromPage, r).also {
                val item = it.items.last()
                landedPage = item.page
                newId = item.id
            }
        }
        host.settle(p.widgetId)
        outcome = WidgetAddOutcome(landedPage, if (p.select) newId else null, editMode = p.select)
    }

    /**
     * The widget of a `tap to restore` flow into its cell ([restoredAt]): same place and span, the new id, the
     * pager on its page, no edit mode. The cell removed meanwhile, or restored by another flow: [fail].
     */
    private fun placeReplacing(p: Pending, itemId: Long) {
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
        val sameProvider = { provider: String ->
            runCatching { ComponentName.unflattenFromString(provider) }.getOrNull() == p.provider
        }
        // Decided inside the update, on the layout it changes: the checked [restoredAt] or no change at all.
        var at: RestoredAt? = null
        store.update { l -> l.restoredAt(itemId, p.widgetId, sameProvider).also { at = it }?.layout ?: l }
        val placed = at
        if (placed == null) {
            Log.i(TAG, "item $itemId is no longer waiting for widget ${p.widgetId}")
            fail(p)
            return
        }
        pending = null
        host.settle(p.widgetId)
        outcome = WidgetAddOutcome(placed.page, null, editMode = false)
    }

    /**
     * Ends [p] with nothing added (its id given back). Started in the edit mode, the home screen goes back to
     * it on the flow's page ([report]; not when a new add replaces this one). Started from the home menu, a
     * failure the owner did not choose ([cancelled] false: his Back on the bind dialog or the configure
     * screen's cancel is a choice) counts in [failures].
     */
    private fun fail(p: Pending, report: Boolean = true, cancelled: Boolean = false) {
        pending = null
        host.keepListening = false
        release(p.widgetId)
        if (!report) return
        if (p.select) outcome = WidgetAddOutcome(p.fromPage, null, editMode = true)
        else if (!cancelled) failures++
    }

    /** Gives the id back, unless the layout holds it (a stale restored flow must never take a placed widget). */
    private fun release(widgetId: Int) {
        if (widgetId in widgetIds(store.layout.value)) host.settle(widgetId) else host.delete(widgetId)
    }

    private fun save(): Bundle = Bundle().apply {
        putInt("nextFlow", nextFlow)
        val p = pending ?: return@apply
        putInt("flow", p.flow)
        putInt("id", p.widgetId)
        putString("provider", p.provider.flattenToString())
        putInt("sx", p.spanX)
        putInt("sy", p.spanY)
        putInt("page", p.fromPage)
        putBoolean("select", p.select)
        putString("stage", p.stage.name)
        p.replace?.let { putLong("replace", it) }
    }

    private fun restore(b: Bundle) {
        nextFlow = b.getInt("nextFlow")
        if (!b.containsKey("id")) return
        val provider = b.getString("provider")?.let(ComponentName::unflattenFromString) ?: return
        val stage = Stage.entries.firstOrNull { it.name == b.getString("stage") } ?: return
        pending = Pending(
            b.getInt("flow"), b.getInt("id"), provider, b.getInt("sx", 1), b.getInt("sy", 1), b.getInt("page"),
            b.getBoolean("select"), stage, if (b.containsKey("replace")) b.getLong("replace") else null,
        )
    }

    private companion object {
        const val TAG = "WidgetAddFlow"
        const val STATE_KEY = "rootd.widgetAdd"
    }
}
