package org.phioster.rootd.core

import java.util.Locale

private const val GIB = 1024.0 * 1024.0 * 1024.0
private val DAYS = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun")

/** Free memory in GiB, one decimal: "RAM 4.1G". */
@Suppress("UNUSED_PARAMETER")
fun ramTile(availBytes: Long, totalBytes: Long): String =
    String.format(Locale.ROOT, "RAM %.1fG", availBytes.coerceAtLeast(0) / GIB)

/** Used share of storage, rounded: "SD 61%". */
fun storageTile(usedBytes: Long, totalBytes: Long): String {
    if (totalBytes <= 0) return "SD --%"
    val pct = Math.round(usedBytes.toDouble() * 100.0 / totalBytes).toInt().coerceIn(0, 100)
    return "SD $pct%"
}

fun batteryTile(percent: Int, charging: Boolean): String =
    if (percent < 0) "BAT --%" else "BAT $percent%" + if (charging) "+" else ""

fun clockTile(hour: Int, minute: Int): String = String.format(Locale.ROOT, "%02d:%02d", hour, minute)

/** [dayOfWeek]: 1 = Monday. */
fun dateTile(dayOfWeek: Int, day: Int, month: Int): String =
    String.format(Locale.ROOT, "%s %02d.%02d.", DAYS[(dayOfWeek - 1).coerceIn(0, 6)], day, month)
