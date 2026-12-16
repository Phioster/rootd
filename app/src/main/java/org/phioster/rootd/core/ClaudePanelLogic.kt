package org.phioster.rootd.core

/** What a tap on a row of the claude panel does. */
enum class ClaudeTap {
    /** Start in the background, bring the Claude app to the front, close the panel. */
    START_AND_OPEN,
    /** Already running: only bring the Claude app to the front, close the panel. */
    OPEN_ONLY,
    /** Open in a Termux terminal ([claudeOpensTermux]): only bring Termux to the front, close the panel. */
    OPEN_TERMUX,
    /** Never saved: ask the repository anyway (it sends its hint); the panel stays open with the row's actions shown. */
    STAY_WITH_MESSAGE,
    /** A start or a stop of it is under way: nothing. */
    IGNORE,
    /** A row shows its long-press actions: the tap only puts its tag back. */
    CLOSE_ACTIONS,
}

/** [actionsKey]: the row that shows `[terminal]` `[stop]` `[pin]` instead of its tag, if any. */
fun claudeRowTap(entry: ClaudeEntry, starting: Set<String>, actionsKey: String?, stopping: Set<String> = emptySet()): ClaudeTap = when {
    actionsKey != null -> ClaudeTap.CLOSE_ACTIONS
    entry.key in starting || entry.key in stopping -> ClaudeTap.IGNORE
    claudeOpensTermux(entry) -> ClaudeTap.OPEN_TERMUX
    entry.running || entry.waiting -> ClaudeTap.OPEN_ONLY
    !entry.canStartInBackground() -> ClaudeTap.STAY_WITH_MESSAGE
    else -> ClaudeTap.START_AND_OPEN
}

/** The tag on the right of a row: `starting` / `stopping` while its start / stop is under way, else [claudeTag]. */
fun claudeRowTag(
    entry: ClaudeEntry,
    pins: List<String>,
    starting: Set<String>,
    nowSeconds: Long,
    stopping: Set<String> = emptySet(),
): String = when (entry.key) {
    in starting -> "starting"
    in stopping -> "stopping"
    else -> claudeTag(entry, pins, nowSeconds)
}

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
 * The folder name `rootd-claude new` makes of [name] (as `~/.shortcuts/Neue Idee`): `|` `,` and control
 * characters become spaces, A–Z and ÄÖÜ go lowercase, äöüß become ae/oe/ue/ss, every other run of characters
 * becomes one `-`, and a `-` at either end goes.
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

/** What `[create]` does. */
enum class ClaudeCreatePress {
    /** A create is under way: a second tap does nothing. */
    IGNORE,
    /** No letters or digits, or too long ([claudeNameProblem]): only the name field is marked, no Termux call. */
    BAD_NAME,
    /** Ask the script. */
    RUN,
}

fun claudeCreatePress(name: String, creating: Boolean): ClaudeCreatePress = when {
    creating -> ClaudeCreatePress.IGNORE
    !claudeNameValid(name) -> ClaudeCreatePress.BAD_NAME
    else -> ClaudeCreatePress.RUN
}

/** What the new-project form does with the script's answer. */
enum class ClaudeNewStep {
    /** Created: open the Claude app, close the panel. */
    OPEN_AND_CLOSE,
    /** `a folder with that name exists` under the name field; the form stays. */
    EXISTS,
    /** The name field marked, `name needs letters or digits`; the form stays. */
    BAD_NAME,
    /**
     * No answer in time (it may still be creating), or started but its id unknown (`noid`: folder and session
     * exist, a retry could only say `exists`): back to the list, which is asked again; the panel stays.
     */
    BACK_TO_LIST,
    /** Any other failure: the form stays with its text; the message goes to the prompt panel. */
    STAY,
}

fun claudeNewStep(ack: ClaudeAck, timedOut: Boolean): ClaudeNewStep = when {
    timedOut -> ClaudeNewStep.BACK_TO_LIST
    ack.ok -> ClaudeNewStep.OPEN_AND_CLOSE
    ack.error == "noid" -> ClaudeNewStep.BACK_TO_LIST
    ack.error == "exists" -> ClaudeNewStep.EXISTS
    ack.error == "name" -> ClaudeNewStep.BAD_NAME
    else -> ClaudeNewStep.STAY
}

/** The prompt panel's text for a new-project answer: none for what the form shows itself (or for success). */
fun claudeNewPromptMessage(ack: ClaudeAck, timedOut: Boolean): String? = when (claudeNewStep(ack, timedOut)) {
    ClaudeNewStep.OPEN_AND_CLOSE, ClaudeNewStep.EXISTS, ClaudeNewStep.BAD_NAME -> null
    ClaudeNewStep.BACK_TO_LIST, ClaudeNewStep.STAY -> claudeNewMessage(ack, timedOut)
}

/**
 * The prompt panel's text for a new-project answer that came when no form was waiting for it any more (Back,
 * Home, a stop during `creating…`): every outcome, success included (the Claude app is not opened then).
 */
fun claudeNewFormlessMessage(ack: ClaudeAck, timedOut: Boolean): String =
    claudeNewMessage(ack, timedOut) ?: "project created"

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
