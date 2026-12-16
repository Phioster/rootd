package org.phioster.rootd.core

import org.json.JSONArray
import org.json.JSONObject

const val GRID_COLUMNS = 4

/**
 * Bounds a stored or imported item must meet ([decodeLayout]); no real layout comes near them. They keep every
 * sum of place and span far from Int overflow and every cell size within what the grid can measure.
 */
const val MAX_ITEM_PAGE = 100
const val MAX_ITEM_ROW = 1000
const val MAX_ITEM_SPAN_Y = 100

sealed interface GridItem {
    val id: Long
    val page: Int
    val col: Int
    val row: Int
    val spanX: Int
    val spanY: Int
}

data class AppItem(
    override val id: Long, override val page: Int, override val col: Int, override val row: Int,
    val appKey: String,
) : GridItem {
    override val spanX get() = 1
    override val spanY get() = 1
}

data class WidgetItem(
    override val id: Long, override val page: Int, override val col: Int, override val row: Int,
    override val spanX: Int, override val spanY: Int, val widgetId: Int, val provider: String,
) : GridItem

data class HomeLayout(val items: List<GridItem> = emptyList(), val nextId: Long = 1)

/** rows(page) = how many rows that page has right now; 0 or less means nothing fits on that page. */
typealias Rows = (page: Int) -> Int

/** Highest used page + 1, at least 1 (page 0 always exists). */
val HomeLayout.pageCount: Int get() = (items.maxOfOrNull { it.page } ?: 0) + 1

fun HomeLayout.itemsOn(page: Int): List<GridItem> = items.filter { it.page == page }

private fun GridItem.withPlace(page: Int, col: Int, row: Int): GridItem = when (this) {
    is AppItem -> copy(page = page, col = col, row = row)
    is WidgetItem -> copy(page = page, col = col, row = row)
}

private fun GridItem.withSpan(sx: Int, sy: Int): GridItem = when (this) {
    is AppItem -> this
    is WidgetItem -> copy(spanX = sx, spanY = sy)
}

/** Drops empty pages after page 0 and renumbers the later pages without gaps. */
internal fun HomeLayout.compact(): HomeLayout {
    val used = (items.map { it.page }.toSet() + 0).sorted()
    if (used == used.indices.toList()) return this
    val map = used.withIndex().associate { (i, p) -> p to i }
    return copy(items = items.map { it.withPlace(map.getValue(it.page), it.col, it.row) })
}

fun HomeLayout.isFree(
    page: Int, col: Int, row: Int, spanX: Int, spanY: Int, rows: Rows, ignoreId: Long? = null,
): Boolean {
    if (page < 0 || col < 0 || row < 0 || spanX < 1 || spanY < 1) return false
    // Written as differences: a sum of a huge place and span must not overflow into "fits".
    if (spanX > GRID_COLUMNS - col || spanY > rows(page) - row) return false
    return items.none {
        it.page == page && it.id != ignoreId &&
            col < it.col + it.spanX && it.col < col + spanX &&
            row < it.row + it.spanY && it.row < row + spanY
    }
}

/**
 * First free spot for a span: [fromPage] first, then later pages in order, each row by row. Returns
 * page == [pageCount] at (0,0) when nothing fits (the caller opens a new page).
 */
fun HomeLayout.firstFree(fromPage: Int, spanX: Int, spanY: Int, rows: Rows): Triple<Int, Int, Int> {
    val count = pageCount
    for (page in fromPage.coerceAtLeast(0) until count) {
        val r = rows(page)
        if (r <= 0) continue
        for (row in 0..(r - spanY)) {
            for (col in 0..(GRID_COLUMNS - spanX)) {
                if (isFree(page, col, row, spanX, spanY, rows)) return Triple(page, col, row)
            }
        }
    }
    return Triple(count, 0, 0)
}

private class Spot(val page: Int, val col: Int, val row: Int, val spanX: Int, val spanY: Int)

/** firstFree with the span clamped to what fits: spanX to the grid, spanY to the rows of a new page if it lands there. */
private fun HomeLayout.findSpot(fromPage: Int, spanX: Int, spanY: Int, rows: Rows): Spot {
    val sx = spanX.coerceIn(1, GRID_COLUMNS)
    val sy = spanY.coerceAtLeast(1)
    val (page, col, row) = firstFree(fromPage, sx, sy, rows)
    if (page < pageCount) return Spot(page, col, row, sx, sy)
    return Spot(page, 0, 0, sx, sy.coerceAtMost(rows(page).coerceAtLeast(1)))
}

fun HomeLayout.addApp(appKey: String, fromPage: Int, rows: Rows): HomeLayout {
    val (page, col, row) = firstFree(fromPage, 1, 1, rows)
    return copy(items = items + AppItem(nextId, page, col, row, appKey), nextId = nextId + 1)
}

/** The span is clamped (min 1) to what fits: spanX to [GRID_COLUMNS], spanY to the rows of a new page when it has to open one. */
fun HomeLayout.addWidget(
    widgetId: Int, provider: String, spanX: Int, spanY: Int, fromPage: Int, rows: Rows,
): HomeLayout {
    val s = findSpot(fromPage, spanX, spanY, rows)
    val item = WidgetItem(nextId, s.page, s.col, s.row, s.spanX, s.spanY, widgetId, provider)
    return copy(items = items + item, nextId = nextId + 1)
}

/**
 * [item] is the only item of the last page and that page is not page 0: moving it to a "new" page would
 * change nothing but the number. (Page 0 always stays, so its only item may go to a new page 1.)
 */
internal fun HomeLayout.isAloneOnLastLaterPage(item: GridItem): Boolean =
    item.page > 0 && item.page == pageCount - 1 && itemsOn(item.page).size == 1

fun HomeLayout.move(id: Long, page: Int, col: Int, row: Int, rows: Rows): HomeLayout? {
    val item = items.firstOrNull { it.id == id } ?: return null
    if (page < 0 || page > pageCount) return null
    if (page == pageCount && isAloneOnLastLaterPage(item)) return null
    if (!isFree(page, col, row, item.spanX, item.spanY, rows, ignoreId = id)) return null
    return copy(items = items.map { if (it.id == id) it.withPlace(page, col, row) else it }).compact()
}

fun HomeLayout.resize(id: Long, col: Int, row: Int, spanX: Int, spanY: Int, rows: Rows): HomeLayout? {
    val item = items.firstOrNull { it.id == id } as? WidgetItem ?: return null
    if (!isFree(item.page, col, row, spanX, spanY, rows, ignoreId = id)) return null
    return copy(items = items.map { if (it.id == id) item.copy(col = col, row = row, spanX = spanX, spanY = spanY) else it })
}

fun HomeLayout.remove(id: Long): HomeLayout = copy(items = items.filter { it.id != id }).compact()

fun HomeLayout.pruneApps(installedKeys: Set<String>): HomeLayout =
    copy(items = items.filter { it !is AppItem || it.appKey in installedKeys }).compact()

fun HomeLayout.prunePackages(removedPackage: String): HomeLayout = copy(items = items.filter {
    when (it) {
        is AppItem -> !it.appKey.startsWith("$removedPackage/")
        is WidgetItem -> !it.provider.startsWith("$removedPackage/")
    }
}).compact()

/**
 * The widget ids of the layout's widgets that are gone for good: the service has no info for the id
 * ([hasInfo] false) AND the provider's package is not installed ([isInstalled] false). A provider that is
 * only disabled or still loading keeps its cell (`widget unavailable` with `remove`).
 */
fun HomeLayout.uninstalledWidgetIds(hasInfo: (widgetId: Int) -> Boolean, isInstalled: (pkg: String) -> Boolean): Set<Int> =
    items.filterIsInstance<WidgetItem>()
        .filter { !hasInfo(it.widgetId) && !isInstalled(it.provider.substringBefore('/')) }
        .mapTo(HashSet()) { it.widgetId }

/** Drops the widgets with these [widgetIds] (and the pages they emptied). */
fun HomeLayout.pruneWidgets(widgetIds: Set<Int>): HomeLayout {
    if (widgetIds.isEmpty()) return this
    return copy(items = items.filter { it !is WidgetItem || it.widgetId !in widgetIds }).compact()
}

/**
 * Makes the layout consistent with the current rows, in two passes. A widget whose widget id an earlier one
 * already has is dropped first (one id, one view; the first in list order keeps it). Then every item that is
 * inside the grid and does not overlap an item kept before it stays exactly where it is; only after that
 * do the misfits (out of the grid, or overlapping) move, in list order, to the first free spot (their own
 * page first; span clamped like in [addWidget]). So an item that fits never moves to make room for one that
 * does not. Every item keeps its id and its place in the list. Terminates for any rows; where no page has
 * any row, a misfit stays where it is.
 */
fun HomeLayout.repaired(rows: Rows): HomeLayout {
    val widgetIds = HashSet<Int>()
    val unique = items.filter { it !is WidgetItem || widgetIds.add(it.widgetId) }
    var placed = HomeLayout(emptyList(), nextId)
    val fits = BooleanArray(unique.size)
    for ((i, item) in unique.withIndex()) {
        if (isFreeIn(placed, item, rows)) {
            fits[i] = true
            placed = placed.copy(items = placed.items + item)
        }
    }
    val result = unique.toMutableList()
    for ((i, item) in unique.withIndex()) {
        if (fits[i]) continue
        val s = placed.findSpot(item.page, item.spanX, item.spanY, rows)
        val next = if (s.page >= placed.pageCount && rows(s.page) <= 0) item
        else item.withSpan(s.spanX, s.spanY).withPlace(s.page, s.col, s.row)
        result[i] = next
        placed = placed.copy(items = placed.items + next)
    }
    val maxId = items.maxOfOrNull { it.id } ?: 0
    return HomeLayout(result, maxOf(nextId, maxId + 1)).compact()
}

/**
 * The stored layout after one of the owner's edits ([change]) made on what the home screen shows: the layout
 * [repaired] for [rows] (null while the rows are not known: the stored layout as it is). A change that
 * changes nothing there keeps the stored layout untouched, so only a real edit writes a repair.
 */
fun HomeLayout.edited(rows: Rows?, change: (HomeLayout) -> HomeLayout): HomeLayout {
    val shown = if (rows != null) repaired(rows) else this
    val next = change(shown)
    return if (next == shown) this else next
}

private fun isFreeIn(layout: HomeLayout, item: GridItem, rows: Rows): Boolean =
    layout.isFree(item.page, item.col, item.row, item.spanX, item.spanY, rows)

fun encodeLayout(l: HomeLayout): String = JSONObject().apply {
    put("nextId", l.nextId)
    put("items", JSONArray().also { arr ->
        for (it in l.items) arr.put(JSONObject().apply {
            put("id", it.id); put("page", it.page); put("col", it.col); put("row", it.row)
            when (it) {
                is AppItem -> { put("type", "app"); put("app", it.appKey) }
                is WidgetItem -> {
                    put("type", "widget"); put("sx", it.spanX); put("sy", it.spanY)
                    put("wid", it.widgetId); put("provider", it.provider)
                }
            }
        })
    })
}.toString()

private fun JSONObject.long(name: String): Long? {
    val n = opt(name) as? Number ?: return null
    val d = n.toDouble()
    return if (d.isNaN() || d != Math.floor(d) || d < Long.MIN_VALUE.toDouble() || d >= Long.MAX_VALUE.toDouble()) null
    else n.toLong()
}

private fun JSONObject.int(name: String): Int? = long(name)?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()

private fun decodeItem(o: JSONObject): GridItem? {
    val id = o.long("id") ?: return null
    val page = o.int("page")?.takeIf { it in 0..MAX_ITEM_PAGE } ?: return null
    val col = o.int("col")?.takeIf { it in 0 until GRID_COLUMNS } ?: return null
    val row = o.int("row")?.takeIf { it in 0..MAX_ITEM_ROW } ?: return null
    return when (o.opt("type")) {
        "app" -> {
            val key = (o.opt("app") as? String)?.takeIf { it.isNotEmpty() } ?: return null
            AppItem(id, page, col, row, key)
        }
        "widget" -> {
            // col is below GRID_COLUMNS here: the difference cannot overflow.
            val sx = o.int("sx")?.takeIf { it >= 1 && it <= GRID_COLUMNS - col } ?: return null
            val sy = o.int("sy")?.takeIf { it in 1..MAX_ITEM_SPAN_Y } ?: return null
            val wid = o.int("wid") ?: return null
            val provider = (o.opt("provider") as? String)?.takeIf { it.isNotEmpty() } ?: return null
            WidgetItem(id, page, col, row, sx, sy, wid, provider)
        }
        else -> null
    }
}

/**
 * Whether [text] is a layout file at all: a JSON object (however broken its entries). A blank, truncated or
 * otherwise unparsable text is not; its file counts as unreadable ([decodeLayout] would make it an empty
 * layout, which must never be taken for the owner's real one).
 */
fun isLayoutDocument(text: String): Boolean =
    text.isNotBlank() && runCatching { JSONObject(text) }.isSuccess

/** Tolerant: broken entries are dropped, the rest kept. Overlaps are for [repaired] (decode does not know the rows). */
fun decodeLayout(text: String?): HomeLayout {
    if (text.isNullOrBlank()) return HomeLayout()
    val o = runCatching { JSONObject(text) }.getOrNull() ?: return HomeLayout()
    val arr = o.opt("items") as? JSONArray
    val seen = HashSet<Long>()
    val items = ArrayList<GridItem>()
    if (arr != null) for (i in 0 until arr.length()) {
        val item = runCatching { (arr.opt(i) as? JSONObject)?.let(::decodeItem) }.getOrNull() ?: continue
        if (seen.add(item.id)) items.add(item)
    }
    val stored = runCatching { o.long("nextId") }.getOrNull() ?: 1L
    val maxId = items.maxOfOrNull { it.id } ?: 0L
    return HomeLayout(items, maxOf(stored, maxId + 1, 1L)).compact()
}

fun spanFor(minDp: Int, cellDp: Int, insetDp: Int): Int {
    if (cellDp <= 0) return 1
    val need = minDp.toLong() + 2L * insetDp
    if (need <= cellDp) return 1
    return ((need + cellDp - 1) / cellDp).toInt()
}
