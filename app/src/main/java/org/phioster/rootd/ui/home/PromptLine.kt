package org.phioster.rootd.ui.home

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt
import org.phioster.rootd.core.AppEntry
import org.phioster.rootd.core.AppHit
import org.phioster.rootd.core.CallHit
import org.phioster.rootd.core.CommandId
import org.phioster.rootd.core.CommandPanel
import org.phioster.rootd.core.CommandStep
import org.phioster.rootd.core.Contact
import org.phioster.rootd.core.Hit
import org.phioster.rootd.core.PromptAction
import org.phioster.rootd.core.PromptCommand
import org.phioster.rootd.core.Published
import org.phioster.rootd.core.ShortcutHit
import org.phioster.rootd.core.Target
import org.phioster.rootd.core.TargetHit
import org.phioster.rootd.core.commandHint
import org.phioster.rootd.core.commandPanel
import org.phioster.rootd.core.commandRowTap
import org.phioster.rootd.core.commandSubmit
import org.phioster.rootd.core.enterTooSoon
import org.phioster.rootd.core.fillArmsEnterGuard
import org.phioster.rootd.core.promptHits
import org.phioster.rootd.core.resolveHits
import org.phioster.rootd.crash.triggerCrash
import org.phioster.rootd.ui.theme.Term

private const val MAX_SUGGESTIONS = 4
private const val CRASH_DELAY_MS = 150L

/** Command rows visible at once; the list scrolls vertically past them (spec 7.17). */
private const val COMMAND_ROWS_SHOWN = 6
/** How long a `usage:` line stays over the command rows (the field keeps its text). */
private const val USAGE_LINE_MS = 2000L
/** Enter on `:call <name>` while the contacts are still being read waits at most this long for them. */
private const val CONTACTS_WAIT_MS = 1000L
private val PanelHeight = 48.dp

/** The prompt panel's height (no hits shown), for the home grid's bottom limit. */
internal val PromptPanelHeight = PanelHeight

/**
 * The prompt: one filled panel (`>` and the field), hits in a filled panel above it. [message], if set,
 * is shown in the empty field instead of the placeholder (e.g. `app not found`), in [Term.Danger], or in the
 * ink with [messageIsError] false (`tile: mama`).
 *
 * Hits (spec 7.17) are apps mixed with [targets], [published] shortcuts and [contacts], each with its tag on the
 * right. A long press on a target or shortcut row leaves only that row with `[name] [tile]` under it (the hold
 * panel); it closes on an action done, a change of the query, Back, [active] false, a new [resetKey] and a stop.
 * `[name]` turns the line into `name> `: Enter calls [onName] (the caller says its line). `[tile]` calls [onTile].
 * [tiled] holds the ids of targets on a tile. [onFocus] fires when the field gains focus.
 *
 * A query starting with `:` shows the commands (spec 7.17, core/CommandPanel.kt) instead of hits, at most six rows
 * at a time. Enter and a tap go through `commandEnter` / `commandTap`: [onRun] runs a command and the line clears and
 * closes (`:crash` / `:crashloop` are thrown here a moment after the keyboard closed); a command that needs its
 * argument only fills the field (keyboard open, cursor at the end). Behind `:call ` with a name the rows are
 * contacts ([contacts], [contactsGranted]; else `allow contacts`, [onAskContacts]) and the chosen one goes to
 * [onDirectCall]. [morpheInstalled] picks `:yt`'s hint. The exact text `:spike` calls [onSpike] (0.5.0 spike).
 */
@Composable
fun PromptLine(
    apps: List<AppEntry>,
    onAction: (PromptAction) -> Unit,
    modifier: Modifier = Modifier,
    hidden: Set<String> = emptySet(),
    active: Boolean = true,
    resetKey: Int = 0,
    message: String? = null,
    messageIsError: Boolean = true,
    targets: List<Target> = emptyList(),
    published: List<Published> = emptyList(),
    contacts: List<Contact> = emptyList(),
    tiled: Set<String> = emptySet(),
    onFocus: () -> Unit = {},
    onName: (Target, String) -> String? = { _, _ -> null },
    onTile: (Target) -> String? = { null },
    onRun: (CommandId, String) -> Unit = { _, _ -> },
    morpheInstalled: Boolean = true,
    contactsGranted: Boolean = true,
    onAskContacts: () -> Unit = {},
    onDirectCall: (CallHit) -> Unit = {},
    onSpike: () -> Unit = {},
    contactsReady: Boolean = true,
    onNeedContacts: () -> Unit = {},
) {
    // The field's whole value (not only its text): a command that fills the field puts the cursor at the end.
    var queryValue by remember { mutableStateOf(TextFieldValue("")) }
    val query = queryValue.text
    var focused by remember { mutableStateOf(false) }
    // The hold panel: the long-pressed hit, and whether the line takes its new name.
    var held by remember { mutableStateOf<Hit?>(null) }
    var naming by remember { mutableStateOf(false) }
    var nameValue by remember { mutableStateOf(TextFieldValue("")) }
    val name = nameValue.text
    val hits = remember(query, apps, hidden, targets, published, contacts) {
        promptHits(query, apps, hidden, targets, published, contacts, MAX_SUGGESTIONS)
    }
    val commands = remember(query, contacts, contactsGranted, contactsReady) {
        commandPanel(query, contacts, contactsGranted, contactsReady)
    }
    // For the short wait of Enter on `:call <name>` while the contacts are read.
    val scope = rememberCoroutineScope()
    val latestContacts by rememberUpdatedState(contacts)
    val latestGranted by rememberUpdatedState(contactsGranted)
    val latestReady by rememberUpdatedState(contactsReady)
    val latestNeedContacts by rememberUpdatedState(onNeedContacts)
    var waitingForContacts by remember { mutableStateOf(false) }
    // `:call <name>` typed and no read done yet: the owner's own use starts the first read (also in the safe start).
    val loadingContacts = commands is CommandPanel.LoadingContacts
    LaunchedEffect(loadingContacts) { if (loadingContacts) latestNeedContacts() }
    // When a crash command was only written into the field: an Enter right after it is ignored (fast double Enter).
    var fillGuardAt by remember { mutableStateOf<Long?>(null) }
    // A `usage:` line said by Enter on a command: shown over the rows until the text changes or its time is up.
    var usageLine by remember { mutableStateOf<String?>(null) }
    var usageTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(usageTick) {
        if (usageTick > 0) {
            delay(USAGE_LINE_MS)
            usageLine = null
        }
    }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val field = remember { FocusRequester() }

    /** Leaves the hold panel (and name mode) without changing anything; the query stays. */
    fun closeHeld() {
        held = null
        naming = false
        nameValue = TextFieldValue("")
    }

    fun finish() {
        queryValue = TextFieldValue("")
        usageLine = null
        closeHeld()
        keyboard?.hide()
        focus.clearFocus()
    }

    fun act(action: PromptAction) {
        onAction(action)
        finish()
    }

    // Focus goes away when something covers the line (drawer) and the text goes when leaving the foreground.
    LaunchedEffect(active) {
        if (!active) {
            closeHeld()
            keyboard?.hide()
            focus.clearFocus()
        }
    }
    // A new [resetKey] (Home pressed while already home) empties the line and closes the keyboard.
    LaunchedEffect(resetKey) {
        if (resetKey != 0) finish()
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                queryValue = TextFieldValue("")
                usageLine = null
                closeHeld()
                keyboard?.hide()
                focus.clearFocus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // Only while the hold panel is open; otherwise Back is the home screen's as before.
    BackHandler(enabled = held != null) { closeHeld() }

    fun targetOf(hit: Hit): Target? = when (hit) {
        is TargetHit -> hit.target
        is ShortcutHit -> hit.shortcut.asTarget()
        else -> null
    }

    fun tap(hit: Hit) = act(if (hit is AppHit) PromptAction.Launch(hit.app) else PromptAction.Open(hit))

    /** What Enter or a tap decided in command mode (core/CommandPanel.kt). */
    fun perform(command: PromptCommand) {
        when (command) {
            PromptCommand.Spike -> { onSpike(); finish() }
            // Android's question (or RootD's app page) comes up; the line stays, so the contacts show once allowed.
            PromptCommand.AskContacts -> onAskContacts()
            // Decided again from the loaded list once the read is done (at most 1 s), exactly as the rows then show it:
            // the top contact is the one the panel puts first, else `no contact:`. A changed line meanwhile: nothing.
            PromptCommand.WaitForContacts -> if (!waitingForContacts) {
                waitingForContacts = true
                val typed = queryValue.text
                latestNeedContacts()
                scope.launch {
                    try {
                        withTimeoutOrNull(CONTACTS_WAIT_MS) { snapshotFlow { latestReady }.first { it } }
                        if (queryValue.text != typed || held != null) return@launch
                        val list = if (latestReady) latestContacts else emptyList()
                        commandPanel(typed, list, latestGranted, contactsReady = true)?.let { perform(commandSubmit(it)) }
                    } finally {
                        waitingForContacts = false
                    }
                }
            }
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
                // The command's name (and a space where an argument follows), the cursor after it, the keyboard open.
                is CommandStep.Fill -> {
                    fillGuardAt = if (fillArmsEnterGuard(step.text)) SystemClock.uptimeMillis() else null
                    queryValue = TextFieldValue(step.text, TextRange(step.text.length))
                    usageLine = null
                    runCatching { field.requestFocus() }
                    keyboard?.show()
                }
                is CommandStep.Say -> { usageLine = step.line; usageTick++ }
                CommandStep.Clear -> finish() // unknown text or a bare ":": the field clears, nothing else
            }
        }
    }

    fun submit() {
        if (enterTooSoon(fillGuardAt, SystemClock.uptimeMillis())) return
        val h = held
        if (h != null) {
            if (naming) {
                targetOf(h)?.let { onName(it, name) }
                finish()
            } else {
                tap(h) // the one row shown is the top hit
            }
            return
        }
        // Name mode never gets here (above), so a name starting with ':' is never run as a command.
        val command = commandPanel(queryValue.text, contacts, contactsGranted, contactsReady)
        if (command != null) perform(commandSubmit(command)) else act(resolveHits(query, hits))
    }

    val shownHeld = held
    // Command mode only while no hold panel is open.
    val shownCommands = if (shownHeld == null) commands else null
    val top: List<Hit> = when {
        shownHeld != null -> listOf(shownHeld)
        query.isBlank() || shownCommands != null -> emptyList()
        else -> hits
    }
    val fill = Term.Panel.copy(alpha = Term.TileAlpha)

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (top.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().background(fill, RectangleShape).padding(horizontal = 12.dp, vertical = 6.dp)) {
                // One composition per (place, hit): when the list changes under the finger (a shortcut load arrives
                // between down and up), the row at that place is a new one whose touch handler never saw the down,
                // so the press does nothing instead of acting on the hit that now sits there. The index keeps the key
                // unique (contact keys may repeat); at most four rows.
                top.forEachIndexed { i, hit ->
                    key(i, hit) {
                        val holdable = shownHeld == null && (hit is TargetHit || hit is ShortcutHit)
                        HitRow(
                            title = hit.title,
                            tag = hit.tag,
                            top = i == 0,
                            onClick = { tap(hit) },
                            onLongClick = if (holdable) ({ held = hit }) else null,
                        )
                    }
                }
                val heldTarget = shownHeld?.let { targetOf(it) }
                if (heldTarget != null && !naming) {
                    HitActions(
                        target = heldTarget,
                        tiled = heldTarget.id in tiled,
                        onName = {
                            naming = true
                            nameValue = TextFieldValue("")
                            runCatching { field.requestFocus() }
                            keyboard?.show()
                        },
                        onTile = {
                            onTile(heldTarget)
                            finish()
                        },
                    )
                }
            }
        } else if (shownCommands != null) {
            CommandRows(
                panel = shownCommands,
                usageLine = usageLine,
                morpheInstalled = morpheInstalled,
                fill = fill,
                onCommand = { perform(it) },
            )
        }
        Row(
            Modifier.fillMaxWidth().height(PanelHeight).background(fill, RectangleShape).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (naming) "name> " else "> ", color = Term.Ink, style = MaterialTheme.typography.bodyLarge)
            BasicTextField(
                value = if (naming) nameValue else queryValue,
                onValueChange = { v ->
                    if (naming) {
                        nameValue = v
                    } else {
                        val changed = v.text != queryValue.text
                        // Any change of the query closes the hold panel (and a usage line).
                        if (changed && held != null) closeHeld()
                        if (changed) usageLine = null
                        queryValue = v
                    }
                },
                modifier = Modifier.weight(1f).fillMaxHeight().focusRequester(field).onFocusChanged {
                    if (it.isFocused && !focused) onFocus()
                    focused = it.isFocused
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Term.Ink),
                cursorBrush = SolidColor(Term.Ink),
                keyboardOptions = KeyboardOptions(
                    autoCorrectEnabled = false,
                    capitalization = KeyboardCapitalization.None,
                    imeAction = ImeAction.Go,
                ),
                keyboardActions = KeyboardActions(onGo = { submit() }),
                decorationBox = { inner ->
                    // Fills the panel's height, so a tap anywhere on it reaches the field.
                    Box(contentAlignment = Alignment.CenterStart) {
                        val heldNow = held
                        if (naming && heldNow != null) {
                            // The current shown name as the placeholder of the new one.
                            if (name.isEmpty()) Text(
                                heldNow.title,
                                color = Term.Ink.copy(alpha = 0.35f),
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else if (query.isEmpty()) {
                            when {
                                // A short-lived message takes the placeholder's place, inside the panel.
                                message != null -> Text(
                                    message,
                                    color = if (messageIsError) Term.Danger else Term.Ink,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                !focused -> Text(
                                    "search or :command",
                                    color = Term.Ink.copy(alpha = 0.35f),
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        inner()
                    }
                },
            )
        }
    }
}

/**
 * The command mode's rows (spec 7.17): the commands with their hint, at most [COMMAND_ROWS_SHOWN] visible and the
 * rest scrolled to vertically; behind `:call <name>` the matching contacts (their number's type on the right) or the
 * one row `allow contacts`. No row has a long press. [usageLine], if set, stands over the rows in the warning colour.
 */
@Composable
private fun CommandRows(
    panel: CommandPanel,
    usageLine: String?,
    morpheInstalled: Boolean,
    fill: androidx.compose.ui.graphics.Color,
    onCommand: (PromptCommand) -> Unit,
) {
    // One row's height: measured from a drawn row, seeded from HitRow's own make-up (a bodyLarge line and 6 dp above
    // and below), so the first frame already has the right cap; kept while the rows switch between commands and contacts.
    val density = LocalDensity.current
    val lineHeight = MaterialTheme.typography.bodyLarge.lineHeight
    val seedPx = with(density) { ((if (lineHeight.isSp) lineHeight.toPx() else 24.dp.toPx()) + 12.dp.toPx()).roundToInt() }
    var rowPx by remember { mutableIntStateOf(0) }
    val measure = Modifier.onSizeChanged { if (it.height > 0) rowPx = it.height }
    val empty = when (panel) {
        is CommandPanel.Commands -> panel.input.hits.isEmpty()
        is CommandPanel.Calls -> panel.hits.isEmpty()
        CommandPanel.AllowContacts, is CommandPanel.LoadingContacts -> false
        CommandPanel.Spike -> true
    }
    if (empty && usageLine == null) return
    Column(Modifier.fillMaxWidth().background(fill, RectangleShape).padding(horizontal = 12.dp, vertical = 6.dp)) {
        if (usageLine != null) {
            Text(
                usageLine,
                color = Term.Danger,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(vertical = 6.dp),
            )
        }
        when (panel) {
            is CommandPanel.Commands -> {
                val cap = with(density) { ((if (rowPx > 0) rowPx else seedPx) * COMMAND_ROWS_SHOWN).toDp() }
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
                                onClick = { onCommand(commandRowTap(spec)) },
                                onLongClick = null,
                            )
                        }
                    }
                }
            }
            is CommandPanel.Calls -> panel.hits.forEachIndexed { i, hit ->
                // Keyed by place and hit (contact keys may repeat): a list that changes under the finger is a new row.
                key(i, hit) {
                    Box(measure) {
                        HitRow(title = hit.title, tag = hit.tag, top = i == 0, onClick = { onCommand(PromptCommand.Call(hit)) }, onLongClick = null)
                    }
                }
            }
            CommandPanel.AllowContacts ->
                HitRow(title = "allow contacts", tag = "", top = true, onClick = { onCommand(PromptCommand.AskContacts) }, onLongClick = null)
            // Dim and not clickable: Enter waits for the read instead.
            is CommandPanel.LoadingContacts -> Text(
                "  loading contacts",
                color = Term.InkDim,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                modifier = Modifier.padding(vertical = 6.dp),
            )
            CommandPanel.Spike -> Unit
        }
    }
}
