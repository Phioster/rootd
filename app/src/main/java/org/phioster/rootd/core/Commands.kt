package org.phioster.rootd.core

enum class CommandId { WIFI, WIFI_RESTART, BT, TORCH, LOCK, SHOT, TIMER, ALARM, CALL, MAPS, YT, SP, WEB, CLAUDE, NEWS, SETTINGS, POWER, CRASH, CRASHLOOP }
enum class ArgKind { NONE, MINUTES, TIME, CONTACT, TEXT }

data class CommandSpec(
    val id: CommandId, val name: String, val arg: ArgKind, val sample: String, val hint: String,
    val aliases: List<String> = emptyList(), val fullOnly: Boolean = false,
) {
    /** ":timer 5", ":wifi restart", ":yt query" */
    val title: String get() = if (sample.isEmpty()) ":$name" else ":$name $sample"
}

val COMMANDS: List<CommandSpec> = listOf(
    CommandSpec(CommandId.WIFI, "wifi", ArgKind.NONE, "", "open switch"),
    // Runs only when written out (owner's decision 2026-12-15): a prefix or a tap only fills the field.
    CommandSpec(CommandId.WIFI_RESTART, "wifi restart", ArgKind.NONE, "", "off + on", fullOnly = true),
    CommandSpec(CommandId.BT, "bt", ArgKind.NONE, "", "bluetooth"),
    CommandSpec(CommandId.TORCH, "torch", ArgKind.NONE, "", "flashlight"),
    CommandSpec(CommandId.LOCK, "lock", ArgKind.NONE, "", "screen off"),
    CommandSpec(CommandId.SHOT, "shot", ArgKind.NONE, "", "screenshot"),
    CommandSpec(CommandId.TIMER, "timer", ArgKind.MINUTES, "5", "minutes"),
    CommandSpec(CommandId.ALARM, "alarm", ArgKind.TIME, "7:30", "time"),
    CommandSpec(CommandId.CALL, "call", ArgKind.CONTACT, "name", "contact, dial pad"),
    CommandSpec(CommandId.MAPS, "maps", ArgKind.TEXT, "place", "place"),
    CommandSpec(CommandId.YT, "yt", ArgKind.TEXT, "query", "youtube morphe"),
    CommandSpec(CommandId.SP, "sp", ArgKind.TEXT, "query", "spotify"),
    CommandSpec(CommandId.WEB, "web", ArgKind.TEXT, "text", "web search"),
    // `:claude` and `:c` stay as second names (7.19); `:cl` … `:claud` still list it, shown as `:glenn`.
    CommandSpec(CommandId.CLAUDE, "glenn", ArgKind.NONE, "", "sessions", aliases = listOf("g", "claude", "c")),
    CommandSpec(CommandId.NEWS, "news", ArgKind.NONE, "", "news page"),
    CommandSpec(CommandId.SETTINGS, "settings", ArgKind.NONE, "", "rootd settings"),
    CommandSpec(CommandId.POWER, "power", ArgKind.NONE, "", "power menu"),
    CommandSpec(CommandId.CRASH, "crash", ArgKind.NONE, "", "test: crash fallback", fullOnly = true),
    CommandSpec(CommandId.CRASHLOOP, "crashloop", ArgKind.NONE, "", "test: crash loop", fullOnly = true),
)

/** [text] is the trimmed query as typed; [arg] is what follows the resolved name, cleaned and bounded. */
data class CommandInput(val text: String, val resolved: CommandSpec?, val arg: String, val hits: List<CommandSpec>)

/** Longest text taken from the field at all, and longest argument handed on (code points). */
private const val MAX_QUERY = 200
private const val MAX_ARG = 100

/**
 * Hostile-input cleaning: whitespace runs (incl. newlines, tabs) become one space; control, format
 * (zero width, bidi overrides), unassigned and lone-surrogate characters are dropped; at most [max] code points.
 * `%`, quotes and emoji are kept: they are data, and whoever builds an intent or URL encodes them.
 */
internal fun cleanCommandText(raw: String, max: Int): String {
    val sb = StringBuilder()
    var count = 0
    var pendingSpace = false
    var i = 0
    while (i < raw.length && count < max) {
        val cp = raw.codePointAt(i)
        i += Character.charCount(cp)
        if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) { pendingSpace = sb.isNotEmpty(); continue }
        val t = Character.getType(cp)
        if (Character.isISOControl(cp) || t == Character.FORMAT.toInt() || t == Character.UNASSIGNED.toInt() ||
            t == Character.SURROGATE.toInt() || t == Character.PRIVATE_USE.toInt()
        ) continue
        // A space only where a character still fits after it: the cap never leaves a trailing space.
        if (pendingSpace) { if (count + 1 >= max) break; sb.append(' '); count++; pendingSpace = false }
        sb.appendCodePoint(cp); count++
    }
    return sb.toString()
}

private fun lowerSameLength(s: String): String = String(CharArray(s.length) { s[it].lowercaseChar() })

fun commandInput(query: String): CommandInput? {
    val text = query.trim()
    if (!text.startsWith(":")) return null
    val body = cleanCommandText(text.substring(1), MAX_QUERY)
    val lower = lowerSameLength(body)

    var resolved: CommandSpec? = null
    var resolvedLen = -1
    for (spec in COMMANDS) {
        for (n in listOf(spec.name) + spec.aliases) {
            val hit = lower == n || (spec.arg != ArgKind.NONE && lower.startsWith("$n "))
            if (hit && n.length > resolvedLen) { resolved = spec; resolvedLen = n.length }
        }
    }
    val arg = if (resolved == null) "" else cleanCommandText(body.substring(resolvedLen), MAX_ARG)

    // A second name of 2+ letters is matched by prefixes of 2+ letters too (`:cl` lists `:glenn`, as `:claude`
    // did in 0.6.0); a one-letter alias only exactly. Each command is listed once, under its first name.
    val matching = COMMANDS.filter {
        it != resolved && (
            it.name.startsWith(lower) || it.name.split(' ').any { w -> w.startsWith(lower) } ||
                (lower.length >= 2 && it.aliases.any { a -> a.length > 1 && a.startsWith(lower) })
            )
    }
    return CommandInput(text, resolved, arg, listOfNotNull(resolved) + matching)
}

sealed interface CommandStep {
    data class Run(val id: CommandId, val arg: String) : CommandStep
    /** Put this text into the field, keep the keyboard. */
    data class Fill(val text: String) : CommandStep
    /** Say this line, keep the field. */
    data class Say(val line: String) : CommandStep
    data object Clear : CommandStep
}

private fun fillFor(spec: CommandSpec): CommandStep.Fill =
    CommandStep.Fill(if (spec.fullOnly || spec.arg == ArgKind.NONE) ":${spec.name}" else ":${spec.name} ")

fun commandEnter(input: CommandInput): CommandStep {
    val spec = input.resolved
    if (spec != null) {
        if (spec.arg == ArgKind.NONE) return CommandStep.Run(spec.id, "")
        if (input.arg.isEmpty()) return fillFor(spec)
        return when (spec.arg) {
            ArgKind.MINUTES ->
                if (parseTimerMinutes(input.arg) != null) CommandStep.Run(spec.id, input.arg) else CommandStep.Say("usage: :timer 1-1440")
            ArgKind.TIME ->
                if (parseAlarmTime(input.arg) != null) CommandStep.Run(spec.id, input.arg) else CommandStep.Say("usage: :alarm 7:30")
            else -> CommandStep.Run(spec.id, input.arg)
        }
    }
    // Bare ":" (or ": ") shows the list but Enter does nothing with it.
    if (cleanCommandText(input.text.drop(1), MAX_QUERY).isEmpty()) return CommandStep.Clear
    val top = input.hits.firstOrNull() ?: return CommandStep.Clear
    // A crash command, or one that needs its argument, is never run from an abbreviation.
    if (top.fullOnly || top.arg != ArgKind.NONE) return fillFor(top)
    return CommandStep.Run(top.id, "")
}

fun commandTap(spec: CommandSpec): CommandStep =
    if (spec.fullOnly || spec.arg != ArgKind.NONE) fillFor(spec) else CommandStep.Run(spec.id, "")

fun commandHint(spec: CommandSpec, morpheInstalled: Boolean): String =
    if (spec.id == CommandId.YT && !morpheInstalled) "youtube" else spec.hint

private fun String.asciiDigits() = isNotEmpty() && all { it in '0'..'9' }

/** Whole minutes 1..1440, plain ASCII digits only. */
fun parseTimerMinutes(arg: String): Int? {
    val s = arg.trim()
    if (!s.asciiDigits() || s.length > 4) return null
    return s.toInt().takeIf { it in 1..1440 }
}

/**
 * 24-hour time. Accepted: `H`, `HH` (= :00), `Hmm`, `HHmm`, `H:mm`, `HH:mm`, `H.mm`, `HH.mm`.
 * Minutes always have two digits (`7:5` is refused). `24:00`, `7:60`, `7.30.1`, signs, letters: null.
 */
fun parseAlarmTime(arg: String): Pair<Int, Int>? {
    val s = arg.trim()
    val (h, m) = when {
        s.asciiDigits() && s.length <= 2 -> s to "00"
        s.asciiDigits() && s.length in 3..4 -> s.substring(0, s.length - 2) to s.substring(s.length - 2)
        else -> {
            val parts = s.split(':', '.')
            if (parts.size != 2 || s.count { it == ':' || it == '.' } != 1) return null
            parts[0] to parts[1]
        }
    }
    if (!h.asciiDigits() || h.length > 2 || !m.asciiDigits() || m.length != 2) return null
    val hour = h.toInt(); val minute = m.toInt()
    return if (hour in 0..23 && minute in 0..59) hour to minute else null
}

fun alarmLine(hour: Int, minute: Int): String = "alarm: %02d:%02d".format(hour, minute)

private const val MAX_DIAL = 30

/**
 * "+49 231 / 123-45" -> "+4923112345": digits, a leading +, * and #, the separators space - / ( ) . dropped; at least
 * one digit (Task 9 ruling: `1`, `12`, `*#06#`, `#31#` are numbers too); at most 30 kept; anything else is not a number.
 */
fun dialable(arg: String): String? {
    val out = StringBuilder()
    for (c in arg.trim()) {
        when {
            c in '0'..'9' || c == '*' || c == '#' -> out.append(c)
            c == '+' -> { if (out.isNotEmpty()) return null; out.append(c) }
            c == ' ' || c == '-' || c == '/' || c == '(' || c == ')' || c == '.' -> Unit
            else -> return null
        }
        if (out.length > MAX_DIAL) return null
    }
    return if (out.any { it in '0'..'9' }) out.toString() else null
}

data class SysAck(val ok: Boolean, val error: String?)

fun decodeSysAck(text: String?): SysAck {
    val o = if (text.isNullOrBlank()) null else runCatching { org.json.JSONObject(text) }.getOrNull()
    val ok = o?.opt("ok") as? Boolean ?: return SysAck(false, null)
    val err = (o.opt("error") as? String)?.let { cleanCommandText(it, 120) }?.takeIf { it.isNotEmpty() }
    return SysAck(ok, err)
}

fun wifiRestartLine(
    termuxInstalled: Boolean, permissionGranted: Boolean, apiInstalled: Boolean,
    outcome: TermuxOutcome?, wifiOnAfter: Boolean?,
): String {
    claudeProblem(termuxInstalled, permissionGranted, null)?.let { return it.line }
    if (!apiInstalled) return "termux:api app missing"
    val stillOff = "wifi is still off: use :wifi"
    // No outcome at all is treated like a bridge that never answered.
    val noAnswer = {
        when (wifiOnAfter) {
            false -> stillOff // a silent bridge may have got as far as switching off: Android has the last word
            true -> "wifi is on"
            null -> ClaudeProblem.NO_ANSWER.line
        }
    }
    if (outcome == null) return noAnswer()
    val problem = claudeProblem(termuxInstalled, permissionGranted, outcome)
    // Nothing was switched off in these.
    if (problem == ClaudeProblem.TERMUX_ASLEEP || problem == ClaudeProblem.EXTERNAL_APPS || problem == ClaudeProblem.SCRIPT_MISSING) return problem.line
    // claudeProblem only knows a missing rootd-claude by name; Termux names rootd-sys the same way.
    val msg = outcome.errmsg.orEmpty()
    if (msg.contains("rootd-sys") && listOf("not found", "No such file", "not a regular file", "does not exist").any { msg.contains(it) }) {
        return ClaudeProblem.SCRIPT_MISSING.line
    }
    if (problem == ClaudeProblem.NO_ANSWER) return noAnswer()
    val ack = decodeSysAck(outcome.stdout)
    if (ack.error == "api missing") return "run pkg install termux-api in termux"
    if (problem == ClaudeProblem.TOOL_MISSING) return problem.line
    return when {
        wifiOnAfter == false -> stillOff
        ack.ok -> if (wifiOnAfter == true) "wifi back on" else "wifi restart sent"
        else -> "wifi restart failed"
    }
}
