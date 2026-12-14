package org.phioster.rootd.core

/** A widget's size in cells: [x] columns, [y] rows. */
data class CellSpan(val x: Int, val y: Int)

/**
 * The size in cells a new widget gets: per axis the provider's target cells when it sets them (> 0), else
 * what its minimum size in dp needs ([spanFor] with [cellDp] and [insetDp]); then at most [GRID_COLUMNS]
 * columns and [rows] rows (the page it is added on), never below 1.
 */
fun defaultSpan(
    minWidthDp: Int, minHeightDp: Int, targetCellWidth: Int, targetCellHeight: Int,
    cellDp: Int, insetDp: Int, rows: Int,
): CellSpan = defaultSpan(minWidthDp, minHeightDp, targetCellWidth, targetCellHeight, cellDp, cellDp, insetDp, rows)

/** [defaultSpan] for cells [cellWidthDp] wide and [cellHeightDp] high (columns from the one, rows from the other). */
fun defaultSpan(
    minWidthDp: Int, minHeightDp: Int, targetCellWidth: Int, targetCellHeight: Int,
    cellWidthDp: Int, cellHeightDp: Int, insetDp: Int, rows: Int,
): CellSpan {
    val x = if (targetCellWidth > 0) targetCellWidth else spanFor(minWidthDp, cellWidthDp, insetDp)
    val y = if (targetCellHeight > 0) targetCellHeight else spanFor(minHeightDp, cellHeightDp, insetDp)
    return CellSpan(x.coerceIn(1, GRID_COLUMNS), y.coerceIn(1, rows.coerceAtLeast(1)))
}

/**
 * The spans one axis of a widget may be resized to: from what its resize minimum needs ([minResizeDp], or
 * its minimum size [minDp] when that is 0) up to the largest span whose shown size (span less the inset on
 * both sides) is within [maxResizeDp] (0 = no maximum), all within 1..[limit] cells (the grid). Never
 * empty: a maximum below the minimum gives the minimum alone.
 */
fun spanRange(minResizeDp: Int, minDp: Int, maxResizeDp: Int, cellDp: Int, insetDp: Int, limit: Int): IntRange {
    val top = limit.coerceAtLeast(1)
    val low = spanFor(if (minResizeDp > 0) minResizeDp else minDp, cellDp, insetDp).coerceIn(1, top)
    val high = if (maxResizeDp > 0 && cellDp > 0) {
        ((maxResizeDp.toLong() + 2L * insetDp) / cellDp).toInt().coerceIn(low, top)
    } else top
    return low..high
}

/** The edge of a widget a resize handle sits on. */
enum class ResizeEdge { Left, Top, Right, Bottom }

/** Where a widget lies on its page, in cells. */
data class SpanRect(val col: Int, val row: Int, val spanX: Int, val spanY: Int)

/**
 * [start] with its [edge] moved by [deltaCells] (positive = right or down), the opposite edge fixed: the
 * left and top handles change the column or row together with the span. The new span stays within [range]
 * and inside the grid ([GRID_COLUMNS] columns, [rows] rows); the span it has now always stays reachable,
 * even outside [range]. Whether the cells are free is for [HomeLayout.resize].
 */
fun resizedRect(start: SpanRect, edge: ResizeEdge, deltaCells: Int, range: IntRange, rows: Int): SpanRect {
    if (deltaCells == 0) return start
    return when (edge) {
        ResizeEdge.Right -> start.copy(spanX = axisSpan(start.spanX, deltaCells, range, GRID_COLUMNS - start.col))
        ResizeEdge.Bottom -> start.copy(spanY = axisSpan(start.spanY, deltaCells, range, rows - start.row))
        ResizeEdge.Left -> {
            val end = start.col + start.spanX
            val span = axisSpan(start.spanX, -deltaCells, range, end)
            start.copy(col = end - span, spanX = span)
        }
        ResizeEdge.Top -> {
            val end = start.row + start.spanY
            val span = axisSpan(start.spanY, -deltaCells, range, end)
            start.copy(row = end - span, spanY = span)
        }
    }
}

/** [span] grown by [grow] (negative shrinks) within [range] and [room] cells, keeping [span] itself allowed. */
private fun axisSpan(span: Int, grow: Int, range: IntRange, room: Int): Int {
    val low = minOf(range.first, span).coerceAtLeast(1)
    val high = maxOf(minOf(range.last, room), span)
    return if (low > high) span else (span + grow).coerceIn(low, high)
}

/**
 * One widget a provider offers, as the picker lists it: [provider] is its component (`package/class`),
 * sizes in dp, target cells 0 when not set.
 */
data class WidgetChoice(
    val packageName: String,
    val appLabel: String,
    val label: String,
    val provider: String,
    val minWidthDp: Int,
    val minHeightDp: Int,
    val targetCellWidth: Int,
    val targetCellHeight: Int,
)

/** The widgets of one app in the picker: one row, opened to show [choices] unless the app has only [single]. */
data class WidgetSection(val packageName: String, val appLabel: String, val choices: List<WidgetChoice>) {
    val count: Int get() = choices.size

    /** The app's only widget: its row adds it directly, nothing to open. Null with two or more. */
    val single: WidgetChoice? get() = choices.singleOrNull()
}

/** `1 widget`, `3 widgets`: the dimmed count on an app's row. */
fun widgetCountLabel(n: Int): String = if (n == 1) "1 widget" else "$n widgets"

/** The open app ([open], its package) after a tap on [tapped]'s row: at most one is open; the open one closes. */
fun toggledSection(open: String?, tapped: String): String? = if (open == tapped) null else tapped

/** The picker's sections: one per app, ordered by app label (then package), each by widget label (case ignored). */
fun widgetSections(choices: List<WidgetChoice>): List<WidgetSection> =
    choices.groupBy { it.packageName }
        .map { (pkg, list) ->
            WidgetSection(pkg, list.first().appLabel, list.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label }))
        }
        .sortedWith(compareBy<WidgetSection, String>(String.CASE_INSENSITIVE_ORDER) { it.appLabel }.thenBy { it.packageName })
