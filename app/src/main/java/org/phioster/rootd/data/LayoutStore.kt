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
import org.phioster.rootd.core.encodeLayout
import org.phioster.rootd.core.removedItems

class LayoutStore(private val file: File, private val scope: CoroutineScope) {
    private val state = MutableStateFlow(
        decodeLayout(runCatching { file.readText() }.getOrNull())
    )
    val layout: StateFlow<HomeLayout> = state.asStateFlow()
    private val writeLock = Mutex()
    private val removedFlow = MutableSharedFlow<List<GridItem>>(extraBufferCapacity = 64)

    /**
     * The one place where removals show: every [update] that drops items (`remove`, an uninstalled app, a
     * repair) emits them here, once, right after the change. Not replayed; collect it for as long as the
     * removals matter (the widget host releases the widget ids of removed widgets here).
     */
    val removed: SharedFlow<List<GridItem>> = removedFlow.asSharedFlow()

    fun update(change: (HomeLayout) -> HomeLayout) {
        var gone = emptyList<GridItem>()
        state.update { old -> change(old).also { gone = removedItems(old, it) } }
        if (gone.isNotEmpty()) removedFlow.tryEmit(gone)
        scope.launch(Dispatchers.IO) {
            writeLock.withLock {
                runCatching {
                    val json = encodeLayout(state.value)
                    val tmp = File(file.parentFile, file.name + ".tmp")
                    tmp.writeText(json)
                    Files.move(
                        tmp.toPath(), file.toPath(),
                        StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING,
                    )
                }.onFailure { Log.e("LayoutStore", "failed to persist layout", it) }
            }
        }
    }
}
