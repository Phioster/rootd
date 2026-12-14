package org.phioster.rootd.ui.home

import android.annotation.SuppressLint
import android.app.SearchManager
import android.content.Context
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.phioster.rootd.RootdApp
import org.phioster.rootd.core.AppEntry
import org.phioster.rootd.core.PromptAction
import org.phioster.rootd.core.toggleDock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import org.phioster.rootd.data.StatusSnapshot
import org.phioster.rootd.ui.drawer.AppDrawer
import org.phioster.rootd.ui.settings.SettingsScreen
import org.phioster.rootd.ui.settings.rememberHomeRole
import org.phioster.rootd.ui.theme.Term

private val SwipeThreshold = 64.dp
private const val DRAWER_ANIM_MS = 180
private const val NOT_FOUND_MS = 2000L

/** First version of the home screen: swipe up or tap the hint for the drawer. */
@Composable
fun HomeScreen(
    drawerOpen: Boolean,
    onDrawerOpenChange: (Boolean) -> Unit,
    settingsOpen: Boolean,
    onSettingsOpenChange: (Boolean) -> Unit,
    menuOpen: Boolean,
    onMenuOpenChange: (Boolean) -> Unit,
    promptResetTick: Int = 0,
) {
    val context = LocalContext.current
    val app = context.applicationContext as RootdApp
    val store = app.settingsStore
    val repo = app.appRepository
    val settings by store.settings.collectAsState()
    val apps by repo.apps.collectAsState()

    var notFoundTick by remember { mutableIntStateOf(0) }
    var showNotFound by remember { mutableStateOf(false) }
    LaunchedEffect(notFoundTick) {
        if (notFoundTick > 0) {
            showNotFound = true
            delay(NOT_FOUND_MS)
            showNotFound = false
        }
    }

    val launchApp = { a: AppEntry -> if (!repo.launch(a)) notFoundTick++ }
    // One slot per dock key; null while the app list is still loading, so the dock keeps its size.
    val dockApps = remember(apps, settings.dock) { settings.dock.map { k -> apps.firstOrNull { it.key == k } } }

    val lifecycleOwner = LocalLifecycleOwner.current
    var snapshot by remember { mutableStateOf<StatusSnapshot?>(null) }
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            app.statusSource.snapshots().collect { snapshot = it }
        }
    }
    // Asked only when the weather tile is tapped; a fresh grant refreshes once, ignoring the throttle.
    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) app.weatherRepository.refreshIfStale(force = true)
    }
    val onWeatherTap = {
        val granted = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) app.weatherRepository.refreshIfStale()
        else locationLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
    }

    val thresholdPx = with(LocalDensity.current) { SwipeThreshold.toPx() }
    val setDrawerOpen by rememberUpdatedState(onDrawerOpenChange)
    val setSettingsOpen by rememberUpdatedState(onSettingsOpenChange)
    val setMenuOpen by rememberUpdatedState(onMenuOpenChange)
    val overlayOpen by rememberUpdatedState(drawerOpen || settingsOpen)
    val homeRole = rememberHomeRole()

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                // Long press on a free spot; dock tiles and the prompt consume their own presses first.
                .pointerInput(Unit) {
                    detectTapGestures(onLongPress = { if (!overlayOpen) setMenuOpen(true) })
                }
                .pointerInput(thresholdPx) {
                    var dragged = 0f
                    var fired = false
                    detectVerticalDragGestures(
                        onDragStart = { dragged = 0f; fired = false },
                        onVerticalDrag = { change, dy ->
                            change.consume()
                            dragged += dy
                            if (!fired && dragged < -thresholdPx) {
                                fired = true
                                setDrawerOpen(true)
                            } else if (!fired && dragged > thresholdPx) {
                                fired = true
                                expandNotifications(context)
                            }
                        },
                    )
                }
                .systemBarsPadding()
        ) {
            snapshot?.let { snap ->
                StatusRow(
                    snapshot = snap,
                    tiles = settings.tiles,
                    modifier = Modifier.align(Alignment.TopStart).fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    onWeatherTap = onWeatherTap,
                )
            }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().imePadding()
                    .padding(horizontal = 16.dp).padding(bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (showNotFound) {
                    Text(
                        "> app not found",
                        color = Term.Danger,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                if (!homeRole.held) {
                    Row(
                        Modifier.padding(bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "> rootd is not the home app  ",
                            color = Term.InkDim,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            "[set]",
                            color = Term.Ink,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier
                                .clickable { homeRole.request() }
                                .heightIn(min = 48.dp)
                                .wrapContentHeight(Alignment.CenterVertically),
                        )
                    }
                }
                Dock(
                    apps = dockApps,
                    icons = app.iconCache,
                    onLaunch = launchApp,
                    onLongPress = { a -> store.update { it.toggleDock(a.key) } },
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                PromptLine(
                    apps = apps,
                    hidden = settings.hidden,
                    active = !drawerOpen && !settingsOpen && !menuOpen,
                    onAction = { action ->
                        when (action) {
                            is PromptAction.Launch -> launchApp(action.app)
                            is PromptAction.WebSearch -> webSearch(context, action.query)
                            PromptAction.None -> Unit
                        }
                    },
                    onCommand = { name -> runPromptCommand(name) { setSettingsOpen(true) } },
                    resetKey = promptResetTick,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                Text(
                    "︿ apps",
                    color = Term.InkDim,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .clickable { setDrawerOpen(true) }
                        .padding(horizontal = 24.dp, vertical = 10.dp),
                )
            }
        }

        AnimatedVisibility(
            visible = drawerOpen,
            enter = slideInVertically(tween(DRAWER_ANIM_MS)) { it } + fadeIn(tween(DRAWER_ANIM_MS)),
            exit = slideOutVertically(tween(DRAWER_ANIM_MS)) { it } + fadeOut(tween(DRAWER_ANIM_MS)),
        ) {
            AppDrawer(
                apps = apps,
                hidden = settings.hidden,
                showIcons = settings.drawerIcons,
                dock = settings.dock,
                onLaunch = launchApp,
                onInfo = { repo.openInfo(it) },
                onUninstall = { repo.uninstall(it) },
                onToggleDock = { a -> store.update { it.toggleDock(a.key) } },
                onToggleHidden = { a ->
                    store.update { s -> s.copy(hidden = if (a.key in s.hidden) s.hidden - a.key else s.hidden + a.key) }
                },
                onClose = { setDrawerOpen(false) },
            )
        }

        if (menuOpen && !drawerOpen && !settingsOpen) {
            HomeMenu(openSettings = { setSettingsOpen(true) }, onClose = { setMenuOpen(false) })
        }

        if (settingsOpen) {
            SettingsScreen(
                settings = settings,
                apps = apps,
                onChange = { change -> store.update(change) },
                onClose = { setSettingsOpen(false) },
            )
        }
    }
}

/** Hidden API, reached by reflection; needs EXPAND_STATUS_BAR. Fails quietly where it is blocked. */
@SuppressLint("WrongConstant")
private fun expandNotifications(context: Context) {
    runCatching {
        val statusBar = context.getSystemService("statusbar") ?: return
        statusBar.javaClass.getMethod("expandNotificationsPanel").invoke(statusBar)
    }.onFailure { Log.w("HomeScreen", "could not expand notifications", it) }
}

private fun webSearch(context: Context, query: String) {
    val search = Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(search) }.onFailure {
        val url = "https://www.google.com/search?q=" + Uri.encode(query)
        val view = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(view) }
            .onFailure { Log.w("HomeScreen", "no app for web search", it) }
    }
}
