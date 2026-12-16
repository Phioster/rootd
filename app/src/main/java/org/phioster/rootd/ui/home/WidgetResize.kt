package org.phioster.rootd.ui.home

import android.appwidget.AppWidgetProviderInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.phioster.rootd.core.GRID_COLUMNS
import org.phioster.rootd.core.ResizeEdge
import org.phioster.rootd.core.WidgetItem
import org.phioster.rootd.core.awaitingRestore
import org.phioster.rootd.core.spanRange
import org.phioster.rootd.data.WidgetHost
import org.phioster.rootd.ui.theme.Term

private val HandleSize = 16.dp
internal val HandleTouch = 24.dp // from a handle's centre, each way

/**
 * How a widget may be resized: the axes its provider allows ([horizontal], [vertical]; only those get
 * handles) and the spans per axis (see [spanRange]).
 */
data class WidgetResizeSpec(val horizontal: Boolean, val vertical: Boolean, val xRange: IntRange, val yRange: IntRange)

/**
 * The resize limits of [info]'s widget on a grid of cells [cellWidthDp] wide and [cellHeightDp] high with
 * [insetDp] insets and [rows] rows;
 * null when it cannot be resized (or its provider is gone). The provider gives its sizes in px ([density]).
 */
internal fun widgetResizeSpec(
    info: AppWidgetProviderInfo?, density: Float, cellWidthDp: Int, cellHeightDp: Int, insetDp: Int, rows: Int,
): WidgetResizeSpec? {
    if (info == null || density <= 0f) return null
    val horizontal = info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0
    val vertical = info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0
    if (!horizontal && !vertical) return null
    fun dp(px: Int) = (px / density).roundToInt()
    return WidgetResizeSpec(
        horizontal,
        vertical,
        spanRange(dp(info.minResizeWidth), dp(info.minWidth), dp(info.maxResizeWidth), cellWidthDp, insetDp, GRID_COLUMNS),
        spanRange(dp(info.minResizeHeight), dp(info.minHeight), dp(info.maxResizeHeight), cellHeightDp, insetDp, rows),
    )
}

/** The resize limits of the selected widget [item] (null: none selected or not resizable), read off the main thread. */
@Composable
internal fun rememberResizeSpec(host: WidgetHost, item: WidgetItem?, metrics: GridMetrics): State<WidgetResizeSpec?> {
    val density = LocalDensity.current.density
    // A `tap to restore` cell has no widget behind it: no handles, and its negative id never reaches the service.
    val widgetId = item?.takeIf { !it.awaitingRestore }?.widgetId
    val rows = item?.let { metrics.rows(it.page) } ?: 0
    val cellWidthDp = (metrics.cellWidthPx / density).roundToInt()
    val cellHeightDp = item?.let { (metrics.cellHeightPx(it.page) / density).roundToInt() } ?: 0
    val insetDp = (metrics.insetPx / density).roundToInt()
    return produceState<WidgetResizeSpec?>(null, widgetId, rows, cellWidthDp, cellHeightDp, insetDp, density) {
        value = null
        if (widgetId == null || cellWidthDp <= 0 || cellHeightDp <= 0) return@produceState
        value = withContext(Dispatchers.IO) {
            widgetResizeSpec(host.info(widgetId), density, cellWidthDp, cellHeightDp, insetDp, rows)
        }
    }
}

/** A handle drag under way: the widget as it was at the down, the edge, the spans allowed on that axis. */
internal class Resize(val item: WidgetItem, val edge: ResizeEdge, val range: IntRange)

/** The resize handles' part of the edit mode's gestures: find a handle, preview, write on lift, clear on cancel. */
internal class ResizeHooks(
    val handleAt: (Offset) -> Resize?,
    val move: (Resize, Offset) -> Unit,
    val drop: (Resize) -> Unit,
    val cancel: () -> Unit,
)

/** The handles on a selected widget (inside its inset box): 16 dp accent squares on the middle of each edge [spec] allows. */
@Composable
internal fun ResizeHandles(spec: WidgetResizeSpec?) {
    if (spec == null) return
    val half = HandleSize / 2
    Box(Modifier.fillMaxSize()) {
        if (spec.horizontal) {
            Handle(Modifier.align(Alignment.CenterStart).offset(x = -half))
            Handle(Modifier.align(Alignment.CenterEnd).offset(x = half))
        }
        if (spec.vertical) {
            Handle(Modifier.align(Alignment.TopCenter).offset(y = -half))
            Handle(Modifier.align(Alignment.BottomCenter).offset(y = half))
        }
    }
}

@Composable
private fun Handle(modifier: Modifier) {
    Box(modifier.size(HandleSize).background(Term.Ink, RectangleShape))
}

/**
 * The handle of [item] under [position] (the pager's coordinates), within [touchPx] of its centre each
 * way; the nearest when two are in reach. Only the handles [spec] allows; null when none.
 */
internal fun resizeEdgeAt(position: Offset, item: WidgetItem, spec: WidgetResizeSpec, m: GridMetrics, touchPx: Float): ResizeEdge? {
    val left = m.xOf(item.col) + m.insetPx
    val right = m.xOf(item.col + item.spanX) - m.insetPx
    val top = m.yOf(item.page, item.row) + m.insetPx
    val bottom = m.yOf(item.page, item.row + item.spanY) - m.insetPx
    val midX = (left + right) / 2
    val midY = (top + bottom) / 2
    val handles = buildList {
        if (spec.horizontal) {
            add(ResizeEdge.Left to Offset(left, midY))
            add(ResizeEdge.Right to Offset(right, midY))
        }
        if (spec.vertical) {
            add(ResizeEdge.Top to Offset(midX, top))
            add(ResizeEdge.Bottom to Offset(midX, bottom))
        }
    }
    return handles
        .filter { (_, c) -> abs(position.x - c.x) <= touchPx && abs(position.y - c.y) <= touchPx }
        .minByOrNull { (_, c) -> (position - c).getDistance() }
        ?.first
}
