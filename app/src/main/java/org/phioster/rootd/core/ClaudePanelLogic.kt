package org.phioster.rootd.core

/** What a tap on a row of the claude panel does (7.19). */
enum class ClaudeTap {
    /** Hand the row over to Glenn Code ([glennRowHandOver]), whatever its state; the panel closes. */
    HAND_OVER,
    /** A row shows its long-press action: the tap only puts its tag back. */
    CLOSE_ACTIONS,
}

/** [actionsKey]: the row that shows `[pin]`/`[unpin]` instead of its tag, if any. */
@Suppress("UNUSED_PARAMETER") // every row hands over alike; the entry stays in the signature for the call site
fun claudeRowTap(entry: ClaudeEntry, actionsKey: String?): ClaudeTap =
    if (actionsKey != null) ClaudeTap.CLOSE_ACTIONS else ClaudeTap.HAND_OVER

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
    ClaudeProblem.SCRIPT_MISSING, ClaudeProblem.TOOL_MISSING, ClaudeProblem.EXTERNAL_APPS, ClaudeProblem.TERMUX_MISSING,
    ClaudeProblem.TERMUX_ASLEEP -> null
}

/** The tile's value; running sessions are counted only from a list received in this process. */
fun claudeTileValue(entries: List<ClaudeEntry>, fresh: Boolean, problem: ClaudeProblem?, agentsKnown: Boolean): String =
    claudeTileText(
        // A session that finished its turn (idle) is not counted as running.
        if (fresh) entries.count { it.waiting || (it.running && !it.idle) } else 0, problem, agentsKnown,
        waitingCount = if (fresh) entries.count { it.waiting } else 0,
    )

/** The throttle's last run after a list run that started at [runStartMs]: only a good answer counts. */
fun claudeThrottleMark(runStartMs: Long, before: Long?, good: Boolean): Long? = if (good) runStartMs else before

/** The claude panel's modes: the short list, the whole list with a filter line, the new-project form. */
enum class ClaudePanelMode { LIST, ALL, NEW }

/** Where Back (and the header's `back`) goes from [mode]: the list first; null closes the panel. */
fun claudeBackTarget(mode: ClaudePanelMode): ClaudePanelMode? = if (mode == ClaudePanelMode.LIST) null else ClaudePanelMode.LIST

/** The header's right-hand action. */
fun claudeHeaderAction(mode: ClaudePanelMode): String = if (mode == ClaudePanelMode.LIST) "close" else "back"

/** The rows of the panel's ALL mode: the whole ordered list, filtered by [query]. */
fun claudeAllList(entries: List<ClaudeEntry>, pins: List<String>, query: String): List<ClaudeEntry> =
    claudeFilter(orderClaude(entries, pins), query)

private val SLUG_FOLD = Regex("[\n\r\t|,]")
private val SLUG_OTHER = Regex("[^a-z0-9]+")

/**
 * The folder name made of [name] (as `~/.shortcuts/Neue Idee` makes it, and `rootd-claude new` did up to
 * 0.7.0): `|` `,` and control characters become spaces, A–Z and ÄÖÜ go lowercase, äöüß become ae/oe/ue/ss,
 * every other run of characters becomes one `-`, and a `-` at either end goes.
 */
fun claudeSlug(name: String): String {
    val lower = name.replace(SLUG_FOLD, " ")
        .map { c -> if (c in 'A'..'Z' || c == 'Ä' || c == 'Ö' || c == 'Ü') c.lowercaseChar() else c }
        .joinToString("")
    return lower.replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
        .replace(SLUG_OTHER, "-").trim('-')
}

/** The longest folder name `[create]` accepts, in bytes. */
const val CLAUDE_SLUG_MAX_BYTES = 100

/** Why `[create]` refuses [name] (the form's line under the name field), or null for a good name. */
fun claudeNameProblem(name: String): String? {
    val slug = claudeSlug(name)
    return when {
        slug.isEmpty() -> "name needs letters or digits"
        slug.toByteArray(Charsets.UTF_8).size > CLAUDE_SLUG_MAX_BYTES -> "name is too long"
        else -> null
    }
}

/** A name the script accepts (its folder name is not empty) and that is not too long. */
fun claudeNameValid(name: String): Boolean = claudeNameProblem(name) == null

/** What a tap on `[grant]` does first. */
enum class ClaudeGrant {
    /** Show Android's question. */
    ASK,
    /** Android will not show it again (denied before, no rationale): RootD's page in the system settings. */
    OPEN_SETTINGS,
}

/** [deniedBefore]: a request was denied before (persisted, either request); [rationale]: `shouldShowRequestPermissionRationale`. */
fun claudeGrantStart(deniedBefore: Boolean, rationale: Boolean): ClaudeGrant =
    if (deniedBefore && !rationale) ClaudeGrant.OPEN_SETTINGS else ClaudeGrant.ASK
