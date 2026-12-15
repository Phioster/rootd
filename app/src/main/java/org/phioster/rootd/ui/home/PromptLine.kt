package org.phioster.rootd.ui.home

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import org.phioster.rootd.core.PromptAction
import org.phioster.rootd.core.parseCommand
import org.phioster.rootd.core.rankApps
import org.phioster.rootd.core.resolvePrompt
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
    shortcuts: () -> Unit,
): Map<String, () -> Boolean> = mapOf(
    "crash" to { triggerCrash(loop = false); true },
    "crashloop" to { triggerCrash(loop = true); true },
    "settings" to { openSettings(); true },
    "c" to { openClaude(); true },
    "claude" to { openClaude(); true },
    "news" to { news(); true },
    "spike" to { openSpike(); true },
    "sc" to { shortcuts(); true }, // temporary proof of life of the shortcut repository; Task 7 removes it
)

/**
 * Runs the `:command` [name]; false for unknown commands. [openSettings] shows the settings screen,
 * [openClaude] the claude panel, [news] the news page (or says that it is off), [openSpike] the 0.5.0 device
 * spike's panel (Spike.kt), [shortcuts] the temporary `:sc` (loads the published shortcuts, says the count).
 */
fun runPromptCommand(
    name: String,
    openSettings: () -> Unit,
    openClaude: () -> Unit,
    news: () -> Unit,
    openSpike: () -> Unit = {},
    shortcuts: () -> Unit = {},
): Boolean = commandTable(openSettings, openClaude, news, openSpike, shortcuts)[name]?.invoke() ?: false

/**
 * The prompt: one filled panel (`>` and the field), hits in a filled panel above it. [message], if set,
 * is shown in the empty field instead of the placeholder (e.g. `app not found`).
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
) {
    var query by remember { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    val ranked = remember(query, apps, hidden) { rankApps(query, apps, hidden) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current

    fun finish() {
        query = ""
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
                keyboard?.hide()
                focus.clearFocus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun submit() {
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
            act(resolvePrompt(query, ranked))
        }
    }

    val top = if (query.isBlank() || parseCommand(query) != null) emptyList() else ranked.take(MAX_SUGGESTIONS)
    val fill = Term.Panel.copy(alpha = Term.TileAlpha)

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (top.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().background(fill, RectangleShape).padding(horizontal = 12.dp, vertical = 6.dp)) {
                top.forEachIndexed { i, app ->
                    Text(
                        (if (i == 0) "▸ " else "  ") + app.displayName,
                        color = if (i == 0) Term.Ink else Term.InkDim,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { act(PromptAction.Launch(app)) }
                            .padding(vertical = 6.dp),
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().height(PanelHeight).background(fill, RectangleShape).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("> ", color = Term.Ink, style = MaterialTheme.typography.bodyLarge)
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.weight(1f).fillMaxHeight().onFocusChanged { focused = it.isFocused },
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
                        if (query.isEmpty()) {
                            when {
                                // A short-lived message takes the placeholder's place, inside the panel.
                                message != null -> Text(
                                    message,
                                    color = Term.Danger,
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
