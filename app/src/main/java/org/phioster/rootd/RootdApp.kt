package org.phioster.rootd

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.SystemClock
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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

    // Lazy, so that a start forwarded to the fallback launcher touches nothing but the crash prefs.
    val settingsStore by lazy { SettingsStore(File(filesDir, "settings.json"), appScope) }
    val appRepository by lazy { AppRepository(this, appScope) }
    val iconCache by lazy { IconCache(this) }
    val weatherRepository by lazy { WeatherRepository(this, appScope) }
    val statusSource by lazy { StatusSource(this, weatherRepository) }

    // Activities between onStart and onStop, plus those inside onCreate (a start that crashes there is
    // still a start in front of the user). Read by the crash handler from any thread.
    private val startedActivities = AtomicInteger(0)
    private val creatingActivities = AtomicInteger(0)

    override fun onCreate() {
        super.onCreate()
        // First, so that any failure after this still reaches the crash fallback.
        CrashHandler.install(this, SystemClock.elapsedRealtime()) {
            startedActivities.get() > 0 || creatingActivities.get() > 0
        }
        registerActivityLifecycleCallbacks(ForegroundTracker())
        Handler(mainLooper).postDelayed({
            runCatching {
                val state = readCrashState(this)
                if (state.quickCrashes != 0) saveCrashState(this, afterHealthyRun(state))
            }
        }, QUICK_CRASH_WINDOW_MS)
    }

    /** Starts loading settings and the app list; called on a normal start only, before the first frame. */
    fun warmUp() {
        settingsStore.settings
        appRepository.apps
    }

    private inner class ForegroundTracker : ActivityLifecycleCallbacks {
        override fun onActivityPreCreated(activity: Activity, savedInstanceState: Bundle?) {
            creatingActivities.incrementAndGet()
        }
        override fun onActivityPostCreated(activity: Activity, savedInstanceState: Bundle?) {
            creatingActivities.decrementAndGet()
        }
        override fun onActivityStarted(activity: Activity) {
            startedActivities.incrementAndGet()
        }
        override fun onActivityStopped(activity: Activity) {
            startedActivities.decrementAndGet()
        }
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }
}
