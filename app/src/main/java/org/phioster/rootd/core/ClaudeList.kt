package org.phioster.rootd.core

import org.json.JSONArray
import org.json.JSONObject

enum class ClaudeKind { SESSION, PROJECT }

data class ClaudeEntry(
    val key: String,
    val kind: ClaudeKind,
    val id: String,
    val title: String,
    val dir: String,
    val lastUsed: Long,
    val running: Boolean,
    /** The active session waits for the owner (`wait` in the list; missing = false). */
    val waiting: Boolean = false,
    /**
     * The other known name where it differs from [title] (`alias`; missing = ""): the live name the Claude app
     * shows while the session runs, else the transcript's own title (`claude-titel`). Never the map's name: that
     * is the title whenever it is not blank.
     */
    val alias: String = "",
    /** Its one active session runs in the background (`bg`; missing = false): only then may `[stop]` end it. */
    val background: Boolean = false,
    /**
     * Active, but every session of it has finished its turn and nothing waits (`idle`; missing = false: an old
     * script, shown as before). Shown `idle` (dim) and not counted as running on the tile.
     */
    val idle: Boolean = false,
    /**
     * An active session of it is open in a Termux terminal (`term`, kind `interactive`; missing = false: an old
     * script, shown as before). RootD cannot attach to it; a tap brings Termux to the front ([claudeOpensTermux]).
     */
    val terminal: Boolean = false,
)

/** [agentsKnown] false: the script could not tell what runs, so every `running` is unknown (and false). */
data class ClaudeListDoc(val entries: List<ClaudeEntry>, val agentsKnown: Boolean)

private fun JSONObject.str(name: String): String? = (opt(name) as? String)

private fun decodeEntry(o: JSONObject): ClaudeEntry? {
    val key = o.str("key")?.takeIf { it.isNotBlank() } ?: return null
    val kind = when (o.str("kind")) {
        "session" -> ClaudeKind.SESSION
        "project" -> ClaudeKind.PROJECT
        else -> return null
    }
    return ClaudeEntry(
        key = key,
        kind = kind,
        id = o.str("id") ?: "",
        title = o.str("title") ?: "",
        dir = o.str("dir") ?: "",
        lastUsed = (o.opt("last") as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L,
        running = o.opt("running") as? Boolean ?: false,
        waiting = o.opt("wait") as? Boolean ?: false,
        alias = o.str("alias") ?: "",
        background = o.opt("bg") as? Boolean ?: false,
        idle = o.opt("idle") as? Boolean ?: false,
        terminal = o.opt("term") as? Boolean ?: false,
    )
}

/** Tolerant: null for text that is no list document; broken items are dropped; duplicate keys keep the first. */
fun decodeClaudeList(text: String?): ClaudeListDoc? {
    if (text.isNullOrBlank()) return null
    val o = runCatching { JSONObject(text) }.getOrNull() ?: return null
    val items = o.opt("items") as? JSONArray ?: return null
    val entries = (0 until items.length())
        .mapNotNull { i -> (items.opt(i) as? JSONObject)?.let { runCatching { decodeEntry(it) }.getOrNull() } }
        .distinctBy { it.key }
    return ClaudeListDoc(entries, o.opt("agents") as? Boolean ?: true)
}

/** Cached lists never claim `running`, `waiting`, `background` or `terminal` (Review Focus 3). */
fun List<ClaudeEntry>.asCached(): List<ClaudeEntry> =
    map { it.copy(running = false, waiting = false, background = false, idle = false, terminal = false) }

private val byRecent = compareByDescending<ClaudeEntry> { it.lastUsed }.thenBy { it.title }

private fun ClaudeEntry.active() = running || waiting

/**
 * Waiting first, then the other running ones (each most recent first), then pinned in pin order, then the
 * rest by lastUsed descending; ties by title.
 */
fun orderClaude(entries: List<ClaudeEntry>, pins: List<String>): List<ClaudeEntry> {
    val waiting = entries.filter { it.waiting }.sortedWith(byRecent)
    val running = waiting + entries.filter { it.running && !it.waiting }.sortedWith(byRecent)
    val rest = entries.filter { !it.active() }
    val pinned = pins.distinct().mapNotNull { p -> rest.firstOrNull { it.key == p } }
    val others = rest.filter { it !in pinned }.sortedWith(byRecent)
    return running + pinned + others
}

const val CLAUDE_SHORT_ROWS = 6

private fun folderName(dir: String): String = dir.trimEnd('/').substringAfterLast('/')

/** Case-insensitive match on title, alias (live name or transcript title) or folder name; a blank query keeps everything. */
fun claudeFilter(entries: List<ClaudeEntry>, query: String): List<ClaudeEntry> {
    val q = query.trim()
    if (q.isEmpty()) return entries
    return entries.filter {
        it.title.contains(q, ignoreCase = true) || it.alias.contains(q, ignoreCase = true) ||
            folderName(it.dir).contains(q, ignoreCase = true)
    }
}

/** "waiting" | "idle" | "running" | "pinned" | "new" | relative time | "" */
fun claudeTag(entry: ClaudeEntry, pins: List<String>, nowSeconds: Long): String = when {
    entry.waiting -> "waiting"
    entry.running && entry.idle -> "idle"
    entry.running -> "running"
    entry.key in pins -> "pinned"
    !entry.canStartInBackground() -> "new"
    else -> relativeTime(nowSeconds, entry.lastUsed)
}

/** A session that was never saved (`last` 0) cannot be started in the background. */
fun ClaudeEntry.canStartInBackground(): Boolean = !(kind == ClaudeKind.SESSION && lastUsed == 0L)

/** `now, 5m, 2h, yesterday, 3d, 2w`; "" when [thenSeconds] is 0 (unknown). */
fun relativeTime(nowSeconds: Long, thenSeconds: Long): String {
    if (thenSeconds == 0L) return ""
    val d = nowSeconds - thenSeconds
    return when {
        d < 60 -> "now"
        d < 3600 -> "${d / 60}m"
        d < 86400 -> "${d / 3600}h"
        d < 2 * 86400 -> "yesterday"
        d < 14 * 86400 -> "${d / 86400}d"
        else -> "${d / (7 * 86400)}w"
    }
}

/**
 * "1 wait" (only waiting sessions are counted, 7.19) | "run" (some run, none waits; no number) | "idle" |
 * "?" (running unknown) | "setup"
 */
fun claudeTileText(runningCount: Int, problem: ClaudeProblem?, agentsKnown: Boolean = true, waitingCount: Int = 0): String = when {
    problem != null -> "setup"
    !agentsKnown -> "?"
    waitingCount > 0 -> "$waitingCount wait"
    runningCount > 0 -> "run"
    else -> "idle"
}

enum class ClaudeProblem(val line: String) {
    TERMUX_MISSING("termux is not installed"),
    PERMISSION("termux permission missing"),
    /** Termux is not running (after a reboot, or killed): Android refuses to start its service from RootD. */
    TERMUX_ASLEEP("open termux once"),
    EXTERNAL_APPS("termux: open termux, run termux-reload-settings"),
    SCRIPT_MISSING("run termux/install.sh in termux"),
    /** The script ran and said `claude missing`, `jq missing` or `flock missing`. */
    TOOL_MISSING("claude, jq or flock missing in termux"),
    NO_ANSWER("termux did not answer"),
    FAILED("claude list failed"),
}

data class TermuxOutcome(val exitCode: Int?, val err: Int?, val errmsg: String?, val stdout: String?, val timedOut: Boolean)

fun claudeProblem(termuxInstalled: Boolean, permissionGranted: Boolean, outcome: TermuxOutcome?): ClaudeProblem? {
    if (!termuxInstalled) return ClaudeProblem.TERMUX_MISSING
    if (!permissionGranted) return ClaudeProblem.PERMISSION
    if (outcome == null) return null // nothing asked yet: no problem known
    val msg = outcome.errmsg.orEmpty()
    if (isTermuxAsleep(msg)) return ClaudeProblem.TERMUX_ASLEEP
    if (msg.contains("allow-external-apps")) return ClaudeProblem.EXTERNAL_APPS
    if (decodeClaudeAck(outcome.stdout).error in TOOL_ERRORS) return ClaudeProblem.TOOL_MISSING
    // 126/127 is a missing script only when it printed nothing: a script that ran answers with its own text.
    val scriptGone = ((outcome.exitCode == 126 || outcome.exitCode == 127) && outcome.stdout.isNullOrBlank()) ||
        (msg.contains("rootd-claude") && listOf("not found", "No such file", "not a regular file", "does not exist").any { msg.contains(it) })
    if (scriptGone) return ClaudeProblem.SCRIPT_MISSING
    if (outcome.timedOut) return ClaudeProblem.NO_ANSWER
    if (outcome.exitCode == 0 && decodeClaudeList(outcome.stdout) != null) return null
    return ClaudeProblem.FAILED
}

/**
 * Android's refusal to start Termux's service while Termux is not running (the bridge's message carries the
 * exception's class name and text).
 */
fun isTermuxAsleep(errmsg: String?): Boolean = errmsg != null && (
    errmsg.contains("app is in background") ||
        errmsg.contains("BackgroundServiceStartNotAllowedException") ||
        errmsg.contains("ForegroundServiceStartNotAllowedException")
    )

/** Result of start/new: parsed `{"ok":…}` document; anything else is a failure. */
data class ClaudeAck(val ok: Boolean, val state: String?, val key: String?, val error: String?)

fun decodeClaudeAck(text: String?): ClaudeAck {
    val o = if (text.isNullOrBlank()) null else runCatching { JSONObject(text) }.getOrNull()
    val ok = o?.opt("ok") as? Boolean
    if (o == null || ok == null) return ClaudeAck(false, null, null, null)
    return ClaudeAck(ok, o.str("state"), o.str("key"), o.str("error"))
}

/** The folder of a created project (`dir` of a good `new` answer), or null. */
fun claudeNewDir(text: String?): String? {
    val o = if (text.isNullOrBlank()) null else runCatching { JSONObject(text) }.getOrNull()
    return if (o?.opt("ok") == true) o.str("dir")?.takeIf { it.isNotBlank() } else null
}

/** The script's own answers for a missing tool (`{"ok":false,"error":…}`). */
private val TOOL_ERRORS = setOf("claude missing", "jq missing", "flock missing")

/** [timedOut]: no answer in time (30 s), but the script may still be starting it. */
fun claudeStartMessage(ack: ClaudeAck, timedOut: Boolean = false): String? = if (ack.ok) null else if (timedOut) {
    "still starting, check the list"
} else when (ack.error) {
    in TOOL_ERRORS -> ClaudeProblem.TOOL_MISSING.line
    "unsaved" -> "never used: long press, terminal"
    "copy" -> "claude made a copy, stopped it"
    "agents" -> "claude not answering"
    "dir" -> "folder is gone"
    "unknown" -> "session not found"
    else -> "claude not started"
}

/** [timedOut]: no answer in time, but the script may still be creating it. */
fun claudeNewMessage(ack: ClaudeAck, timedOut: Boolean = false): String? = if (ack.ok) null else if (timedOut) {
    "still creating, check the list"
} else when (ack.error) {
    in TOOL_ERRORS -> ClaudeProblem.TOOL_MISSING.line
    "exists" -> "a folder with that name exists"
    "name" -> "name needs letters or digits"
    "noid" -> "started, but not listed yet"
    else -> "project not created"
}

/**
 * The prompt panel's text for a `stop` answer: none for success (the row's tag changing is the answer).
 * [timedOut]: no answer in time (30 s), but the script may still be stopping it.
 */
fun claudeStopMessage(ack: ClaudeAck, timedOut: Boolean = false): String? = if (ack.ok) null else if (timedOut) {
    "still stopping, check the list"
} else when (ack.error) {
    "interactive" -> "runs in a termux window"
    "several" -> "several sessions here, use terminal"
    "starting" -> "still starting"
    else -> "not stopped"
}

fun pinKey(entry: ClaudeEntry): String = entry.key
