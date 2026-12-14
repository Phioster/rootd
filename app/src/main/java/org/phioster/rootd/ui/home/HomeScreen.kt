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
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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

/** The home screen: status tiles on top, the free wallpaper in the middle, card, dock, prompt and drawer handle at the bottom. */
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

    // Under the drawer and the settings only the wallpaper may show: the home content fades out with the
    // drawer's entry and back in with its exit; it stays composed, so the prompt keeps its state.
    val homeAlpha by animateFloatAsState(
        targetValue = if (drawerOpen || settingsOpen) 0f else 1f,
        animationSpec = tween(DRAWER_ANIM_MS),
        label = "home content",
    )

    // The root takes the window's initial focus. Without it Android hands the focus to the first focusable
    // child, the prompt's text field, whenever the window is focused outside touch mode (after a restart, a
    // key press), and the keyboard opens by itself.
    Box(Modifier.fillMaxSize().focusable()) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = homeAlpha }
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
                        .padding(horizontal = 16.dp).padding(top = 16.dp),
                    onWeatherTap = onWeatherTap,
                )
            }
            // Children that draw nothing (empty dock, no card) take no space and no gap.
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().imePadding()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!homeRole.held && !settings.homeCardDismissed) {
                    HomeAppCard(
                        onSet = { homeRole.request() },
                        onLater = { store.update { it.copy(homeCardDismissed = true) } },
                    )
                }
                Dock(
                    apps = dockApps,
                    icons = app.iconCache,
                    tintIcons = settings.tintIcons,
                    onLaunch = launchApp,
                    onLongPress = { a -> store.update { it.toggleDock(a.key) } },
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
                    message = if (showNotFound) "app not found" else null,
                )
                DrawerHandle(onClick = { setDrawerOpen(true) }, modifier = Modifier.align(Alignment.CenterHorizontally))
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
                tintIcons = settings.tintIcons,
                icons = app.iconCache,
                dock = settings.dock,
                // Taps during the exit animation would launch a second time.
                onLaunch = { a -> if (transition.targetState == EnterExitState.Visible) launchApp(a) },
                onInfo = { repo.openInfo(it) },
                onUninstall = { repo.uninstall(it) },
                onToggleDock = { a -> store.update { it.toggleDock(a.key) } },
                onToggleHidden = { a ->
                    store.update { s -> s.copy(hidden = if (a.key in s.hidden) s.hidden - a.key else s.hidden + a.key) }
                },
                onClose = { setDrawerOpen(false) },
                closing = transition.targetState != EnterExitState.Visible,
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

/** The drawer handle: a chevron drawn with two strokes, on a touch target 48 dp high. */
@Composable
private fun DrawerHandle(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val ink = Term.Ink
    Box(
        modifier
            .size(width = 96.dp, height = 48.dp)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "apps" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(width = 24.dp, height = 10.dp)) {
            val stroke = 2.dp.toPx()
            val tip = Offset(size.width / 2f, 0f)
            drawLine(ink, Offset(0f, size.height), tip, strokeWidth = stroke, cap = StrokeCap.Square)
            drawLine(ink, tip, Offset(size.width, size.height), strokeWidth = stroke, cap = StrokeCap.Square)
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
