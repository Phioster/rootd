package org.phioster.rootd.ui.home

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.phioster.rootd.core.AppHit
import org.phioster.rootd.core.CallHit
import org.phioster.rootd.core.Hit
import org.phioster.rootd.core.OpenResult
import org.phioster.rootd.core.ShortcutHit
import org.phioster.rootd.core.Target
import org.phioster.rootd.core.TargetHit
import org.phioster.rootd.core.TargetKind
import org.phioster.rootd.core.TargetTile
import org.phioster.rootd.core.drawnTiles
import org.phioster.rootd.core.nameLine
import org.phioster.rootd.core.nameTarget
import org.phioster.rootd.core.openLine
import org.phioster.rootd.core.target
import org.phioster.rootd.core.tileToggleLine
import org.phioster.rootd.core.toggleTargetTile
import org.phioster.rootd.data.TargetOpener
import org.phioster.rootd.LockService
import org.phioster.rootd.RootdApp
import org.phioster.rootd.core.DoubleTapAction
import org.phioster.rootd.core.DoubleTapGate
import org.phioster.rootd.core.doubleTapAction
import org.phioster.rootd.core.AppEntry
import org.phioster.rootd.core.DragAxis
import org.phioster.rootd.core.GridItem
import org.phioster.rootd.core.HomeDragOwner
import org.phioster.rootd.core.HomeLayout
import org.phioster.rootd.core.WidgetItem
import org.phioster.rootd.core.homeDragClaimed
import org.phioster.rootd.core.homeDragOwner
import org.phioster.rootd.core.widgetIds
import org.phioster.rootd.core.PromptAction
import org.phioster.rootd.core.moveDockTo
import org.phioster.rootd.core.pageCount
import org.phioster.rootd.core.remove
import org.phioster.rootd.core.toggleDock
import org.phioster.rootd.core.ClaudeEntry
import org.phioster.rootd.core.ClaudeFix
import org.phioster.rootd.core.ClaudeGrant
import org.phioster.rootd.core.claudeGrantStart
import org.phioster.rootd.crash.markTermuxPermissionDenied
import org.phioster.rootd.crash.termuxPermissionDeniedBefore
import org.phioster.rootd.core.ClaudePanelMode
import org.phioster.rootd.core.claudeBackTarget
import org.phioster.rootd.core.ClaudeTap
import org.phioster.rootd.core.TileId
import org.phioster.rootd.core.claudeTileValue
import org.phioster.rootd.core.toggleClaudePin
import org.phioster.rootd.data.TermuxBridge
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import org.phioster.rootd.data.StatusSnapshot
import org.phioster.rootd.ui.drawer.AppDrawer
import org.phioster.rootd.ui.drawer.rememberDrawerMotion
import org.phioster.rootd.ui.news.NewsLayer
import org.phioster.rootd.ui.news.NewsScrim
import org.phioster.rootd.ui.news.rememberNewsControl
import org.phioster.rootd.ui.news.rememberOpenNews
import org.phioster.rootd.ui.settings.SettingsScreen
import org.phioster.rootd.ui.settings.rememberHomeRole

private val SwipeThreshold = 64.dp
private val OpenDistance = 72.dp
private val OpenFling = 600.dp // per second, upward
private const val SETTINGS_FADE_MS = 180
private const val NOT_FOUND_MS = 2000L

/**
 * The home screen: pages of a 4-column grid (page 0 with the status tiles on top), and fixed under them on
 * every page the card, the dock and the prompt.
 */
@Composable
fun HomeScreen(
    drawerOpen: Boolean,
    onDrawerOpenChange: (Boolean) -> Unit,
    settingsOpen: Boolean,
    onSettingsOpenChange: (Boolean) -> Unit,
    menuOpen: Boolean,
    onMenuOpenChange: (Boolean) -> Unit,
    pickerOpen: Boolean,
    onPickerOpenChange: (Boolean) -> Unit,
    widgetPickerOpen: Boolean,
    onWidgetPickerOpenChange: (Boolean) -> Unit,
    widgetAdd: WidgetAddFlow,
    editOpen: Boolean,
    onEditOpenChange: (Boolean) -> Unit,
    claudeOpen: Boolean,
    onClaudeOpenChange: (Boolean) -> Unit,
    newsOpen: Boolean = false,
    onNewsOpenChange: (Boolean) -> Unit = {},
    onArticleOpened: () -> Unit = {},
    newsStopTick: Int = 0,
    promptResetTick: Int = 0,
    pageResetTick: Int = 0,
    spikeOpen: Boolean = false,
    onSpikeOpenChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val app = context.applicationContext as RootdApp
    val store = app.settingsStore
    val repo = app.appRepository
    val settings by store.settings.collectAsState()
    val apps by repo.apps.collectAsState()
    val layoutStore = app.layoutStore
    // The stored layout: what the settings count and what keeps widget views alive. The home screen shows
    // pages.shown (HomeGrid.kt), the stored layout fitted to the current rows.
    val storedState = layoutStore.layout.collectAsState()
    val layout by storedState
    val pausedIds by app.pausedWidgetIds.collectAsState()

    // A short message in the prompt panel (`app not found`, `widget not added`), gone after a while.
    var messageTick by remember { mutableIntStateOf(0) }
    var messageText by remember { mutableStateOf("") }
    var showMessage by remember { mutableStateOf(false) }
    var messageOk by remember { mutableStateOf(false) }
    LaunchedEffect(messageTick) {
        if (messageTick > 0) {
            showMessage = true
            delay(NOT_FOUND_MS)
            showMessage = false
        }
    }
    // [ok]: a line that confirms (`tile: mama`), drawn in the ink; the others are refusals, drawn in red.
    fun say(text: String, ok: Boolean = false) { messageText = text; messageOk = ok; messageTick++ }
    LaunchedEffect(widgetAdd.failures) { if (widgetAdd.failures > 0) say("widget not added") }

    // The claude area (ClaudePanel.kt). The repository is touched only once the tile is on or the panel was
    // opened (`:c`), then for the rest of this composition. Its messages (a start that failed seconds after
    // the panel closed) wait in the repository and are shown in the prompt panel one after another once RootD
    // is in front again; each goes only after it was on screen for its full time.
    val setClaudeOpen by rememberUpdatedState(onClaudeOpenChange)
    var claudeUsed by remember { mutableStateOf(TileId.CLAUDE in settings.tiles) }
    LaunchedEffect(settings.tiles, claudeOpen) { if (TileId.CLAUDE in settings.tiles || claudeOpen) claudeUsed = true }
    val claudeState = if (claudeUsed) app.claudeRepository.state.collectAsState().value else null
    val claudeNote = if (claudeUsed) app.claudeRepository.notes.collectAsState().value.firstOrNull() else null
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val resumed = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    LaunchedEffect(claudeNote?.id, resumed) {
        val note = claudeNote ?: return@LaunchedEffect
        if (!resumed) return@LaunchedEffect
        say(note.text)
        delay(NOT_FOUND_MS)
        app.claudeRepository.noteShown(note.id)
    }
    var claudeMode by remember { mutableStateOf(ClaudePanelMode.LIST) }
    LaunchedEffect(claudeOpen) {
        if (claudeOpen) { claudeMode = ClaudePanelMode.LIST; app.claudeRepository.panelOpened() }
    }
    // The panel's `[grant]`, decided before asking (claudeGrantStart): Android's question while it can still
    // show it; once denied with no rationale left (it would answer "denied" without a dialog), RootD's app page
    // in the system settings, and the list is asked again once RootD is back in front (after a stop there, so
    // not on a resume before it). The answer to the question, either way, asks for the list again.
    var detailsAsked by remember { mutableStateOf(false) }
    var detailsLeft by remember { mutableStateOf(false) }
    val termuxPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) markTermuxPermissionDenied(context)
        app.claudeRepository.refresh(force = true)
    }
    val grantTermux = {
        val rationale = (context as? Activity)?.shouldShowRequestPermissionRationale(TermuxBridge.PERMISSION) ?: false
        when (claudeGrantStart(termuxPermissionDeniedBefore(context), rationale)) {
            // Never a dead tap: if the question cannot be shown, RootD's page in the system settings instead.
            ClaudeGrant.ASK -> runCatching { termuxPermission.launch(TermuxBridge.PERMISSION) }
                .onFailure {
                    Log.w("HomeScreen", "could not ask for the termux permission", it)
                    if (openAppDetails(context)) { detailsAsked = true; detailsLeft = false }
                }
            ClaudeGrant.OPEN_SETTINGS -> if (openAppDetails(context)) { detailsAsked = true; detailsLeft = false }
        }
    }
    val claudeLifecycle = LocalLifecycleOwner.current
    DisposableEffect(claudeLifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && detailsAsked) detailsLeft = true
            if (event == Lifecycle.Event.ON_RESUME && detailsAsked && detailsLeft) {
                detailsAsked = false
                detailsLeft = false
                app.claudeRepository.refresh(force = true)
            }
        }
        claudeLifecycle.lifecycle.addObserver(observer)
        onDispose { claudeLifecycle.lifecycle.removeObserver(observer) }
    }
    // Distance from the window's bottom to the top of the dock (or the prompt): the panel's anchor.
    var claudeBottom by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    val claudeTap: (ClaudeEntry, ClaudeTap) -> Unit = { entry, tap ->
        val claude = app.claudeRepository
        when (tap) {
            // The app comes to the front at once; the session shows up there a few seconds later.
            ClaudeTap.START_AND_OPEN -> {
                claude.start(entry)
                if (!openClaudeApp(context)) say("claude app not found")
                setClaudeOpen(false)
            }
            ClaudeTap.OPEN_ONLY -> {
                if (!openClaudeApp(context)) say("claude app not found")
                setClaudeOpen(false)
            }
            // Never saved: the repository says `never used: long press, terminal`; the panel stays open with
            // the row's actions already shown (ClaudePanel).
            ClaudeTap.STAY_WITH_MESSAGE -> claude.start(entry)
            ClaudeTap.IGNORE, ClaudeTap.CLOSE_ACTIONS -> Unit
        }
    }

    val launchApp = { a: AppEntry -> if (!repo.launch(a)) say("app not found") }

    // Hits and target tiles (spec 7.17). Opening runs in the app's scope (a slow document provider may take
    // seconds; the prompt's panel closing must not cancel it), one at a time: a second tap meanwhile does nothing.
    // A folder nothing can view opens the system picker there; the picked file is opened with a read grant.
    var opening by remember { mutableStateOf(false) }
    var pickedFor by remember { mutableStateOf("") }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val uri = r.data?.data
        if (r.resultCode == Activity.RESULT_OK && uri != null) openLine(app.targetOpener.openPicked(uri), pickedFor)?.let { say(it) }
    }
    val openTarget: (Target) -> Unit = { t ->
        if (!opening) {
            opening = true
            app.appScope.launch {
                try {
                    when (val r = app.targetOpener.open(t)) {
                        is TargetOpener.Opened.Done -> openLine(r.result, t.shown)?.let { say(it) }
                        TargetOpener.Opened.PickFolder -> {
                            val intent = app.targetOpener.folderPickerIntent(t)
                            if (intent == null) openLine(OpenResult.FAILED, t.shown)?.let { say(it) }
                            else {
                                pickedFor = t.shown
                                runCatching { folderPicker.launch(intent) }
                                    .onFailure { openLine(OpenResult.NO_APP, t.shown)?.let { say(it) } }
                            }
                        }
                    }
                } finally {
                    opening = false
                }
            }
        }
    }
    val openHit: (Hit) -> Unit = { hit ->
        when (hit) {
            is TargetHit -> openTarget(hit.target)
            is ShortcutHit -> openTarget(hit.shortcut.asTarget())
            // From the prompt's hits: the dialler with the number, no call permission needed.
            is CallHit -> runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", hit.number.number, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }.onFailure { openLine(OpenResult.NO_APP, hit.contact.name)?.let { say(it) } }
            is AppHit -> launchApp(hit.app)
        }
    }
    // `[tile]` and `[name]` from the prompt's hold panel: the line comes from the stored value after the change.
    val tileTarget: (Target) -> String? = { t ->
        val before = store.settings.value
        store.update { s -> s.toggleTargetTile(s.target(t.id) ?: t) }
        if (t.kind == TargetKind.SHORTCUT) app.shortcutRepository.syncPins(t.pkg)
        val (line, ok) = tileToggleLine(before, store.settings.value, t)
        say(line, ok)
        line
    }
    val nameTargetLine: (Target, String) -> String? = { t, text ->
        val before = store.settings.value
        store.update { s -> s.nameTarget(s.target(t.id) ?: t, text) }
        if (t.kind == TargetKind.SHORTCUT) app.shortcutRepository.syncPins(t.pkg)
        nameLine(before, store.settings.value, t, text)?.also { say(it, !it.startsWith("list is full")) }
    }
    // Stable instances for the prompt's remembered hits: the stored list, the repository's list. The repository
    // is touched only from the prompt's first focus on (RootdApp: created by the owner's action, never at start).
    var shortcutsUsed by remember { mutableStateOf(false) }
    val published = if (shortcutsUsed) app.shortcutRepository.published.collectAsState().value else emptyList()
    val tiledIds = remember(settings.tiles) {
        settings.tiles.mapNotNullTo(HashSet()) { (it as? TargetTile)?.targetId }
    }
    val statusTiles = remember(settings.tiles, settings.targets) { drawnTiles(settings) }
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
    val openPx = with(LocalDensity.current) { OpenDistance.toPx() }
    val openFlingPx = with(LocalDensity.current) { OpenFling.toPx() }
    val setDrawerOpen by rememberUpdatedState(onDrawerOpenChange)
    val setSettingsOpen by rememberUpdatedState(onSettingsOpenChange)
    val setMenuOpen by rememberUpdatedState(onMenuOpenChange)
    val setPickerOpen by rememberUpdatedState(onPickerOpenChange)
    val setEditOpen by rememberUpdatedState(onEditOpenChange)
    val setWidgetPickerOpen by rememberUpdatedState(onWidgetPickerOpenChange)
    val setSpikeOpen by rememberUpdatedState(onSpikeOpenChange)
    val overlayOpen by rememberUpdatedState(
        drawerOpen || settingsOpen || pickerOpen || widgetPickerOpen || claudeOpen || spikeOpen,
    )
    val latestDrawerOpen by rememberUpdatedState(drawerOpen)
    // For the double tap on free space (read inside the keyed tap detector, which outlives compositions).
    val latestMenuOpen by rememberUpdatedState(menuOpen)
    val doubleTapLocks by rememberUpdatedState(settings.doubleTapLocks)
    val homeRole = rememberHomeRole()

    // The drawer's one position: the swipe up here, the pull down in the drawer and every settle move it.
    // [drawerOpen] is where it is going; a change from outside (Back, Home, the settings) settles it there.
    val motion = rememberDrawerMotion()
    val drawerShown by remember { derivedStateOf { motion.shown } }
    val openDrawer: (Boolean) -> Unit = remember(motion) { { open -> motion.settle(open); setDrawerOpen(open) } }
    LaunchedEffect(drawerOpen) { motion.settle(drawerOpen) }

    // The news layer left of page 1 (spec 7.15; ui/news/NewsLayer.kt); with the page off nothing of it exists.
    val newsControl = rememberNewsControl(newsOpen, onNewsOpenChange, settings.newsEnabled, promptResetTick, newsStopTick)
    val news = newsControl.motion

    // The dock's `[from dock]` panel (the app key), here so that anything else closes it: a tap or swipe
    // anywhere outside it, Back, Home, the drawer, the menu, the settings.
    var dockConfirm by remember { mutableStateOf<String?>(null) }
    val geometry = remember { HomeGeometry() }
    BackHandler(enabled = dockConfirm != null) { dockConfirm = null }
    // Home pressed: also brings the drawer to where [drawerOpen] says, whatever a gesture left it at.
    LaunchedEffect(promptResetTick) {
        dockConfirm = null
        if (!latestDrawerOpen) motion.settle(false)
    }
    val covered = drawerOpen || drawerShown || menuOpen || settingsOpen || pickerOpen || claudeOpen || spikeOpen
    LaunchedEffect(covered) { if (covered) { dockConfirm = null; setEditOpen(false) } }
    LaunchedEffect(newsControl.covers) { if (newsControl.covers) dockConfirm = null }
    // Every overlay keeps the news pull away (Review Focus 3), the home menu included.
    val newsBlocked by rememberUpdatedState(
        drawerOpen || drawerShown || settingsOpen || menuOpen || pickerOpen || widgetPickerOpen || claudeOpen ||
            spikeOpen,
    )
    val latestEditOpen by rememberUpdatedState(editOpen)

    // The pages: the pager, the grid's metrics and adding apps (HomeGrid.kt).
    val pages = rememberHomePages(
        layout = storedState,
        store = layoutStore,
        dockShown = settings.dock.isNotEmpty(),
        statusTileCount = statusTiles.size,
        pageResetTick = pageResetTick,
    )
    val pageSwipe = pages.swipe
    val openNews = rememberOpenNews(newsControl, pages.pager) { say(it) }
    val appsByKey = remember(apps) { apps.associateBy { it.key } }
    // The edit mode (EditMode.kt): on by a long press on an item, off by done, Back, Home, the drawer, a stop.
    val edit = rememberEditState()
    // The selected widget's resize limits (WidgetResize.kt), for its handles and their drags.
    val shown = pages.shown
    val selectedWidget = shown.items.firstOrNull { it.id == edit.selectedId } as? WidgetItem
    val resizeSpec by rememberResizeSpec(app.widgetHost, if (edit.active) selectedWidget else null, pages.metrics)
    val editGestures = rememberEditMode(edit, editOpen, pages, shown, resizeSpec)
    // The widget add flow (WidgetAddFlow.kt) places its widget once the grid's rows are known, and the
    // pages then show where it landed. Started in the edit mode, the edit mode is on afterwards (also after a
    // configure screen's onStop ended it): the new widget selected, or nothing after a failure.
    val gridReady = pages.pageHeightPx > 0 && pages.metrics.cellWidthPx > 0f
    LaunchedEffect(gridReady, pages.metrics) { if (gridReady) widgetAdd.setRows(pages.metrics.rows) }
    LaunchedEffect(widgetAdd.outcome) {
        val placed = widgetAdd.outcome ?: return@LaunchedEffect
        widgetAdd.consumeOutcome()
        // A failed add's page may be gone meanwhile: never wait for a page that does not come.
        pages.showPage = placed.page.coerceAtMost(pages.view(layoutStore.layout.value).pageCount - 1)
        if (placed.editMode) {
            edit.select(placed.selectId)
            setEditOpen(true)
        }
    }
    val haptic = LocalHapticFeedback.current
    val onItemLongPress: (GridItem) -> Unit = { item ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        edit.enter(item.id)
        setEditOpen(true)
    }
    // The widgets' views (WidgetCell.kt): one per widget id, dropped when the id leaves the stored layout.
    // Removing a widget gives its id back in RootdApp (on the stored layout's removals), not here; a widget
    // only moved or clamped in the shown layout keeps its view and its id.
    val widgetViews = rememberWidgetViews(app.widgetHost)
    LaunchedEffect(layout) { widgetViews.retain(widgetIds(layout)) }
    val widget: @Composable (WidgetItem) -> Unit = { item ->
        WidgetCell(
            item, widgetViews, pages.metrics,
            editMode = edit.active,
            // Safe start after a crash (RootdApp.pausedWidgetIds): no view for it until `[load widgets]`.
            paused = item.widgetId in pausedIds,
            hiddenFromAccessibility = newsControl.fullyOpen,
            onLongPress = { if (!edit.active) onItemLongPress(item) },
            onRemove = { pages.edit { it.remove(item.id) } },
        )
    }
    // The paused widgets still on the home screen; the line above the dock shows while there are any.
    val anyPaused = pausedIds.isNotEmpty() && widgetIds(layout).any { it in pausedIds }

    // Under the drawer and the settings only the wallpaper may show. Under the drawer the home content fades
    // with the drawer's position (half up, half faded), so it never lags behind the finger; under the settings
    // it fades on its own. It stays composed, so the prompt keeps its state.
    val settingsAlpha by animateFloatAsState(
        targetValue = if (settingsOpen) 0f else 1f,
        animationSpec = tween(SETTINGS_FADE_MS),
        label = "home content",
    )

    // The root takes the window's initial focus. Without it Android hands the focus to the first focusable
    // child, the prompt's text field, whenever the window is focused outside touch mode (after a restart, a
    // key press), and the keyboard opens by itself.
    Box(
        Modifier
            .fillMaxSize()
            .focusable()
            .onSizeChanged {
                motion.heightPx = it.height.toFloat()
                newsControl.widthPx = it.width.toFloat()
            }
            .onGloballyPositioned { geometry.root = it }
            // Watches every gesture first (nothing is consumed here): one that starts outside the dock's panel
            // closes it once it ends as a tap or moves past the touch slop. Not at the down: the panel's going
            // shifts the dock, which would cancel a tap on a dock tile. A long press that opened another
            // app's panel meanwhile keeps that one.
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val atDown = dockConfirm ?: return@awaitEachGesture
                    if (geometry.panelContains(down.position)) return@awaitEachGesture
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                    }
                    if (dockConfirm == atDown) dockConfirm = null
                }
            }
    ) {
        EditDim(edit)
        NewsScrim(newsControl)
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = settingsAlpha * motion.hidden }
                // Long press on a free spot (not in the edit mode). In the edit mode a tap there deselects, or
                // with nothing selected ends the edit mode. Only a real tap: dock tiles, the prompt, the edit
                // panel and the edit mode's touches on items consume their own presses first, and a page swipe
                // or a drag consumes its moves, which cancels the tap. Idle while the news layer shows: its long
                // press would do nothing there and, once timed out, take every move from the news list. Keyed, never
                // left out: the chain keeps its modifiers, so the drag detector below is never replaced mid-pull.
                // A double tap there locks the phone (doubleTapAction) when every guard (no overlay, no home menu, not
                // the edit mode, no [from dock] panel, news closed) held at its first press and still holds at the
                // second release (DoubleTapGate: a tap may itself end the edit mode). With onDoubleTap the detector
                // reports onTap only after the double-tap timeout, so the edit mode's tap runs from onPress at the
                // release instead: as immediate as before.
                .pointerInput(newsControl.composed) {
                    if (newsControl.composed) return@pointerInput
                    var longPressed = false
                    // Generous: a press that may be a second press keeps the first press's guards.
                    val gate = DoubleTapGate(viewConfiguration.doubleTapTimeoutMillis + 100L)
                    fun lockGuardsOk() =
                        !overlayOpen && !latestMenuOpen && !edit.active && dockConfirm == null && news.shown == 0f
                    detectTapGestures(
                        onLongPress = {
                            longPressed = true
                            if (!overlayOpen && !edit.active && news.shown == 0f) setMenuOpen(true)
                        },
                        onPress = {
                            longPressed = false
                            gate.pressed(SystemClock.uptimeMillis(), lockGuardsOk())
                            // True only for a press that ended as a tap or after a long press (not cancelled by a
                            // swipe or a drag); the long press is excluded by the flag.
                            val tap = tryAwaitRelease() && !longPressed
                            gate.released(SystemClock.uptimeMillis(), tap)
                            if (tap) {
                                when {
                                    !edit.active || edit.dragging || edit.settling -> Unit
                                    edit.selectedId != null -> edit.selectedId = null
                                    else -> { edit.exit(); setEditOpen(false) }
                                }
                            }
                        },
                        onDoubleTap = {
                            if (gate.doubleTap(lockGuardsOk())) {
                                when (doubleTapAction(doubleTapLocks, LockService.isConnected)) {
                                    DoubleTapAction.NONE -> Unit
                                    DoubleTapAction.LOCK -> if (!LockService.lock()) say("lock failed")
                                    DoubleTapAction.OPEN_ACCESS_SETTINGS -> runCatching {
                                        context.startActivity(
                                            Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    }
                                }
                            }
                        },
                    )
                }
                // Sideways: the pages (see detectHomeDrags for how the axis is chosen). Up: the drawer rises
                // with the finger from the first pixel past the touch slop. Down: the notification shade, once
                // past the threshold. The direction is fixed by the first move.
                .pointerInput(thresholdPx, openPx, openFlingPx, pageSwipe, widgetViews, pages, newsControl) {
                    val tracker = VelocityTracker()
                    var drawerDrag = false
                    var decided = false
                    var dragged = 0f
                    var fired = false
                    var paging = false
                    var newsDrag = false
                    detectHomeDrags(
                        gate = widgetViews.gate,
                        onStart = { axis, total ->
                            // Gesture ownership (homeDragOwner): decided once, before anything is consumed,
                            // never handed over. Layer closed: 0.3.0's answers but for the rightward pull from
                            // page 1 at rest. Layer shown: nothing else here; up/down is left to the list.
                            val owner = homeDragOwner(
                                axis = axis,
                                dx = total.x,
                                newsEnabled = newsControl.enabled,
                                page = pages.pager.currentPage,
                                pageFraction = pages.pager.currentPageOffsetFraction,
                                editActive = edit.active || latestEditOpen,
                                newsBlocked = newsBlocked,
                                pagingBlocked = overlayOpen,
                                newsShown = news.shown,
                            )
                            newsDrag = owner == HomeDragOwner.NEWS
                            paging = owner == HomeDragOwner.PAGER
                            if (newsDrag) newsControl.dragStart()
                            if (paging) pageSwipe.start()
                            if (owner == HomeDragOwner.HOME_VERTICAL) {
                                tracker.resetTracking()
                                drawerDrag = false
                                decided = false
                                dragged = 0f
                                fired = false
                            }
                            homeDragClaimed(owner)
                        },
                        onEnd = { axis ->
                            if (axis == DragAxis.Horizontal) {
                                if (newsDrag) newsControl.dragEnd(openFlingPx)
                                if (paging) pageSwipe.end(fling = true)
                            } else if (drawerDrag) {
                                // Up is negative. Far enough up, or flung up: open from where it is; a fling
                                // down drops it back even past the distance.
                                val velocity = tracker.calculateVelocity().y
                                val travel = (1f - motion.hidden) * motion.heightPx
                                val open = velocity < -openFlingPx || (travel > openPx && velocity <= openFlingPx)
                                if (open) openDrawer(true) else motion.settle(open = latestDrawerOpen)
                            }
                            drawerDrag = false
                            paging = false
                            newsDrag = false
                        },
                        onCancel = { axis ->
                            if (axis == DragAxis.Horizontal) {
                                if (newsDrag) newsControl.dragCancel()
                                if (paging) pageSwipe.end(fling = false)
                            } else if (drawerDrag) {
                                motion.settle(open = latestDrawerOpen)
                            }
                            drawerDrag = false
                            paging = false
                            newsDrag = false
                        },
                        onDrag = { axis, change, delta ->
                            if (axis == DragAxis.Horizontal) {
                                if (newsDrag) newsControl.drag(change, delta.x)
                                if (paging) pageSwipe.drag(change, delta.x)
                            } else {
                                val dy = delta.y
                                tracker.addPosition(change.uptimeMillis, change.position)
                                if (!decided) {
                                    decided = true
                                    drawerDrag = dy < 0f && !overlayOpen && !edit.active
                                }
                                if (drawerDrag) {
                                    motion.dragBy(dy)
                                } else {
                                    dragged += dy
                                    if (!fired && dragged > thresholdPx) {
                                        fired = true
                                        expandNotifications(context)
                                    }
                                }
                            }
                        },
                    )
                }
                .systemBarsPadding()
        ) {
            HomePager(
                pages = pages,
                layout = shown,
                metrics = pages.metrics,
                appFor = { appsByKey[it] },
                icons = app.iconCache,
                tintIcons = settings.tintIcons,
                onLaunch = launchApp,
                // Pushed aside by the news layer; fully covered, it does not exist for TalkBack either. The one
                // element that comes and goes is last, so the edit gestures' node is never shifted or replaced.
                modifier = Modifier.graphicsLayer { translationX = news.shown * size.width }
                    .then(editGestures)
                    .then(if (newsControl.fullyOpen) Modifier.clearAndSetSemantics {} else Modifier),
                widget = widget,
                onItemLongPress = onItemLongPress,
                editLook = edit.look(resizeHandles = { ResizeHandles(resizeSpec) }),
                pageUnderlay = { page -> if (edit.active) EditGridLines(page, pages.metrics, edit.target) },
                statusTiles = { modifier ->
                    snapshot?.let { snap ->
                        StatusRow(
                            snapshot = snap,
                            tiles = statusTiles,
                            modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = StatusTopMargin),
                            onWeatherTap = onWeatherTap,
                            claudeValue = claudeState?.let {
                                claudeTileValue(it.entries, it.fresh, it.problem, it.agentsKnown)
                            } ?: "",
                            onClaudeTap = { setClaudeOpen(true) },
                            // In the edit mode they look the same but do not react: a tap is one on free space.
                            enabled = !edit.active,
                            targetOf = { id -> settings.target(id) },
                            onTargetTap = openTarget,
                        )
                    }
                },
            )
            // Over the pages, under the bottom column (the prompt stays usable on it), under every overlay.
            NewsLayer(
                newsControl, newsOpen, settings, onTopic = { t -> store.update { it.copy(newsTopic = t) } },
                resumed = resumed, covered = settingsOpen || claudeOpen,
                // Read inside the layer only: the home screen itself never follows the bottom column's height.
                bottomInset = { with(density) { newsControl.bottomColumnPx().toDp() } + 16.dp + 8.dp },
                // A stop right after an opened article keeps the page (MainActivity): the browser's Back returns.
                onArticleOpened = onArticleOpened,
                say = { say(it) },
            )
            // Children that draw nothing (empty dock, no card) take no space and no gap.
            Column(
                // Not over the keyboard while the claude panel is open: its fields sit right above the keyboard
                // and the dock and the prompt stay under it.
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .then(if (claudeOpen) Modifier else Modifier.imePadding())
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                    // Its content's height (no keyboard): where the news list ends; state only while news shows.
                    .onSizeChanged { newsControl.bottomColumnMeasured(it.height.toFloat()) },
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (anyPaused) WidgetsPausedLine(onLoad = { app.loadWidgets() })
                if (!newsControl.covers && !homeRole.held && !settings.homeCardDismissed) {
                    HomeAppCard(
                        onSet = { homeRole.request() },
                        onLater = { store.update { it.copy(homeCardDismissed = true) } },
                    )
                }
                if (edit.active && !newsControl.covers) {
                    EditPanel(
                        onAddWidget = { setWidgetPickerOpen(true) },
                        // The panel was opened for this one item: removing it also ends the edit mode.
                        onRemove = {
                            edit.selectedId?.let { id -> pages.edit { it.remove(id) } }
                            edit.exit()
                            setEditOpen(false)
                        },
                        onDone = { edit.exit(); setEditOpen(false) },
                        page = pages.pager.currentPage + 1,
                        canRemove = edit.selectedId != null && !edit.dragging,
                        dockShown = settings.dock.isNotEmpty(),
                    )
                } else Column(
                    Modifier.onGloballyPositioned { c ->
                        val rootHeight = c.findRootCoordinates().size.height
                        claudeBottom = with(density) { (rootHeight - c.positionInRoot().y).coerceAtLeast(0f).toDp() }
                    },
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Fades out over the first half of the pull, gone (no touches) past it.
                    if (!newsControl.covers) Dock(
                        modifier = Modifier.graphicsLayer { alpha = (1f - 2f * news.shown).coerceIn(0f, 1f) },
                        apps = dockApps,
                        icons = app.iconCache,
                        tintIcons = settings.tintIcons,
                        confirmKey = dockConfirm,
                        onConfirmChange = { dockConfirm = it },
                        onLaunch = launchApp,
                        onRemove = { a -> store.update { it.toggleDock(a.key) } },
                        onMove = { key, to -> store.update { it.moveDockTo(key, to) } },
                        onPanelPositioned = { geometry.panel = it },
                    )
                    PromptLine(
                        apps = apps,
                        hidden = settings.hidden,
                        // Inactive from the first pixel the drawer shows, so the keyboard goes with the swipe.
                        active = !drawerOpen && !drawerShown && !settingsOpen && !menuOpen && !pickerOpen &&
                            !widgetPickerOpen && !claudeOpen && !spikeOpen,
                        onAction = { action ->
                            when (action) {
                                is PromptAction.Launch -> launchApp(action.app)
                                is PromptAction.WebSearch -> webSearch(context, action.query)
                                is PromptAction.Open -> openHit(action.hit)
                                PromptAction.None -> Unit
                            }
                        },
                        onCommand = { name ->
                            runPromptCommand(
                                name,
                                openSettings = { setSettingsOpen(true) },
                                openClaude = { setClaudeOpen(true) },
                                news = openNews,
                                openSpike = { setSpikeOpen(true) },
                            )
                        },
                        resetKey = promptResetTick,
                        message = if (showMessage) messageText else null,
                        messageIsError = !messageOk,
                        targets = settings.targets,
                        published = published,
                        tiled = tiledIds,
                        onFocus = { shortcutsUsed = true; app.shortcutRepository.promptFocused() },
                        onName = nameTargetLine,
                        onTile = tileTarget,
                    )
                }
            }
            EditDragOverlay(edit, pages.metrics, { appsByKey[it] }, app.iconCache, settings.tintIcons, widget)
        }

        // Over the home content, under nothing else: it takes every touch, so the pages, the drawer swipe, the
        // home menu's long press, the dock and the prompt get none while it is open.
        if (claudeOpen && claudeState != null && !drawerOpen && !settingsOpen) {
            val claudeBack = { claudeBackTarget(claudeMode)?.let { claudeMode = it } ?: setClaudeOpen(false) }
            ClaudePanelLayer(bottom = claudeBottom, onBack = claudeBack, onClose = { setClaudeOpen(false) }) {
                ClaudePanel(
                    state = claudeState,
                    pins = settings.claudePins,
                    mode = claudeMode,
                    onMode = { claudeMode = it },
                    onStart = claudeTap,
                    onTerminal = { entry ->
                        app.claudeRepository.terminal(entry)?.let { say(it) }
                        setClaudeOpen(false)
                    },
                    // The panel stays open (the owner may stop another); the row's actions close and it shows
                    // `stopping` until the answer (ClaudePanel); a failure comes as a note.
                    onStop = { entry -> app.claudeRepository.stop(entry) },
                    // Arranging, not an action done: the panel stays open (the owner may pin several); the row's
                    // actions close (ClaudePanel).
                    onPin = { entry -> store.update { it.toggleClaudePin(entry.key) } },
                    // The panel stays open: what the fix brings is the list it is waiting for.
                    onFix = { fix ->
                        when (fix) {
                            ClaudeFix.GRANT -> grantTermux()
                            ClaudeFix.RETRY -> app.claudeRepository.refresh(force = true)
                        }
                    },
                    onNewProject = { name, description -> app.claudeRepository.newProject(name, description) },
                    // Created: the session runs in the background, the Claude app shows it.
                    onCreated = {
                        if (!openClaudeApp(context)) say("claude app not found")
                        setClaudeOpen(false)
                    },
                    onBack = claudeBack,
                    onClose = { setClaudeOpen(false) },
                )
            }
        }

        // Composed while it is open or any part of it shows (rising with a swipe, settling, closing).
        if (drawerOpen || drawerShown) {
            AppDrawer(
                apps = apps,
                hidden = settings.hidden,
                showIcons = settings.drawerIcons,
                tintIcons = settings.tintIcons,
                icons = app.iconCache,
                dock = settings.dock,
                // Taps while it closes would launch a second time (target false = closing).
                onLaunch = { a -> if (latestDrawerOpen && motion.target != false) launchApp(a) },
                onInfo = { repo.openInfo(it) },
                onUninstall = { repo.uninstall(it) },
                onToggleDock = { a -> store.update { it.toggleDock(a.key) } },
                onToggleHidden = { a ->
                    store.update { s -> s.copy(hidden = if (a.key in s.hidden) s.hidden - a.key else s.hidden + a.key) }
                },
                onToHome = { a -> pages.addApp(a.key); openDrawer(false) },
                onClose = { openDrawer(false) },
                motion = motion,
                closing = !drawerOpen,
            )
        }

        if (menuOpen && !drawerOpen && !settingsOpen) {
            HomeMenu(
                openWidgetPicker = { setWidgetPickerOpen(true) },
                openAppPicker = { setPickerOpen(true) },
                openSettings = { setSettingsOpen(true) },
                onClose = { setMenuOpen(false) },
            )
        }

        if (pickerOpen && !drawerOpen && !settingsOpen) {
            AppPicker(
                apps = apps,
                hidden = settings.hidden,
                tintIcons = settings.tintIcons,
                icons = app.iconCache,
                onPick = { a -> pages.addApp(a.key); setPickerOpen(false) },
                onClose = { setPickerOpen(false) },
            )
        }

        // Over the edit mode too (its `+ widget`), which stays on underneath.
        if (widgetPickerOpen && !drawerOpen && !settingsOpen) {
            WidgetPicker(
                host = app.widgetHost,
                apps = apps,
                icons = app.iconCache,
                tintIcons = settings.tintIcons,
                metrics = pages.metrics,
                page = pages.pager.currentPage,
                onPick = { provider, span ->
                    widgetAdd.start(provider, span.x, span.y, pages.pager.currentPage, select = edit.active)
                },
                onClose = { setWidgetPickerOpen(false) },
            )
        }

        if (settingsOpen) {
            SettingsScreen(
                settings = settings,
                apps = apps,
                layout = layout,
                onChange = { change -> store.update(change) },
                // Every item goes; their widget ids are given back by the one release place (RootdApp), nothing here.
                onResetLayout = { pages.edit { HomeLayout(nextId = it.nextId) } },
                onClose = { setSettingsOpen(false) },
            )
        }

        // The 0.5.0 device spike (`:spike`, Spike.kt): over everything, composed only while open.
        if (spikeOpen) SpikePanel(onClose = { setSpikeOpen(false) })
    }
}
