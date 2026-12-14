package org.phioster.rootd.core

import kotlin.math.floor
import kotlin.math.roundToInt

/** A cell of the home grid: column and row, both from 0. */
data class Cell(val col: Int, val row: Int)

/**
 * The cell under a point ([x], [y] from the grid's top-left corner, in px) of a grid with square cells of
 * [cellPx] and [rows] rows; null outside the grid.
 */
fun cellAt(x: Float, y: Float, cellPx: Float, rows: Int): Cell? = cellAt(x, y, cellPx, cellPx, rows)

/** [cellAt] for cells [cellWidthPx] wide and [cellHeightPx] high. */
fun cellAt(x: Float, y: Float, cellWidthPx: Float, cellHeightPx: Float, rows: Int): Cell? {
    if (cellWidthPx <= 0f || cellHeightPx <= 0f || rows <= 0 || x < 0f || y < 0f) return null
    val col = floor(x / cellWidthPx).toInt()
    val row = floor(y / cellHeightPx).toInt()
    return if (col < GRID_COLUMNS && row < rows) Cell(col, row) else null
}

/**
 * Where a dragged item lands: its top-left corner ([x], [y] from the grid's top-left, in px) snaps to the
 * nearest cell, clamped so that the whole span stays inside the grid. Null when the span cannot fit at all.
 */
fun dropCell(x: Float, y: Float, cellPx: Float, spanX: Int, spanY: Int, rows: Int): Cell? =
    dropCell(x, y, cellPx, cellPx, spanX, spanY, rows)

/** [dropCell] for cells [cellWidthPx] wide and [cellHeightPx] high. */
fun dropCell(x: Float, y: Float, cellWidthPx: Float, cellHeightPx: Float, spanX: Int, spanY: Int, rows: Int): Cell? {
    if (cellWidthPx <= 0f || cellHeightPx <= 0f || spanX < 1 || spanY < 1 || spanX > GRID_COLUMNS || spanY > rows) {
        return null
    }
    val col = (x / cellWidthPx).roundToInt().coerceIn(0, GRID_COLUMNS - spanX)
    val row = (y / cellHeightPx).roundToInt().coerceIn(0, rows - spanY)
    return Cell(col, row)
}

/** The item covering a cell of a page, if any. */
fun HomeLayout.itemAt(page: Int, col: Int, row: Int): GridItem? = items.firstOrNull {
    it.page == page && col >= it.col && col < it.col + it.spanX && row >= it.row && row < it.row + it.spanY
}

/**
 * Whether dragging item [id] may open a new page (index [pageCount]): not when it is the only item on the
 * last page after page 0 (that [move] refuses, it would change nothing but the number), nor for an unknown
 * id. The only item on page 0 may: page 0 always stays, so it then is an empty page before the item's.
 */
fun HomeLayout.canOpenPageWith(id: Long): Boolean {
    val item = items.firstOrNull { it.id == id } ?: return false
    return !isAloneOnLastLaterPage(item)
}

/** -1 when [x] is within [edgePx] of the left edge, 1 within it of the right edge ([widthPx]), else 0. */
fun edgeSide(x: Float, widthPx: Float, edgePx: Float): Int = when {
    widthPx <= 0f -> 0
    x < edgePx -> -1
    x > widthPx - edgePx -> 1
    else -> 0
}

/** The page an edge hold on [side] switches to from [page]: its neighbour, within 0..[lastPage]; else null. */
fun edgeTarget(side: Int, page: Int, lastPage: Int): Int? {
    if (side == 0) return null
    val target = page + side
    return if (target in 0..lastPage) target else null
}

/** The items of [old] whose id is gone in [new] (moved or resized items keep their id). */
fun removedItems(old: HomeLayout, new: HomeLayout): List<GridItem> {
    val ids = new.items.mapTo(HashSet()) { it.id }
    return old.items.filter { it.id !in ids }
}

/**
 * Whether dropping item [id] with its top-left at [col], [row] of [page] is accepted: the page exists, or
 * is the one new page after the last where [canOpenPageWith] offers it, and the item's span is free there
 * (its own cells count as free). Exactly when [move] succeeds.
 */
fun HomeLayout.acceptsDrop(id: Long, page: Int, col: Int, row: Int, rows: Rows): Boolean {
    val item = items.firstOrNull { it.id == id } ?: return false
    if (page < 0 || page > pageCount) return false
    if (page == pageCount && !canOpenPageWith(id)) return false
    return isFree(page, col, row, item.spanX, item.spanY, rows, ignoreId = id)
}

/** A page's rows and how high each is, so that they fill its free height exactly. */
data class GridFill(val rows: Int, val cellHeight: Float)

/**
 * The rows of a page whose free height is [freeHeight] (under the status bar or the status tiles, down to
 * the dock or the prompt), for cells [cellWidth] wide: as many as are nearest to square
 * (round(height / width)), at least 1 once the height is 60 % of a cell; each then exactly height / rows
 * high, so nothing is left over at the top or the bottom. No room: 0 rows.
 */
fun gridFill(freeHeight: Float, cellWidth: Float): GridFill {
    if (cellWidth <= 0f || freeHeight < 0.6f * cellWidth) return GridFill(0, 0f)
    val rows = (freeHeight / cellWidth).roundToInt().coerceAtLeast(1)
    return GridFill(rows, freeHeight / rows)
}
