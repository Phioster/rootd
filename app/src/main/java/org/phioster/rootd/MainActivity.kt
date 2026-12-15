package org.phioster.rootd

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.addCallback
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.phioster.rootd.core.StartDecision
import org.phioster.rootd.core.TileId
import org.phioster.rootd.core.decideStart
import org.phioster.rootd.core.ArticleLeave
import org.phioster.rootd.core.widgetsPausedAtStart
import org.phioster.rootd.data.TermuxBridge
import org.phioster.rootd.ui.home.HomeScreen
import org.phioster.rootd.ui.home.WidgetAddFlow
import org.phioster.rootd.ui.theme.RootdTheme
import org.phioster.rootd.ui.theme.paletteById
import org.phioster.rootd.crash.EXTRA_RETRY
import org.phioster.rootd.crash.clearCrashOnNextStart
import org.phioster.rootd.crash.crashOnNextStartRequested
import org.phioster.rootd.crash.findFallback
import org.phioster.rootd.crash.launchFallback
import org.phioster.rootd.crash.markPermissionsAsked
import org.phioster.rootd.crash.markTermuxPermissionAsked
import org.phioster.rootd.crash.markTermuxPermissionDenied
import org.phioster.rootd.crash.readCrashState
import org.phioster.rootd.crash.retryRootd
import org.phioster.rootd.crash.showCrashNotification

class MainActivity : ComponentActivity() {
    private var drawerOpen by mutableStateOf(false)
    private var settingsOpen by mutableStateOf(false)
    private var menuOpen by mutableStateOf(false)
    private var pickerOpen by mutableStateOf(false)
    private var widgetPickerOpen by mutableStateOf(false)
    private var editOpen by mutableStateOf(false)
    private var claudeOpen by mutableStateOf(false)
    /** The news page (left of page 1): closed by Back, Home and a stop, except the stop after an opened article. */
    private var newsOpen by mutableStateOf(false)
    /** The 0.5.0 device spike's panel (`:spike`): closed by Back and Home, never opened by itself. */
    private var spikeOpen by mutableStateOf(false)

    /** Whether an article was opened from the news page since RootD was last in front: a stop then keeps the page. */
    private val articleLeave = ArticleLeave()

    /**
     * Counts the closes of the news page while RootD was not in front (a stop, or Home from another app), so it
     * is closed at once on the return (no slide-out seen).
     */
    private var newsStopTick by mutableIntStateOf(0)
    private var promptResetTick by mutableIntStateOf(0)
    private var pageResetTick by mutableIntStateOf(0)

    /**
     * RootD in front since its last onResume, not stopped since. Not cleared in onPause: Android pauses a
     * resumed activity just for the delivery of onNewIntent, and a pause also comes with the notification
     * shade or a dialog over it. onStop comes only once another app covers RootD (or the screen goes off),
     * and a Home press that brings RootD back runs onNewIntent before onResume, so then it is still false.
     */
    private var inFront = false

    /** The crash guard let this start through (never on a start forwarded to the fallback launcher). */
    private var guardPassed = false

    /** This start follows a crash or is a retry out of the bypass ([widgetsPausedAtStart]); set by the guard. */
    private var safeStart = false

    /** Adding a widget (picker → bind → configure → place); its results are forwarded to it. Normal starts only. */
    private lateinit var widgetAdd: WidgetAddFlow

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!passCrashGuard()) {
            finish()
            return
        }
        guardPassed = true
        (application as RootdApp).warmUp()
        (application as RootdApp).decideSafeStart(safeStart)
        // Here, before the activity starts: it registers for the bind dialog's result and restores a pending add.
        widgetAdd = WidgetAddFlow(this, (application as RootdApp).widgetHost, (application as RootdApp).layoutStore)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        // A launcher never closes on Back; drawer and settings register their own handlers above this one.
        onBackPressedDispatcher.addCallback(this) {
            menuOpen = false; pickerOpen = false; widgetPickerOpen = false; settingsOpen = false; drawerOpen = false
            editOpen = false; claudeOpen = false; newsOpen = false; spikeOpen = false
        }
        setContent {
            val settings by (application as RootdApp).settingsStore.settings.collectAsState()
            RootdTheme(paletteById(settings.paletteId), settings.backgroundMode, settings.tileAlpha) {
                HomeScreen(
                    drawerOpen = drawerOpen,
                    onDrawerOpenChange = {
                        drawerOpen = it
                        if (it) {
                            menuOpen = false; pickerOpen = false; widgetPickerOpen = false; editOpen = false
                            claudeOpen = false
                        }
                    },
                    settingsOpen = settingsOpen,
                    onSettingsOpenChange = { open ->
                        settingsOpen = open
                        if (open) {
                            drawerOpen = false; menuOpen = false; pickerOpen = false; widgetPickerOpen = false
                            editOpen = false; claudeOpen = false
                        }
                    },
                    menuOpen = menuOpen,
                    onMenuOpenChange = { menuOpen = it },
                    pickerOpen = pickerOpen,
                    onPickerOpenChange = { pickerOpen = it; if (it) menuOpen = false },
                    widgetPickerOpen = widgetPickerOpen,
                    onWidgetPickerOpenChange = { widgetPickerOpen = it; if (it) menuOpen = false },
                    widgetAdd = widgetAdd,
                    editOpen = editOpen,
                    onEditOpenChange = { editOpen = it },
                    claudeOpen = claudeOpen,
                    onClaudeOpenChange = { claudeOpen = it },
                    newsOpen = newsOpen,
                    onNewsOpenChange = { newsOpen = it },
                    onArticleOpened = { articleLeave.opened() },
                    newsStopTick = newsStopTick,
                    promptResetTick = promptResetTick,
                    pageResetTick = pageResetTick,
                    spikeOpen = spikeOpen,
                    onSpikeOpenChange = { open ->
                        spikeOpen = open
                        if (open) {
                            drawerOpen = false; menuOpen = false; pickerOpen = false; widgetPickerOpen = false
                            editOpen = false; claudeOpen = false; settingsOpen = false
                        }
                    },
                )
            }
        }
    }

    /**
     * False when this start was forwarded to the fallback launcher and no UI should be shown.
     * Touches only the crash prefs and the package manager, never the stores in [RootdApp].
     */
    private fun passCrashGuard(): Boolean {
        // The notification's retry, or tapping the RootD icon (not a Home press) while bypassed.
        val before = readCrashState(this)
        val iconTap = intent?.hasCategory(Intent.CATEGORY_LAUNCHER) == true && before.bypass
        val retried = iconTap || isRetry(intent)
        if (retried) retryRootd(this)
        // Read before the retry clears it; used only when this start runs (see onCreate).
        safeStart = widgetsPausedAtStart(before, retried)
        val state = readCrashState(this)
        val fallbackAvailable = state.bypass && findFallback(this) != null
        if (decideStart(state, fallbackAvailable) == StartDecision.FORWARD_TO_FALLBACK && launchFallback(this)) {
            showCrashNotification(this)
            return false
        }
        if (crashOnNextStartRequested(this)) {
            // Without a launcher to fall back to, `:crashloop` would trap the user in a crashing home app.
            if (findFallback(this) != null) throw IllegalStateException("manual crash loop")
            clearCrashOnNextStart(this)
        }
        askPermissionsOnce()
        return true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isRetry(intent)) retryRootd(this)
        // Home pressed while RootD is in front: back to the bare home screen with an empty prompt. With
        // nothing open over it (the edit mode counts as open), also back to page 0. Coming back from another
        // app keeps the page. The news page closes in any case, onto page 1 (it opens only over page 1).
        val toFirstPage = inFront &&
            !(drawerOpen || settingsOpen || menuOpen || pickerOpen || widgetPickerOpen || editOpen || claudeOpen || newsOpen ||
                spikeOpen)
        editOpen = false
        claudeOpen = false
        // Home from another app (the browser after an article): the page is closed quietly, like after a stop.
        if (newsOpen && !inFront) newsStopTick++
        newsOpen = false
        drawerOpen = false
        settingsOpen = false
        menuOpen = false
        pickerOpen = false
        widgetPickerOpen = false
        spikeOpen = false
        promptResetTick++
        if (toFirstPage) pageResetTick++
    }

    override fun onStart() {
        super.onStart()
        if (!guardPassed) return
        val app = application as RootdApp
        app.widgetHost.startListening()
        app.releaseWidgetOrphansOnce()
    }

    override fun onResume() {
        super.onResume()
        inFront = true
        articleLeave.resumed()
        // Back on the home screen: the claude list (throttled; a no-op that only notes what is missing
        // without Termux or its permission). With the tile off the repository is not even created.
        if (guardPassed) {
            val app = application as RootdApp
            if (TileId.CLAUDE in app.settingsStore.settings.value.tiles) app.claudeRepository.refresh()
        }
    }

    // In front again without a stop (split screen, a pop-up browser, a dismissed chooser): the article no longer
    // keeps the page for a later stop.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) articleLeave.focusGained()
    }

    override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
        super.onTopResumedActivityChanged(isTopResumedActivity)
        if (isTopResumedActivity) articleLeave.focusGained()
    }

    override fun onStop() {
        super.onStop()
        inFront = false
        // Leaving the app ends the edit mode (a move already dropped is written; one mid-drag goes back) and
        // closes the claude panel. The news page closes too (page 1, as before), unless an article was opened from
        // it since RootD was last in front: the browser's Back returns to the same list. Only an open page is touched.
        editOpen = false
        claudeOpen = false
        if (newsOpen && !articleLeave.keepOnStop()) {
            newsOpen = false
            newsStopTick++
        }
        // Not while an add flow's bind or configure screen is in front (WidgetHost.keepListening).
        if (guardPassed) (application as RootdApp).widgetHost.stopListening()
    }

    @Deprecated("The widget host starts configure screens for a result to the activity itself.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (guardPassed) widgetAdd.onActivityResult(requestCode, resultCode, data)
    }

    private fun isRetry(intent: Intent?) = intent?.getBooleanExtra(EXTRA_RETRY, false) == true

    /**
     * One request for every runtime permission, each asked once per install (Termux's with its own mark, so an
     * install from before 0.3.0 gets it asked once too; only while Termux is installed, since it defines it).
     * Only reached on a normal start. A permission missing later is asked from the claude panel's `[grant]`.
     */
    private fun askPermissionsOnce() {
        val missing = listOf(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.ACCESS_COARSE_LOCATION)
            .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        val base = if (missing.isNotEmpty() && markPermissionsAsked(this)) missing else emptyList()
        val termuxMissing = checkSelfPermission(TermuxBridge.PERMISSION) != PackageManager.PERMISSION_GRANTED &&
            TermuxBridge.isInstalled(this)
        val termux = if (termuxMissing && markTermuxPermissionAsked(this)) listOf(TermuxBridge.PERMISSION) else emptyList()
        val ask = base + termux
        if (ask.isNotEmpty()) {
            runCatching { requestPermissions(ask.toTypedArray(), PERMISSIONS_REQUEST) }
                .onFailure { Log.w("MainActivity", "could not ask for permissions", it) }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != PERMISSIONS_REQUEST) return
        val t = permissions.indexOf(TermuxBridge.PERMISSION)
        if (t >= 0 && grantResults.getOrNull(t) == PackageManager.PERMISSION_DENIED) markTermuxPermissionDenied(this)
        val i = permissions.indexOf(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (i >= 0 && grantResults.getOrNull(i) == PackageManager.PERMISSION_GRANTED) {
            (application as RootdApp).weatherRepository.refreshIfStale(force = true)
        }
    }

    private companion object {
        const val PERMISSIONS_REQUEST = 1
    }
}
