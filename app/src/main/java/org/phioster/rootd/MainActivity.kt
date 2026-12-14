package org.phioster.rootd

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.addCallback
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.phioster.rootd.core.StartDecision
import org.phioster.rootd.core.decideStart
import org.phioster.rootd.ui.home.HomeScreen
import org.phioster.rootd.ui.theme.RootdTheme
import org.phioster.rootd.ui.theme.paletteById
import org.phioster.rootd.crash.EXTRA_RETRY
import org.phioster.rootd.crash.crashOnNextStartRequested
import org.phioster.rootd.crash.findFallback
import org.phioster.rootd.crash.launchFallback
import org.phioster.rootd.crash.markPermissionsAsked
import org.phioster.rootd.crash.readCrashState
import org.phioster.rootd.crash.retryRootd
import org.phioster.rootd.crash.showCrashNotification

class MainActivity : ComponentActivity() {
    private var drawerOpen by mutableStateOf(false)
    private var settingsOpen by mutableStateOf(false)
    private var menuOpen by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!passCrashGuard()) {
            finish()
            return
        }
        enableEdgeToEdge()
        // A launcher never closes on Back; drawer and settings register their own handlers above this one.
        onBackPressedDispatcher.addCallback(this) { menuOpen = false; settingsOpen = false; drawerOpen = false }
        setContent {
            val settings by (application as RootdApp).settingsStore.settings.collectAsState()
            RootdTheme(paletteById(settings.paletteId), settings.tileAlpha) {
                HomeScreen(
                    drawerOpen = drawerOpen,
                    onDrawerOpenChange = { drawerOpen = it; if (it) menuOpen = false },
                    settingsOpen = settingsOpen,
                    onSettingsOpenChange = { open ->
                        settingsOpen = open
                        if (open) { drawerOpen = false; menuOpen = false }
                    },
                    menuOpen = menuOpen,
                    onMenuOpenChange = { menuOpen = it },
                )
            }
        }
    }

    /** False when this start was forwarded to the fallback launcher and no UI should be shown. */
    private fun passCrashGuard(): Boolean {
        // The notification's retry, or tapping the RootD icon (not a Home press) while bypassed.
        val iconTap = intent?.hasCategory(Intent.CATEGORY_LAUNCHER) == true && readCrashState(this).bypass
        if (iconTap || isRetry(intent)) retryRootd(this)
        val state = readCrashState(this)
        val fallbackAvailable = state.bypass && findFallback(this) != null
        if (decideStart(state, fallbackAvailable) == StartDecision.FORWARD_TO_FALLBACK && launchFallback(this)) {
            showCrashNotification(this)
            return false
        }
        if (crashOnNextStartRequested(this)) throw IllegalStateException("manual crash loop")
        askPermissionsOnce()
        return true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isRetry(intent)) retryRootd(this)
        // Home pressed while RootD is in front: back to the bare home screen.
        drawerOpen = false
        settingsOpen = false
        menuOpen = false
    }

    private fun isRetry(intent: Intent?) = intent?.getBooleanExtra(EXTRA_RETRY, false) == true

    /** One request for every runtime permission, once per install; only reached on a normal start. */
    private fun askPermissionsOnce() {
        val missing = listOf(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.ACCESS_COARSE_LOCATION)
            .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty() && markPermissionsAsked(this)) {
            requestPermissions(missing.toTypedArray(), PERMISSIONS_REQUEST)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != PERMISSIONS_REQUEST) return
        val i = permissions.indexOf(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (i >= 0 && grantResults.getOrNull(i) == PackageManager.PERMISSION_GRANTED) {
            (application as RootdApp).weatherRepository.refreshIfStale(force = true)
        }
    }

    private companion object {
        const val PERMISSIONS_REQUEST = 1
    }
}
