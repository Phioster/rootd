package org.phioster.rootd.ui.drawer

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The longest settle (open, close, drop back): a full screen's way takes this long, less of it less. */
const val DRAWER_SETTLE_MS = 120

/**
 * Where the drawer is: one position for every way it moves (the swipe up on the home screen, the pull down
 * inside it, the settles after them, the chevron, Back, Home, a launch), so no two mechanisms fight.
 * [hidden] is 0 when it is fully open and 1 when it is fully closed (pushed down by its own height).
 * Read [hidden] and [offsetPx] only in layout or drawing blocks, so a frame of movement recomposes nothing.
 */
@Stable
class DrawerMotion internal constructor(private val scope: CoroutineScope) {
    var hidden by mutableFloatStateOf(1f)
        private set

    /** The drawer's height, which is the way from closed to open; set from the layout. */
    var heightPx by mutableFloatStateOf(0f)

    /** Where the last settle goes; null while a finger moves it or before the first settle. */
    var target: Boolean? = null
        private set

    private var job: Job? = null

    /** How far (px) the drawer is pushed down from fully open. */
    val offsetPx: Float get() = hidden * heightPx

    /** Whether any part of the drawer is on screen. */
    val shown: Boolean get() = hidden < 1f

    /** Moves the drawer by [dyPx] (down positive) with the finger, stopping any settle. */
    fun dragBy(dyPx: Float) {
        stop()
        if (heightPx <= 0f) return
        hidden = ((offsetPx + dyPx) / heightPx).coerceIn(0f, 1f)
    }

    /** Stops a running settle where it is, so a finger can take the drawer. */
    fun stop() {
        job?.cancel()
        job = null
        target = null
    }

    /**
     * Runs the drawer fully open or closed from where it is: a tween of at most [DRAWER_SETTLE_MS], in
     * proportion to the way left, decelerating, so it continues a release without a jump and never bounces.
     */
    fun settle(open: Boolean) {
        val to = if (open) 0f else 1f
        if (target == open && (job?.isActive == true || hidden == to)) return
        job?.cancel()
        target = open
        val ms = (DRAWER_SETTLE_MS * abs(hidden - to)).roundToInt()
        if (ms <= 0) {
            hidden = to
            job = null
            return
        }
        job = scope.launch {
            animate(hidden, to, animationSpec = tween(ms, easing = LinearOutSlowInEasing)) { v, _ -> hidden = v }
        }
    }
}

@Composable
fun rememberDrawerMotion(): DrawerMotion {
    val scope = rememberCoroutineScope()
    return remember(scope) { DrawerMotion(scope) }
}
