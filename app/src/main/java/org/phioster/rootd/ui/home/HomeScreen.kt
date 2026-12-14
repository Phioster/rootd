package org.phioster.rootd.ui.home

import android.annotation.SuppressLint
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import org.phioster.rootd.ui.drawer.AppDrawer
import org.phioster.rootd.ui.theme.Term

private val SwipeThreshold = 64.dp
private const val DRAWER_ANIM_MS = 180
private const val NOT_FOUND_MS = 2000L

/** First version of the home screen: swipe up or tap the hint for the drawer. */
@Composable
fun HomeScreen(drawerOpen: Boolean, onDrawerOpenChange: (Boolean) -> Unit) {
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
    val visibleApps = remember(apps, settings.hidden) { apps.filter { it.key !in settings.hidden } }
    val dockApps = remember(apps, settings.dock) { settings.dock.mapNotNull { k -> apps.firstOrNull { it.key == k } } }

    val thresholdPx = with(LocalDensity.current) { SwipeThreshold.toPx() }
    val setDrawerOpen by rememberUpdatedState(onDrawerOpenChange)

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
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
                Dock(
                    apps = dockApps,
                    icons = app.iconCache,
                    onLaunch = launchApp,
                    onLongPress = { a -> store.update { it.copy(dock = it.dock - a.key) } },
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                PromptLine(
                    apps = visibleApps,
                    onAction = { action ->
                        when (action) {
                            is PromptAction.Launch -> launchApp(action.app)
                            is PromptAction.WebSearch -> webSearch(context, action.query)
                            PromptAction.None -> Unit
                        }
                    },
                    onCommand = ::runPromptCommand,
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
