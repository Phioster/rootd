package org.phioster.rootd.ui.home

import android.os.SystemClock
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import org.phioster.rootd.core.AppEntry
import org.phioster.rootd.core.AppItem
import org.phioster.rootd.core.DragAxis
import org.phioster.rootd.core.GRID_COLUMNS
import org.phioster.rootd.core.GridItem
import org.phioster.rootd.core.HomeLayout
import org.phioster.rootd.core.Rows
import org.phioster.rootd.core.WidgetItem
import org.phioster.rootd.core.WidgetTouchGate
import org.phioster.rootd.core.addApp
import org.phioster.rootd.core.dragAxis
import org.phioster.rootd.core.gridFill
import org.phioster.rootd.core.itemsOn
import org.phioster.rootd.core.pageCount
import org.phioster.rootd.core.repaired
import org.phioster.rootd.core.SWIPE_FLING_DP_PER_S
import org.phioster.rootd.core.settlePage
import org.phioster.rootd.data.IconCache
import org.phioster.rootd.data.LayoutStore
import org.phioster.rootd.ui.drawer.AppTile
import org.phioster.rootd.ui.theme.Term

private val GridMargin = 20.dp
private val WidgetInset = 11.dp
private val BottomMargin = 16.dp // under the prompt, above the navigation bar
private val StackGap = 8.dp // between card, dock and prompt
private val PageFling = SWIPE_FLING_DP_PER_S.dp // per second, the same for the news layer

/**
 * Where the home grid's cells are, in a page's coordinates (the area below the status bar): cells
 * [cellWidthPx] wide (the same on every page) and [cellHeightPx] high (per page, so that its rows fill its
 * free height exactly), the first column [marginPx] from the left edge, a widget [insetPx] inside its span
 * on every side; a page's first row at [topPx], and [rows] rows of it down to the dock. The one place that
 * maps cells to pixels: x from the cell width, y from the page's cell height ([xOf], [yOf]).
 */
data class GridMetrics(
    val cellWidthPx: Float,
    val marginPx: Float,
    val insetPx: Float,
    val topPx: (page: Int) -> Float,
    val rows: Rows,
    val cellHeightPx: (page: Int) -> Float,
) {
    fun xOf(col: Int): Float = marginPx + col * cellWidthPx
    fun yOf(page: Int, row: Int): Float = topPx(page) + row * cellHeightPx(page)
}

/**
 * Four columns over the screen width less 20 dp on each side. Page 0's free area starts at [statusBottomPx]
 * (under the status tiles), every other page's right under the status bar; all end at [bottomLimitPx]. The
 * rows fill that height exactly ([gridFill]): as many as are nearest to square cells, each free height / rows
 * high. A page without room has 0 rows.
 */
@Composable
fun rememberGridMetrics(statusBottomPx: Float, bottomLimitPx: Float): GridMetrics {
    val density = LocalDensity.current
    val widthDp = LocalConfiguration.current.screenWidthDp
    return remember(density, widthDp, statusBottomPx, bottomLimitPx) {
        with(density) {
            val margin = GridMargin.toPx()
            val cell = ((widthDp.dp.toPx() - 2 * margin) / GRID_COLUMNS).coerceAtLeast(0f)
            val top = { page: Int -> if (page == 0) statusBottomPx else 0f }
            val first = gridFill(bottomLimitPx - top(0), cell)
            val other = gridFill(bottomLimitPx - top(1), cell)
            val fill = { page: Int -> if (page == 0) first else other }
            GridMetrics(cell, margin, WidgetInset.toPx(), top, { page -> fill(page).rows }, { page -> fill(page).cellHeight })
        }
    }
}

/**
 * Where the grid ends: the top of the dock row, or of the prompt with an empty dock; nothing else (the
 * home-app card overlays the grid while it shows). Computed from fixed heights, not measured, so the
 * keyboard, the prompt's hits and the dock's `[from dock]` panel never change the rows.
 */
@Composable
fun rememberBottomLimitPx(pageHeightPx: Int, dockShown: Boolean): Float {
    val density = LocalDensity.current
    return remember(density, pageHeightPx, dockShown) {
        with(density) {
            pageHeightPx - (BottomMargin + bottomStackHeight(dockShown)).toPx()
        }
    }
}

/**
 * What stands above the bottom margin on every page: the prompt, and with a dock its row and the gap. The
 * grid ends on top of it; the edit panel takes exactly this place.
 */
internal fun bottomStackHeight(dockShown: Boolean): Dp =
    if (dockShown) PromptPanelHeight + StackGap + DockRowHeight else PromptPanelHeight

/**
 * The home screen's pages: the pager, the grid's metrics, the layout they show, and the owner's edits of it.
 * The metrics follow from the page area (measured once by the pager, whichever page it shows) and the
 * settings (status tile count, dock empty or not).
 *
 * Two layouts: the stored one (`layout.json`, [LayoutStore.layout]) and the one shown ([shown]): the stored
 * one [repaired] for the current rows, derived, never written by itself. Everything on the home screen reads
 * [shown] (drawing, hit-testing, the pager's page count, the edit mode, the picker, the add flow's page); every
 * write of the home screen goes through [edit], which makes the change on the repaired layout. So rows that
 * shrink for a moment (a landscape pass, a tile row more) only draw the layout fitted and leave the file
 * alone; a real shrink is written with the owner's next edit; rows growing back before that show the stored
 * layout unchanged. An item keeps its id in both (a repair only moves or clamps items), so a selection or a
 * widget's view follows it from one to the other.
 */
@Stable
class HomePages internal constructor(
    val pager: PagerState,
    val swipe: PageSwipe,
    private val store: LayoutStore,
    minPages: MutableState<Int>,
    heightPx: MutableIntState,
    metricsState: MutableState<GridMetrics>,
    private val shownState: State<HomeLayout>,
) {
    /** Height of the area the pages fill (between the status and navigation bars); 0 until measured. */
    var pageHeightPx by heightPx
        internal set

    /** The metrics of the last applied composition (set after it, never during it). */
    var metrics by metricsState
        internal set

    /** The layout the home screen shows: the stored one fitted to [metrics] ([view]). */
    val shown: HomeLayout get() = shownState.value

    /** The page a new item landed on, shown once the pager knows it (it may be a new page). */
    internal var showPage by mutableStateOf<Int?>(null)

    /**
     * Pages the pager shows at least, whatever the layout says: the edit mode's drag raises it to offer the
     * extra empty page, without writing the layout; 0 = only the layout's pages.
     */
    var minPageCount by minPages
        internal set

    /** The current rows of the pages; null until the page area and the cells are measured. */
    val rows: Rows? get() = rowsOf(pageHeightPx, metrics)

    /** What [stored] looks like on screen now: repaired for [rows], or as it is before they are known. */
    fun view(stored: HomeLayout): HomeLayout = shownLayout(stored, pageHeightPx, metrics)

    /**
     * The owner's edit: [change] gets the layout as shown and its result is stored ([LayoutStore.edit]).
     * Returns what is shown afterwards.
     */
    fun edit(change: (HomeLayout) -> HomeLayout): HomeLayout {
        val r = rows
        store.edit(r, change)
        val now = store.layout.value
        return r?.let(now::repaired) ?: now
    }

    /**
     * Stops on a whole page of a layout with [count] pages: a scroll still running ends on the page nearest
     * to where it is, a page beyond the last becomes the last; then the transient extra page goes.
     */
    internal suspend fun settleOnLayoutPage(count: Int) {
        val target = pager.currentPage.coerceIn(0, (count - 1).coerceAtLeast(0))
        if (pager.isScrollInProgress || pager.currentPageOffsetFraction != 0f || pager.currentPage != target) {
            pager.scrollToPage(target)
        }
        minPageCount = 0
    }

    /** Adds the app at the first free cell from the current page on, and shows the page it landed on. */
    fun addApp(key: String) {
        val from = pager.currentPage
        val rows = metrics.rows
        var landed = from
        edit { l -> l.addApp(key, from, rows).also { landed = it.items.last().page } }
        showPage = landed
    }
}

private fun rowsOf(pageHeightPx: Int, metrics: GridMetrics): Rows? =
    if (pageHeightPx > 0 && metrics.cellWidthPx > 0f) metrics.rows else null

/** The one rule for what is shown: [stored] repaired for the measured rows, as it is before they are known. */
private fun shownLayout(stored: HomeLayout, pageHeightPx: Int, metrics: GridMetrics): HomeLayout =
    rowsOf(pageHeightPx, metrics)?.let(stored::repaired) ?: stored

/**
 * The home screen's pages for the stored [layout] (the store's state, read as it changes). The shown layout
 * is derived from it and the metrics (see [HomePages]); nothing here writes the layout.
 */
@Composable
fun rememberHomePages(
    layout: State<HomeLayout>,
    store: LayoutStore,
    dockShown: Boolean,
    statusTileCount: Int,
    pageResetTick: Int,
): HomePages {
    val scope = rememberCoroutineScope()
    val minPages = remember { mutableStateOf(0) }
    val heightPx = remember { mutableIntStateOf(0) }
    val metricsState = remember { mutableStateOf(GridMetrics(0f, 0f, 0f, { 0f }, { 0 }, { 0f })) }
    // The one derivation of the shown layout: stored layout and applied metrics, both read as snapshot state.
    val shownState = remember(layout) {
        derivedStateOf(structuralEqualityPolicy()) { shownLayout(layout.value, heightPx.intValue, metricsState.value) }
    }
    val pager = rememberPagerState { maxOf(shownState.value.pageCount, minPages.value) }
    val swipe = rememberPageSwipe(pager, scope)
    val pages = remember(pager, swipe, store, shownState) {
        HomePages(pager, swipe, store, minPages, heightPx, metricsState, shownState)
    }

    // Fixed tile heights: page 0's grid top follows from the tile count, no snapshot or page 0 needed.
    val statusBottomPx = with(LocalDensity.current) { statusRowHeight(statusTileCount).toPx() }
    val metrics = rememberGridMetrics(statusBottomPx, rememberBottomLimitPx(pages.pageHeightPx, dockShown))
    SideEffect { pages.metrics = metrics }
    val pageCount = pages.shown.pageCount
    // Fewer pages (the last one emptied): never stay beyond the last.
    LaunchedEffect(pageCount) { if (pager.currentPage > pageCount - 1) pager.scrollToPage(pageCount - 1) }
    // Home pressed with nothing open: back to page 0.
    LaunchedEffect(pageResetTick) { if (pageResetTick > 0) pager.animateScrollToPage(0) }
    LaunchedEffect(pages.showPage, pageCount) {
        val p = pages.showPage ?: return@LaunchedEffect
        if (p < pageCount) {
            pager.scrollToPage(p)
            pages.showPage = null
        }
    }
    return pages
}

/**
 * The pages between the status bar and the bottom of the screen (card, dock and prompt are drawn over their
 * lower part, outside this). Page 0 carries [statusTiles] at its top, which scroll away with it. The
 * pager's own gesture is off: the home screen's drag detector turns the pages, so that one detector alone
 * decides between sideways and up/down.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomePager(
    pages: HomePages,
    layout: HomeLayout,
    metrics: GridMetrics,
    appFor: (String) -> AppEntry?,
    icons: IconCache,
    tintIcons: Boolean,
    onLaunch: (AppEntry) -> Unit,
    statusTiles: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
    widget: @Composable (WidgetItem) -> Unit,
    onItemLongPress: ((GridItem) -> Unit)? = null,
    editLook: GridEditLook? = null,
    pageUnderlay: @Composable BoxScope.(page: Int) -> Unit = {},
) {
    HorizontalPager(
        state = pages.pager,
        modifier = modifier.fillMaxSize().onSizeChanged { pages.pageHeightPx = it.height },
        beyondViewportPageCount = 1,
        userScrollEnabled = false,
        key = { it },
    ) { page ->
        Box(Modifier.fillMaxSize()) {
            if (page == 0) statusTiles(Modifier.align(Alignment.TopStart))
            this.pageUnderlay(page)
            HomeGridPage(
                page, layout, metrics, appFor, icons, tintIcons, onLaunch, widget,
                onItemLongPress = onItemLongPress,
                editLook = editLook,
            )
        }
    }
}

/**
 * How the edit mode shows the items: [selectedId] with a 2 dp accent outline (a widget also with
 * [resizeHandles] on top), [hiddenId] (the item being dragged, drawn by the edit overlay) left out.
 */
class GridEditLook(
    val selectedId: Long?,
    val hiddenId: Long?,
    val resizeHandles: @Composable (WidgetItem) -> Unit,
)

internal val SelectedOutline = 2.dp

/**
 * The items of one page at their cells (see [GridItemBody]), a widget drawn by [widget]. A tap on an app
 * launches it. [onItemLongPress]
 * is the hook for the edit mode; null, a long press on an item does nothing: no launch on release, no
 * haptic, and never the home menu (the item takes the press). In the edit mode ([editLook] set) the edit
 * mode's gesture takes every touch on an item before it gets here.
 */
@Composable
fun HomeGridPage(
    page: Int,
    layout: HomeLayout,
    metrics: GridMetrics,
    appFor: (String) -> AppEntry?,
    icons: IconCache,
    tintIcons: Boolean,
    onLaunch: (AppEntry) -> Unit,
    widget: @Composable (WidgetItem) -> Unit,
    modifier: Modifier = Modifier,
    onItemLongPress: ((GridItem) -> Unit)? = null,
    editLook: GridEditLook? = null,
) {
    Box(modifier.fillMaxSize()) {
        for (item in layout.itemsOn(page)) {
            if (item.id == editLook?.hiddenId) continue
            key(item.id) {
                val x = metrics.xOf(item.col)
                val y = metrics.yOf(page, item.row)
                val app = (item as? AppItem)?.let { appFor(it.appKey) }
                GridItemBody(
                    item, metrics, app, icons, tintIcons,
                    selected = editLook != null && item.id == editLook.selectedId,
                    resizeHandles = editLook?.resizeHandles ?: {},
                    widget = widget,
                    modifier = Modifier
                        .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                        .itemPress(
                            // Never in the edit mode, even if a touch got here past its gesture.
                            onTap = { if (editLook == null && app != null) onLaunch(app) },
                            onLongPress = { if (editLook == null) onItemLongPress?.invoke(item) },
                        ),
                )
            }
        }
    }
}

/**
 * One item at its span's size (placed by [modifier]). An app: a filled 60 dp tile with its icon and name,
 * centred in its cell ([app] null while the app list loads: an empty tile). A widget: [widget] inside its
 * span, inset on every side (a widget's own view takes its touches first, see [WidgetCell]). [selected]: a 2 dp accent
 * outline around the tile's cell or the widget, and on a widget [resizeHandles] on top of it.
 */
@Composable
internal fun GridItemBody(
    item: GridItem,
    metrics: GridMetrics,
    app: AppEntry?,
    icons: IconCache,
    tintIcons: Boolean,
    selected: Boolean,
    resizeHandles: @Composable (WidgetItem) -> Unit,
    widget: @Composable (WidgetItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val size = with(density) {
        Modifier.size((item.spanX * metrics.cellWidthPx).toDp(), (item.spanY * metrics.cellHeightPx(item.page)).toDp())
    }
    val outline = if (selected) Modifier.border(SelectedOutline, Term.Ink, RectangleShape) else Modifier
    when (item) {
        is AppItem -> Box(modifier.then(size).then(outline), contentAlignment = Alignment.Center) {
            val fill = Term.Panel.copy(alpha = Term.TileAlpha)
            AppTile(app, icons, tintIcons, fill, Term.Ink, Modifier.fillMaxWidth().padding(horizontal = 4.dp))
        }
        is WidgetItem -> Box(modifier.then(size).padding(with(density) { metrics.insetPx.toDp() })) {
            widget(item)
            if (selected) {
                Box(Modifier.fillMaxSize().border(SelectedOutline, Term.Ink, RectangleShape))
                resizeHandles(item)
            }
        }
    }
}

/**
 * An item's press: the usual press indication, a tap, and a long press that always ends the gesture, so a
 * held finger never launches on release. Not `combinedClickable`: that one vibrates on every long click,
 * and here the long press does nothing until the edit mode's hook is set (the hook brings its own haptic).
 */
private fun Modifier.itemPress(onTap: () -> Unit, onLongPress: () -> Unit): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val latestTap by rememberUpdatedState(onTap)
    val latestLongPress by rememberUpdatedState(onLongPress)
    indication(interaction, LocalIndication.current).pointerInput(interaction) {
        detectTapGestures(
            onPress = { at ->
                val press = PressInteraction.Press(at)
                interaction.emit(press)
                val released = tryAwaitRelease()
                interaction.emit(if (released) PressInteraction.Release(press) else PressInteraction.Cancel(press))
            },
            onLongPress = { latestLongPress() },
            onTap = { latestTap() },
        )
    }
}

/**
 * The home screen's one drag detector, in the Main pass (so children that consume a gesture, like a lifted
 * dock tile, keep it). Waits until the finger has moved past the touch slop in any direction; the larger
 * component of that move fixes the axis for the whole gesture (a diagonal drag goes to whichever axis led
 * at that moment, the other component is ignored from then on). From then on every move is consumed, which
 * cancels taps and long presses underneath. A gesture whose moves a child consumes before the slop is left
 * alone; one a child takes over later ends in [onCancel]. A gesture that went down on a widget ([gate]) is
 * the widget's: its moves are only counted until the widget's frame hands it over ([WidgetTouchGate.isReleased],
 * a drag the widget did not claim); then the axis is chosen from the whole move since the down, as usual.
 * A widget that claims the drag (a list scrolling) has Compose consume its moves, which ends it here.
 * [onStart] gets the axis and the whole move since the down (its sign says which way the drag goes) before
 * anything is consumed; false declines the gesture: it is left alone, unconsumed, as if it had never started.
 */
internal suspend fun PointerInputScope.detectHomeDrags(
    gate: WidgetTouchGate?,
    onStart: (axis: DragAxis, total: Offset) -> Boolean,
    onDrag: (axis: DragAxis, change: PointerInputChange, delta: Offset) -> Unit,
    onEnd: (DragAxis) -> Unit,
    onCancel: (DragAxis) -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    // Read in the Main pass of the down: the widget's frame got the down in the Initial pass before.
    val downAt = down.uptimeMillis
    val onWidget = gate?.takeDown(downAt) == true
    val slop = viewConfiguration.touchSlop
    var total = Offset.Zero
    var axis: DragAxis? = null
    while (axis == null) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
        if (!change.pressed || change.isConsumed) return@awaitEachGesture
        total += change.positionChange()
        if (onWidget && gate?.isReleased(downAt) != true) continue
        val a = dragAxis(total.x, total.y, slop) ?: continue
        // Declined (the news list's up/down): nothing consumed, the child keeps the gesture.
        if (!onStart(a, total)) return@awaitEachGesture
        axis = a
        change.consume()
        val distance = total.getDistance()
        onDrag(a, change, total * ((distance - slop) / distance)) // the part past the slop
    }
    val a = axis ?: return@awaitEachGesture
    try {
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
            if (change == null || change.isConsumed) {
                onCancel(a)
                return@awaitEachGesture
            }
            if (!change.pressed) {
                change.consume()
                onEnd(a)
                return@awaitEachGesture
            }
            val delta = change.positionChange()
            change.consume()
            onDrag(a, change, delta)
        }
    } catch (e: CancellationException) {
        onCancel(a)
        throw e
    }
}

/**
 * Turns the pages by hand from [detectHomeDrags] (the pager's own gesture is off): the page follows the
 * finger, and on release settles by settlePage (a fling, 12 % of the width, or a quick flick of 6 %).
 */
class PageSwipe internal constructor(
    private val pager: PagerState,
    private val scope: CoroutineScope,
    private val flingPx: Float,
    private val now: () -> Long = SystemClock::uptimeMillis,
) {
    private val tracker = VelocityTracker()
    // Where and when the pull began (page + fraction; the first move's uptime), for settlePage's rules.
    private var startPosition = 0f
    private var startMs = -1L
    // Where the pager stood after the first applied move: rule 3's speed leaves that move out (after a widget
    // hands a drag over, it carries everything since the down at once).
    private var flickFrom = 0f

    fun start() {
        tracker.resetTracking()
        startPosition = pager.currentPage + pager.currentPageOffsetFraction
        startMs = -1L
        // Stops a snap still running, so it does not fight the finger.
        scope.launch(start = CoroutineStart.UNDISPATCHED) { pager.stopScroll() }
    }

    fun drag(change: PointerInputChange, dx: Float) {
        val first = startMs < 0L
        if (first) startMs = change.uptimeMillis
        tracker.addPosition(change.uptimeMillis, change.position)
        pager.dispatchRawDelta(-dx)
        // From the move itself: the pager's own position follows only at its next layout pass.
        if (first) {
            val stride = (pager.layoutInfo.pageSize + pager.layoutInfo.pageSpacing).toFloat()
            flickFrom = if (stride > 0f) startPosition - dx / stride else startPosition
        }
    }

    fun end(fling: Boolean) {
        val velocity = if (fling) tracker.calculateVelocity().x else 0f
        val elapsed = if (startMs < 0L) 0L else now() - startMs
        val target = settlePage(
            pager.currentPage + pager.currentPageOffsetFraction, startPosition, velocity, flingPx, pager.pageCount,
            widthPx = pager.layoutInfo.viewportSize.width.toFloat(), elapsedMs = elapsed,
            flickFrom = if (startMs < 0L) startPosition else flickFrom,
        )
        scope.launch { pager.animateScrollToPage(target) }
    }
}

@Composable
internal fun rememberPageSwipe(pager: PagerState, scope: CoroutineScope): PageSwipe {
    val flingPx = with(LocalDensity.current) { PageFling.toPx() }
    return remember(pager, scope, flingPx) { PageSwipe(pager, scope, flingPx) }
}
