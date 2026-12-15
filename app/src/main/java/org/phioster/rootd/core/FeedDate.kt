package org.phioster.rootd.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

// Feed dates (RFC 822 / ISO 8601) for the feed scanner (Feed.kt).

/** Feed date (RFC 822 or ISO 8601) as epoch ms; 0 when unreadable. Text in parentheses and anything past 64 characters is ignored. */
fun parseFeedDate(text: String?): Long {
    if (text == null) return 0
    val t = text.take(200).substringBefore('(').take(64).trim()
    if (t.isEmpty()) return 0
    return try {
        val v = if (t.length >= 10 && t[0].isDigit() && t[4] == '-') parseIso(t) else parseRfc822(t)
        if (v > 0) v else 0
    } catch (e: Exception) { 0 }
}

/** `+1`, `+01`, `+0100`, `+01:00` (sign included) as an offset; null when malformed. */
private fun parseOffset(z: String): ZoneOffset? {
    if (z.length < 2 || (z[0] != '+' && z[0] != '-')) return null
    val digits = z.substring(1).replace(":", "")
    if (digits.isEmpty() || !digits.all { it.isDigit() }) return null
    val (h, m) = when (digits.length) {
        1, 2 -> digits.toInt() to 0
        4 -> digits.substring(0, 2).toInt() to digits.substring(2).toInt()
        else -> return null
    }
    val sign = if (z[0] == '-') -1 else 1
    return ZoneOffset.ofHoursMinutes(sign * h, sign * m)
}

private fun parseIso(t: String): Long {
    if (t.length == 10) return LocalDate.parse(t).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
    var x = t.uppercase().replace(',', '.')
    if (x.length > 10 && x[10] == ' ') x = x.substring(0, 10) + "T" + x.substring(11)
    var offset = ZoneOffset.UTC
    if (x.endsWith("Z")) x = x.dropLast(1)
    else {
        val k = x.indexOfAny(charArrayOf('+', '-'), 11)
        if (k >= 0) { offset = parseOffset(x.substring(k)) ?: return 0; x = x.substring(0, k) }
    }
    return LocalDateTime.parse(x.trimEnd()).toInstant(offset).toEpochMilli()
}

private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
private val ZONES = mapOf("GMT" to 0, "UT" to 0, "UTC" to 0, "Z" to 0, "EST" to -5, "EDT" to -4, "CST" to -6, "CDT" to -5,
    "MST" to -7, "MDT" to -6, "PST" to -8, "PDT" to -7, "CET" to 1, "CEST" to 2, "MEZ" to 1, "MESZ" to 2)

private fun parseRfc822(t: String): Long {
    val tok = t.split(' ', ',', '\t').filter { it.isNotEmpty() }
    val start = tok.indexOfFirst { it[0].isDigit() }
    if (start < 0 || tok.size - start < 4) return 0
    val day = tok[start].toInt()
    val mon = MONTHS.indexOf(tok[start + 1].take(3).lowercase()) + 1
    if (mon == 0) return 0
    val yt = tok[start + 2]
    var year = yt.toInt()
    if (yt.length <= 2) year += if (year < 50) 2000 else 1900
    val hms = tok[start + 3].split(':')
    if (hms.size < 2 || hms.size > 3) return 0
    val sec = if (hms.size == 3) hms[2].toInt() else 0
    val local = LocalDateTime.of(year, mon, day, hms[0].toInt(), hms[1].toInt(), sec)
    val z = tok.getOrNull(start + 4)?.uppercase()
    val offset = when {
        z == null -> ZoneOffset.UTC
        z[0] == '+' || z[0] == '-' -> parseOffset(z) ?: return 0
        else -> {
            val named = z.takeWhile { it.isLetter() }
            val rest = z.substring(named.length)
            if (rest.isEmpty()) ZoneOffset.ofHours(ZONES[named] ?: 0)
            else if (named in setOf("GMT", "UT", "UTC")) parseOffset(rest) ?: return 0
            else return 0
        }
    }
    return local.toInstant(offset).toEpochMilli()
}
