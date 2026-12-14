package org.phioster.rootd

import android.app.Application
import android.os.Handler
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File
import org.phioster.rootd.data.AppRepository
import org.phioster.rootd.data.IconCache
import org.phioster.rootd.data.SettingsStore
import org.phioster.rootd.data.StatusSource
import org.phioster.rootd.data.WeatherRepository
import org.phioster.rootd.core.QUICK_CRASH_WINDOW_MS
import org.phioster.rootd.core.afterHealthyRun
import org.phioster.rootd.crash.CrashHandler
import org.phioster.rootd.crash.readCrashState
import org.phioster.rootd.crash.saveCrashState

class RootdApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var settingsStore: SettingsStore
        private set
    lateinit var appRepository: AppRepository
        private set
    lateinit var iconCache: IconCache
        private set
    lateinit var weatherRepository: WeatherRepository
        private set
    lateinit var statusSource: StatusSource
        private set

    override fun onCreate() {
        super.onCreate()
        // First, so that a failure while building the stores below still reaches the crash fallback.
        CrashHandler.install(this, SystemClock.elapsedRealtime())
        settingsStore = SettingsStore(File(filesDir, "settings.json"), appScope)
        appRepository = AppRepository(this, appScope)
        iconCache = IconCache(this)
        weatherRepository = WeatherRepository(this, appScope)
        statusSource = StatusSource(this, weatherRepository)
        Handler(mainLooper).postDelayed({
            runCatching {
                val state = readCrashState(this)
                if (state.quickCrashes != 0) saveCrashState(this, afterHealthyRun(state))
            }
        }, QUICK_CRASH_WINDOW_MS)
    }
}
