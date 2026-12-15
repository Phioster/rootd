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
import org.phioster.rootd.core.TapSlop

/**
 * A tap target of the news page (rows, topics, the header): like `clickable` (pressed look, a click for
 * TalkBack), but a press counts only while the finger stays within the touch slop ([TapSlop]), as Android's
 * views decide. A short sideways flick over a row, which nobody else takes on the open page, so opens nothing.
 * Consumes nothing but the up of a real tap, so the list and the home screen's drags keep every move.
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
            awaitEachGesture {
                val down = awaitFirstDown()
                val slop = TapSlop(viewConfiguration.touchSlop)
                val press = PressInteraction.Press(down.position)
                interaction.tryEmit(press)
                var end: PressInteraction = PressInteraction.Cancel(press)
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    // Taken by a child or a parent's drag (the list scrolling): no tap.
                    if (change.isConsumed) break
                    if (!change.pressed) {
                        if (slop.isTap) {
                            change.consume()
                            end = PressInteraction.Release(press)
                            latest()
                        }
                        break
                    }
                    val moved = change.position - down.position
                    if (!slop.move(moved.x, moved.y)) break
                    // A parent (the list) consumes in its own pass after this one: checked here, as clickable does.
                    val late = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id }
                    if (late == null || late.isConsumed) break
                }
                interaction.tryEmit(end)
            }
        }
}
