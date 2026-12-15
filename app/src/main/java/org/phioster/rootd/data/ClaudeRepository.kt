package org.phioster.rootd.data

import android.os.SystemClock
import android.util.Log
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.phioster.rootd.core.ClaudeAck
import org.phioster.rootd.core.ClaudeEntry
import org.phioster.rootd.core.ClaudeFolderAnswer
import org.phioster.rootd.core.ClaudeNewStep
import org.phioster.rootd.core.ClaudeNote
import org.phioster.rootd.core.ClaudeProblem
import org.phioster.rootd.core.RefreshDecision
import org.phioster.rootd.core.TermuxOutcome
import org.phioster.rootd.core.asCached
import org.phioster.rootd.core.canStartInBackground
import org.phioster.rootd.core.canStopClaude
import org.phioster.rootd.core.claudeNewFormlessMessage
import org.phioster.rootd.core.claudeNewPromptMessage
import org.phioster.rootd.core.claudeNewStep
import org.phioster.rootd.core.claudeFolderAnswer
import org.phioster.rootd.core.claudeProblem
import org.phioster.rootd.core.claudeRefreshDecision
import org.phioster.rootd.core.claudeStartMessage
import org.phioster.rootd.core.claudeStopMessage
import org.phioster.rootd.core.claudeThrottleMark
import org.phioster.rootd.core.decodeClaudeAck
import org.phioster.rootd.core.decodeClaudeList
import org.phioster.rootd.core.mayStartClaude
import org.phioster.rootd.core.minusNote
import org.phioster.rootd.core.addClaudeFolder
import org.phioster.rootd.core.claudeListArgs
import org.phioster.rootd.core.claudeNewDir
import org.phioster.rootd.core.claudePanelOpenForces
import org.phioster.rootd.core.claudeTerminalRefusal
import org.phioster.rootd.core.isTermuxAsleep
import org.phioster.rootd.core.plusNote

/**
 * [fresh]: [entries] come from a list received in this process (only then can an entry say `running`);
 * false while the cached list is shown. [agentsKnown] is the fresh list's flag, true while only cached rows
 * are shown. [starting]: keys whose start is under way (ignored for a second start). [stopping]: keys whose stop
 * is under way (neither started nor stopped again meanwhile).
 */
data class ClaudeState(
    val entries: List<ClaudeEntry> = emptyList(),
    val fresh: Boolean = false,
    val problem: ClaudeProblem? = null,
    val loading: Boolean = false,
    val starting: Set<String> = emptySet(),
    val agentsKnown: Boolean = true,
    val stopping: Set<String> = emptySet(),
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
    private val nextNoteId = AtomicLong(1)

    /**
     * Ready-made text for every failed start or new project, oldest first, up to three; the UI shows the first
     * in the prompt panel and then calls [noteShown]. Held here on the app scope until shown, so a message that
     * comes while the activity is gone or being recreated is not lost (process death loses it).
     */
    val notes: StateFlow<List<ClaudeNote>> = noteFlow.asStateFlow()

    /** The note [id] was shown: it goes (a second call for it changes nothing). */
    fun noteShown(id: Long) {
        noteFlow.update { it.minusNote(id) }
    }

    private fun post(text: String) {
        val note = ClaudeNote(nextNoteId.getAndIncrement(), text)
        noteFlow.update { it.plusNote(note) }
    }

    private var lastRunMs: Long? = null
    /** When the last list answered (or gave up), good or not; monotonic. */
    private var lastAnswerMs: Long? = null
    private var inFlight = false
    private var queued = false
    private val writeLock = Mutex()
    @Volatile private var latestRaw = ""

    /**
     * Throttled to one call per 15 s unless forced; one at a time (a forced one during a run follows it).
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
        when (claudeRefreshDecision(SystemClock.elapsedRealtime(), lastRunMs, force, inFlight)) {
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

    private fun runList() {
        inFlight = true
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
     * Starts [entry] in the background: false when ignored (a start of it is under way, the fresh list says it
     * runs, or it was never saved — then with its message). A failed start sends its message. Either way the
     * key stays in `starting` until a forced list has answered (2 s after a successful start, at once after a
     * failed one), so a row never looks startable before the list knows what runs.
     */
    fun start(entry: ClaudeEntry): Boolean {
        if (!entry.canStartInBackground()) {
            claudeStartMessage(ClaudeAck(ok = false, state = null, key = null, error = "unsaved"))?.let(::post)
            return false
        }
        val now = state.value
        val freshEntry = if (now.fresh) now.entries.firstOrNull { it.key == entry.key } else null
        if (!mayStartClaude(entry.key, now.starting, freshEntry, now.stopping)) return false
        mutable.update { it.copy(starting = it.starting + entry.key) }
        scope.launch {
            try {
                val outcome = bridge.run(listOf("start", entry.key), START_TIMEOUT_MS)
                val message = if (isTermuxAsleep(outcome.errmsg)) {
                    ClaudeProblem.TERMUX_ASLEEP.line
                } else {
                    claudeStartMessage(decodeClaudeAck(outcome.stdout), outcome.timedOut)
                }
                if (message != null) post(message) else delay(START_REFRESH_DELAY_MS)
                refresh(force = true)
                withTimeoutOrNull(2 * LIST_TIMEOUT_MS + 1_000) { mutable.first { !it.loading } }
            } finally {
                mutable.update { it.copy(starting = it.starting - entry.key) }
            }
        }
        return true
    }

    /**
     * Stops [entry]'s background session (`rootd-claude stop`): false when ignored ([canStopClaude] on the fresh
     * list's entry: not a fresh background entry that runs, or a start or stop of it is under way). A failed stop
     * sends its message ([claudeStopMessage]); a successful one none (the row's tag is the answer). The key stays
     * in `stopping` until a forced list has answered, as `starting` does for a start.
     */
    fun stop(entry: ClaudeEntry): Boolean {
        val now = state.value
        val freshEntry = if (now.fresh) now.entries.firstOrNull { it.key == entry.key } else null
        if (freshEntry == null || !canStopClaude(freshEntry, now.fresh, now.starting, now.stopping)) return false
        mutable.update { it.copy(stopping = it.stopping + entry.key) }
        scope.launch {
            try {
                val outcome = bridge.run(listOf("stop", entry.key), STOP_TIMEOUT_MS)
                val message = claudeStopMessage(decodeClaudeAck(outcome.stdout), outcome.timedOut)
                if (message != null) post(message) else delay(START_REFRESH_DELAY_MS)
                refresh(force = true)
                withTimeoutOrNull(2 * LIST_TIMEOUT_MS + 1_000) { mutable.first { !it.loading } }
            } finally {
                mutable.update { it.copy(stopping = it.stopping - entry.key) }
            }
        }
        return true
    }

    /**
     * Opens [entry] in a Termux terminal session; null when Termux was asked, else the message to show: refused
     * while a start of it is under way (the script refuses too), or Termux could not be asked.
     */
    fun terminal(entry: ClaudeEntry): String? {
        claudeTerminalRefusal(entry.key, state.value.starting)?.let { return it }
        return if (bridge.openTerminal(listOf("term", entry.key))) null else "termux not reachable"
    }

    /**
     * Creates a project folder and starts claude in it; returns what the waiting form does next. The call runs
     * on the app scope, so it never dies with the form. While the form waits, only what it does not show
     * itself goes to [notes] ([claudeNewPromptMessage]); once the form is gone (its wait cancelled: Back,
     * Home, a stop), the answer is reported there in full ([claudeNewFormlessMessage], `project created`
     * included). A refresh is forced afterwards. Call from the main thread (the scope is Main too, so the
     * hand-over below has no race).
     */
    @OptIn(ExperimentalCoroutinesApi::class) // getCompleted
    suspend fun newProject(name: String, description: String): ClaudeNewStep {
        val answer = CompletableDeferred<Pair<ClaudeAck, Boolean>>()
        var formGone = false
        scope.launch {
            val outcome = bridge.run(listOf("new", name, description), NEW_TIMEOUT_MS)
            val ack = decodeClaudeAck(outcome.stdout)
            // Its folder joins the list's folders (it shows as the named session's row while that line exists).
            claudeNewDir(outcome.stdout)?.let { dir -> settingsStore.update { it.addClaudeFolder(dir) } }
            if (formGone) {
                post(claudeNewFormlessMessage(ack, outcome.timedOut))
            } else {
                claudeNewPromptMessage(ack, outcome.timedOut)?.let(::post)
                answer.complete(ack to outcome.timedOut)
            }
            refresh(force = true)
        }
        try {
            val (ack, timedOut) = answer.await()
            return claudeNewStep(ack, timedOut)
        } catch (e: CancellationException) {
            // Answered, but the form went before it could act: the rest of the report goes to the prompt.
            if (answer.isCompleted) {
                val (ack, timedOut) = answer.getCompleted()
                if (claudeNewPromptMessage(ack, timedOut) == null) {
                    post(claudeNewFormlessMessage(ack, timedOut))
                }
            } else {
                formGone = true
            }
            throw e
        }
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
        /** `claude --bg` may take a while on this phone; the script holds the session lock meanwhile. */
        const val START_TIMEOUT_MS = 30_000L
        /** `new` starts claude and waits up to ~3 s for its id: longer than list or start. */
        const val NEW_TIMEOUT_MS = 30_000L
        /** `claude stop` holds the session lock like a start; the same wait. */
        const val STOP_TIMEOUT_MS = 30_000L
        const val START_REFRESH_DELAY_MS = 2_000L
    }
}
