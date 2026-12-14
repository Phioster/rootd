package org.phioster.rootd.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import kotlinx.coroutines.launch
import org.phioster.rootd.core.ClaudeCreatePress
import org.phioster.rootd.core.ClaudeNewStep
import org.phioster.rootd.core.ClaudePanelMode
import org.phioster.rootd.core.claudeAllList
import org.phioster.rootd.core.claudeCreatePress
import org.phioster.rootd.core.claudeNameProblem
import org.phioster.rootd.core.claudeHeaderAction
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

private val RowHeight = 48.dp
private val PanelGap = 8.dp
private const val DESCRIPTION_LINES = 4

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
 * A tap on a row is decided by [claudeRowTap] and forwarded to [onStart] (never for a row that is starting,
 * nor while a row shows its actions); a long press swaps a row's tag for `[terminal]` `[pin]`/`[unpin]`
 * ([onTerminal], [onPin]), one row at a time, and any tap in the panel puts the tag back. The panel takes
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
    val nowSeconds = System.currentTimeMillis() / 1000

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
                state, pins, rows, shownActions, nowSeconds, onStart, onTerminal, onPin,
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
        TerminalButton("+ new project", { onMode(ClaudePanelMode.NEW) }, Modifier.heightIn(min = RowHeight))
        TerminalButton("all ${state.entries.size}", { onMode(ClaudePanelMode.ALL) }, Modifier.heightIn(min = RowHeight))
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
    onPin: (ClaudeEntry) -> Unit,
    setActions: (String?) -> Unit,
) {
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

/** `> filter`: the keyboard opens only on a tap into it; its done key only closes the keyboard. */
@Composable
private fun FilterLine(query: String, onQuery: (String) -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    Row(
        Modifier.fillMaxWidth().height(RowHeight).padding(bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("> ", color = Term.Ink, style = MaterialTheme.typography.bodyLarge)
        BasicTextField(
            value = query,
            onValueChange = onQuery,
            modifier = Modifier.weight(1f).fillMaxHeight(),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Term.Ink),
            cursorBrush = SolidColor(Term.Ink),
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                capitalization = KeyboardCapitalization.None,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { keyboard?.hide(); focus.clearFocus() }),
            decorationBox = { inner ->
                // Fills the line's height, so a tap anywhere on it reaches the field.
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Placeholder("filter")
                    inner()
                }
            },
        )
    }
}

/**
 * `name`, `what is it about` (up to [DESCRIPTION_LINES] lines), `[create]` `[cancel]`. `[create]` is decided by
 * [claudeCreatePress]: a bad name ([claudeNameProblem]) only marks the name field with its line (no Termux
 * call); a good one closes the keyboard (so the prompt panel's message can be seen), shows `creating…` (a
 * second tap does nothing, both fields are read-only) and acts on the answer. Leaving the form drops the
 * wait, not the creation: the repository then reports the answer in the prompt panel.
 */
@Composable
private fun NewForm(
    onNewProject: suspend (String, String) -> ClaudeNewStep,
    onCreated: () -> Unit,
    onList: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var about by remember { mutableStateOf("") }
    // The line under the name field (`name needs letters or digits`, `name is too long`, `a folder with that
    // name exists`); a bad name also marks the field.
    var nameLine by remember { mutableStateOf<String?>(null) }
    var badName by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current

    fun create() {
        when (claudeCreatePress(name, creating)) {
            ClaudeCreatePress.IGNORE -> Unit
            ClaudeCreatePress.BAD_NAME -> { badName = true; nameLine = claudeNameProblem(name) }
            ClaudeCreatePress.RUN -> {
                creating = true
                keyboard?.hide()
                focus.clearFocus()
                scope.launch {
                    val step = try {
                        onNewProject(name, about)
                    } finally {
                        creating = false
                    }
                    when (step) {
                        ClaudeNewStep.OPEN_AND_CLOSE -> onCreated()
                        ClaudeNewStep.EXISTS -> { badName = false; nameLine = "a folder with that name exists" }
                        ClaudeNewStep.BAD_NAME -> { badName = true; nameLine = "name needs letters or digits" }
                        ClaudeNewStep.BACK_TO_LIST -> onList()
                        ClaudeNewStep.STAY -> Unit
                    }
                }
            }
        }
    }

    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FormField(
            value = name,
            onValueChange = { name = it; badName = false; nameLine = null },
            placeholder = "name",
            lines = 1,
            danger = badName,
            readOnly = creating,
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Next,
            ),
        )
        nameLine?.let { FormNote(it) }
        FormField(
            value = about,
            onValueChange = { about = it },
            placeholder = "what is it about",
            lines = DESCRIPTION_LINES,
            danger = false,
            readOnly = creating,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TerminalButton(if (creating) "creating…" else "create", { create() }, Modifier.heightIn(min = RowHeight))
            TerminalButton("cancel", onList, Modifier.heightIn(min = RowHeight))
        }
    }
}

/** A bordered field, the whole box being the field (a tap anywhere on it opens the keyboard). */
@Composable
private fun FormField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    lines: Int,
    danger: Boolean,
    readOnly: Boolean,
    keyboardOptions: KeyboardOptions,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        readOnly = readOnly,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = RowHeight)
            .border(1.dp, if (danger) Term.Danger else Term.InkFaint, RectangleShape),
        singleLine = lines == 1,
        maxLines = lines,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Term.Ink),
        cursorBrush = SolidColor(Term.Ink),
        keyboardOptions = keyboardOptions,
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxWidth().heightIn(min = RowHeight).padding(horizontal = 10.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) Placeholder(placeholder, if (danger) Term.Danger else null)
                inner()
            }
        },
    )
}

@Composable
private fun FormNote(text: String) {
    Text(text, color = Term.Danger, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun Placeholder(text: String, color: Color? = null) {
    Text(
        text,
        color = color ?: Term.Ink.copy(alpha = 0.35f),
        style = MaterialTheme.typography.bodyLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun Header(action: String, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = RowHeight), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "> claude",
            color = Term.Ink,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        val latestAction by rememberUpdatedState(onAction)
        Box(
            Modifier
                .heightIn(min = RowHeight)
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
 * release, and a press that moves past the touch slop (sideways too) is neither; the callbacks are read at the moment they fire, so a row that moved under the finger (a refresh,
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
            Row(Modifier.padding(start = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TerminalButton("terminal", onTerminal, Modifier.heightIn(min = RowHeight))
                TerminalButton(if (pinned) "unpin" else "pin", onPin, Modifier.heightIn(min = RowHeight))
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
