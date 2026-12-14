package org.phioster.rootd.core

/** A list refresh that is not forced runs at most once in this interval. */
const val CLAUDE_REFRESH_INTERVAL_MS = 15_000L

enum class RefreshDecision { RUN, SKIP, QUEUE }

/**
 * One list call at a time: while one runs, a forced refresh is queued to run right after it (its answer may
 * predate what forced it), any other is skipped. Otherwise a forced one runs, and an unforced one only when
 * the last run started [CLAUDE_REFRESH_INTERVAL_MS] ago or more (or never). [nowMs] and [lastRunMs] come
 * from a monotonic clock.
 */
fun claudeRefreshDecision(nowMs: Long, lastRunMs: Long?, force: Boolean, inFlight: Boolean): RefreshDecision = when {
    inFlight -> if (force) RefreshDecision.QUEUE else RefreshDecision.SKIP
    force || lastRunMs == null -> RefreshDecision.RUN
    nowMs - lastRunMs >= CLAUDE_REFRESH_INTERVAL_MS -> RefreshDecision.RUN
    else -> RefreshDecision.SKIP
}

/**
 * Review Focus 2: a key is started only when no start of it is under way and the list received in this
 * process ([freshEntry]; null when only cached rows are known) does not say it runs.
 */
fun mayStartClaude(key: String, starting: Set<String>, freshEntry: ClaudeEntry?): Boolean =
    key !in starting && freshEntry?.running != true && freshEntry?.waiting != true

/**
 * Waiting callers by request number. Each number is handed out once; [complete] delivers to the callback at
 * most once and forgets it; a number that is unknown (never handed out, already completed, or [remove]d after
 * a timeout) is ignored. Thread-safe.
 */
class ResultTable<T> {
    private val waiting = HashMap<Int, (T) -> Unit>()
    private var next = 1

    @Synchronized fun add(callback: (T) -> Unit): Int {
        val id = next++
        waiting[id] = callback
        return id
    }

    fun complete(id: Int, value: T): Boolean {
        val callback = synchronized(this) { waiting.remove(id) } ?: return false
        callback(value)
        return true
    }

    @Synchronized fun remove(id: Int) {
        waiting.remove(id)
    }
}

private const val RESULT_URI_PREFIX = "rootd://termux-result/"

/**
 * The data URI of a result `PendingIntent`: unique per request (two pending results never collapse into one
 * `PendingIntent`) and per process ([token]), so a result meant for a process that died is never taken for a
 * request of a later one that got the same number.
 */
fun termuxResultUri(token: String, id: Int): String = "$RESULT_URI_PREFIX$token/$id"

/** The request number of [uri] when it was made by [termuxResultUri] with [token]; null otherwise. */
fun termuxResultId(uri: String?, token: String): Int? {
    if (uri == null || !uri.startsWith(RESULT_URI_PREFIX)) return null
    val parts = uri.removePrefix(RESULT_URI_PREFIX).split('/')
    if (parts.size != 2 || parts[0] != token) return null
    return parts[1].toIntOrNull()
}

/** A message for the prompt panel (a failed start, a new project's answer), held until it was shown. */
data class ClaudeNote(val id: Long, val text: String)

/** Undelivered messages kept at most; the oldest goes first. */
const val CLAUDE_NOTES_KEPT = 3

/** [note] queued behind the others, the oldest dropped beyond [CLAUDE_NOTES_KEPT]. */
fun List<ClaudeNote>.plusNote(note: ClaudeNote): List<ClaudeNote> = (this + note).takeLast(CLAUDE_NOTES_KEPT)

/** Without the note [id] (shown); a second call for the same id takes nothing else. */
fun List<ClaudeNote>.minusNote(id: Long): List<ClaudeNote> = filterNot { it.id == id }
