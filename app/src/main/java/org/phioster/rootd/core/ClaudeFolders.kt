package org.phioster.rootd.core

import org.json.JSONArray
import org.json.JSONObject

// `[+ folder]` in the settings section `claude` (0.4.1): the folders directly in the Termux home that
// `rootd-claude folders` names, offered to be added to the list's folders.

/** At most this many names are taken from an answer; the script sends no more either. */
const val CLAUDE_FOLDERS_MAX = 500
/** A longer name is left out (the script leaves it out too). */
const val CLAUDE_FOLDER_NAME_MAX = 200
/** A longer answer is no answer (500 names of 200 characters, escaped, stay well below). */
const val CLAUDE_FOLDERS_MAX_TEXT = 1_000_000

/** What the folders call gave: the names, or why there are none to offer. */
sealed interface ClaudeFolderAnswer {
    data class Names(val names: List<String>) : ClaudeFolderAnswer
    data class Failed(val problem: ClaudeProblem) : ClaudeFolderAnswer
}

/** One folder `[+ folder]` offers: its [name] in the Termux home and the absolute [dir] that is added. */
data class ClaudeFolderChoice(val name: String, val dir: String)

/** A usable folder name: not blank, not hidden, no `/`, no `|`, no control character, at most 200 characters. */
private fun usableName(n: String): Boolean =
    n.isNotBlank() && n.length <= CLAUDE_FOLDER_NAME_MAX && !n.startsWith(".") && '/' !in n && '|' !in n &&
        n.none { it.isISOControl() }

/**
 * The names of a good `{"ok":true,"folders":[…]}` answer, unusable ones dropped, at most [CLAUDE_FOLDERS_MAX];
 * null for anything else (also an over-long text).
 */
fun decodeClaudeFolders(text: String?): List<String>? {
    if (text.isNullOrBlank() || text.length > CLAUDE_FOLDERS_MAX_TEXT) return null
    val o = runCatching { JSONObject(text) }.getOrNull() ?: return null
    if (o.opt("ok") != true) return null
    val a = o.opt("folders") as? JSONArray ?: return null
    val out = ArrayList<String>()
    for (i in 0 until a.length()) {
        val n = a.opt(i) as? String ?: continue
        if (usableName(n)) out += n
        if (out.size >= CLAUDE_FOLDERS_MAX) break
    }
    return out
}

/** The answer of `rootd-claude folders`, with the claude section's problems (an older script: install.sh). */
fun claudeFolderAnswer(termuxInstalled: Boolean, permissionGranted: Boolean, outcome: TermuxOutcome?): ClaudeFolderAnswer {
    claudeProblem(termuxInstalled, permissionGranted, null)?.let { return ClaudeFolderAnswer.Failed(it) }
    if (outcome == null) return ClaudeFolderAnswer.Failed(ClaudeProblem.NO_ANSWER)
    if (outcome.exitCode == 0) decodeClaudeFolders(outcome.stdout)?.let { return ClaudeFolderAnswer.Names(it) }
    // A script installed before 0.4.1 does not know `folders` and answers `usage`.
    if (!outcome.timedOut && decodeClaudeAck(outcome.stdout).error == "usage") return ClaudeFolderAnswer.Failed(ClaudeProblem.SCRIPT_MISSING)
    val problem = claudeProblem(termuxInstalled, permissionGranted, outcome)
    return ClaudeFolderAnswer.Failed(problem ?: ClaudeProblem.FAILED)
}

/**
 * What `[+ folder]` offers: the [names] as folders of [home] that are not among [folders] yet (a trailing `/`
 * does not count), each once, sorted case-insensitively.
 */
fun claudeFolderOffer(names: List<String>, home: String, folders: List<String>): List<ClaudeFolderChoice> {
    val have = folders.map { it.trimEnd('/') }.toSet()
    val base = home.trimEnd('/')
    return names.filter(::usableName).distinct()
        .map { ClaudeFolderChoice(it, "$base/$it") }
        .filter { it.dir !in have }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { c: ClaudeFolderChoice -> c.name }.thenBy { it.name })
}

/** The line under `[+ folder]`: `loading…` while asked ([answer] null), `no more folders`, a problem; null: rows. */
fun claudeFolderLine(answer: ClaudeFolderAnswer?, offered: Int = -1): String? = when (answer) {
    null -> "loading…"
    is ClaudeFolderAnswer.Failed -> answer.problem.line
    is ClaudeFolderAnswer.Names -> if ((if (offered >= 0) offered else answer.names.size) == 0) "no more folders" else null
}

/**
 * The `filter` field over the offered folders: the text trimmed; empty keeps all; else the folders whose name
 * contains it (case ignored), those that start with it first, each group in [offer]'s order (alphabetical).
 */
fun claudeFolderFilter(offer: List<ClaudeFolderChoice>, query: String): List<ClaudeFolderChoice> {
    val q = query.trim().lowercase(java.util.Locale.ROOT)
    if (q.isEmpty()) return offer
    val hits = offer.filter { it.name.lowercase(java.util.Locale.ROOT).contains(q) }
    val (starts, rest) = hits.partition { it.name.lowercase(java.util.Locale.ROOT).startsWith(q) }
    return starts + rest
}
