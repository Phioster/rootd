package org.phioster.rootd.core

import org.json.JSONObject
import kotlin.math.roundToInt

data class WeatherNow(val tempC: Int, val code: Int)

const val WEATHER_MIN_INTERVAL_MS = 30 * 60 * 1000L

/** Open-Meteo `current` block; null on anything unexpected. */
fun parseWeather(json: String?): WeatherNow? {
    if (json.isNullOrBlank()) return null
    return try {
        val cur = JSONObject(json).getJSONObject("current")
        val t = cur.getDouble("temperature_2m")
        if (t.isNaN() || t.isInfinite()) return null
        WeatherNow(t.roundToInt(), cur.getInt("weather_code"))
    } catch (e: Exception) {
        null
    }
}

fun weatherGlyph(code: Int): String = when (code) {
    0 -> "clear"
    in 1..3 -> "cloudy"
    45, 48 -> "fog"
    in 51..67, in 80..82 -> "rain"
    in 71..77, in 85..86 -> "snow"
    in 95..99 -> "storm"
    else -> "?"
}

fun weatherTile(w: WeatherNow?): String = if (w == null) "--°" else "${w.tempC}° ${weatherGlyph(w.code)}"

/** True if never tried (0), the interval has passed, or the clock was set back. */
fun shouldRefreshWeather(lastAttemptMs: Long, nowMs: Long): Boolean =
    lastAttemptMs == 0L || nowMs < lastAttemptMs || nowMs - lastAttemptMs >= WEATHER_MIN_INTERVAL_MS
