package org.phioster.rootd.ui.news

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.phioster.rootd.core.TapSlop

/** Like `clickable` inside a scrolling list: the pressed look shows only after this, so a scroll start does not flash. */
private const val PRESS_LOOK_DELAY_MS = 100L

/**
 * A tap target of the news page (rows, topics, the header): like `clickable` (pressed look after 100 ms, a click
 * for TalkBack, the down consumed so no ancestor starts a long press on it), but a press counts only as a tap
 * ([TapSlop]) while the finger stays within the touch slop, also where it lifts, no second finger came down and
 * it was shorter than the long-press timeout, as Android's views decide. A short sideways flick over a row,
 * which nobody else takes on the open page, so opens nothing. The moves are left unconsumed, so the list and the
 * home screen's drags (which ignore a consumed down) keep them.
 */
@Composable
internal fun Modifier.newsTap(onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val latest by rememberUpdatedState(onClick)
    val indication = LocalIndication.current
    return this
        .semantics(mergeDescendants = true) {
            role = Role.Button
            onClick { latest(); true }
        }
        .indication(interaction, indication)
        .pointerInput(interaction) {
            coroutineScope {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val slop = TapSlop(viewConfiguration.touchSlop)
                    val longPressMs = viewConfiguration.longPressTimeoutMillis
                    val press = PressInteraction.Press(down.position)
                    var shown = false
                    val look: Job = launch {
                        delay(PRESS_LOOK_DELAY_MS)
                        shown = true
                        interaction.emit(press)
                    }
                    var tapped = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.any { it.id != down.id && it.pressed }) {
                                slop.secondFinger()
                                break
                            }
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            // Taken by a child or a parent's drag (the list scrolling): no tap.
                            if (change.isConsumed) break
                            val moved = change.position - down.position
                            if (!change.pressed) {
                                if (slop.up(moved.x, moved.y, change.uptimeMillis - down.uptimeMillis, longPressMs)) {
                                    change.consume()
                                    tapped = true
                                }
                                break
                            }
                            if (!slop.move(moved.x, moved.y)) break
                            // A parent (the list) consumes in its own pass after this one: checked here, as clickable does.
                            val late = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id }
                            if (late == null || late.isConsumed) break
                        }
                    } finally {
                        // Also when the gesture is cancelled (the node reset or left): a showing look never stays.
                        look.cancel()
                        if (!tapped && shown) interaction.tryEmit(PressInteraction.Cancel(press))
                    }
                    if (tapped) {
                        // A quick tap still shows its pressed look once.
                        if (!shown) interaction.tryEmit(press)
                        interaction.tryEmit(PressInteraction.Release(press))
                        latest()
                    }
                }
            }
        }
}
