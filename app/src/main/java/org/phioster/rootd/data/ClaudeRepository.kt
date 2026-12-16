package org.phioster.rootd.data

import android.os.SystemClock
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
import org.phioster.rootd.core.ClaudeEntry
import org.phioster.rootd.core.ClaudeFolderAnswer
import org.phioster.rootd.core.ClaudeNote
import org.phioster.rootd.core.ClaudeProblem
import org.phioster.rootd.core.RefreshDecision
import org.phioster.rootd.core.TermuxOutcome
import org.phioster.rootd.core.asCached
import org.phioster.rootd.core.claudeFolderAnswer
import org.phioster.rootd.core.claudeProblem
import org.phioster.rootd.core.claudeRefreshDecision
import org.phioster.rootd.core.claudeThrottleMark
import org.phioster.rootd.core.decodeClaudeList
import org.phioster.rootd.core.minusNote
import org.phioster.rootd.core.claudeListArgs
import org.phioster.rootd.core.claudePanelOpenForces

/**
 * [fresh]: [entries] come from a list received in this process (only then can an entry say `running`);
 * false while the cached list is shown. [agentsKnown] is the fresh list's flag, true while only cached rows
 * are shown. Since 0.7.0 RootD starts, stops and attaches nothing (7.19): a tap hands the row over to Glenn Code.
 */
data class ClaudeState(
    val entries: List<ClaudeEntry> = emptyList(),
    val fresh: Boolean = false,
    val problem: ClaudeProblem? = null,
    val loading: Boolean = false,
    val agentsKnown: Boolean = true,
)

/**
 * The claude list on the app scope: survives activity recreation, gone with the process. The cache file
 * holds the last good raw list document and is read once, on IO, at the first use of [state]. Call from the
 * main thread.
 */
class ClaudeRepository(
    private val cacheFile: File,
    private val bridge: TermuxBridge,
    private val settingsStore: SettingsStore,
    private val scope: CoroutineScope,
) {
    private val mutable = MutableStateFlow(ClaudeState())
    val state: StateFlow<ClaudeState> by lazy {
        readCache()
        mutable.asStateFlow()
    }

    private val noteFlow = MutableStateFlow<List<ClaudeNote>>(emptyList())

    /**
     * Messages for the prompt panel, oldest first; the UI shows the first and then calls [noteShown]. Since 0.7.0
     * nothing posts one (the start and create paths left the app); kept so the home screen stays as it is.
     */
    val notes: StateFlow<List<ClaudeNote>> = noteFlow.asStateFlow()

    /** The note [id] was shown: it goes (a second call for it changes nothing). */
    fun noteShown(id: Long) {
        noteFlow.update { it.minusNote(id) }
    }

    private var lastRunMs: Long? = null
    /** When the last list answered (or gave up), good or not; monotonic. */
    private var lastAnswerMs: Long? = null
    private var inFlight = false
    private var queued = false
    /** A hand-over happened since the last run started ([handedOver]). */
    private var handedOverSinceRun = false
    private val writeLock = Mutex()
    @Volatile private var latestRaw = ""

    /**
     * Throttled to one call per 15 s unless forced or a row was [handedOver] since; one at a time (a forced one
     * during a run follows it).
     * Without Termux or its permission nothing runs, but [ClaudeState.problem] says what is missing.
     */
    fun refresh(force: Boolean = false) {
        state // the cache is read before the first answer can come
        val installed = bridge.installed
        val granted = bridge.permissionGranted
        if (!installed || !granted) {
            // Without Termux nothing can say what runs any more: the rows stay, as cached ones (Review Focus 3).
            mutable.update {
                it.copy(
                    problem = claudeProblem(installed, granted, null),
                    entries = if (it.fresh) it.entries.asCached() else it.entries,
                    fresh = false,
                )
            }
            return
        }
        when (claudeRefreshDecision(SystemClock.elapsedRealtime(), lastRunMs, force, inFlight, handedOverSinceRun)) {
            RefreshDecision.SKIP -> Unit
            RefreshDecision.QUEUE -> queued = true
            RefreshDecision.RUN -> runList()
        }
    }

    /**
     * The panel was opened: a forced list, unless one is running or answered within 3 s
     * ([claudePanelOpenForces]); then only the usual throttled one (which skips).
     */
    fun panelOpened() {
        refresh(force = claudePanelOpenForces(SystemClock.elapsedRealtime(), inFlight, lastAnswerMs))
    }

    /**
     * A row was handed over to Glenn Code: the throttle stamp no longer holds the next refresh back, so coming
     * back to the home screen lists again even within 15 s. Set during a run, it outlives that run (whose answer
     * may predate the hand-over).
     */
    fun handedOver() {
        handedOverSinceRun = true
    }

    private fun runList() {
        inFlight = true
        handedOverSinceRun = false
        val before = lastRunMs
        val startedMs = SystemClock.elapsedRealtime()
        lastRunMs = startedMs
        mutable.update { it.copy(loading = true) }
        scope.launch {
            var good = false
            try {
                good = take(bridge.run(listOf("list") + settingsStore.settings.value.claudeListArgs(), LIST_TIMEOUT_MS))
            } finally {
                lastAnswerMs = SystemClock.elapsedRealtime()
                // A run without a good answer does not hold the next unforced one back.
                lastRunMs = claudeThrottleMark(startedMs, before, good)
                inFlight = false
                if (queued) {
                    queued = false
                    runList() // loading stays true until the queued run has answered too
                } else {
                    mutable.update { it.copy(loading = false) }
                }
            }
        }
    }

    /** True for a good list. */
    private fun take(outcome: TermuxOutcome): Boolean {
        val doc = if (outcome.exitCode == 0) decodeClaudeList(outcome.stdout) else null
        if (doc != null) {
            mutable.update { it.copy(entries = doc.entries, fresh = true, problem = null, agentsKnown = doc.agentsKnown) }
            writeCache(outcome.stdout.orEmpty())
        } else {
            val problem = claudeProblem(bridge.installed, bridge.permissionGranted, outcome) ?: ClaudeProblem.FAILED
            // The rows stay, but as cached ones: a failed list cannot say what runs (Review Focus 3).
            mutable.update {
                it.copy(problem = problem, entries = if (it.fresh) it.entries.asCached() else it.entries, fresh = false)
            }
        }
        return doc != null
    }

    /**
     * `[+ folder]`: the folders in the Termux home (`rootd-claude folders`), asked only by that tap, through the
     * same call path as the list; nothing is cached. Without Termux or its permission nothing is asked.
     */
    suspend fun folders(): ClaudeFolderAnswer {
        val installed = bridge.installed
        val granted = bridge.permissionGranted
        if (!installed || !granted) return claudeFolderAnswer(installed, granted, null)
        return claudeFolderAnswer(bridge.installed, bridge.permissionGranted, bridge.run(listOf("folders"), LIST_TIMEOUT_MS))
    }

    private fun readCache() {
        scope.launch(Dispatchers.IO) {
            val text = runCatching { if (cacheFile.exists()) cacheFile.readText() else null }
                .onFailure { Log.w(TAG, "could not read the claude cache", it) }
                .getOrNull()
            val doc = decodeClaudeList(text) ?: return@launch
            // A fresh answer that came first wins.
            mutable.update { if (it.fresh) it else it.copy(entries = doc.entries.asCached(), agentsKnown = true) }
        }
    }

    /** Writes the newest good answer (not necessarily [raw]: a later one may have overtaken this write). */
    private fun writeCache(raw: String) {
        latestRaw = raw
        scope.launch(Dispatchers.IO) {
            writeLock.withLock {
                runCatching {
                    val tmp = File(cacheFile.parentFile, cacheFile.name + ".tmp")
                    tmp.writeText(latestRaw)
                    Files.move(
                        tmp.toPath(), cacheFile.toPath(),
                        StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING,
                    )
                }.onFailure { Log.e(TAG, "failed to write the claude cache", it) }
            }
        }
    }

    private companion object {
        const val TAG = "ClaudeRepository"
        const val LIST_TIMEOUT_MS = 8_000L
    }
}
