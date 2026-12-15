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

/** Page and news release speed (dp per second), one value for both (owner decision 2026-12-15). */
const val SWIPE_FLING_DP_PER_S = 400f

/** The share of the width a slow swipe must travel to go (owner decision 2026-12-15: a quarter is enough). */
const val SWIPE_GO_FRACTION = 0.25f

/** Whether a slow release that travelled [travel] widths in its direction goes on (pages and news alike). */
fun swipeGoes(travel: Float): Boolean = travel >= SWIPE_GO_FRACTION

/**
 * Where a page swipe settles once released. The pager stands at [position] (page + fraction; growing towards the
 * next page), the drag began at [startPosition]. [velocityX] is the finger's speed (negative = leftwards, towards
 * the next page): faster than [flingThreshold] it goes on to the page on that side of where it stands. Slower, a
 * travel of a quarter width ([swipeGoes]) in either direction goes to the page on that side; less snaps back to
 * where the drag began (a drag back towards the start therefore stays). Always a page in 0 until [pageCount].
 */
fun settlePage(position: Float, startPosition: Float, velocityX: Float, flingThreshold: Float, pageCount: Int): Int {
    val travel = position - startPosition
    val target = when {
        velocityX < -flingThreshold -> ceil(position).toInt()
        velocityX > flingThreshold -> floor(position).toInt()
        swipeGoes(travel) -> floor(position + (1f - SWIPE_GO_FRACTION)).toInt()
        swipeGoes(-travel) -> ceil(position - (1f - SWIPE_GO_FRACTION)).toInt()
        else -> startPosition.roundToInt()
    }
    return target.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
}
