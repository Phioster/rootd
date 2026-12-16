package org.phioster.rootd.data

import android.util.Log
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.phioster.rootd.core.MAX_STATE_BYTES
import org.phioster.rootd.core.NOT_A_BACKUP_LINE
import org.phioster.rootd.core.SAFE_START_LINE
import org.phioster.rootd.core.SAVED_FULL_LINE
import org.phioster.rootd.core.SAVE_FAILED_LINE
import org.phioster.rootd.core.StateBody
import org.phioster.rootd.core.StateCheck
import org.phioster.rootd.core.StateKind
import org.phioster.rootd.core.StateMeta
import org.phioster.rootd.core.WidgetItem
import org.phioster.rootd.core.WidgetStep
import org.phioster.rootd.core.autoSaveDue
import org.phioster.rootd.core.checkState
import org.phioster.rootd.core.encodeState
import org.phioster.rootd.core.restoredBody
import org.phioster.rootd.core.stateCheckLine
import org.phioster.rootd.core.widgetIds
import org.phioster.rootd.core.widgetRestorePlan

/** The prompt's line when a restore failed after its `before restore` was written (nothing was switched). */
const val RESTORE_FAILED_LINE = "could not restore"

private const val RESTORED_LINE = "restored"
private const val EXPORTED_LINE = "exported"

/** A state read back from disk for `[restore]`: its body, or the line that says why not. */
sealed interface Loaded {
    data class Ok(val body: StateBody) : Loaded
    data class Refused(val line: String) : Loaded
}

/** RootD's side of the widget service as a restore needs it; [HostBinder] on the device, a fake in tests. */
interface WidgetBinder {
    fun allocate(): Int?
    /** The service has [widgetId] bound to [provider] now (a widget that can simply stay). */
    fun isBound(widgetId: Int, provider: String): Boolean
    fun bindIfAllowed(widgetId: Int, provider: String): Boolean
    fun needsConfigure(widgetId: Int): Boolean
    fun settle(widgetId: Int)
    fun delete(widgetId: Int)
}

/** A line for the prompt after a restore (Task 5); [id] tells two equal notes apart. */
data class BackupNote(val id: Long, val text: String, val ok: Boolean)

/**
 * Saved states (spec 7.18): the automatic `auto` of the day, `[save now]`, `[delete]`. Disk work runs on [io];
 * the store never throws. Nothing is logged but kinds and exception class names.
 */
class Backups(
    private val store: BackupStore,
    private val settings: SettingsStore,
    private val layout: LayoutStore,
    private val binder: () -> WidgetBinder,
    private val isInstalled: (pkg: String) -> Boolean,
    private val installedAppKeys: () -> Set<String>?,
    private val safeStart: () -> Boolean,
    private val versionName: String,
    private val versionCode: Long,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val main: CoroutineDispatcher,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    private val statesFlow = MutableStateFlow<List<StateMeta>>(emptyList())
    private val lineFlow = MutableStateFlow<String?>(null)
    private val noteFlow = MutableStateFlow<BackupNote?>(null)

    /** The states on disk, newest first, as of the last [refresh]. */
    val states: StateFlow<List<StateMeta>> = statesFlow.asStateFlow()

    /** The section's line under its buttons; null for none. */
    val line: StateFlow<String?> = lineFlow.asStateFlow()

    /** The prompt's line after a restore. */
    val note: StateFlow<BackupNote?> = noteFlow.asStateFlow()

    /**
     * Set around a restore's own replacement of both stores: the hooks then return at once, before the day
     * mark, so the restore makes no `auto` and does not use up the day's one.
     */
    @Volatile internal var restoring = false

    private val watching = AtomicBoolean(false)

    /** The epoch day (local) of the last change that took the day's `auto`; the first change of a day is the one. */
    private val dayMark = AtomicLong(Long.MIN_VALUE)

    /** Installs both store hooks; once per process (after the safe-start decision). */
    fun watch() {
        if (!watching.compareAndSet(false, true)) return
        settings.onChanged = { before -> changed { StateBody(before, layout.layout.value) } }
        layout.onChanged = { before -> changed { StateBody(settings.settings.value, before) } }
    }

    /** On the changing thread: decides cheaply, then saves on [io]. */
    private fun changed(before: () -> StateBody) {
        if (restoring) return
        if (!layout.loaded || safeStart()) return
        val now = clock()
        val today = Instant.ofEpochMilli(now).atZone(zone()).toLocalDate().toEpochDay()
        while (true) {
            val mark = dayMark.get()
            if (mark == today) return
            // Taken even if the save then fails: no retry storm on a full disk.
            if (dayMark.compareAndSet(mark, today)) break
        }
        val body = before()
        scope.launch(io) {
            val metas = store.list()
            val newest = metas.firstOrNull()
                ?.let { (checkState(store.read(it), versionCode) as? StateCheck.Ok)?.body }
            if (!autoSaveDue(metas, newest, body, clock(), zone())) return@launch
            when (save(StateKind.AUTO, body)) {
                is SaveResult.Saved -> lineFlow.compareAndSet(SAVE_FAILED_LINE, null) // a save works again
                SaveResult.Failed -> lineFlow.value = SAVE_FAILED_LINE
                SaveResult.Full -> Unit
            }
            refresh()
        }
    }

    private val refreshLock = Any()

    /**
     * Reads the list of states on [io]. Serial: each read and its publish happen under one lock, so a list read
     * earlier is never published after one read later.
     */
    fun refresh() {
        scope.launch(io) {
            synchronized(refreshLock) { statesFlow.value = store.list() }
        }
    }

    /** `[save now]`: the state as RootD shows it now, as `saved by you`. */
    fun saveNow() {
        val body = StateBody(settings.settings.value, layout.layout.value)
        scope.launch(io) {
            lineFlow.value = when (save(StateKind.SAVED, body)) {
                is SaveResult.Saved -> null
                SaveResult.Full -> SAVED_FULL_LINE
                SaveResult.Failed -> SAVE_FAILED_LINE
            }
            refresh()
        }
    }

    /** `[delete]`: the state goes at once. */
    fun delete(meta: StateMeta) {
        scope.launch(io) {
            // A slot is free again: `20 saved – delete one first` is no longer true.
            if (store.delete(meta)) lineFlow.compareAndSet(SAVED_FULL_LINE, null)
            refresh()
        }
    }

    /**
     * Writes [body] as [kind]. A state over [MAX_STATE_BYTES] could never be read back: it fails instead
     * (the store turns the throw into [SaveResult.Failed] and writes nothing).
     */
    private fun save(kind: StateKind, body: StateBody): SaveResult {
        val result = store.save(kind, clock()) { at ->
            val text = encodeState(body, kind, at, versionName, versionCode)
            if (text.toByteArray(StandardCharsets.UTF_8).size > MAX_STATE_BYTES) throw StateTooLarge()
            text
        }
        if (result !is SaveResult.Saved) Log.w(TAG, "could not save a ${kind.token} state: $result")
        return result
    }

    /** A restore is running: a second one is refused until it ends, however it ends. */
    private val restoreRunning = AtomicBoolean(false)
    private val noteIds = AtomicLong(0)

    /** Reads [meta] back and checks it, on [io]; an unreadable file is `not a rootd backup`. Never throws. */
    suspend fun load(meta: StateMeta): Loaded = withContext(io) {
        when (val check = checkState(store.read(meta), versionCode)) {
            is StateCheck.Ok -> Loaded.Ok(check.body)
            else -> Loaded.Refused(stateCheckLine(check) ?: NOT_A_BACKUP_LINE)
        }
    }

    /**
     * `[import]`: reads the stream [open] gives (capped at [MAX_STATE_BYTES] while reading, always closed) and
     * checks it, on [io]. No stream, a throw, too large or not a state: `not a rootd backup`. Never throws but
     * a cancellation; nothing of the source is logged.
     */
    suspend fun load(open: () -> InputStream?): Loaded = withContext(io) {
        val text = try {
            open()?.let { readCapped(it) }
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            null
        }
        when (val check = checkState(text, versionCode)) {
            is StateCheck.Ok -> Loaded.Ok(check.body)
            else -> Loaded.Refused(stateCheckLine(check) ?: NOT_A_BACKUP_LINE)
        }
    }

    /**
     * `[export]` from the settings: [export] in the app scope, so it ends (with its line) even when the settings
     * close meanwhile.
     */
    fun exportTo(discard: () -> Unit, open: () -> OutputStream?) {
        scope.launch { export(discard, open) }
    }

    /**
     * `[export]`: the state as RootD shows it now, as `saved by you`, written to the stream [open] gives, on
     * [io]; the stream is always closed (a failing close is a failed export). The section's line says `exported`
     * or `could not save a state`. A failure after the stream was opened (and so emptied) calls [discard], which
     * removes the target, so no empty or cut file stays behind; before that the target (perhaps an earlier good
     * export picked in "save as") is left alone. A failing [discard] is ignored. Nothing of the target is logged.
     */
    suspend fun export(discard: () -> Unit = {}, open: () -> OutputStream?): Boolean {
        val body = StateBody(settings.settings.value, layout.layout.value)
        var ok = false
        // Set once the target's stream is open: before that the target is untouched (maybe an earlier export).
        var opened = false
        try {
            ok = withContext(io) {
                try {
                    val bytes = encodeState(body, StateKind.SAVED, clock(), versionName, versionCode)
                        .toByteArray(StandardCharsets.UTF_8)
                    // A file over the cap could never be imported.
                    if (bytes.size > MAX_STATE_BYTES) return@withContext false
                    val out = open() ?: return@withContext false
                    opened = true
                    out.use { it.write(bytes); it.flush() }
                    true
                } catch (e: Throwable) {
                    if (e is CancellationException) throw e
                    Log.w(TAG, "export failed: ${e.javaClass.simpleName}")
                    false
                }
            }
        } finally {
            if (!ok && opened) {
                withContext(NonCancellable + io) {
                    try {
                        discard()
                    } catch (e: Throwable) {
                        Log.w(TAG, "could not remove a failed export: ${e.javaClass.simpleName}")
                    }
                }
            }
        }
        lineFlow.value = if (ok) EXPORTED_LINE else SAVE_FAILED_LINE
        return ok
    }

    /** `[restore]`: runs [restoreNow] in the app scope, to its end, whatever happens to the settings screen. */
    fun restore(body: StateBody) {
        scope.launch { restoreNow(body) }
    }

    /**
     * Puts [body] in place of the current settings and layout (spec 7.18), the current state written as
     * `before restore` first. The prompt's line, also published as [note]; null when ignored because a restore
     * is already running. Nothing is switched unless the `before restore` is on disk and every widget step
     * went through; then both stores are replaced back to back.
     */
    suspend fun restoreNow(body: StateBody): String? {
        if (!restoreRunning.compareAndSet(false, true)) return null
        try {
            val line = restorePipeline(body)
            noteFlow.value = BackupNote(noteIds.incrementAndGet(), line, ok = line == RESTORED_LINE)
            return line
        } finally {
            restoreRunning.set(false)
        }
    }

    private suspend fun restorePipeline(body: StateBody): String {
        var widgets: WidgetBinder? = null
        // Allocated ids the layout does not hold yet: given back if the restore fails before the switch.
        val held = LinkedHashSet<Int>()
        var switched = false
        var written = false
        try {
            if (safeStart()) return SAFE_START_LINE
            val current = withContext(main) { StateBody(settings.settings.value, layout.layout.value) }
            if (withContext(io) { save(StateKind.BEFORE_RESTORE, current) } !is SaveResult.Saved) return SAVE_FAILED_LINE
            written = true
            val bound = HashMap<Long, Int>()
            val plan = withContext(io) {
                val plan = widgetRestorePlan(body.layout, current.layout, isInstalled) { id, provider ->
                    (widgets ?: binder().also { widgets = it }).isBound(id, provider)
                }
                val items = body.layout.items.filterIsInstance<WidgetItem>().associateBy { it.id }
                // Ids in use now, and ids handed to an item: never given to a second item.
                val inUse = widgetIds(current.layout).toSet()
                val taken = inUse.toHashSet()
                for ((itemId, step) in plan) {
                    if (step != WidgetStep.Rebind) continue
                    val item = items[itemId] ?: continue
                    val b = widgets ?: binder().also { widgets = it }
                    val id = b.allocate() ?: continue
                    if (id <= 0 || !taken.add(id)) {
                        Log.w(TAG, "restore: the widget service gave an unusable id $id; placeholder instead")
                        // In use on the home screen: out of the pending ids (the layout keeps it), never deleted.
                        // Held by an earlier item: that item settles or deletes it. Neither (the service handed
                        // out an id twice): given back, so it does not leak.
                        if (id in inUse) b.settle(id) else if (id > 0 && id !in held) b.delete(id)
                        continue
                    }
                    held += id
                    if (b.bindIfAllowed(id, item.provider) && !b.needsConfigure(id)) {
                        bound[itemId] = id
                    } else {
                        held -= id
                        b.delete(id)
                    }
                }
                plan
            }
            withContext(main) {
                // A kept widget that left the home screen since the snapshot has had its id released: a placeholder.
                val onScreen = layout.layout.value
                val items = body.layout.items.filterIsInstance<WidgetItem>().associateBy { it.id }
                val checked = plan.mapValues { (itemId, step) ->
                    val item = items[itemId]
                    if (step == WidgetStep.Keep && (item == null || onScreen.items.none {
                            it is WidgetItem && it.widgetId == item.widgetId && it.provider == item.provider
                        })
                    ) WidgetStep.Rebind else step
                }
                val next = restoredBody(body, checked, bound, installedAppKeys())
                // The restore's own change makes no `auto` and leaves the day's one free.
                restoring = true
                try {
                    settings.replace(next.settings)
                    layout.replace(next.layout)
                } finally {
                    restoring = false
                }
                switched = true
                held.clear()
                for (id in bound.values) runCatching { widgets?.settle(id) }
            }
            Log.i(TAG, "restored: ${bound.size} widgets bound")
            return RESTORED_LINE
        } catch (e: Throwable) {
            if (!switched) giveBack(widgets, held)
            if (e is CancellationException) throw e
            Log.w(TAG, "restore failed: ${e.javaClass.simpleName}")
            return RESTORE_FAILED_LINE
        } finally {
            if (written) refresh()
        }
    }

    /** Deletes [ids] (all positive) from the widget service, on [io], even when cancelled. */
    private suspend fun giveBack(widgets: WidgetBinder?, ids: Set<Int>) {
        if (widgets == null || ids.isEmpty()) return
        withContext(NonCancellable + io) {
            for (id in ids) runCatching { widgets.delete(id) }
        }
    }

    /** The prompt showed the note [id] for its full time. */
    fun noteShown(id: Long) {
        noteFlow.update { if (it?.id == id) null else it }
    }

    private class StateTooLarge : RuntimeException()

    private companion object {
        const val TAG = "Backups"
    }
}
