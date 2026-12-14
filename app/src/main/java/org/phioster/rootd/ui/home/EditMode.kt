package org.phioster.rootd.ui.home

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.phioster.rootd.core.AppEntry
import org.phioster.rootd.core.AppItem
import org.phioster.rootd.core.GRID_COLUMNS
import org.phioster.rootd.core.GridItem
import org.phioster.rootd.core.acceptsDrop
import org.phioster.rootd.core.HomeLayout
import org.phioster.rootd.core.WidgetItem
import org.phioster.rootd.core.canOpenPageWith
import org.phioster.rootd.core.cellAt
import org.phioster.rootd.core.dropCell
import org.phioster.rootd.core.edgeSide
import org.phioster.rootd.core.edgeTarget
import org.phioster.rootd.core.itemAt
import org.phioster.rootd.core.move
import org.phioster.rootd.core.pageCount
import org.phioster.rootd.core.ResizeEdge
import org.phioster.rootd.core.SpanRect
import org.phioster.rootd.core.resize
import org.phioster.rootd.core.resizedRect
import org.phioster.rootd.data.IconCache
import org.phioster.rootd.ui.theme.Term

private val EdgeDistance = 24.dp
private const val EDGE_HOLD_MS = 600L
private const val SPRING_BACK_MS = 150
private const val LINE_ALPHA = 0.18f
private const val TARGET_ALPHA = 0.30f
/** The dim over the home content behind the edit mode and the claude panel. */
internal const val DIM_ALPHA = 0.25f

/** Where a dragged item would land: its span at [col], [row] of [page]; [free] = the drop is accepted. */
data class DropTarget(val page: Int, val col: Int, val row: Int, val spanX: Int, val spanY: Int, val free: Boolean)

/**
 * The home grid's edit mode: whether it is on, the selected item, and the item being dragged. The drag's
 * geometry is in the pager's coordinates (the area the pages fill). Turned on by [enter] (a long press on an
 * item), off by [exit]; a drag still running when it goes off is dropped where it came from.
 */
@Stable
class EditState internal constructor() {
    var active by mutableStateOf(false)
        private set
    var selectedId by mutableStateOf<Long?>(null)
    var dragging by mutableStateOf(false)
        private set

    /** The dragged item as it was when lifted (its origin cell); null when nothing is dragged. */
    internal var dragItem by mutableStateOf<GridItem?>(null)
        private set

    /** Where the dragged item's top-left corner is drawn now. */
    internal var dragPos by mutableStateOf(Offset.Zero)
    internal var target by mutableStateOf<DropTarget?>(null)
    internal var fingerX by mutableFloatStateOf(0f)
    internal var widthPx by mutableFloatStateOf(0f)

    /** Released: springing back, or waiting for the moved layout to arrive; no new drag meanwhile. */
    internal var settling by mutableStateOf(false)
    internal var allowNewPage = false

    /** Set by the long press that entered the edit mode: the same gesture may go on as a drag. */
    internal var liftArmed = false
    internal var settleJob: Job? = null

    /** The composed layout when a move was written; the drag ends once a different one is composed. */
    internal var layoutAtDrop: HomeLayout? = null

    fun enter(id: Long) {
        active = true
        selectedId = id
        liftArmed = true
    }

    /** On with [id] (or nothing) selected, without a lift armed: back from the widget add flow. */
    fun select(id: Long?) {
        active = true
        selectedId = id
        liftArmed = false
    }

    fun exit() {
        active = false
        selectedId = null
        liftArmed = false
        endDrag()
    }

    internal fun startDrag(item: GridItem, pos: Offset, newPage: Boolean) {
        selectedId = item.id
        dragItem = item
        dragPos = pos
        allowNewPage = newPage
        dragging = true
    }

    internal fun endDrag() {
        val job = settleJob
        settleJob = null
        job?.cancel()
        dragging = false
        dragItem = null
        target = null
        settling = false
        layoutAtDrop = null
    }
}

@Composable
fun rememberEditState(): EditState = remember { EditState() }

/** How the pages show the items in the edit mode; null when it is off. */
fun EditState.look(resizeHandles: @Composable (WidgetItem) -> Unit = {}): GridEditLook? =
    if (active) GridEditLook(selectedId, dragItem?.id, resizeHandles) else null

/**
 * The edit mode's wiring; returns the modifier for the pager. When [open] goes false (done, Back, Home, the
 * drawer, the app stopped) the edit mode ends; when it goes on, the keyboard closes. Runs the drag (see
 * [editGestures]), the edge hold that turns the pages while a dragged item is held at a screen edge, and
 * the transient extra page: the pager is told to show one page more than the layout has
 * ([HomePages.minPageCount]) for as long as a drag may open a new page, without writing the layout.
 */
@Composable
internal fun rememberEditMode(
    edit: EditState,
    open: Boolean,
    pages: HomePages,
    layout: HomeLayout,
    resizeSpec: WidgetResizeSpec?,
): Modifier {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    LaunchedEffect(open) {
        if (!open) {
            edit.exit()
        } else {
            keyboard?.hide()
            focus.clearFocus()
        }
    }
    // A written move ends the drag only once the pages show it, so the item never flashes at its origin.
    // A selected item that is no longer shown (gone with an uninstalled app) is no longer selected.
    LaunchedEffect(layout) {
        val at = edit.layoutAtDrop
        if (at != null && at != layout) edit.endDrag()
        val id = edit.selectedId
        if (id != null && layout.items.none { it.id == id }) edit.selectedId = null
    }
    // The rows changed under a running drag or resize (the page area or the dock changed): its origin and
    // target were in the old grid, so it ends here; nothing is written, the item shows at its cell in the
    // fitted layout (layout as shown, [HomePages.shown]). The gesture still running then finds no drag.
    val rows0 = pages.metrics.rows(0)
    val rowsLater = pages.metrics.rows(1)
    LaunchedEffect(rows0, rowsLater) {
        if (edit.dragging || edit.target != null) edit.endDrag()
    }
    val scope = rememberCoroutineScope()
    val latestLayout by rememberUpdatedState(layout)
    val pageCount = layout.pageCount
    // The one place that ends a drag's paging, whichever way the drag ended (drop, spring back, pointer
    // cancel, exit): the pager stops on a whole page of the layout, then the transient extra page goes.
    LaunchedEffect(edit.dragging) {
        if (edit.dragging) {
            pages.minPageCount = if (edit.allowNewPage) pageCount + 1 else 0
        } else {
            scope.launch { pages.settleOnLayoutPage(latestLayout.pageCount) }
        }
    }
    val edgePx = with(LocalDensity.current) { EdgeDistance.toPx() }
    val handlePx = with(LocalDensity.current) { HandleTouch.toPx() }
    val latestSpec by rememberUpdatedState(resizeSpec)

    fun computeTarget(): DropTarget? {
        val item = edit.dragItem ?: return null
        val m = pages.metrics
        val page = pages.pager.targetPage
        val c = dropCell(
            edit.dragPos.x - m.marginPx, edit.dragPos.y - m.topPx(page), m.cellWidthPx, m.cellHeightPx(page),
            item.spanX, item.spanY, m.rows(page),
        ) ?: return null
        val free = latestLayout.acceptsDrop(item.id, page, c.col, c.row, m.rows)
        return DropTarget(page, c.col, c.row, item.spanX, item.spanY, free)
    }

    fun originOf(item: GridItem): Offset {
        val m = pages.metrics
        return Offset(m.xOf(item.col), m.yOf(item.page, item.row))
    }

    // Holding the dragged item at a screen edge: one page per hold, repeated while it stays there.
    val side by remember(edgePx) {
        derivedStateOf { if (edit.dragging && !edit.settling) edgeSide(edit.fingerX, edit.widthPx, edgePx) else 0 }
    }
    LaunchedEffect(side) {
        if (side == 0) return@LaunchedEffect
        while (true) {
            delay(EDGE_HOLD_MS)
            val count = latestLayout.pageCount
            val to = edgeTarget(side, pages.pager.currentPage, if (edit.allowNewPage) count else count - 1) ?: continue
            // Outside this effect: letting go mid-turn must not leave the pager between two pages.
            scope.launch { pages.pager.animateScrollToPage(to) }.join()
            edit.target = computeTarget()
        }
    }

    /** Back to where it came from (and its page), in 150 ms. */
    fun springBack() {
        val item = edit.dragItem ?: return
        if (edit.settling) return
        edit.settling = true
        edit.target = null
        val from = edit.dragPos
        val to = originOf(item)
        // Not a child of settleJob: endDrag() cancels that one, and a cancelled scroll would stop between pages.
        val scroll = if (pages.pager.currentPage != item.page || pages.pager.currentPageOffsetFraction != 0f) {
            scope.launch { pages.pager.animateScrollToPage(item.page, animationSpec = tween(SPRING_BACK_MS)) }
        } else null
        edit.settleJob = scope.launch {
            animate(0f, 1f, animationSpec = tween(SPRING_BACK_MS)) { f, _ -> edit.dragPos = lerp(from, to, f) }
            scroll?.join()
            edit.endDrag()
        }
    }

    /** The finger lifted: the move is written when the target accepts it, else the item springs back. */
    fun drop() {
        val item = edit.dragItem ?: return
        val t = edit.target
        val rows = pages.metrics.rows
        if (t != null && pages.shown.acceptsDrop(item.id, t.page, t.col, t.row, rows)) {
            val now = pages.edit { it.move(item.id, t.page, t.col, t.row, rows) ?: it }
            now.items.firstOrNull { it.id == item.id }?.let { pages.showPage = it.page }
            if (now == latestLayout) {
                edit.endDrag()
            } else {
                edit.settling = true
                edit.layoutAtDrop = latestLayout
            }
            return
        }
        springBack()
    }

    fun hitItem(position: Offset): GridItem? {
        val pager = pages.pager
        if (pager.currentPageOffsetFraction != 0f) return null
        val page = pager.currentPage
        val m = pages.metrics
        val c = cellAt(position.x - m.marginPx, position.y - m.topPx(page), m.cellWidthPx, m.cellHeightPx(page), m.rows(page))
            ?: return null
        return latestLayout.itemAt(page, c.col, c.row)
    }

    /** A handle of the selected widget under [position], on a page at rest; null when none. */
    fun handleAt(position: Offset): Resize? {
        val spec = latestSpec ?: return null
        val item = latestLayout.items.firstOrNull { it.id == edit.selectedId } as? WidgetItem ?: return null
        val pager = pages.pager
        if (pager.currentPageOffsetFraction != 0f || pager.currentPage != item.page) return null
        val edge = resizeEdgeAt(position, item, spec, pages.metrics, handlePx) ?: return null
        val range = if (edge == ResizeEdge.Left || edge == ResizeEdge.Right) spec.xRange else spec.yRange
        return Resize(item, edge, range)
    }

    /** The handle moved by [moved] px: the new span snapped to cells shows as the target (free or refused). */
    fun resizeTo(r: Resize, moved: Offset) {
        val m = pages.metrics
        val sideways = r.edge == ResizeEdge.Left || r.edge == ResizeEdge.Right
        val cell = if (sideways) m.cellWidthPx else m.cellHeightPx(r.item.page)
        if (cell <= 0f) return
        val along = if (sideways) moved.x else moved.y
        val start = SpanRect(r.item.col, r.item.row, r.item.spanX, r.item.spanY)
        val n = resizedRect(start, r.edge, (along / cell).roundToInt(), r.range, m.rows(r.item.page))
        edit.target = if (n == start) null else DropTarget(
            r.item.page, n.col, n.row, n.spanX, n.spanY,
            free = latestLayout.resize(r.item.id, n.col, n.row, n.spanX, n.spanY, m.rows) != null,
        )
    }

    /** Lifted: an accepted new span is written; a refused one (or none) changes nothing. */
    fun resizeDrop(r: Resize) {
        val t = edit.target
        edit.target = null
        if (t == null || !t.free) return
        val rows = pages.metrics.rows
        pages.edit { it.resize(r.item.id, t.col, t.row, t.spanX, t.spanY, rows) ?: it }
    }

    return Modifier.editGestures(
        edit, ::hitItem, ::computeTarget, ::originOf, ::drop, ::springBack,
        ResizeHooks(::handleAt, ::resizeTo, ::resizeDrop) { edit.target = null },
    ) { latestLayout }
}

/**
 * The edit mode's touch handling on the pager, in the Initial pass, so it sees every touch before the items
 * and the home screen's detectors. Outside the edit mode it only watches: when a long press on an item
 * enters the edit mode ([EditState.liftArmed]), the same gesture takes over from the next move. In the edit
 * mode a touch on an item is consumed from the down on (no launch, no home menu, no page swipe): released
 * without moving it selects that item; moved past the touch slop it lifts it, and the item follows the
 * finger 1:1. Only a real finger lift drops it ([drop]); a system cancel (a Home gesture, another window),
 * a lost pointer or a stopped detector puts it back at its origin ([springBack]). A touch on free space is
 * left alone (page swipe, tap to deselect, notification shade). A touch on a resize handle of the selected
 * widget ([ResizeHooks]) drags that edge instead: the new span previews as the target, a real lift writes it
 * when accepted, a cancel drops it.
 */
private fun Modifier.editGestures(
    edit: EditState,
    hitItem: (Offset) -> GridItem?,
    computeTarget: () -> DropTarget?,
    originOf: (GridItem) -> Offset,
    drop: () -> Unit,
    springBack: () -> Unit,
    resize: ResizeHooks,
    layout: () -> HomeLayout,
): Modifier = pointerInput(edit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        edit.widthPx = size.width.toFloat()
        val item: GridItem
        val tapSelects: Boolean
        if (edit.active) {
            if (!edit.settling && !edit.dragging) {
                val r = resize.handleAt(down.position)
                if (r != null) {
                    down.consume()
                    resizeGesture(down.id, down.position, r, resize)
                    return@awaitEachGesture
                }
            }
            item = hitItem(down.position) ?: return@awaitEachGesture
            down.consume()
            tapSelects = true
        } else {
            var lifted: GridItem? = null
            try {
                while (lifted == null) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes
                        .firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                    if (!change.pressed) return@awaitEachGesture
                    if (edit.active && edit.liftArmed) {
                        change.consume()
                        lifted = layout().items.firstOrNull { it.id == edit.selectedId } ?: return@awaitEachGesture
                    }
                }
            } finally {
                edit.liftArmed = false
            }
            item = lifted ?: return@awaitEachGesture
            tapSelects = false
        }
        val slop = viewConfiguration.touchSlop
        var dragging = false
        var done = false
        try {
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                // Compose's synthetic cancel event (onCancelPointerInput) arrives already consumed; a real lift
                // reaches this Initial-pass detector unconsumed. Only that tells them apart (a lift may share
                // its time with the last move, so the times do not). Read before consuming.
                val cancelled = !change.pressed && change.isConsumed
                change.consume()
                // Ended from outside (Home, Back, the app stopped): exit() already put everything back.
                if (!edit.active) {
                    done = true
                    break
                }
                if (cancelled) break // reverted in finally
                if (!change.pressed) {
                    if (dragging) drop() else if (tapSelects && !edit.settling) edit.selectedId = item.id
                    done = true
                    break
                }
                val moved = change.position - down.position
                if (!dragging && !edit.settling && moved.getDistance() > slop) {
                    dragging = true
                    edit.startDrag(item, originOf(item), layout().canOpenPageWith(item.id))
                }
                if (dragging) {
                    edit.dragPos = originOf(item) + moved
                    edit.fingerX = change.position.x
                    edit.target = computeTarget()
                }
            }
        } finally {
            // Cancelled, the pointer went away or this detector was stopped mid-drag: never committed, the
            // item goes back to where it came from.
            if (dragging && !done && edit.dragItem?.id == item.id) springBack()
        }
    }
}

/** One handle drag, from the down at [downPos] until a lift (writes) or a cancel (nothing changes). */
private suspend fun AwaitPointerEventScope.resizeGesture(pointer: PointerId, downPos: Offset, r: Resize, hooks: ResizeHooks) {
    var lifted = false
    try {
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == pointer } ?: break
            val cancelled = !change.pressed && change.isConsumed // see editGestures
            change.consume()
            if (cancelled) break
            if (!change.pressed) {
                lifted = true
                hooks.drop(r)
                break
            }
            hooks.move(r, change.position - downPos)
        }
    } finally {
        if (!lifted) hooks.cancel()
    }
}

/** Dims the wallpaper a little in the edit mode (black, 25 %), drawn under everything else. */
@Composable
internal fun BoxScope.EditDim(edit: EditState) {
    if (edit.active) Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = DIM_ALPHA)))
}

/**
 * Under a page's items in the edit mode: every cell of the grid as a 1×1 field (all column and row lines,
 * accent at 18 %, 1 dp), and the cells under a dragged item on this page, accent when the drop would be
 * accepted, red when not.
 */
@Composable
internal fun BoxScope.EditGridLines(page: Int, metrics: GridMetrics, target: DropTarget?) {
    val line = Term.Ink.copy(alpha = LINE_ALPHA)
    val fill = if (target?.free == false) Term.Danger.copy(alpha = TARGET_ALPHA) else Term.Ink.copy(alpha = TARGET_ALPHA)
    Canvas(Modifier.matchParentSize()) {
        val rows = metrics.rows(page)
        val cellW = metrics.cellWidthPx
        val cellH = metrics.cellHeightPx(page)
        if (rows <= 0 || cellW <= 0f || cellH <= 0f) return@Canvas
        val left = metrics.marginPx
        val top = metrics.topPx(page)
        if (target != null && target.page == page) {
            drawRect(
                fill,
                topLeft = Offset(metrics.xOf(target.col), metrics.yOf(page, target.row)),
                size = Size(target.spanX * cellW, target.spanY * cellH),
            )
        }
        val width = 1.dp.toPx()
        val right = left + GRID_COLUMNS * cellW
        val bottom = top + rows * cellH
        for (i in 0..GRID_COLUMNS) drawLine(line, Offset(left + i * cellW, top), Offset(left + i * cellW, bottom), width)
        for (j in 0..rows) drawLine(line, Offset(left, top + j * cellH), Offset(right, top + j * cellH), width)
    }
}

/**
 * The dragged item, above everything on the page, where the finger has it (same coordinates as the pager).
 * A widget is drawn by [widget], which moves its one view here from its cell (the cell is left out meanwhile).
 */
@Composable
internal fun EditDragOverlay(
    edit: EditState,
    metrics: GridMetrics,
    appFor: (String) -> AppEntry?,
    icons: IconCache,
    tintIcons: Boolean,
    widget: @Composable (WidgetItem) -> Unit,
) {
    val item = edit.dragItem ?: return
    GridItemBody(
        item, metrics, (item as? AppItem)?.let { appFor(it.appKey) }, icons, tintIcons,
        selected = true,
        resizeHandles = {},
        widget = widget,
        modifier = Modifier.offset { IntOffset(edit.dragPos.x.roundToInt(), edit.dragPos.y.roundToInt()) },
    )
}

/**
 * The edit mode's panel in exactly the place of dock and prompt ([bottomStackHeight]), so it never covers a
 * grid cell: with a dock ([dockShown]) a framed panel with the title `edit page N` ([page], from 1) over
 * the buttons; without one, only the prompt's 48 dp, so just the buttons. Buttons: `+ widget` (dimmed and
 * inert while [addWidgetEnabled] is false), `remove` (only with [canRemove]) and `done` (filled). Taps on
 * the panel itself go nowhere else.
 */
@Composable
fun EditPanel(
    onAddWidget: () -> Unit,
    onRemove: () -> Unit,
    onDone: () -> Unit,
    page: Int,
    canRemove: Boolean,
    dockShown: Boolean,
    modifier: Modifier = Modifier,
    addWidgetEnabled: Boolean = true,
) {
    val buttons = @Composable {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PanelButton("+ widget", addWidgetEnabled, filled = false, onAddWidget, Modifier.weight(1f))
            PanelButton("remove", canRemove, filled = false, onRemove, Modifier.weight(1f))
            PanelButton("done", true, filled = true, onDone, Modifier.weight(1f))
        }
    }
    val area = modifier
        .fillMaxWidth()
        .height(bottomStackHeight(dockShown))
        .pointerInput(Unit) { detectTapGestures { } }
    if (!dockShown) {
        Box(area) { buttons() }
        return
    }
    Column(
        area
            .border(1.dp, Term.InkFaint, RectangleShape)
            .background(Term.Panel.copy(alpha = Term.TileAlpha), RectangleShape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text("edit page $page", color = Term.InkDim, style = MaterialTheme.typography.bodySmall, maxLines = 1)
        buttons()
    }
}

@Composable
private fun PanelButton(label: String, enabled: Boolean, filled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val ink = if (enabled) Term.Ink else Term.InkFaint
    Box(
        modifier
            .height(48.dp)
            .border(1.dp, ink, RectangleShape)
            .background(if (filled) ink else Color.Transparent, RectangleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (filled) Term.Background else ink,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
