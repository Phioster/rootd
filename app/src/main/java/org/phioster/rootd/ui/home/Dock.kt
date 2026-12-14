package org.phioster.rootd.ui.home

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import org.phioster.rootd.core.AppEntry
import org.phioster.rootd.data.IconCache
import org.phioster.rootd.ui.term.AppIconImage
import org.phioster.rootd.ui.theme.Term

private val TileSize = 60.dp

/** The dock row's height (no `[from dock]` panel open), for the home grid's bottom limit. */
internal val DockRowHeight = TileSize
private val IconSize = 38.dp
private const val LIFT_SCALE = 1.12f
private const val SHIFT_MS = 120
private const val DROP_MS = 120

/**
 * One row of dock apps, one slot per dock entry, spread over the full width. A null slot (app list
 * still loading) is an empty tile, so the layout does not jump. No entries at all: nothing is drawn.
 *
 * A tap launches. A long press lifts the tile (haptic, a little larger). Let go without moving: a small
 * `[from dock]` panel shows under the row ([confirmKey], owned by the caller so a tap elsewhere closes it);
 * tapping that calls [onRemove], so no dialog is needed. Moved sideways while lifted: the tile follows
 * the finger, the others make room as it passes their centres, and letting go calls [onMove] with the
 * new place. A vertical swipe that starts on a tile before the long press is left to the home screen.
 */
@Composable
fun Dock(
    apps: List<AppEntry?>,
    icons: IconCache,
    tintIcons: Boolean,
    confirmKey: String?,
    onConfirmChange: (String?) -> Unit,
    onLaunch: (AppEntry) -> Unit,
    onRemove: (AppEntry) -> Unit,
    onMove: (key: String, to: Int) -> Unit,
    onPanelPositioned: (LayoutCoordinates) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (apps.isEmpty()) return
    val fill = Term.Surface.copy(alpha = Term.TileAlpha)
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val tilePx = with(LocalDensity.current) { TileSize.toPx() }

    // The order just dropped, shown until the new dock arrives from the settings (no frame in the old order).
    var dropped by remember { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(apps) { dropped = null }
    val shown = dropped
        ?.let { order -> order.map { k -> apps.firstOrNull { it?.key == k } } }
        ?.takeIf { list -> list.size == apps.size && list.all { it != null } }
        ?: apps

    var rowWidth by remember { mutableIntStateOf(0) }
    // SpaceBetween: the first tile on the left margin, the last on the right, the rest evenly between.
    val pitch = if (shown.size > 1) ((rowWidth - tilePx) / (shown.size - 1)).coerceAtLeast(0f) else 0f

    // The lifted tile (its app key), how far it is moved sideways (px), and its place once let go.
    var liftKey by remember { mutableStateOf<String?>(null) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var dropTo by remember { mutableStateOf<Int?>(null) }
    val latestShown by rememberUpdatedState(shown)
    val latestPitch by rememberUpdatedState(pitch)
    val latestConfirm by rememberUpdatedState(confirmKey)
    val from by remember { derivedStateOf { latestShown.indexOfFirst { it != null && it.key == liftKey } } }
    // Passing a neighbour's centre takes its place.
    val to by remember {
        derivedStateOf {
            val f = from
            when {
                f < 0 -> -1
                dropTo != null -> dropTo!!
                latestPitch <= 0f -> f
                else -> (f + (dragX / latestPitch).toInt()).coerceIn(0, latestShown.lastIndex)
            }
        }
    }

    fun drop(key: String) {
        val f = from
        val t = to
        if (f < 0) {
            liftKey = null
            dragX = 0f
            return
        }
        dropTo = t
        scope.launch {
            try {
                animate(dragX, (t - f) * latestPitch, animationSpec = tween(DROP_MS)) { v, _ -> dragX = v }
                if (t != f) {
                    val keys = latestShown.map { it?.key }
                    if (keys.all { it != null }) {
                        dropped = keys.filterNotNull().toMutableList().apply { remove(key); add(t, key) }
                    }
                    onMove(key, t)
                }
            } finally {
                liftKey = null
                dropTo = null
                dragX = 0f
            }
        }
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().onSizeChanged { rowWidth = it.width },
            // First and last tile sit on the margins; a single tile is centred.
            horizontalArrangement = if (shown.size > 1) Arrangement.SpaceBetween else Arrangement.Center,
        ) {
            shown.forEachIndexed { i, app ->
                key(app?.key ?: "slot $i") {
                    val lifted = app != null && app.key == liftKey
                    val f = from
                    val t = to
                    val shiftTarget = when {
                        f < 0 || lifted -> 0f
                        i in (f + 1)..t -> -pitch
                        i in t until f -> pitch
                        else -> 0f
                    }
                    // Snaps back with the drop, in the same frame as the new order: no tile jumps.
                    val shift by animateFloatAsState(
                        targetValue = shiftTarget,
                        animationSpec = if (liftKey != null) tween(SHIFT_MS) else snap(),
                        label = "dock shift",
                    )
                    // The touch target does not move; only what is drawn does, so finger moves stay exact.
                    var slot = Modifier.zIndex(if (lifted) 1f else 0f).size(TileSize)
                    if (app != null) {
                        val latestApp by rememberUpdatedState(app)
                        slot = slot.pointerInput(app.key) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                // Ours: the home screen's long press (menu) must not see it.
                                down.consume()
                                var cancelled = false
                                val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                    waitForUpOrCancellation().also { if (it == null) cancelled = true }
                                }
                                // Moved away or taken by the home screen's swipe (drawer, shade): not ours.
                                if (cancelled) return@awaitEachGesture
                                if (up != null) {
                                    up.consume()
                                    onConfirmChange(null)
                                    onLaunch(latestApp)
                                    return@awaitEachGesture
                                }
                                // A drop still settling: this long press does nothing.
                                if (liftKey != null) return@awaitEachGesture
                                val key = latestApp.key
                                val confirmAtLift = latestConfirm
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                liftKey = key
                                dragX = 0f
                                var dragging = false
                                var total = Offset.Zero
                                var released = false
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        // Consumed from the lift on: the home screen's swipe cannot start.
                                        val delta = change.positionChange()
                                        change.consume()
                                        if (!change.pressed) break
                                        total += delta
                                        if (!dragging && total.getDistance() > viewConfiguration.touchSlop) {
                                            dragging = true
                                            onConfirmChange(null)
                                        }
                                        if (dragging) {
                                            val f0 = from
                                            val p = latestPitch
                                            dragX = (dragX + delta.x).coerceIn(-f0 * p, (latestShown.lastIndex - f0) * p)
                                        }
                                    }
                                    released = true
                                } finally {
                                    if (!released) {
                                        liftKey = null
                                        dragX = 0f
                                    }
                                }
                                if (dragging) {
                                    drop(key)
                                } else {
                                    liftKey = null
                                    dragX = 0f
                                    onConfirmChange(if (confirmAtLift == key) null else key)
                                }
                            }
                        }
                    }
                    Box(slot) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    // Nothing lifted: no shift, even in the frame before the snapped value.
                                    translationX = if (lifted) dragX else if (liftKey != null) shift else 0f
                                    val scale = if (lifted) LIFT_SCALE else 1f
                                    scaleX = scale
                                    scaleY = scale
                                }
                                .background(fill, RectangleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (app != null) AppIconImage(app, icons, tintIcons, IconSize)
                        }
                    }
                }
            }
        }
        confirmKey?.let { k -> shown.firstOrNull { it?.key == k } }?.let { app ->
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .onGloballyPositioned(onPanelPositioned)
                    .background(fill, RectangleShape)
                    .clickable { onConfirmChange(null); onRemove(app) }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "> ${app.displayName} [from dock]",
                    color = Term.Ink,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Where the home root and the dock's panel are, for the gesture that closes the panel (not read by composition). */
internal class HomeGeometry {
    var root: LayoutCoordinates? = null
    var panel: LayoutCoordinates? = null

    fun panelContains(position: Offset): Boolean {
        val r = root ?: return false
        val p = panel ?: return false
        return r.isAttached && p.isAttached && r.localBoundingBoxOf(p).contains(position)
    }
}
