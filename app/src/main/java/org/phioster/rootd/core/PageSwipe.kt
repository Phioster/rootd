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

/** A slow release goes on after this share of the width (owner decision 2026-12-15 after his recording). */
const val SWIPE_GO_FRACTION = 0.12f

/** A quick flick goes on after this share of the width when the whole drag averaged more than the fling speed. */
const val SWIPE_FLICK_FRACTION = 0.06f

/**
 * Whether a release that travelled [travel] widths in its direction (net, since the drag began) goes on without
 * a release fling: at least [SWIPE_GO_FRACTION], or at least [SWIPE_FLICK_FRACTION] when the average speed after
 * the first applied move ([flickTravel] widths in [elapsedMs], width [widthPx]) beat [flingThreshold] (px per
 * second). The first move is left out of the speed: after a widget hands a drag over it carries everything since
 * the down at once. [flickTravel] defaults to [travel] (no lump). Pages and news alike.
 */
fun swipeGoes(travel: Float, widthPx: Float, elapsedMs: Long, flingThreshold: Float, flickTravel: Float = travel): Boolean {
    if (travel >= SWIPE_GO_FRACTION) return true
    if (travel < SWIPE_FLICK_FRACTION || elapsedMs <= 0L || widthPx <= 0f || flickTravel <= 0f) return false
    return flickTravel * widthPx * 1000f / elapsedMs > flingThreshold
}

/**
 * Where a page swipe settles once released. The pager stands at [position] (page + fraction; growing towards the
 * next page), the drag began at [startPosition] [elapsedMs] ago on a pager [widthPx] wide. [velocityX] is the
 * finger's release speed (negative = leftwards, towards the next page): faster than [flingThreshold] it goes on
 * to the page on that side of where it stands (also against the travel). Slower, [swipeGoes] on the net travel
 * decides: on to the next page that way from the start's page, else back to the start's page (a drag back
 * towards the start stays). Always a page in 0 until [pageCount].
 */
fun settlePage(
    position: Float, startPosition: Float, velocityX: Float, flingThreshold: Float, pageCount: Int,
    widthPx: Float, elapsedMs: Long,
    /** Where the pager stood after the first applied move ([elapsedMs] counts from it); default: no lump. */
    flickFrom: Float = startPosition,
): Int {
    val travel = position - startPosition
    val flick = position - flickFrom
    val anchor = startPosition.roundToInt()
    val target = when {
        velocityX < -flingThreshold -> ceil(position).toInt()
        velocityX > flingThreshold -> floor(position).toInt()
        swipeGoes(travel, widthPx, elapsedMs, flingThreshold, flick) -> maxOf(anchor + 1, position.roundToInt())
        swipeGoes(-travel, widthPx, elapsedMs, flingThreshold, -flick) -> minOf(anchor - 1, position.roundToInt())
        else -> anchor
    }
    return target.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
}
