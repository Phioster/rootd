package org.phioster.rootd.core

import java.util.Locale

private const val GIB = 1024.0 * 1024.0 * 1024.0
private val DAYS = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun")

/** Free memory in GiB, one decimal: "4.1G". */
@Suppress("UNUSED_PARAMETER")
fun ramTile(availBytes: Long, totalBytes: Long): String =
    String.format(Locale.ROOT, "%.1fG", availBytes.coerceAtLeast(0) / GIB)

/** Used share of storage, rounded: "61%". */
fun storageTile(usedBytes: Long, totalBytes: Long): String {
    if (totalBytes <= 0) return "--%"
    val pct = Math.round(usedBytes.toDouble() * 100.0 / totalBytes).toInt().coerceIn(0, 100)
    return "$pct%"
}

/** "48%", "48%+" while charging. */
fun batteryTile(percent: Int, charging: Boolean): String =
    if (percent < 0) "--%" else "$percent%" + if (charging) "+" else ""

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
    TileId.CLAUDE -> "claude"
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
