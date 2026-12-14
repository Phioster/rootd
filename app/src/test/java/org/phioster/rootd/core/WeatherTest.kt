package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherTest {
    @Test fun parsesOpenMeteo() =
        assertEquals(WeatherNow(7, 61), parseWeather("""{"current":{"temperature_2m":6.6,"weather_code":61}}"""))
    @Test fun badWeatherIsNull() { for (t in listOf(null, "", "{", "{}", """{"current":{}}""", """{"current":{"temperature_2m":"x"}}""")) assertNull(parseWeather(t)) }
    @Test fun glyphs() { assertEquals("clear", weatherGlyph(0)); assertEquals("rain", weatherGlyph(61)); assertEquals("rain", weatherGlyph(81));
        assertEquals("snow", weatherGlyph(73)); assertEquals("storm", weatherGlyph(96)); assertEquals("?", weatherGlyph(1234)) }
    @Test fun refreshThrottle() { assertTrue(shouldRefreshWeather(0, 5)); assertFalse(shouldRefreshWeather(1_000, 1_000 + WEATHER_MIN_INTERVAL_MS - 1))
        assertTrue(shouldRefreshWeather(1_000, 1_000 + WEATHER_MIN_INTERVAL_MS)); assertTrue(shouldRefreshWeather(9_000, 1_000)) }
    @Test fun tileText() { assertEquals("7° rain", weatherTile(WeatherNow(7, 61))); assertEquals("-3° snow", weatherTile(WeatherNow(-3, 71))); assertEquals("--°", weatherTile(null)) }
}
