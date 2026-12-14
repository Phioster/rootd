package org.phioster.rootd

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.phioster.rootd.core.StartDecision
import org.phioster.rootd.core.decideStart
import org.phioster.rootd.ui.term.SectionHeader
import org.phioster.rootd.ui.term.TermPanel
import org.phioster.rootd.ui.term.TerminalButton
import org.phioster.rootd.ui.theme.PALETTES
import org.phioster.rootd.ui.theme.RootdTheme
import org.phioster.rootd.ui.theme.paletteById
import org.phioster.rootd.crash.EXTRA_RETRY
import org.phioster.rootd.crash.crashOnNextStartRequested
import org.phioster.rootd.crash.findFallback
import org.phioster.rootd.crash.launchFallback
import org.phioster.rootd.crash.markNotificationPermissionAsked
import org.phioster.rootd.crash.readCrashState
import org.phioster.rootd.crash.retryRootd
import org.phioster.rootd.crash.showCrashNotification

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!passCrashGuard()) {
            finish()
            return
        }
        enableEdgeToEdge()
        setContent {
            val store = (application as RootdApp).settingsStore
            val settings by store.settings.collectAsState()
            RootdTheme(paletteById(settings.paletteId), settings.tileAlpha) {
                Column(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp)) {
                    TermPanel(Modifier.fillMaxWidth(), title = "rootd") {
                        SectionHeader("themes")
                        PALETTES.forEach { p ->
                            TerminalButton(
                                label = p.id,
                                onClick = { store.update { it.copy(paletteId = p.id) } },
                                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                                accent = p.accent,
                            )
                        }
                    }
                }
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
        askNotificationPermissionOnce()
        return true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isRetry(intent)) retryRootd(this)
    }

    private fun isRetry(intent: Intent?) = intent?.getBooleanExtra(EXTRA_RETRY, false) == true

    private fun askNotificationPermissionOnce() {
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        if (markNotificationPermissionAsked(this)) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }
}
