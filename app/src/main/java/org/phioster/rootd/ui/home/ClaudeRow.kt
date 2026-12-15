package org.phioster.rootd.ui.home

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.phioster.rootd.core.ClaudeEntry
import org.phioster.rootd.ui.term.TerminalButton
import org.phioster.rootd.ui.theme.Term

/**
 * `>` title … tag. Tap and long press come from one detector, so a long press never also fires the tap on
 * release, and a press that moves past the touch slop (sideways too) is neither; the callbacks are read at the moment they fire, so a row that moved under the finger (a refresh,
 * a pin) acts on its own entry. With [showActions] the tag gives way to `[terminal]`, `[stop]` (only with
 * [canStop]) and `[pin]`/`[unpin]`.
 */
@Composable
internal fun ClaudeRow(
    entry: ClaudeEntry,
    tag: String,
    pinned: Boolean,
    showActions: Boolean,
    canStop: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onTerminal: () -> Unit,
    onStop: () -> Unit,
    onPin: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val latestTap by rememberUpdatedState(onTap)
    val latestLongPress by rememberUpdatedState(onLongPress)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = ClaudeRowHeight)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    // true: lifted in place (a tap); false: moved past the touch slop, either way, or taken by
                    // something else (a button in the row, the list's scroll); null: held (a long press).
                    val tapped = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        var result: Boolean? = null
                        while (result == null) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                            result = when {
                                change == null || change.isConsumed -> false
                                !change.pressed -> { change.consume(); true }
                                (change.position - down.position).getDistance() > viewConfiguration.touchSlop -> false
                                else -> null
                            }
                        }
                        result ?: false
                    }
                    when (tapped) {
                        true -> latestTap()
                        false -> Unit
                        null -> {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            latestLongPress()
                            // The rest of this press belongs to the long press: its release is no tap anywhere.
                            do {
                                val event = awaitPointerEvent()
                                event.changes.forEach { if (it.id == down.id) it.consume() }
                            } while (event.changes.any { it.id == down.id && it.pressed })
                        }
                    }
                }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("> ", color = Term.InkDim, style = MaterialTheme.typography.bodyLarge)
        Text(
            entry.title.ifBlank { entry.dir.trimEnd('/').substringAfterLast('/') },
            color = Term.Ink,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (showActions) {
            // 8 dp before the first button and between the buttons, as in the app's other button rows; the
            // buttons keep their full width and the 48 dp height, the title takes what is left (one line, …).
            Row(Modifier.padding(start = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TerminalButton("terminal", onTerminal, Modifier.heightIn(min = ClaudeRowHeight))
                if (canStop) TerminalButton("stop", onStop, Modifier.heightIn(min = ClaudeRowHeight))
                TerminalButton(if (pinned) "unpin" else "pin", onPin, Modifier.heightIn(min = ClaudeRowHeight))
            }
        } else {
            Text(
                tag,
                color = if (tag == "running" || tag == "waiting") Term.Ink else Term.InkDim,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
}
