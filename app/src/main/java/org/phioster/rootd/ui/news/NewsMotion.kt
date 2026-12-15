package org.phioster.rootd.ui.news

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

/** The longest settle of the news layer: a full screen's way takes this long, less of it less. */
const val NEWS_SETTLE_MS = 160

/**
 * Where the news layer is (modelled on DrawerMotion): one position for the pull on the home screen, the pull
 * back on the layer, their settles, `:news`, Back and Home. [shown] is 0 when closed and 1 when fully open.
 * Read [shown] only in layout or drawing blocks or through derivedStateOf, so a frame of movement recomposes
 * nothing.
 */
@Stable
class NewsMotion internal constructor(private val scope: CoroutineScope) {
    var shown by mutableFloatStateOf(0f)
        private set

    /** Where the last settle goes; null while a finger moves it or before the first settle. */
    var target: Boolean? = null
        private set

    private var job: Job? = null

    /** Moves the layer by [dxPx] (rightwards positive, towards open) with the finger, stopping any settle. */
    fun dragBy(dxPx: Float, widthPx: Float) {
        stop()
        if (widthPx <= 0f) return
        shown = (shown + dxPx / widthPx).coerceIn(0f, 1f)
    }

    /** Stops a running settle where it is, so a finger can take the layer. */
    fun stop() {
        job?.cancel()
        job = null
        target = null
    }

    /** Runs the layer fully open or closed from where it is, decelerating, in proportion to the way left. */
    fun settle(open: Boolean) {
        val to = if (open) 1f else 0f
        if (target == open && (job?.isActive == true || shown == to)) return
        job?.cancel()
        target = open
        val ms = (NEWS_SETTLE_MS * abs(shown - to)).roundToInt()
        if (ms <= 0) {
            shown = to
            job = null
            return
        }
        job = scope.launch {
            animate(shown, to, animationSpec = tween(ms, easing = LinearOutSlowInEasing)) { v, _ -> shown = v }
        }
    }

    /** At once, without a settle (the page was switched off). */
    fun snapClosed() {
        stop()
        shown = 0f
        target = false
    }
}

@Composable
fun rememberNewsMotion(): NewsMotion {
    val scope = rememberCoroutineScope()
    return remember(scope) { NewsMotion(scope) }
}
