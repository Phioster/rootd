package org.phioster.rootd.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import org.phioster.rootd.ui.term.TermPanel
import org.phioster.rootd.ui.theme.Term

private const val MAX_SUGGESTIONS = 4

/** The only place that knows the `:commands`; add new ones here. Returns whether the command did something. */
private fun commandTable(openSettings: () -> Unit): Map<String, () -> Boolean> = mapOf(
    "crash" to { triggerCrash(loop = false); true },
    "crashloop" to { triggerCrash(loop = true); true },
    "settings" to { openSettings(); true },
)

/** Runs the `:command` [name]; false for unknown commands. [openSettings] shows the settings screen. */
fun runPromptCommand(name: String, openSettings: () -> Unit): Boolean = commandTable(openSettings)[name]?.invoke() ?: false

@Composable
fun PromptLine(
    apps: List<AppEntry>,
    onAction: (PromptAction) -> Unit,
    onCommand: (String) -> Boolean,
    modifier: Modifier = Modifier,
    hidden: Set<String> = emptySet(),
    active: Boolean = true,
    resetKey: Int = 0,
) {
    var query by remember { mutableStateOf("") }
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
        if (command != null) {
            onCommand(command) // unknown commands do nothing but clear the field
            finish()
        } else if (query.trim().startsWith(":")) {
            finish() // a bare ":" is no search
        } else {
            act(resolvePrompt(query, ranked))
        }
    }

    val top = if (query.isBlank() || parseCommand(query) != null) emptyList() else ranked.take(MAX_SUGGESTIONS)

    Column(modifier.fillMaxWidth()) {
        if (top.isNotEmpty()) {
            TermPanel(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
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
        TermPanel(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("> ", color = Term.Ink, style = MaterialTheme.typography.bodyLarge)
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.weight(1f),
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
                        Box {
                            if (query.isEmpty()) {
                                Text("_", color = Term.InkDim, style = MaterialTheme.typography.bodyLarge)
                            }
                            inner()
                        }
                    },
                )
            }
        }
    }
}
