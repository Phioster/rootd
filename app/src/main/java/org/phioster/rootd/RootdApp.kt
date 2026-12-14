package org.phioster.rootd

import android.app.Application
import android.os.Handler
import android.os.SystemClock
import org.phioster.rootd.core.QUICK_CRASH_WINDOW_MS
import org.phioster.rootd.core.afterHealthyRun
import org.phioster.rootd.crash.CrashHandler
import org.phioster.rootd.crash.readCrashState
import org.phioster.rootd.crash.saveCrashState

class RootdApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashHandler.install(this, SystemClock.elapsedRealtime())
        Handler(mainLooper).postDelayed({
            runCatching {
                val state = readCrashState(this)
                if (state.quickCrashes != 0) saveCrashState(this, afterHealthyRun(state))
            }
        }, QUICK_CRASH_WINDOW_MS)
    }
}
