package org.phioster.rootd.data

import android.util.Log
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.phioster.rootd.core.GridItem
import org.phioster.rootd.core.HomeLayout
import org.phioster.rootd.core.decodeLayout
import org.phioster.rootd.core.Rows
import org.phioster.rootd.core.edited
import org.phioster.rootd.core.encodeLayout
import org.phioster.rootd.core.isLayoutDocument
import org.phioster.rootd.core.removedItems
import org.phioster.rootd.core.replacedWidgets

class LayoutStore(private val file: File, private val scope: CoroutineScope) {
    /**
     * Whether the file was read at start: true when it was read as a layout document (however much of its
     * entries decoded) or does not exist yet; false when it exists but could not be read, or is blank or no
     * JSON object at all ([isLayoutDocument]: zero length, truncated). Then the layout starts empty, the file
     * is kept aside before the first write, and nothing that deletes what the layout does not hold (the widget
     * host's orphan release) may trust it in this process.
     */
    val loaded: Boolean
    private val state: MutableStateFlow<HomeLayout>

    init {
        var ok = true
        val text = runCatching { if (file.exists()) file.readText() else null }
            .onFailure { ok = false; Log.e("LayoutStore", "could not read the layout", it) }
            .getOrNull()
        if (ok && text != null && !isLayoutDocument(text)) {
            ok = false
            Log.e("LayoutStore", "the layout file is blank or no layout document (${text.length} chars)")
        }
        loaded = ok
        state = MutableStateFlow(decodeLayout(text))
    }
    val layout: StateFlow<HomeLayout> = state.asStateFlow()
    private val writeLock = Mutex()
    private val removedFlow = MutableSharedFlow<List<GridItem>>(extraBufferCapacity = 64)

    /**
     * The one place where removals show: every [update] that drops items (`remove`, an uninstalled app, a
     * repair written with an edit) emits them here, once, right after the change. Not replayed; collect it for as long as the
     * removals matter (the widget host releases the widget ids of removed widgets here).
     */
    val removed: SharedFlow<List<GridItem>> = removedFlow.asSharedFlow()

    /**
     * Called on the changing thread after an [update] that made the layout different, with the value before it;
     * its exceptions are caught (the change stands). Set once, by the backups' watch.
     */
    @Volatile var onChanged: ((before: HomeLayout) -> Unit)? = null

    /** Changes the stored layout; a change that leaves it equal writes nothing. */
    fun update(change: (HomeLayout) -> HomeLayout) = applyChange(change, ::removedItems)

    /**
     * Puts [next] in place as a whole (a restore). Item ids of the two layouts are unrelated, so what shows on
     * [removed] is decided by widget id ([replacedWidgets]: the widgets whose id [next] no longer uses), once
     * each; otherwise exactly an [update] (hook, write).
     */
    fun replace(next: HomeLayout) = applyChange({ next }, ::replacedWidgets)

    private fun applyChange(change: (HomeLayout) -> HomeLayout, removals: (old: HomeLayout, new: HomeLayout) -> List<GridItem>) {
        var gone = emptyList<GridItem>()
        var changed = false
        var before: HomeLayout? = null
        state.update { old -> change(old).also { before = old; gone = removals(old, it); changed = it != old } }
        if (gone.isNotEmpty()) removedFlow.tryEmit(gone)
        if (!changed) return
        before?.let { old ->
            runCatching { onChanged?.invoke(old) }
                .onFailure { Log.w("LayoutStore", "change hook failed: ${it.javaClass.simpleName}") }
        }
        scope.launch(Dispatchers.IO) {
            writeLock.withLock {
                if (!setAside()) return@withLock
                val tmp = File(file.parentFile, file.name + ".tmp")
                runCatching {
                    val json = encodeLayout(state.value)
                    tmp.writeText(json)
                    Files.move(
                        tmp.toPath(), file.toPath(),
                        StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING,
                    )
                }.onFailure {
                    Log.e("LayoutStore", "failed to persist layout", it)
                    runCatching { tmp.delete() }
                }
            }
        }
    }

    /**
     * The owner's edit of the home screen: [change] gets what the screen shows (the stored layout repaired for
     * [rows], see [edited]), and the result is stored. Every write from the home screen goes through here, so
     * a repair for the current rows is written only together with a real edit, never on its own. [rows] null
     * while the grid is not measured.
     */
    fun edit(rows: Rows?, change: (HomeLayout) -> HomeLayout) = update { it.edited(rows, change) }

    /** The unreadable file has been kept aside (or there was none to keep): writing may replace it. */
    private var keptAside = loaded

    /**
     * Before the first write after a failed read: the unreadable file goes to `layout.json.bad` (replacing an
     * older one), so it is never overwritten silently. False when that failed: then nothing is written in
     * this process. Under [writeLock].
     */
    private fun setAside(): Boolean {
        if (keptAside) return true
        val bad = File(file.parentFile, file.name + ".bad")
        runCatching {
            if (file.exists()) Files.move(file.toPath(), bad.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }.onSuccess {
            keptAside = true
            Log.w("LayoutStore", "kept the unreadable layout as ${bad.name}")
        }.onFailure { Log.e("LayoutStore", "could not keep the unreadable layout aside; not writing", it) }
        return keptAside
    }
}
