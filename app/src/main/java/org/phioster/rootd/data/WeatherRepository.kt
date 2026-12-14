package org.phioster.rootd.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.util.Log
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.phioster.rootd.core.WeatherNow
import org.phioster.rootd.core.parseWeather
import org.phioster.rootd.core.shouldRefreshWeather

private const val TAG = "WeatherRepository"
private const val KEY_TEMP = "temp"
private const val KEY_CODE = "code"
private const val KEY_ATTEMPT = "attempt"
private const val TIMEOUT_S = 8L

/** Current weather from Open-Meteo at the last known location. Never throws to callers. */
class WeatherRepository(context: Context, private val scope: CoroutineScope) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("weather", Context.MODE_PRIVATE)
    private val busy = AtomicBoolean(false)
    private val client = OkHttpClient.Builder()
        .callTimeout(TIMEOUT_S, TimeUnit.SECONDS)
        .build()

    private val _now = MutableStateFlow(loadStored())
    val now: StateFlow<WeatherNow?> = _now

    private fun loadStored(): WeatherNow? = runCatching {
        if (prefs.contains(KEY_TEMP) && prefs.contains(KEY_CODE)) {
            WeatherNow(prefs.getInt(KEY_TEMP, 0), prefs.getInt(KEY_CODE, 0))
        } else null
    }.getOrNull()

    /** Refreshes unless the last attempt is recent; [force] skips that check once. */
    fun refreshIfStale(force: Boolean = false) {
        if (!hasPermission()) return
        if (!busy.compareAndSet(false, true)) return
        scope.launch(Dispatchers.IO) {
            try {
                val last = prefs.getLong(KEY_ATTEMPT, 0L)
                if (!force && !shouldRefreshWeather(last, System.currentTimeMillis())) return@launch
                val loc = lastLocation() ?: return@launch // no network use, so no attempt is recorded
                prefs.edit().putLong(KEY_ATTEMPT, System.currentTimeMillis()).apply()
                val w = parseWeather(fetch(loc)) ?: return@launch
                prefs.edit().putInt(KEY_TEMP, w.tempC).putInt(KEY_CODE, w.code).apply()
                _now.value = w
            } catch (e: Exception) {
                Log.w(TAG, "weather refresh failed", e)
            } finally {
                busy.set(false)
            }
        }
    }

    private fun hasPermission() =
        appContext.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private fun lastLocation(): Location? {
        val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        for (provider in listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)) {
            val loc = runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
            if (loc != null) return loc
        }
        return null
    }

    private fun fetch(loc: Location): String? {
        val url = String.format(
            Locale.ROOT,
            "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&current=temperature_2m,weather_code",
            loc.latitude, loc.longitude,
        )
        client.newCall(Request.Builder().url(url).build()).execute().use { r ->
            return if (r.isSuccessful) r.body?.string() else null
        }
    }
}
