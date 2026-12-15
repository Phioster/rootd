package org.phioster.rootd.data

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import java.util.Calendar
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import org.phioster.rootd.core.TileText
import org.phioster.rootd.core.WeatherNow
import org.phioster.rootd.core.batteryTile
import org.phioster.rootd.core.clockTile
import org.phioster.rootd.core.dateTile
import org.phioster.rootd.core.ramTile
import org.phioster.rootd.core.storageTile
import org.phioster.rootd.core.weatherTile

data class StatusSnapshot(
    val clock: String,
    val date: String,
    val battery: TileText,
    val ram: TileText,
    val storage: TileText,
    val weather: String,
)

class StatusSource(context: Context, private val weather: WeatherRepository) {
    private val appContext = context.applicationContext

    /** One value right away, then a new one at every full minute. Collect only while resumed. */
    fun snapshots(): Flow<StatusSnapshot> {
        val ticks = flow {
            while (true) {
                emit(Unit)
                val ms = System.currentTimeMillis()
                delay(60_000L - ms % 60_000L)
            }
        }
        return combine(ticks, weather.now) { _, w -> build(w) }.flowOn(Dispatchers.IO)
    }

    private fun build(w: WeatherNow?): StatusSnapshot {
        weather.refreshIfStale()
        val cal = Calendar.getInstance()
        // Calendar: 1 = Sunday; the format wants 1 = Monday.
        val dow = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1
        return StatusSnapshot(
            clock = clockTile(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE)),
            date = dateTile(dow, cal.get(Calendar.DAY_OF_MONTH), cal.get(Calendar.MONTH) + 1),
            battery = battery(),
            ram = ram(),
            storage = storage(),
            weather = weatherTile(w),
        )
    }

    private fun battery(): TileText = runCatching {
        val i = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else -1
        batteryTile(pct, charging)
    }.getOrDefault(batteryTile(-1, false))

    private fun ram(): TileText = runCatching {
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        ramTile(info.availMem, info.totalMem)
    }.getOrDefault(ramTile(0, 0))

    private fun storage(): TileText = runCatching {
        val fs = StatFs(Environment.getDataDirectory().path)
        val total = fs.totalBytes
        storageTile(fs.availableBytes, total)
    }.getOrDefault(storageTile(0, 0))
}
