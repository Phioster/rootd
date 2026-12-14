package org.phioster.rootd.data

import android.util.Log
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.phioster.rootd.core.RootdSettings
import org.phioster.rootd.core.decodeSettings
import org.phioster.rootd.core.encodeSettings

class SettingsStore(private val file: File, private val scope: CoroutineScope) {
    private val state = MutableStateFlow(
        decodeSettings(runCatching { file.readText() }.getOrNull())
    )
    val settings: StateFlow<RootdSettings> = state.asStateFlow()
    private val writeLock = Mutex()

    fun update(change: (RootdSettings) -> RootdSettings) {
        state.update(change)
        scope.launch(Dispatchers.IO) {
            writeLock.withLock {
                runCatching {
                    val json = encodeSettings(state.value)
                    val tmp = File(file.parentFile, file.name + ".tmp")
                    tmp.writeText(json)
                    Files.move(
                        tmp.toPath(), file.toPath(),
                        StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING,
                    )
                }.onFailure { Log.e("SettingsStore", "failed to persist settings", it) }
            }
        }
    }
}
