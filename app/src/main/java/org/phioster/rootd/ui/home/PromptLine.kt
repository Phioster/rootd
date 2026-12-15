package org.phioster.rootd.ui.home

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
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
import org.phioster.rootd.core.AppEntry
import org.phioster.rootd.core.AppHit
import org.phioster.rootd.core.CallHit
import org.phioster.rootd.core.CommandId
import org.phioster.rootd.core.CommandPanel
import org.phioster.rootd.core.Contact
import org.phioster.rootd.core.Hit
import org.phioster.rootd.core.PromptAction
import org.phioster.rootd.core.PromptCommand
import org.phioster.rootd.core.Published
import org.phioster.rootd.core.ShortcutHit
import org.phioster.rootd.core.Target
import org.phioster.rootd.core.TargetHit
import org.phioster.rootd.core.commandPanel
import org.phioster.rootd.core.commandSubmit
import org.phioster.rootd.core.enterTooSoon
import org.phioster.rootd.core.fillArmsEnterGuard
import org.phioster.rootd.core.callerLineOverRows
import org.phioster.rootd.core.heldStillThere
import org.phioster.rootd.core.PromptBack
import org.phioster.rootd.core.PromptState
import org.phioster.rootd.core.keyboardHideLeaves
import org.phioster.rootd.core.promptBack
import org.phioster.rootd.core.promptHits
import org.phioster.rootd.core.promptRowsShowing
import org.phioster.rootd.core.resolveHits
import org.phioster.rootd.ui.theme.Term

private const val MAX_SUGGESTIONS = 4
/** How long a `usage:` line stays over the command rows (the field keeps its text). */
private const val USAGE_LINE_MS = 2000L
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
 * argument only fills the field (keyboard open, cursor at the end), and so do `:crash`, `:crashloop`, `:wifi restart`
 * and a part contact name unless written out (owner's decision 2026-12-15). Behind `:call ` with a name the rows are
 * contacts ([contacts], [contactsGranted]; else `allow contacts`, [onAskContacts]) and the chosen one goes to
 * [onDirectCall]. [morpheInstalled] picks `:yt`'s hint. The rows and what Enter or a tap does live in PromptCommands.kt.
 */
@OptIn(ExperimentalLayoutApi::class)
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
    contactsReady: Boolean = true,
    onNeedContacts: () -> Unit = {},
    rowsCeilingPx: Float = 0f,
    onRowsShownChange: (Boolean) -> Unit = {},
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
    val latestNeedContacts by rememberUpdatedState(onNeedContacts)
    // `:call <name>` typed and no read done yet: the owner's own use starts the first read (also in the safe start).
    val loadingContacts = commands is CommandPanel.LoadingContacts
    LaunchedEffect(loadingContacts) { if (loadingContacts) latestNeedContacts() }
    // When a command that acts only written out (`:crash`, `:wifi restart`, `:call <full name>`) was only written into
    // the field: an Enter right after it is ignored (a fast double Enter must not run it).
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
    // A reload (shortcuts, targets) that drops the held hit closes the hold panel: nothing stands for a hit
    // that is no longer found. The query cannot change while it is open (typing closes it), so only a reload does this.
    LaunchedEffect(targets, published) {
        val h = held
        if (h != null && !heldStillThere(h, targets, published)) closeHeld()
    }
    // The caller's line over the command rows belongs to the text typed when it came (Task 9): once the owner types
    // on, a stale line is not drawn there any more; it still times out by itself.
    val typedWhenSaid = remember(message) { queryValue.text }

    fun targetOf(hit: Hit): Target? = when (hit) {
        is TargetHit -> hit.target
        is ShortcutHit -> hit.shortcut.asTarget()
        else -> null
    }

    fun tap(hit: Hit) = act(if (hit is AppHit) PromptAction.Launch(hit.app) else PromptAction.Open(hit))

    /** What Enter or a tap decided in command mode (core/CommandPanel.kt; carried out in PromptCommands.kt). */
    fun perform(command: PromptCommand) = performCommand(
        command,
        finish = ::finish,
        // The command's name (and a space where an argument follows), the cursor after it, the keyboard open.
        fill = { text ->
            fillGuardAt = if (fillArmsEnterGuard(text)) SystemClock.uptimeMillis() else null
            queryValue = TextFieldValue(text, TextRange(text.length))
            usageLine = null
            runCatching { field.requestFocus() }
            keyboard?.show()
        },
        say = { line -> usageLine = line; usageTick++ },
        onRun = onRun,
        onAskContacts = onAskContacts,
        onNeedContacts = { latestNeedContacts() },
        onDirectCall = onDirectCall,
    )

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
    // A line said while the field keeps its text (a `usage:` line, or one from the caller such as
    // `contacts denied: …`): the empty field that normally shows [message] is not empty here.
    val lineOverRows = if (shownCommands != null) usageLine ?: callerLineOverRows(message, typedWhenSaid, query) else null
    // The one notion of "rows show above the field" (hits, hold panel, command rows, a line): the dock steps aside.
    val rowsShowing = promptRowsShowing(top.size, shownCommands, lineOverRows != null)
    val latestRowsShown by rememberUpdatedState(onRowsShownChange)
    LaunchedEffect(rowsShowing) { latestRowsShown(rowsShowing) }
    DisposableEffect(Unit) { onDispose { latestRowsShown(false) } }

    // Back (spec 7.13): name mode and the hold panel first; with text, rows or focus it empties and closes the line
    // in one go; an empty, unfocused line leaves Back to the home screen as in 0.4.1 (core/PromptBack.kt).
    val backState = PromptState(focused, query, rowsShowing, naming, held != null, active)
    val back = promptBack(backState)
    BackHandler(enabled = back != PromptBack.PASS) {
        when (back) {
            PromptBack.CLOSE_HELD -> closeHeld()
            PromptBack.CLEAR -> finish()
            PromptBack.PASS -> Unit
        }
    }
    // The keyboard takes the first Back itself (it only hides). Hidden by the owner while typing, it leaves the
    // line as Back would; never when RootD is not resumed or its window lost the focus (permission question, pin
    // window, shade, background), in name mode or with the hold panel open (keyboardHideLeaves).
    val imeVisible = WindowInsets.isImeVisible
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val latestBackState by rememberUpdatedState(backState)
    val latestWindowFocused by rememberUpdatedState(windowFocused)
    var imeWasVisible by remember { mutableStateOf(false) }
    LaunchedEffect(imeVisible) {
        val resumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        val leave = keyboardHideLeaves(latestBackState, imeWasVisible, imeVisible, resumed, latestWindowFocused)
        imeWasVisible = imeVisible
        if (leave) finish()
    }
    // How high the command list may reach: up to the status tiles' bottom (or the status bar), never over them.
    val density = LocalDensity.current
    val statusBarTop = WindowInsets.statusBars.getTop(density).toFloat()
    var fieldTopPx by remember { mutableStateOf(Float.NaN) }
    val listRoomPx = with(density) {
        fieldTopPx - maxOf(rowsCeilingPx, statusBarTop) - (8.dp + 12.dp + 8.dp).toPx()
    }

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
                line = lineOverRows,
                listRoomPx = listRoomPx,
                lineIsError = usageLine != null || messageIsError,
                morpheInstalled = morpheInstalled,
                fill = fill,
                onCommand = { perform(it) },
            )
        }
        Row(
            Modifier.fillMaxWidth().height(PanelHeight)
                .onGloballyPositioned { fieldTopPx = it.positionInRoot().y }
                .background(fill, RectangleShape).padding(horizontal = 12.dp),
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
                }.onPreviewKeyEvent {
                    // A held hardware Enter repeats: only its first press counts, the repeats are swallowed, so
                    // it can never run past the 400 ms guard after a fill.
                    (it.key == Key.Enter || it.key == Key.NumPadEnter) && it.nativeKeyEvent.repeatCount > 0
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
