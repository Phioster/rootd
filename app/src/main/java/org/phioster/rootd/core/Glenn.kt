package org.phioster.rootd.core

/*
 * The hand-over to Glenn Code (7.19): which intent a list row or `[+ new project]` gets, with cleaned extras,
 * and what the launch came to. Pure; the Android call lives in `ui/home/SystemActions.kt`.
 */

const val GLENN_PACKAGE = "org.phioster.glenncode"
const val GLENN_ACTION_OPEN = "org.phioster.glenncode.action.OPEN_SESSION"
const val GLENN_ACTION_NEW = "org.phioster.glenncode.action.NEW_SESSION"
const val GLENN_EXTRA_SESSION_ID = "session_id"
const val GLENN_EXTRA_CWD = "cwd"
const val GLENN_EXTRA_TITLE = "title"
const val GLENN_EXTRA_CREATE = "create"

/** The longest title handed over, in code points. */
const val GLENN_TITLE_MAX = 200

const val GLENN_NOT_FOUND_LINE = "glenn code not found"
const val GLENN_TOO_OLD_LINE = "glenn code too old"
const val GLENN_FAILED_LINE = "glenn code did not open"
const val GLENN_OUTSIDE_HOME_LINE = "folder not in termux home"
const val GLENN_NO_SESSION_LINE = "session not found"

sealed interface GlennHandOver {
    /** `OPEN_SESSION`; [cwd] and [title] are optional extras, left out when null. */
    data class Open(val sessionId: String, val cwd: String?, val title: String?) : GlennHandOver
    /** `NEW_SESSION`; [create] true only for `[+ new project]` (Glenn's helper makes the folder). */
    data class New(val cwd: String, val title: String?, val create: Boolean) : GlennHandOver
    /** No intent: [line] goes to the prompt panel. */
    data class Refused(val line: String) : GlennHandOver
}

private val GLENN_UUID = Regex("[0-9A-Fa-f]{8}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{12}")
private val GLENN_SPACES = Regex("\\s+")

/** A UUID (8-4-4-4-12 hex digits, any case): the only session id Glenn Code accepts. */
fun isGlennSessionId(id: String): Boolean = GLENN_UUID.matches(id)

/**
 * One line: control characters, the line and paragraph separators (U+2028, U+2029), the bidi controls
 * ([isBidiControl]) and unpaired surrogates become spaces; the zero-width joiner and non-joiner (U+200D, U+200C) stay
 * (emoji sequences, scripts that need them); every other format character (zero-width space, soft hyphen, ...) goes
 * without a trace; runs of whitespace one space, trimmed, at most [GLENN_TITLE_MAX] code points (never a broken
 * surrogate pair); null when nothing is left.
 */
fun glennTitle(text: String): String? {
    val line = glennOneLine(text).replace(GLENN_SPACES, " ").trim()
    val cut = if (line.codePointCount(0, line.length) > GLENN_TITLE_MAX) {
        line.substring(0, line.offsetByCodePoints(0, GLENN_TITLE_MAX)).trimEnd()
    } else {
        line
    }
    return cut.ifEmpty { null }
}

/** The bidi controls (embeddings, overrides, isolates, marks): they could reorder what follows them. */
private fun isBidiControl(cp: Int): Boolean =
    cp in 0x202A..0x202E || cp in 0x2066..0x2069 || cp == 0x200E || cp == 0x200F || cp == 0x061C

private fun glennOneLine(text: String): String {
    val out = StringBuilder(text.length)
    var i = 0
    while (i < text.length) {
        val c = text[i]
        if (Character.isHighSurrogate(c) && i + 1 < text.length && Character.isLowSurrogate(text[i + 1])) {
            val cp = Character.toCodePoint(c, text[i + 1])
            // No bidi control lies outside the BMP; a supplementary format character (a tag) just goes.
            if (Character.getType(cp) != Character.FORMAT.toInt()) out.append(c).append(text[i + 1])
            i += 2
            continue
        }
        when {
            c.isISOControl() || c == '\u2028' || c == '\u2029' || Character.isSurrogate(c) || isBidiControl(c.code) ->
                out.append(' ')
            c == '\u200D' || c == '\u200C' -> out.append(c)
            Character.getType(c) == Character.FORMAT.toInt() -> Unit
            else -> out.append(c)
        }
        i++
    }
    return out.toString()
}

/**
 * [dir] without a trailing `/` when it is absolute, has no `.`, `..` or empty segment (`//`) and no control
 * character, and is [home] itself or below it; else null.
 */
fun glennCwd(dir: String, home: String): String? {
    val d = dir.trimEnd('/')
    val h = home.trimEnd('/')
    if (!d.startsWith("/") || h.isEmpty()) return null
    if (d.any { it.isISOControl() }) return null
    if (d.split('/').drop(1).any { it.isEmpty() || it == "." || it == ".." }) return null
    return d.takeIf { it == h || it.startsWith("$h/") }
}

/**
 * A row with an id opens that session (any state: running, waiting, saved, open in Termux); an id that is no
 * UUID is refused. A project without an id starts a new session in its folder, which must lie below [home].
 */
fun glennRowHandOver(entry: ClaudeEntry, home: String): GlennHandOver {
    if (entry.id.isNotBlank()) {
        return if (isGlennSessionId(entry.id)) {
            GlennHandOver.Open(entry.id, glennCwd(entry.dir, home), glennTitle(entry.title))
        } else {
            GlennHandOver.Refused(GLENN_NO_SESSION_LINE)
        }
    }
    if (entry.kind != ClaudeKind.PROJECT) return GlennHandOver.Refused(GLENN_NO_SESSION_LINE)
    val cwd = glennCwd(entry.dir, home)
    if (cwd == null || cwd == home.trimEnd('/')) return GlennHandOver.Refused(GLENN_OUTSIDE_HOME_LINE)
    return GlennHandOver.New(cwd, glennTitle(entry.title.ifBlank { cwd.substringAfterLast('/') }), create = false)
}

/** `[+ new project]`: the name checked as before ([claudeNameProblem]); Glenn's helper makes the folder. */
fun glennNewProject(name: String, home: String): GlennHandOver {
    val problem = claudeNameProblem(name)
    if (problem != null) return GlennHandOver.Refused(problem)
    return GlennHandOver.New("${home.trimEnd('/')}/${claudeSlug(name)}", glennTitle(name), create = true)
}

/**
 * The folder `[+ new project]` keeps in the list's folders (`settings → glenn`), so the project stays listed
 * after its session ends: the [handOver]'s `cwd` when it was a `NEW_SESSION` with `create` and was sent ([line]
 * null, as [glennLaunchLine] gives for [GlennLaunch.SENT]); null for a refusal, a failed launch or a project row.
 */
fun glennFolderToKeep(handOver: GlennHandOver, line: String?): String? =
    if (line == null && handOver is GlennHandOver.New && handOver.create) handOver.cwd else null

enum class GlennLaunch { SENT, NOT_INSTALLED, TOO_OLD, FAILED }

/**
 * Not installed: nothing else is asked. Installed but the action does not resolve (older than 0.2.0): too old,
 * nothing started. [start] false (refused or thrown): failed.
 */
fun glennLaunchResult(installed: Boolean, resolves: () -> Boolean, start: () -> Boolean): GlennLaunch = when {
    !installed -> GlennLaunch.NOT_INSTALLED
    !resolves() -> GlennLaunch.TOO_OLD
    !start() -> GlennLaunch.FAILED
    else -> GlennLaunch.SENT
}

/** The package lookup: found, not installed (`NameNotFoundException`), or failed for another reason. */
enum class GlennLookup { FOUND, MISSING, FAILED }

/**
 * As above from the lookup: a lookup that failed for another reason than a missing package is [GlennLaunch.FAILED]
 * (`glenn code did not open`, not `not found`), and nothing else is asked.
 */
fun glennLaunchResult(lookup: GlennLookup, resolves: () -> Boolean, start: () -> Boolean): GlennLaunch =
    if (lookup == GlennLookup.FAILED) GlennLaunch.FAILED else glennLaunchResult(lookup == GlennLookup.FOUND, resolves, start)

/** The prompt panel's line for [result]; none when it was sent. */
fun glennLaunchLine(result: GlennLaunch): String? = when (result) {
    GlennLaunch.SENT -> null
    GlennLaunch.NOT_INSTALLED -> GLENN_NOT_FOUND_LINE
    GlennLaunch.TOO_OLD -> GLENN_TOO_OLD_LINE
    GlennLaunch.FAILED -> GLENN_FAILED_LINE
}
