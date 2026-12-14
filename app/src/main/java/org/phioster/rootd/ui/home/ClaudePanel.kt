package org.phioster.rootd.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.phioster.rootd.core.ClaudeEntry
import org.phioster.rootd.core.ClaudeFix
import org.phioster.rootd.core.ClaudeListNote
import org.phioster.rootd.core.ClaudeProblem
import org.phioster.rootd.core.ClaudeTap
import org.phioster.rootd.core.claudeFix
import org.phioster.rootd.core.claudeListNote
import org.phioster.rootd.core.claudeRowTag
import org.phioster.rootd.core.claudeRowTap
import org.phioster.rootd.core.claudeShortList
import org.phioster.rootd.data.ClaudeState
import org.phioster.rootd.ui.term.TerminalButton
import org.phioster.rootd.ui.theme.Term

enum class ClaudePanelMode { LIST, ALL, NEW }

private val RowHeight = 48.dp
private val PanelGap = 8.dp

/**
 * The layer under the claude panel: dims the whole home screen and takes every touch outside the panel (a
 * tap closes it, anything else does nothing; nothing reaches the home content, the dock or the prompt under
 * it). [bottom] is the distance from the window's bottom edge to the dock's top (or the prompt's): the panel
 * sits [PanelGap] above it, as wide as the dock, and is never taller than the space up to the status bar.
 */
@Composable
internal fun ClaudePanelLayer(bottom: Dp, onClose: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    BackHandler { onClose() }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = DIM_ALPHA))
            .pointerInput(Unit) { detectTapGestures { onClose() } }
            .statusBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = PanelGap, bottom = bottom + PanelGap),
        contentAlignment = Alignment.BottomCenter,
        content = content,
    )
}

/**
 * The claude panel: header `> claude` / `close`, then in [ClaudePanelMode.LIST] the problem line (with the
 * one action RootD can take: [onFix]), the first rows of the ordered list and `[+ new project]` `[all N]`.
 * ALL and NEW show only the header for now. A tap on a row is decided by [claudeRowTap] and forwarded to
 * [onStart] (never for a row that is starting, nor while a row shows its actions); a long press swaps a
 * row's tag for `[terminal]` `[pin]`/`[unpin]` ([onTerminal], [onPin]), one row at a time, and any tap in
 * the panel puts the tag back. The panel takes every touch inside it.
 */
@Composable
fun ClaudePanel(
    state: ClaudeState,
    pins: List<String>,
    mode: ClaudePanelMode,
    onMode: (ClaudePanelMode) -> Unit,
    onStart: (ClaudeEntry, ClaudeTap) -> Unit,
    onTerminal: (ClaudeEntry) -> Unit,
    onPin: (ClaudeEntry) -> Unit,
    onFix: (ClaudeFix) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = if (mode == ClaudePanelMode.LIST) claudeShortList(state.entries, pins) else emptyList()
    var actionsKey by remember { mutableStateOf<String?>(null) }
    // A row that left the list (a refresh) takes its actions with it: no invisible state that eats taps.
    val shownActions = actionsKey?.takeIf { k -> rows.any { it.key == k } }
    LaunchedEffect(mode) { actionsKey = null }
    val nowSeconds = System.currentTimeMillis() / 1000

    Column(
        modifier
            .fillMaxWidth()
            .border(1.dp, Term.InkFaint, RectangleShape)
            .background(Term.Panel.copy(alpha = Term.TileAlpha), RectangleShape)
            // Every touch in the panel stays here; a tap on its free space puts a row's tag back.
            .pointerInput(Unit) { detectTapGestures { actionsKey = null } }
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Header(onClose)
        if (mode == ClaudePanelMode.LIST) {
            ListBody(
                state, pins, rows, shownActions, nowSeconds, onStart, onTerminal, onPin, onFix,
                setActions = { actionsKey = it }, onMode = onMode,
            )
        }
    }
}

@Composable
private fun ColumnScope.ListBody(
    state: ClaudeState,
    pins: List<String>,
    rows: List<ClaudeEntry>,
    shownActions: String?,
    nowSeconds: Long,
    onStart: (ClaudeEntry, ClaudeTap) -> Unit,
    onTerminal: (ClaudeEntry) -> Unit,
    onPin: (ClaudeEntry) -> Unit,
    onFix: (ClaudeFix) -> Unit,
    setActions: (String?) -> Unit,
    onMode: (ClaudePanelMode) -> Unit,
) {
    // Scrolls only if it ever outgrows the space above the dock (it fits on this phone).
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
        state.problem?.let { ProblemLine(it, onFix) }
        when (claudeListNote(rows.isNotEmpty(), state.loading, state.problem)) {
            ClaudeListNote.LOADING -> NoteLine("loading…")
            ClaudeListNote.EMPTY -> NoteLine("no sessions yet")
            ClaudeListNote.NONE -> Unit
        }
        rows.forEach { entry ->
            key(entry.key) {
                ClaudeRow(
                    entry = entry,
                    tag = claudeRowTag(entry, pins, state.starting, nowSeconds),
                    pinned = entry.key in pins,
                    showActions = shownActions == entry.key,
                    onTap = {
                        when (val tap = claudeRowTap(entry, state.starting, shownActions)) {
                            ClaudeTap.CLOSE_ACTIONS -> setActions(null)
                            ClaudeTap.IGNORE -> Unit
                            else -> onStart(entry, tap)
                        }
                    },
                    onLongPress = { setActions(entry.key) },
                    onTerminal = { setActions(null); onTerminal(entry) },
                    onPin = { onPin(entry) },
                )
            }
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TerminalButton("+ new project", { onMode(ClaudePanelMode.NEW) }, Modifier.heightIn(min = RowHeight))
        TerminalButton("all ${state.entries.size}", { onMode(ClaudePanelMode.ALL) }, Modifier.heightIn(min = RowHeight))
    }
}

@Composable
private fun Header(onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = RowHeight), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "> claude",
            color = Term.Ink,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Box(
            Modifier
                .heightIn(min = RowHeight)
                .pointerInput(Unit) { detectTapGestures { onClose() } }
                .padding(start = 16.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Text("close", color = Term.InkDim, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ProblemLine(problem: ClaudeProblem, onFix: (ClaudeFix) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = RowHeight), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "! ${problem.line}",
            color = Term.Danger,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        claudeFix(problem)?.let { fix ->
            TerminalButton(fix.label, { onFix(fix) }, Modifier.padding(start = 8.dp).heightIn(min = RowHeight))
        }
    }
}

@Composable
private fun NoteLine(text: String) {
    Box(Modifier.fillMaxWidth().heightIn(min = RowHeight), contentAlignment = Alignment.CenterStart) {
        Text(text, color = Term.InkDim, style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * `>` title … tag. Tap and long press come from one detector, so a long press never also fires the tap on
 * release; the callbacks are read at the moment they fire, so a row that moved under the finger (a refresh,
 * a pin) acts on its own entry. With [showActions] the tag gives way to `[terminal]` and `[pin]`/`[unpin]`.
 */
@Composable
private fun ClaudeRow(
    entry: ClaudeEntry,
    tag: String,
    pinned: Boolean,
    showActions: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onTerminal: () -> Unit,
    onPin: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val latestTap by rememberUpdatedState(onTap)
    val latestLongPress by rememberUpdatedState(onLongPress)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = RowHeight)
            .pointerInput(Unit) {
                detectTapGestures(
                    onLongPress = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        latestLongPress()
                    },
                    onTap = { latestTap() },
                )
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
            Row(Modifier.padding(start = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TerminalButton("terminal", onTerminal, Modifier.heightIn(min = RowHeight))
                TerminalButton(if (pinned) "unpin" else "pin", onPin, Modifier.heightIn(min = RowHeight))
            }
        } else {
            Text(
                tag,
                color = if (tag == "running") Term.Ink else Term.InkDim,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
}
