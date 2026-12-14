package org.phioster.rootd.ui.drawer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.sign
import org.phioster.rootd.core.AppEntry
import org.phioster.rootd.core.MAX_DOCK
import org.phioster.rootd.core.rankApps
import org.phioster.rootd.data.IconCache
import org.phioster.rootd.ui.term.AppIconImage
import org.phioster.rootd.ui.theme.Term

private val PullToClose = 96.dp
private val FlingToClose = 1000.dp // per second, downward
private val FlingMinPull = 24.dp
private const val COLUMNS = 4
private val Margin = 16.dp
private val Gap = 8.dp
private val TileSize = 60.dp
private val IconSize = 38.dp
private val CellHeight = 96.dp
private val ListRowHeight = 48.dp
private val SearchHeight = 48.dp
private val SearchTopGap = 8.dp

/**
 * The app drawer: a grid of four columns (or, with icons off, a compact one-column list), the search
 * panel at the bottom. A long press opens the action panel above the search; tap outside or Back closes it.
 */
@Composable
fun AppDrawer(
    apps: List<AppEntry>,
    hidden: Set<String>,
    showIcons: Boolean,
    tintIcons: Boolean,
    icons: IconCache,
    dock: List<String>,
    onLaunch: (AppEntry) -> Unit,
    onInfo: (AppEntry) -> Unit,
    onUninstall: (AppEntry) -> Unit,
    onToggleDock: (AppEntry) -> Unit,
    onToggleHidden: (AppEntry) -> Unit,
    onToHome: (AppEntry) -> Unit,
    onClose: () -> Unit,
    motion: DrawerMotion,
    closing: Boolean = false,
) {
    var query by remember { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    var actionKey by remember { mutableStateOf<String?>(null) }
    val ranked = remember(query, apps, hidden) { rankApps(query, apps, hidden) }
    // Gone from the results (hidden, uninstalled): the panel goes with it, like the old action row.
    val actionApp = actionKey?.let { k -> ranked.firstOrNull { it.key == k } }
    val gridState = rememberLazyGridState()
    val latestClose by rememberUpdatedState(onClose)
    val latestClosing by rememberUpdatedState(closing)
    val latestActionOpen by rememberUpdatedState(actionApp != null)
    val keyboard by rememberUpdatedState(LocalSoftwareKeyboardController.current)
    val focusManager by rememberUpdatedState(LocalFocusManager.current)

    BackHandler(enabled = !closing) { onClose() }
    // Registered after the one above, so it wins: Back first closes the action panel, then the drawer.
    BackHandler(enabled = actionApp != null) { actionKey = null }
    LaunchedEffect(query) { if (ranked.isNotEmpty()) gridState.scrollToItem(0) }

    // Pull to close moves the drawer's one position ([motion], shared with the swipe up on the home screen):
    // it follows the finger 1:1, and the close or the way back up runs on from where it was let go.
    val geometry = remember { PullGeometry() }

    fun launch(app: AppEntry) {
        onLaunch(app)
        onClose()
    }

    // Not moved by the pull: it keeps covering the whole screen, so no touch ever reaches the home screen's
    // swipe detector (which would open the notification shade on a downward drag).
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { geometry.drawer = it }
            // Swallows touches so nothing underneath the drawer reacts to them.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
            // Pull to close. It watches in the Initial pass, before the grid: once it pulls, it consumes the
            // moves, which cancels the grid's own drag and any press on a cell. Positions here are not moved
            // by the pull, so the drawer follows the finger exactly.
            .pointerInput(Unit) {
                val closePx = PullToClose.toPx()
                val flingPx = FlingToClose.toPx()
                val flingMinPx = FlingMinPull.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (latestClosing) return@awaitEachGesture
                    // Caught while springing back (or still rising): the finger takes the drawer where it is.
                    val grabbed = motion.offsetPx > 0f
                    if (grabbed) {
                        motion.stop()
                    } else if (!geometry.gridContains(down.position)) {
                        return@awaitEachGesture
                    }
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    var pulling = grabbed
                    // Whether the pull began with the gesture (grid at its top when the finger went down), not
                    // after a hand-over from scrolling: only such a pull may close by a fling.
                    var fromStart = grabbed
                    var slopPassed = false
                    var moved = 0f
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        tracker.addPosition(change.uptimeMillis, change.position)
                        var dy = change.position.y - change.previousPosition.y
                        var crossedNow = false
                        if (!slopPassed) {
                            moved += dy
                            if (abs(moved) >= viewConfiguration.touchSlop) {
                                slopPassed = true
                                crossedNow = true
                                if (!pulling) dy = moved - sign(moved) * viewConfiguration.touchSlop
                            } else if (!pulling) {
                                continue
                            }
                        }
                        if (!pulling) {
                            // Downward with the grid at its top (also a grid too short to scroll, or empty);
                            // a grid scrolled down first scrolls up as usual and hands over once at the top.
                            if (dy <= 0f || gridState.canScrollBackward || latestActionOpen || latestClosing) continue
                            pulling = true
                            fromStart = crossedNow
                            keyboard?.hide()
                            focusManager.clearFocus()
                        }
                        motion.dragBy(dy)
                        change.consume()
                    }
                    if (!pulling) return@awaitEachGesture
                    // Closed from outside while the finger held it (Back, Home): the finger's moves cancelled
                    // that close, so it is run again from here; it never goes back up to open.
                    if (latestClosing) {
                        latestClose()
                        return@awaitEachGesture
                    }
                    val pull = motion.offsetPx
                    if (pull <= 0f) return@awaitEachGesture
                    // A touch on a drawer that was springing back, without a real move: let it finish going up.
                    if (grabbed && !slopPassed) {
                        motion.settle(open = true)
                        return@awaitEachGesture
                    }
                    val velocity = tracker.calculateVelocity().y
                    val byDistance = pull > closePx && velocity > -flingPx
                    val byFling = fromStart && pull > flingMinPx && velocity > flingPx
                    if (byDistance || byFling) {
                        latestClose() // the close runs on from where the finger let go
                    } else {
                        motion.settle(open = true)
                    }
                }
            }
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = motion.offsetPx }
                // Opaque enough that nothing of the home screen is readable behind; the wallpaper may still tint.
                .background(Term.Background.copy(alpha = 0.96f))
                .systemBarsPadding()
                .imePadding()
        ) {
            AppSearchGrid(
                ranked = ranked,
                gridState = gridState,
                showIcons = showIcons,
                tintIcons = tintIcons,
                icons = icons,
                hidden = hidden,
                query = query,
                focused = focused,
                onQueryChange = { query = it; actionKey = null },
                onFocusChange = { focused = it },
                onTap = { launch(it) },
                onLongPress = { actionKey = it.key },
                onGo = { ranked.firstOrNull()?.let { launch(it) } },
                gridModifier = Modifier.onGloballyPositioned { geometry.grid = it },
            )

            actionApp?.let { app ->
                val inDock = app.key in dock
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Term.Background.copy(alpha = 0.4f))
                        .pointerInput(Unit) { detectTapGestures { actionKey = null } }
                )
                ActionPanel(
                    app = app,
                    fill = Term.Surface,
                    inDock = inDock,
                    dockFull = !inDock && dock.size >= MAX_DOCK,
                    isHidden = app.key in hidden,
                    onInfo = { actionKey = null; onInfo(app) },
                    onUninstall = { actionKey = null; onUninstall(app) },
                    // Every action closes the panel; [info] and [uninstall] also leave the drawer, [to home] closes it.
                    onToggleDock = { actionKey = null; onToggleDock(app) },
                    onToggleHidden = { actionKey = null; onToggleHidden(app) },
                    onToHome = { actionKey = null; onToHome(app) },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = Margin, end = Margin, bottom = Margin + SearchHeight + Gap),
                )
            }
        }
    }
}

/** Where the drawer and its grid are, for the pull gesture (not read by composition). */
private class PullGeometry {
    var drawer: LayoutCoordinates? = null
    var grid: LayoutCoordinates? = null

    /** Whether [position] (in the drawer's unmoved coordinates) is on the grid, cells, gaps or empty space. */
    fun gridContains(position: Offset): Boolean {
        val d = drawer ?: return false
        val g = grid ?: return false
        return d.isAttached && g.isAttached && d.localBoundingBoxOf(g).contains(position)
    }
}

/**
 * The drawer's app grid (four columns, or with icons off a one-column list) over its search panel; also
 * the home screen's app picker. [onLongPress] null: a long press does nothing.
 */
@Composable
internal fun AppSearchGrid(
    ranked: List<AppEntry>,
    gridState: LazyGridState,
    showIcons: Boolean,
    tintIcons: Boolean,
    icons: IconCache,
    hidden: Set<String>,
    query: String,
    focused: Boolean,
    onQueryChange: (String) -> Unit,
    onFocusChange: (Boolean) -> Unit,
    onTap: (AppEntry) -> Unit,
    onLongPress: ((AppEntry) -> Unit)?,
    onGo: () -> Unit,
    gridModifier: Modifier = Modifier,
) {
    val fill = Term.Surface.copy(alpha = Term.TileAlpha)
    Column(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(if (showIcons) COLUMNS else 1),
            state = gridState,
            modifier = Modifier.weight(1f).fillMaxWidth().then(gridModifier),
            contentPadding = PaddingValues(start = Margin, end = Margin, top = Margin),
            horizontalArrangement = Arrangement.spacedBy(Gap),
        ) {
            items(ranked, key = { it.key }) { app ->
                val tap = { onTap(app) }
                val longPress = onLongPress?.let { { it(app) } }
                val isHidden = app.key in hidden
                if (showIcons) {
                    AppCell(app, icons, tintIcons, fill, isHidden, tap, longPress)
                } else {
                    AppListRow(app, isHidden, tap, longPress)
                }
            }
        }
        SearchPanel(
            query = query,
            focused = focused,
            fill = fill,
            onQueryChange = onQueryChange,
            onFocusChange = onFocusChange,
            onGo = onGo,
            modifier = Modifier.padding(start = Margin, end = Margin, top = SearchTopGap, bottom = Margin),
        )
    }
}

/**
 * A filled 60 dp tile with the app's icon, the name below (11 sp, one line): the look of an app in the
 * drawer and on the home grid. [app] null (app list still loading): an empty tile of the same size.
 */
@Composable
internal fun AppTile(
    app: AppEntry?,
    icons: IconCache,
    tintIcons: Boolean,
    fill: Color,
    nameColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(TileSize).background(fill, RectangleShape), contentAlignment = Alignment.Center) {
            if (app != null) AppIconImage(app, icons, tintIcons, IconSize)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            app?.displayName.orEmpty(),
            color = nameColor,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, lineHeight = 14.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** An [AppTile] in a drawer cell; the whole cell is the touch target. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppCell(
    app: AppEntry,
    icons: IconCache,
    tintIcons: Boolean,
    fill: Color,
    isHidden: Boolean,
    onTap: () -> Unit,
    onLongPress: (() -> Unit)?,
) {
    AppTile(
        app, icons, tintIcons, fill,
        nameColor = if (isHidden) Term.InkDim else Term.Ink,
        modifier = Modifier
            .fillMaxWidth()
            .height(CellHeight)
            .combinedClickable(onClick = onTap, onLongClick = onLongPress),
    )
}

/** With icons off: one name per row, as the drawer used to look. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppListRow(app: AppEntry, isHidden: Boolean, onTap: () -> Unit, onLongPress: (() -> Unit)?) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(ListRowHeight)
            .combinedClickable(onClick = onTap, onLongClick = onLongPress),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            "> ${app.displayName}",
            color = if (isHidden) Term.InkDim else Term.Ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

/** Like the home prompt panel: filled, 48 dp, `>` then the field. The keyboard opens only on a tap. */
@Composable
private fun SearchPanel(
    query: String,
    focused: Boolean,
    fill: Color,
    onQueryChange: (String) -> Unit,
    onFocusChange: (Boolean) -> Unit,
    onGo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().height(SearchHeight).background(fill, RectangleShape).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("> ", color = Term.Ink, style = MaterialTheme.typography.bodyLarge)
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.weight(1f).fillMaxHeight().onFocusChanged { onFocusChange(it.isFocused) },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Term.Ink),
            cursorBrush = SolidColor(Term.Ink),
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                capitalization = KeyboardCapitalization.None,
                imeAction = ImeAction.Go,
            ),
            keyboardActions = KeyboardActions(onGo = { onGo() }),
            decorationBox = { inner ->
                // Fills the panel's height, so a tap anywhere on it reaches the field.
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty() && !focused) {
                        Text(
                            "search apps",
                            color = Term.Ink.copy(alpha = 0.35f),
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                }
            },
        )
    }
}

/** The long-press actions of one app: a filled panel, the app's name as its title. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionPanel(
    app: AppEntry,
    fill: Color,
    inDock: Boolean,
    dockFull: Boolean,
    isHidden: Boolean,
    onInfo: () -> Unit,
    onUninstall: () -> Unit,
    onToggleDock: () -> Unit,
    onToggleHidden: () -> Unit,
    onToHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .background(fill, RectangleShape)
            // Taps between the actions must not reach the backdrop and close the panel.
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            "> ${app.displayName}",
            color = Term.Ink,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(vertical = 6.dp),
        )
        // All actions at once, no scrolling: what does not fit wraps onto a second line, left-aligned under
        // the title; the lines touch, each action keeps its 48 dp touch height.
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ActionText("info", onClick = onInfo)
            ActionText("uninstall", onClick = onUninstall)
            ActionText(if (inDock) "from dock" else "to dock", enabled = !dockFull, onClick = onToggleDock)
            ActionText("to home", onClick = onToHome)
            ActionText(if (isHidden) "show" else "hide", onClick = onToggleHidden)
        }
    }
}

@Composable
private fun ActionText(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        "[$label]",
        color = if (enabled) Term.Ink else Term.InkFaint,
        style = MaterialTheme.typography.bodyMedium,
        maxLines = 1,
        modifier = Modifier
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 48.dp)
            .wrapContentHeight(Alignment.CenterVertically)
            .padding(horizontal = 2.dp),
    )
}
