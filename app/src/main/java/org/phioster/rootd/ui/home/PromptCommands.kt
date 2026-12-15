package org.phioster.rootd.ui.home

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import org.phioster.rootd.core.CallHit
import org.phioster.rootd.core.CommandId
import org.phioster.rootd.core.CommandPanel
import org.phioster.rootd.core.CommandStep
import org.phioster.rootd.core.PromptCommand
import org.phioster.rootd.core.commandHint
import org.phioster.rootd.core.commandRowTap
import org.phioster.rootd.core.commandRowsThatFit
import org.phioster.rootd.core.contactRowTap
import org.phioster.rootd.crash.triggerCrash
import org.phioster.rootd.ui.theme.Term

// The prompt's command mode (spec 7.17), moved out of PromptLine.kt: what Enter or a tap decided, and the rows. Changed
// since the move (Task 9): a command row's tap passes the typed input (`commandRowTap(spec, panel.input)`), and every
// row here is at least [CommandRowHeight] tall.

private const val CRASH_DELAY_MS = 150L

/** Command rows visible at once; the list scrolls vertically past them (spec 7.17). */
private const val COMMAND_ROWS_SHOWN = 6

/** Every row of the command mode (commands, contacts, `allow contacts`): a touch target of at least 48 dp (spec 7.13). */
private val CommandRowHeight = 48.dp

/**
 * Carries out what Enter or a tap decided in command mode (core/CommandPanel.kt). [finish] clears and closes the line,
 * [fill] writes a command into the field (keyboard open), [say] shows a `usage:` line over the rows.
 */
internal fun performCommand(
    command: PromptCommand,
    finish: () -> Unit,
    fill: (String) -> Unit,
    say: (String) -> Unit,
    onRun: (CommandId, String) -> Unit,
    onAskContacts: () -> Unit,
    onNeedContacts: () -> Unit,
    onDirectCall: (CallHit) -> Unit,
) {
    when (command) {
        // Android's question (or RootD's app page) comes up; the line stays, so the contacts show once allowed.
        PromptCommand.AskContacts -> onAskContacts()
        // Contacts still being read: nothing happens (no call, no line); the dim `loading contacts` row stays
        // until the list is there (owner's decision 2026-12-15).
        PromptCommand.WaitForContacts -> onNeedContacts()
        is PromptCommand.Call -> { onDirectCall(command.hit); finish() }
        is PromptCommand.Step -> when (val step = command.step) {
            is CommandStep.Run -> if (step.id == CommandId.CRASH || step.id == CommandId.CRASHLOOP) {
                finish()
                // Thrown a moment later, not now: the hide request must reach the keyboard before the process dies.
                val loop = step.id == CommandId.CRASHLOOP
                Handler(Looper.getMainLooper()).postDelayed({ triggerCrash(loop = loop) }, CRASH_DELAY_MS)
            } else {
                onRun(step.id, step.arg)
                finish()
            }
            is CommandStep.Fill -> fill(step.text)
            is CommandStep.Say -> say(step.line)
            CommandStep.Clear -> finish() // unknown text or a bare ":": the field clears, nothing else
        }
    }
}

/**
 * The command mode's rows (spec 7.17): the commands with their hint, at most [COMMAND_ROWS_SHOWN] visible and the
 * rest scrolled to vertically; behind `:call <name>` the matching contacts (their number's type on the right) or the
 * one row `allow contacts`. No row has a long press. [line], if set, stands over the rows (red with [lineIsError]).
 */
@Composable
internal fun CommandRows(
    panel: CommandPanel,
    line: String?,
    lineIsError: Boolean,
    morpheInstalled: Boolean,
    /** Room for the panel's rows between the status tiles and the field (px; NaN: not measured yet). Read here only. */
    listRoomPx: () -> Float,
    fill: androidx.compose.ui.graphics.Color,
    onCommand: (PromptCommand) -> Unit,
) {
    // One row's height: measured from a drawn row, seeded from HitRow's own make-up (a bodyLarge line and 6 dp above
    // and below, at least [CommandRowHeight]), so the first frame already has the right cap; kept while the rows switch
    // between commands and contacts.
    val density = LocalDensity.current
    val lineHeight = MaterialTheme.typography.bodyLarge.lineHeight
    val seedPx = with(density) {
        maxOf((if (lineHeight.isSp) lineHeight.toPx() else 24.dp.toPx()) + 12.dp.toPx(), CommandRowHeight.toPx()).roundToInt()
    }
    var rowPx by remember { mutableIntStateOf(0) }
    val measure = Modifier.onSizeChanged { if (it.height > 0) rowPx = it.height }
    val empty = when (panel) {
        is CommandPanel.Commands -> panel.input.hits.isEmpty()
        is CommandPanel.Calls -> panel.hits.isEmpty()
        CommandPanel.AllowContacts, is CommandPanel.LoadingContacts -> false
    }
    if (empty && line == null) return
    Column(Modifier.fillMaxWidth().background(fill, RectangleShape).padding(horizontal = 12.dp, vertical = 6.dp)) {
        if (line != null) {
            Text(
                line,
                color = if (lineIsError) Term.Danger else Term.Ink,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(vertical = 6.dp),
            )
        }
        when (panel) {
            is CommandPanel.Commands -> {
                // At most six rows, fewer when they would reach into the status tiles (the list scrolls past them).
                val row = if (rowPx > 0) rowPx else seedPx
                val room = listRoomPx().let { if (line != null) it - row else it }
                val fit = commandRowsThatFit(room, row.toFloat(), COMMAND_ROWS_SHOWN)
                val cap = with(density) { (row * fit).toDp() }
                // Back to the top whenever the first row changes (filtering, backspacing to ":"): the ▸ row is always seen.
                val listState = rememberLazyListState()
                val firstId = panel.input.hits.firstOrNull()?.id
                LaunchedEffect(firstId) { runCatching { listState.scrollToItem(0) } }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = cap), state = listState) {
                    itemsIndexed(panel.input.hits, key = { _, spec -> spec.id }) { i, spec ->
                        Box(measure) {
                            HitRow(
                                title = spec.title,
                                tag = commandHint(spec, morpheInstalled),
                                top = i == 0,
                                onClick = { onCommand(commandRowTap(spec, panel.input)) },
                                onLongClick = null,
                                minHeight = CommandRowHeight,
                            )
                        }
                    }
                }
            }
            is CommandPanel.Calls -> panel.hits.forEachIndexed { i, hit ->
                // Keyed by place and hit (contact keys may repeat): a list that changes under the finger is a new row.
                key(i, hit) {
                    Box(measure) {
                        HitRow(title = hit.title, tag = hit.tag, top = i == 0, onClick = { onCommand(contactRowTap(hit)) }, onLongClick = null,
                            minHeight = CommandRowHeight)
                    }
                }
            }
            CommandPanel.AllowContacts ->
                HitRow(title = "allow contacts", tag = "", top = true, onClick = { onCommand(PromptCommand.AskContacts) }, onLongClick = null,
                    minHeight = CommandRowHeight)
            // Dim and not clickable; Enter does nothing until the list is there.
            is CommandPanel.LoadingContacts -> Box(
                Modifier.fillMaxWidth().heightIn(min = CommandRowHeight),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    "  loading contacts",
                    color = Term.InkDim,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
            }
        }
    }
}
