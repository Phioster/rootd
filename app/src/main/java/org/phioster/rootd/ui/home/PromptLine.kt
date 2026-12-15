package org.phioster.rootd.ui.home

import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.phioster.rootd.core.AppEntry
import org.phioster.rootd.core.AppHit
import org.phioster.rootd.core.Contact
import org.phioster.rootd.core.Hit
import org.phioster.rootd.core.PromptAction
import org.phioster.rootd.core.Published
import org.phioster.rootd.core.ShortcutHit
import org.phioster.rootd.core.Target
import org.phioster.rootd.core.TargetHit
import org.phioster.rootd.core.parseCommand
import org.phioster.rootd.core.promptHits
import org.phioster.rootd.core.resolveHits
import org.phioster.rootd.crash.triggerCrash
import org.phioster.rootd.ui.theme.Term

private const val MAX_SUGGESTIONS = 4
private const val CRASH_DELAY_MS = 150L

/** Commands that crash on purpose: the keyboard is closed first, so none is left over the next launcher. */
private val CRASH_COMMANDS = setOf("crash", "crashloop")
private val PanelHeight = 48.dp

/** The prompt panel's height (no hits shown), for the home grid's bottom limit. */
internal val PromptPanelHeight = PanelHeight

/** The only place that knows the `:commands`; add new ones here. Returns whether the command did something. */
private fun commandTable(
    openSettings: () -> Unit,
    openClaude: () -> Unit,
    news: () -> Unit,
    openSpike: () -> Unit,
): Map<String, () -> Boolean> = mapOf(
    "crash" to { triggerCrash(loop = false); true },
    "crashloop" to { triggerCrash(loop = true); true },
    "settings" to { openSettings(); true },
    "c" to { openClaude(); true },
    "claude" to { openClaude(); true },
    "news" to { news(); true },
    "spike" to { openSpike(); true },
)

/**
 * Runs the `:command` [name]; false for unknown commands. [openSettings] shows the settings screen,
 * [openClaude] the claude panel, [news] the news page (or says that it is off), [openSpike] the 0.5.0 device
 * spike's panel (Spike.kt).
 */
fun runPromptCommand(
    name: String,
    openSettings: () -> Unit,
    openClaude: () -> Unit,
    news: () -> Unit,
    openSpike: () -> Unit = {},
): Boolean = commandTable(openSettings, openClaude, news, openSpike)[name]?.invoke() ?: false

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
 */
@Composable
fun PromptLine(
    apps: List<AppEntry>,
    onAction: (PromptAction) -> Unit,
    onCommand: (String) -> Boolean,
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
) {
    var query by remember { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    // The hold panel: the long-pressed hit, and whether the line takes its new name.
    var held by remember { mutableStateOf<Hit?>(null) }
    var naming by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    val hits = remember(query, apps, hidden, targets, published, contacts) {
        promptHits(query, apps, hidden, targets, published, contacts, MAX_SUGGESTIONS)
    }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val field = remember { FocusRequester() }

    /** Leaves the hold panel (and name mode) without changing anything; the query stays. */
    fun closeHeld() {
        held = null
        naming = false
        name = ""
    }

    fun finish() {
        query = ""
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
                query = ""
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

    fun submit() {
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
        val command = parseCommand(query)
        if (command != null && command in CRASH_COMMANDS) {
            finish()
            // Thrown a moment later, not now: the hide request must reach the keyboard before the process dies.
            Handler(Looper.getMainLooper()).postDelayed({ onCommand(command) }, CRASH_DELAY_MS)
        } else if (command != null) {
            onCommand(command) // unknown commands do nothing but clear the field
            finish()
        } else if (query.trim().startsWith(":")) {
            finish() // a bare ":" is no search
        } else {
            act(resolveHits(query, hits))
        }
    }

    val shownHeld = held
    val top: List<Hit> = when {
        shownHeld != null -> listOf(shownHeld)
        query.isBlank() || parseCommand(query) != null -> emptyList()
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
                            name = ""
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
        }
        Row(
            Modifier.fillMaxWidth().height(PanelHeight).background(fill, RectangleShape).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (naming) "name> " else "> ", color = Term.Ink, style = MaterialTheme.typography.bodyLarge)
            BasicTextField(
                value = if (naming) name else query,
                onValueChange = { v ->
                    if (naming) {
                        name = v
                    } else {
                        // Any change of the query closes the hold panel.
                        if (held != null && v != query) closeHeld()
                        query = v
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
