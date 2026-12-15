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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.phioster.rootd.core.ClaudeEntry
import org.phioster.rootd.core.ClaudeFix
import org.phioster.rootd.core.ClaudeListNote
import org.phioster.rootd.core.ClaudeNewStep
import org.phioster.rootd.core.ClaudePanelMode
import org.phioster.rootd.core.ClaudeProblem
import org.phioster.rootd.core.ClaudeTap
import org.phioster.rootd.core.canStopClaude
import org.phioster.rootd.core.claudeAllList
import org.phioster.rootd.core.claudeFix
import org.phioster.rootd.core.claudeHeaderAction
import org.phioster.rootd.core.claudeListNote
import org.phioster.rootd.core.claudeRowTag
import org.phioster.rootd.core.claudeRowTap
import org.phioster.rootd.core.claudeShortList
import org.phioster.rootd.data.ClaudeState
import org.phioster.rootd.ui.term.TerminalButton
import org.phioster.rootd.ui.theme.Term

/** The height of every line of the claude panel (rows, buttons, fields): the 48 dp touch target. */
internal val ClaudeRowHeight = 48.dp
/** How often the time tags (`5m`, `2h`) move on while the panel is open. */
private const val TAG_TICK_MS = 60_000L
private val PanelGap = 8.dp

/**
 * The layer under the claude panel: dims the whole home screen and takes every touch outside the panel (a
 * tap closes it, anything else does nothing; nothing reaches the home content, the dock or the prompt under
 * it). [bottom] is the distance from the window's bottom edge to the dock's top (or the prompt's): the panel
 * sits [PanelGap] above it, or above the keyboard while that is higher (the dock and the prompt stay where
 * they are, under it), as wide as the dock, and is never taller than the space up to the status bar.
 * Back goes to [onBack] (the list first, see [org.phioster.rootd.core.claudeBackTarget]).
 */
@Composable
internal fun ClaudePanelLayer(bottom: Dp, onBack: () -> Unit, onClose: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    BackHandler { onBack() }
    val ime = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = DIM_ALPHA))
            .pointerInput(Unit) { detectTapGestures { onClose() } }
            .statusBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = PanelGap, bottom = maxOf(bottom, ime) + PanelGap),
        contentAlignment = Alignment.BottomCenter,
        content = content,
    )
}

/**
 * The claude panel: header `> claude` with `close` (LIST) or `back` (ALL, NEW: to the list, as Back), then
 * - [ClaudePanelMode.LIST]: the problem line (with the one action RootD can take: [onFix]), the first rows of
 *   the ordered list and `[+ new project]` `[all N]`;
 * - [ClaudePanelMode.ALL]: as tall as it may be, the whole ordered list (scrolling) and under it the filter
 *   line `> filter`;
 * - [ClaudePanelMode.NEW]: the fields `name` and `what is it about`, `[create]` `[cancel]`; `[create]` asks
 *   [onNewProject] and acts on its answer ([ClaudeNewStep]); a created project goes to [onCreated].
 * A tap on a row is decided by [claudeRowTap] and forwarded to [onStart] (never for a row that is starting or
 * stopping, nor while a row shows its actions); a long press swaps a row's tag for `[terminal]`, `[stop]` (only
 * where [canStopClaude]) and `[pin]`/`[unpin]` ([onTerminal], [onStop], [onPin]), one row at a time, and any tap in
 * the panel puts the tag back, as do `[pin]` and `[stop]` (the panel stays open; the row shows `stopping`).
 * A tap on a row never saved shows its actions right away. The panel takes
 * every touch inside it. The keyboard opens only on a tap into a field, and goes with the field (another
 * mode, the panel closing). Nothing typed is kept across a mode change or process death.
 */
@Composable
fun ClaudePanel(
    state: ClaudeState,
    pins: List<String>,
    mode: ClaudePanelMode,
    onMode: (ClaudePanelMode) -> Unit,
    onStart: (ClaudeEntry, ClaudeTap) -> Unit,
    onTerminal: (ClaudeEntry) -> Unit,
    onStop: (ClaudeEntry) -> Unit,
    onPin: (ClaudeEntry) -> Unit,
    onFix: (ClaudeFix) -> Unit,
    onNewProject: suspend (name: String, description: String) -> ClaudeNewStep,
    onCreated: () -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember(mode) { mutableStateOf("") }
    val rows = when (mode) {
        ClaudePanelMode.LIST -> claudeShortList(state.entries, pins)
        ClaudePanelMode.ALL -> claudeAllList(state.entries, pins, query)
        ClaudePanelMode.NEW -> emptyList()
    }
    var actionsKey by remember { mutableStateOf<String?>(null) }
    // A row that left the list (a refresh, the filter) takes its actions with it: no invisible state that
    // eats taps, neither now nor when the row comes back.
    val shownActions = actionsKey?.takeIf { k -> rows.any { it.key == k } }
    val actionsGone = actionsKey != null && shownActions == null
    LaunchedEffect(actionsGone) { if (actionsGone) actionsKey = null }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    LaunchedEffect(mode) {
        actionsKey = null
        keyboard?.hide()
        focus.clearFocus()
    }
    // Closed by an action, Back, Home or a stop: the keyboard goes too.
    DisposableEffect(Unit) { onDispose { keyboard?.hide() } }
    // The time tags move on while the panel is open; it is composed only then, so no ticker runs while closed.
    var nowSeconds by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(TAG_TICK_MS)
            nowSeconds = System.currentTimeMillis() / 1000
        }
    }

    Column(
        modifier
            .fillMaxWidth()
            .then(if (mode == ClaudePanelMode.ALL) Modifier.fillMaxHeight() else Modifier)
            .border(1.dp, Term.InkFaint, RectangleShape)
            .background(Term.Panel.copy(alpha = Term.TileAlpha), RectangleShape)
            // Every touch in the panel stays here; a tap on its free space puts a row's tag back.
            .pointerInput(Unit) { detectTapGestures { actionsKey = null } }
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Header(claudeHeaderAction(mode), if (mode == ClaudePanelMode.LIST) onClose else onBack)
        val rowList: @Composable () -> Unit = {
            Rows(
                state, pins, rows, shownActions, nowSeconds, onStart, onTerminal, onStop, onPin,
                setActions = { actionsKey = it },
            )
        }
        when (mode) {
            ClaudePanelMode.LIST -> ListBody(state, rows.isNotEmpty(), onFix, onMode, rowList)
            ClaudePanelMode.ALL -> AllBody(state, rows.isNotEmpty(), query, { query = it }, onFix, rowList)
            ClaudePanelMode.NEW -> NewForm(onNewProject, onCreated, onList = { onMode(ClaudePanelMode.LIST) })
        }
    }
}

@Composable
private fun ColumnScope.ListBody(
    state: ClaudeState,
    hasRows: Boolean,
    onFix: (ClaudeFix) -> Unit,
    onMode: (ClaudePanelMode) -> Unit,
    rows: @Composable () -> Unit,
) {
    // Scrolls only if it ever outgrows the space above the dock (it fits on this phone).
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
        state.problem?.let { ProblemLine(it, onFix) }
        ListNote(claudeListNote(hasRows, state.loading, state.problem))
        rows()
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TerminalButton("+ new project", { onMode(ClaudePanelMode.NEW) }, Modifier.heightIn(min = ClaudeRowHeight))
        TerminalButton("all ${state.entries.size}", { onMode(ClaudePanelMode.ALL) }, Modifier.heightIn(min = ClaudeRowHeight))
    }
}

/** The whole list over the filter line; the filter line sits at the panel's bottom, so right above the keyboard. */
@Composable
private fun ColumnScope.AllBody(
    state: ClaudeState,
    hasRows: Boolean,
    query: String,
    onQuery: (String) -> Unit,
    onFix: (ClaudeFix) -> Unit,
    rows: @Composable () -> Unit,
) {
    val scroll = rememberScrollState()
    LaunchedEffect(query) { scroll.scrollTo(0) }
    Column(Modifier.weight(1f).verticalScroll(scroll)) {
        state.problem?.let { ProblemLine(it, onFix) }
        if (query.isBlank()) ListNote(claudeListNote(hasRows, state.loading, state.problem))
        else if (!hasRows) NoteLine("no match")
        rows()
    }
    FilterLine(query, onQuery)
}

@Composable
private fun ListNote(note: ClaudeListNote) {
    when (note) {
        ClaudeListNote.LOADING -> NoteLine("loading…")
        ClaudeListNote.EMPTY -> NoteLine("no sessions yet")
        ClaudeListNote.NONE -> Unit
    }
}

@Composable
private fun Rows(
    state: ClaudeState,
    pins: List<String>,
    rows: List<ClaudeEntry>,
    shownActions: String?,
    nowSeconds: Long,
    onStart: (ClaudeEntry, ClaudeTap) -> Unit,
    onTerminal: (ClaudeEntry) -> Unit,
    onStop: (ClaudeEntry) -> Unit,
    onPin: (ClaudeEntry) -> Unit,
    setActions: (String?) -> Unit,
) {
    rows.forEach { entry ->
        key(entry.key) {
            ClaudeRow(
                entry = entry,
                tag = claudeRowTag(entry, pins, state.starting, nowSeconds, state.stopping),
                pinned = entry.key in pins,
                showActions = shownActions == entry.key,
                canStop = canStopClaude(entry, state.fresh, state.starting, state.stopping),
                onTap = {
                    when (val tap = claudeRowTap(entry, state.starting, shownActions, state.stopping)) {
                        ClaudeTap.CLOSE_ACTIONS -> setActions(null)
                        ClaudeTap.IGNORE -> Unit
                        // A row never saved can only go to the terminal: its actions at once, plus the message.
                        ClaudeTap.STAY_WITH_MESSAGE -> { setActions(entry.key); onStart(entry, tap) }
                        else -> onStart(entry, tap)
                    }
                },
                onLongPress = { setActions(entry.key) },
                onTerminal = { setActions(null); onTerminal(entry) },
                onStop = { setActions(null); onStop(entry) },
                onPin = { setActions(null); onPin(entry) },
            )
        }
    }
}

@Composable
private fun Header(action: String, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = ClaudeRowHeight), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "> claude",
            color = Term.Ink,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        val latestAction by rememberUpdatedState(onAction)
        Box(
            Modifier
                .heightIn(min = ClaudeRowHeight)
                .widthIn(min = ClaudeRowHeight) // `back` is shorter than a finger
                .pointerInput(Unit) { detectTapGestures { latestAction() } }
                .padding(start = 16.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Text(action, color = Term.InkDim, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ProblemLine(problem: ClaudeProblem, onFix: (ClaudeFix) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = ClaudeRowHeight), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "! ${problem.line}",
            color = Term.Danger,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        claudeFix(problem)?.let { fix ->
            TerminalButton(fix.label, { onFix(fix) }, Modifier.padding(start = 8.dp).heightIn(min = ClaudeRowHeight))
        }
    }
}

@Composable
private fun NoteLine(text: String) {
    Box(Modifier.fillMaxWidth().heightIn(min = ClaudeRowHeight), contentAlignment = Alignment.CenterStart) {
        Text(text, color = Term.InkDim, style = MaterialTheme.typography.bodyMedium)
    }
}

