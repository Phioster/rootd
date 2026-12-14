package org.phioster.rootd.core

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt

enum class DragAxis { Horizontal, Vertical }

/**
 * The axis of a home-screen drag, from its total move ([dx], [dy]) since the finger went down: null while
 * that move is not past [touchSlop]; then the larger component wins, a tie goes to vertical.
 */
fun dragAxis(dx: Float, dy: Float, touchSlop: Float): DragAxis? {
    if (hypot(dx, dy) <= touchSlop) return null
    return if (abs(dx) > abs(dy)) DragAxis.Horizontal else DragAxis.Vertical
}

/**
 * Where a page swipe settles once released. The pager stands at [page] + [fraction] (fraction > 0 means
 * pulled towards the next page). [velocityX] is the finger's speed (negative = leftwards, towards the next
 * page): faster than [flingThreshold] it goes on to the next page in that direction, otherwise to the
 * nearest one. Always a page in 0 until [pageCount] (0 when there are none).
 */
fun settlePage(page: Int, fraction: Float, velocityX: Float, flingThreshold: Float, pageCount: Int): Int {
    val position = page + fraction
    val target = when {
        velocityX < -flingThreshold -> ceil(position).toInt()
        velocityX > flingThreshold -> floor(position).toInt()
        else -> position.roundToInt()
    }
    return target.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
}
