package org.phioster.rootd.data

import android.util.Log
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.phioster.rootd.core.MAX_STATE_BYTES
import org.phioster.rootd.core.SAVED_FULL_LINE
import org.phioster.rootd.core.SAVE_FAILED_LINE
import org.phioster.rootd.core.StateBody
import org.phioster.rootd.core.StateCheck
import org.phioster.rootd.core.StateKind
import org.phioster.rootd.core.StateMeta
import org.phioster.rootd.core.autoSaveDue
import org.phioster.rootd.core.checkState
import org.phioster.rootd.core.encodeState

/** RootD's side of the widget service as a restore needs it; [HostBinder] on the device, a fake in tests. */
interface WidgetBinder {
    fun allocate(): Int?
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
    @Suppress("unused") private val binder: () -> WidgetBinder,
    @Suppress("unused") private val isInstalled: (pkg: String) -> Boolean,
    @Suppress("unused") private val installedAppKeys: () -> Set<String>?,
    private val safeStart: () -> Boolean,
    private val versionName: String,
    private val versionCode: Long,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    @Suppress("unused") private val main: CoroutineDispatcher,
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

    private class StateTooLarge : RuntimeException()

    private companion object {
        const val TAG = "Backups"
    }
}
