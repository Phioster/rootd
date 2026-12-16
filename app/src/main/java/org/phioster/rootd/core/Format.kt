package org.phioster.rootd.core

import java.util.Locale

private const val GIB = 1024.0 * 1024.0 * 1024.0
private val DAYS = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun")

/**
 * A status tile's value (0.4.1): [value] in the tile's size and colour; [unit], if any, after a small gap, smaller
 * (60 %) and dim on the same baseline; [after] (the charging `+`) after the unit in the unit's style. [spoken] is
 * what TalkBack reads for a tile with a unit; a tile without one is read as its text, as before.
 */
data class TileText(val value: String, val unit: String = "", val after: String = "", val spoken: String = value) {
    val hasUnit: Boolean get() = unit.isNotEmpty() || after.isNotEmpty()
    /** The text as one line, as it reads: `37 % +`, `133 gb`, `09:05`. */
    val plain: String get() = tileSpans(this).joinToString("") { it.text }
}

/** How a part of a tile's value is drawn. */
enum class TileSpanStyle {
    /** The number, as every tile value is drawn (size, colour, mono font). */
    VALUE,
    /** Unit size and dim, the mono font: the gap, `gb`, the charging `+`. */
    UNIT_MONO,
    /** Unit size and dim, the device's sans-serif: only the `%` sign (the mono `%` looks too straight). */
    UNIT_SANS,
}

data class TileSpan(val text: String, val style: TileSpanStyle)

/** The parts of [t] in order; a tile without a unit is one [TileSpanStyle.VALUE] part, its text as it is. */
fun tileSpans(t: TileText): List<TileSpan> {
    if (!t.hasUnit) return listOf(TileSpan(t.value, TileSpanStyle.VALUE))
    val out = ArrayList<TileSpan>()
    out += TileSpan(t.value, TileSpanStyle.VALUE)
    if (t.unit == "%") {
        out += TileSpan(" ", TileSpanStyle.UNIT_MONO)
        out += TileSpan("%", TileSpanStyle.UNIT_SANS)
    } else if (t.unit.isNotEmpty()) {
        out += TileSpan(" " + t.unit, TileSpanStyle.UNIT_MONO)
    }
    if (t.after.isNotEmpty()) out += TileSpan(" " + t.after, TileSpanStyle.UNIT_MONO)
    return out
}

/** The value's size for [t]: by its whole one-line text, as [tileValueSp] (without a unit: exactly as before). */
fun tileValueSp(t: TileText): Int = tileValueSp(t.plain)

/** The unit's size beside a value of [valueSp]: 60 % of it (10.8 sp beside 18 sp), so it shrinks with the value. */
fun tileUnitSp(valueSp: Int): Float = valueSp * 0.6f

/** Free memory in GiB, one decimal, as before: `4.1` + `gb`. */
@Suppress("UNUSED_PARAMETER")
fun ramTile(availBytes: Long, totalBytes: Long): TileText {
    val v = String.format(Locale.ROOT, "%.1f", availBytes.coerceAtLeast(0) / GIB)
    return TileText(v, "gb", spoken = "$v gigabytes free")
}

/**
 * Free storage in decimal GB as the system settings count it (bytes / 1 000 000 000): from 10 on a whole number,
 * below one decimal (`9.4`), both rounded down; below 0.1 `0`; `--` for a total that is not positive or a free
 * size below 0. Never more than the total.
 */
fun storageTile(freeBytes: Long, totalBytes: Long): TileText {
    if (totalBytes <= 0 || freeBytes < 0) return TileText("--", "gb", spoken = "storage unknown")
    val tenths = freeBytes.coerceAtMost(totalBytes) / 100_000_000L
    val v = when {
        tenths >= 100 -> (tenths / 10).toString()
        tenths < 1 -> "0"
        else -> "${tenths / 10}.${tenths % 10}"
    }
    return TileText(v, "gb", spoken = "$v gigabytes free")
}

/** `48` + `%`, `+` after it while charging; `--` unknown. */
fun batteryTile(percent: Int, charging: Boolean): TileText = when {
    percent < 0 -> TileText("--", "%", spoken = "battery unknown")
    charging -> TileText("$percent", "%", "+", spoken = "$percent percent, charging")
    else -> TileText("$percent", "%", spoken = "$percent percent")
}

fun clockTile(hour: Int, minute: Int): String = String.format(Locale.ROOT, "%02d:%02d", hour, minute)

/** "mon 14.12"; [dayOfWeek]: 1 = Monday. */
fun dateTile(dayOfWeek: Int, day: Int, month: Int): String =
    String.format(Locale.ROOT, "%s %02d.%02d", DAYS[(dayOfWeek - 1).coerceIn(0, 6)], day, month)

/** The small label above a tile's value. */
fun tileLabel(tile: TileId): String = when (tile) {
    TileId.CLOCK -> "time"
    TileId.DATE -> "date"
    TileId.WEATHER -> "weather"
    TileId.BATTERY -> "battery"
    TileId.RAM -> "ram"
    TileId.STORAGE -> "storage"
    TileId.CLAUDE -> "glenn"
}

/** A tile as the settings list it: `clock`, `glenn`, `whatsapp: mama`, `link: fahrplan`. */
fun tileRowLabel(tile: Tile, settings: RootdSettings): String = when (tile) {
    TileId.CLAUDE -> "glenn" // stored as `CLAUDE` (7.19)
    is TileId -> tile.name.lowercase()
    is TargetTile -> settings.target(tile.targetId)?.let { targetTileLabel(it) + ": " + it.shown } ?: "gone"
}

/** The tiles the status row draws: a target tile whose entry is missing (between two writes) takes no cell. */
fun drawnTiles(settings: RootdSettings): List<Tile> =
    settings.tiles.filter { it !is TargetTile || settings.target(it.targetId) != null }

/**
 * The prompt's line after `[tile]` on [t], from the settings [before] and [after] the toggle, and whether it is
 * an ok-line (drawn in the ink) rather than a refusal.
 */
fun tileToggleLine(before: RootdSettings, after: RootdSettings, t: Target): Pair<String, Boolean> {
    val shown = (before.target(t.id) ?: t).shown
    return when {
        before.isTargetTiled(t.id) && !after.isTargetTiled(t.id) -> "tile removed: $shown" to true
        after.isTargetTiled(t.id) -> "tile: " + (after.target(t.id) ?: t).shown to true
        before.tiles.count { it is TargetTile } >= MAX_TARGET_TILES -> "tiles full ($MAX_TARGET_TILES)" to false
        else -> "list is full ($MAX_TARGETS)" to false
    }
}

/**
 * The prompt's line after `[name]` and Enter, with whether it is an ok-line: `named: <name>`, `name removed`, a
 * refusal when the list is full, or null when nothing changed (a blank name on an unnamed entry, or on a link,
 * file or folder).
 */
fun nameLine(before: RootdSettings, after: RootdSettings, t: Target, typed: String): Pair<String, Boolean>? {
    val n = cleanName(typed)
    if (n.isEmpty()) {
        val old = before.target(t.id) ?: return null
        val removed = old.kind == TargetKind.SHORTCUT && old.name.isNotEmpty() && after.target(t.id)?.name.isNullOrEmpty()
        return if (removed) "name removed" to true else null
    }
    return if (after.target(t.id)?.name == n) "named: $n" to true else "list is full ($MAX_TARGETS)" to false
}

/**
 * Font size (sp) for a status tile's value: a tile fits 9 characters at 18 sp, so longer values get
 * smaller (15 sp up to 11 characters, 13 sp beyond); the ellipsis stays as the last resort.
 */
fun tileValueSp(value: String): Int = when {
    value.length <= 9 -> 18
    value.length <= 11 -> 15
    else -> 13
}
