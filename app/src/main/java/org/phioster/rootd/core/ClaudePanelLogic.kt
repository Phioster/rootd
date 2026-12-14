package org.phioster.rootd.core

/** What a tap on a row of the claude panel does. */
enum class ClaudeTap {
    /** Start in the background, bring the Claude app to the front, close the panel. */
    START_AND_OPEN,
    /** Already running: only bring the Claude app to the front, close the panel. */
    OPEN_ONLY,
    /** Never saved: ask the repository anyway (it sends its hint), the panel stays open for a long press. */
    STAY_WITH_MESSAGE,
    /** A start of it is under way: nothing. */
    IGNORE,
    /** A row shows its long-press actions: the tap only puts its tag back. */
    CLOSE_ACTIONS,
}

/** [actionsKey]: the row that shows `[terminal]` `[pin]` instead of its tag, if any. */
fun claudeRowTap(entry: ClaudeEntry, starting: Set<String>, actionsKey: String?): ClaudeTap = when {
    actionsKey != null -> ClaudeTap.CLOSE_ACTIONS
    entry.key in starting -> ClaudeTap.IGNORE
    entry.running -> ClaudeTap.OPEN_ONLY
    !entry.canStartInBackground() -> ClaudeTap.STAY_WITH_MESSAGE
    else -> ClaudeTap.START_AND_OPEN
}

/** The tag on the right of a row: `starting` while its start is under way, else [claudeTag]. */
fun claudeRowTag(entry: ClaudeEntry, pins: List<String>, starting: Set<String>, nowSeconds: Long): String =
    if (entry.key in starting) "starting" else claudeTag(entry, pins, nowSeconds)

/** The rows of the panel's short (LIST) mode. */
fun claudeShortList(entries: List<ClaudeEntry>, pins: List<String>): List<ClaudeEntry> =
    orderClaude(entries, pins).take(CLAUDE_SHORT_ROWS)

enum class ClaudeListNote { NONE, LOADING, EMPTY }

/** The line shown instead of rows: `loading…` while a list is on its way, `no sessions yet` without a problem. */
fun claudeListNote(hasRows: Boolean, loading: Boolean, problem: ClaudeProblem?): ClaudeListNote = when {
    hasRows -> ClaudeListNote.NONE
    loading -> ClaudeListNote.LOADING
    problem != null -> ClaudeListNote.NONE
    else -> ClaudeListNote.EMPTY
}

/** The one action RootD itself can take on a problem line. */
enum class ClaudeFix(val label: String) { GRANT("grant"), RETRY("retry") }

fun claudeFix(problem: ClaudeProblem): ClaudeFix? = when (problem) {
    ClaudeProblem.PERMISSION -> ClaudeFix.GRANT
    ClaudeProblem.NO_ANSWER, ClaudeProblem.FAILED -> ClaudeFix.RETRY
    ClaudeProblem.SCRIPT_MISSING, ClaudeProblem.EXTERNAL_APPS, ClaudeProblem.TERMUX_MISSING -> null
}

/** The tile's value; running sessions are counted only from a list received in this process. */
fun claudeTileValue(entries: List<ClaudeEntry>, fresh: Boolean, problem: ClaudeProblem?, agentsKnown: Boolean): String =
    claudeTileText(if (fresh) entries.count { it.running } else 0, problem, agentsKnown)

/** The throttle's last run after a list run that started at [runStartMs]: only a good answer counts. */
fun claudeThrottleMark(runStartMs: Long, before: Long?, good: Boolean): Long? = if (good) runStartMs else before
