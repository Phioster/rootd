package org.phioster.rootd.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.CancellationSignal
import android.location.LocationManager
import android.util.Log
import java.util.Locale
import java.util.concurrent.CountDownLatch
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
private const val FIX_TIMEOUT_S = 10L

/** Current weather from Open-Meteo at the last known location. Never throws to callers. */
class WeatherRepository(context: Context, private val scope: CoroutineScope) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("weather", Context.MODE_PRIVATE)
    private val busy = AtomicBoolean(false)
    private val pendingForce = AtomicBoolean(false)
    private val client by lazy {
        OkHttpClient.Builder()
            .callTimeout(TIMEOUT_S, TimeUnit.SECONDS)
            .build()
    }

    private val _now = MutableStateFlow(loadStored())
    val now: StateFlow<WeatherNow?> = _now

    private fun loadStored(): WeatherNow? = runCatching {
        if (prefs.contains(KEY_TEMP) && prefs.contains(KEY_CODE)) {
            WeatherNow(prefs.getInt(KEY_TEMP, 0), prefs.getInt(KEY_CODE, 0))
        } else null
    }.getOrNull()

    /**
     * Refreshes unless the last attempt is recent; [force] skips that check once. A forced call that
     * arrives while a refresh is running is remembered and runs right after it.
     */
    fun refreshIfStale(force: Boolean = false) {
        if (force) pendingForce.set(true)
        if (!hasPermission()) return
        if (!busy.compareAndSet(false, true)) return
        scope.launch(Dispatchers.IO) {
            try {
                val forced = pendingForce.getAndSet(false)
                val last = prefs.getLong(KEY_ATTEMPT, 0L)
                if (!forced && !shouldRefreshWeather(last, System.currentTimeMillis())) return@launch
                // No location is deliberately not a throttled attempt: it costs no network call, and
                // throttling it would delay the first weather by 30 minutes. The minute tick retries.
                val loc = lastLocation() ?: freshLocation() ?: return@launch
                // From here on the attempt counts, even if the request fails.
                prefs.edit().putLong(KEY_ATTEMPT, System.currentTimeMillis()).apply()
                val w = parseWeather(fetch(loc)) ?: return@launch
                prefs.edit().putInt(KEY_TEMP, w.tempC).putInt(KEY_CODE, w.code).apply()
                _now.value = w
            } catch (e: Exception) {
                Log.w(TAG, "weather refresh failed", e)
            } finally {
                busy.set(false)
                if (pendingForce.get()) refreshIfStale()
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

    /** Asks the network provider once for a fix (API 30+), at most [FIX_TIMEOUT_S] seconds. Blocks. */
    @SuppressLint("MissingPermission")
    private fun freshLocation(): Location? = runCatching {
        val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        if (!lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) return null
        val latch = CountDownLatch(1)
        var result: Location? = null
        val cancel = CancellationSignal()
        lm.getCurrentLocation(LocationManager.NETWORK_PROVIDER, cancel, { it.run() }) { loc ->
            result = loc
            latch.countDown()
        }
        if (!latch.await(FIX_TIMEOUT_S, TimeUnit.SECONDS)) cancel.cancel()
        result
    }.getOrNull()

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
