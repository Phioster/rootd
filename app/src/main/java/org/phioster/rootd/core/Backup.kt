package org.phioster.rootd.core

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.json.JSONObject

// Saved states (spec 7.18): the pure part. A state is one JSON object holding the settings and the home layout
// as their own encoders write them. Every state file, and every imported file, is hostile input.

const val MAX_AUTO = 7
const val MAX_BEFORE_RESTORE = 3
const val MAX_SAVED = 20
const val MAX_STATE_BYTES = 1_048_576
/** Home items taken from a state: 20 full pages; a 1 MB file could hold ~30 000 and `repaired` is quadratic. */
const val MAX_STATE_ITEMS = 500

const val SAVED_FULL_LINE = "20 saved – delete one first"
const val SAVE_FAILED_LINE = "could not save a state"
const val NOT_A_BACKUP_LINE = "not a rootd backup"
const val NEWER_LINE = "made by a newer version"
const val SAFE_START_LINE = "not during safe start"

private const val STATE_MARKER = "state"
private const val STATE_FORMAT = 1

enum class StateKind(val token: String, val label: String) {
    AUTO("auto", "auto"), SAVED("saved", "saved by you"), BEFORE_RESTORE("before", "before restore")
}

/** When a state was made (epoch ms) and why; its file is `state-<at>-<token>.json`. */
data class StateMeta(val at: Long, val kind: StateKind) {
    val fileName: String get() = "state-$at-${kind.token}.json"
}

private val STATE_FILE = Regex("^state-([0-9]{1,18})-(auto|saved|before)\\.json$")

fun parseStateFileName(name: String): StateMeta? {
    val m = STATE_FILE.matchEntire(name) ?: return null
    val at = m.groupValues[1].toLongOrNull() ?: return null
    val kind = StateKind.values().firstOrNull { it.token == m.groupValues[2] } ?: return null
    return StateMeta(at, kind)
}

/** What a state holds: the settings and the home layout. */
data class StateBody(val settings: RootdSettings, val layout: HomeLayout)

fun encodeState(body: StateBody, kind: StateKind, at: Long, versionName: String, versionCode: Long): String =
    JSONObject().apply {
        put("rootd", STATE_MARKER)
        put("format", STATE_FORMAT)
        put("kind", kind.token)
        put("at", at)
        put("version", versionName)
        put("code", versionCode)
        put("settings", JSONObject(encodeSettings(body.settings)))
        put("layout", JSONObject(encodeLayout(body.layout)))
    }.toString()

sealed interface StateCheck {
    data class Ok(val body: StateBody) : StateCheck
    data object NotAState : StateCheck
    data object Newer : StateCheck
}

/** Whole or nothing: settings alone never pass. Never throws. */
fun checkState(text: String?, currentVersionCode: Long): StateCheck = try {
    check(text, currentVersionCode)
} catch (e: Throwable) {
    StateCheck.NotAState
}

private fun check(text: String?, currentVersionCode: Long): StateCheck {
    if (text.isNullOrBlank()) return StateCheck.NotAState
    val o = JSONObject(text)
    if (o.opt("rootd") != STATE_MARKER) return StateCheck.NotAState
    val code = when (val c = o.opt("code")) {
        null -> 0L
        is Number -> {
            val d = c.toDouble()
            if (d.isNaN() || d != Math.floor(d) || d < 0.0 || d >= Long.MAX_VALUE.toDouble()) return StateCheck.NotAState
            c.toLong()
        }
        else -> return StateCheck.NotAState
    }
    if (code > currentVersionCode) return StateCheck.Newer
    val settings = o.opt("settings") as? JSONObject ?: return StateCheck.NotAState
    val layout = o.opt("layout") as? JSONObject ?: return StateCheck.NotAState
    val layoutText = layout.toString()
    if (!isLayoutDocument(layoutText)) return StateCheck.NotAState
    val decoded = decodeLayout(layoutText)
    val cut = if (decoded.items.size > MAX_STATE_ITEMS) decoded.copy(items = decoded.items.take(MAX_STATE_ITEMS)) else decoded
    return StateCheck.Ok(StateBody(decodeSettings(settings.toString()), cut))
}

fun stateCheckLine(check: StateCheck): String? = when (check) {
    is StateCheck.Ok -> null
    StateCheck.NotAState -> NOT_A_BACKUP_LINE
    StateCheck.Newer -> NEWER_LINE
}

/** The states RootD removes by itself: autos past the newest 7, befores past the newest 3; never SAVED. */
fun expiredStates(metas: List<StateMeta>): List<StateMeta> {
    fun past(kind: StateKind, keep: Int) =
        metas.filter { it.kind == kind }.sortedByDescending { it.at }.drop(keep)
    return past(StateKind.AUTO, MAX_AUTO) + past(StateKind.BEFORE_RESTORE, MAX_BEFORE_RESTORE)
}

fun savedFull(metas: List<StateMeta>): Boolean = metas.count { it.kind == StateKind.SAVED } >= MAX_SAVED

/** One `auto` a day: none made today (local date) and something changed since the newest state. */
fun autoSaveDue(metas: List<StateMeta>, newest: StateBody?, before: StateBody, nowMs: Long, zone: ZoneId): Boolean {
    val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
    val hasToday = metas.any { it.kind == StateKind.AUTO && Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() == today }
    return !hasToday && before != newest
}

private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
private val DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
private val FILE_DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ENGLISH)

/** `today 14:02`, `yesterday 18:40`, else `mon 14 dec`. */
fun stateTimeLabel(at: Long, nowMs: Long, zone: ZoneId): String {
    val t = Instant.ofEpochMilli(at).atZone(zone)
    val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
    return when (t.toLocalDate()) {
        today -> "today ${TIME.format(t)}"
        today.minusDays(1) -> "yesterday ${TIME.format(t)}"
        else -> DAY.format(t).lowercase(Locale.ENGLISH)
    }
}

fun exportFileName(nowMs: Long, zone: ZoneId): String =
    "rootd-backup-${FILE_DAY.format(Instant.ofEpochMilli(nowMs).atZone(zone))}.json"

/** The right side of the section `backup`'s row. */
fun backupSummary(count: Int): String = when (count) {
    0 -> "none"
    1 -> "1 state"
    else -> "$count states"
}
