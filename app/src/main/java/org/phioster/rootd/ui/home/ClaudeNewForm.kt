package org.phioster.rootd.ui.home

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.phioster.rootd.core.ClaudeCreatePress
import org.phioster.rootd.core.ClaudeNewStep
import org.phioster.rootd.core.claudeCreatePress
import org.phioster.rootd.core.claudeNameProblem
import org.phioster.rootd.ui.term.TerminalButton
import org.phioster.rootd.ui.theme.Term

private const val DESCRIPTION_LINES = 4

/**
 * `name`, `what is it about` (up to [DESCRIPTION_LINES] lines), `[create]` `[cancel]`. `[create]` is decided by
 * [claudeCreatePress]: a bad name ([claudeNameProblem]) only marks the name field with its line (no Termux
 * call); a good one closes the keyboard (so the prompt panel's message can be seen), shows `creating…` (a
 * second tap does nothing, both fields are read-only) and acts on the answer. Leaving the form drops the
 * wait, not the creation: the repository then reports the answer in the prompt panel. Where it does not fit
 * (a small window, a large font, the keyboard up) it scrolls inside the panel, the buttons included.
 */
@Composable
internal fun ColumnScope.NewForm(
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

    Column(
        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).fillMaxWidth().padding(bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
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
            TerminalButton(if (creating) "creating…" else "create", { create() }, Modifier.heightIn(min = ClaudeRowHeight))
            TerminalButton("cancel", onList, Modifier.heightIn(min = ClaudeRowHeight))
        }
    }
}

/** A bordered field, the whole box being the field (a tap anywhere on it opens the keyboard). */
@Composable
internal fun FormField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    lines: Int,
    danger: Boolean,
    readOnly: Boolean,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    modifier: Modifier = Modifier,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        readOnly = readOnly,
        modifier = formFieldModifier(if (danger) Term.Danger else Term.InkFaint).then(modifier),
        singleLine = lines == 1,
        maxLines = lines,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Term.Ink),
        cursorBrush = SolidColor(Term.Ink),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        decorationBox = { inner -> FormFieldBox(value.isEmpty(), placeholder, danger, inner) },
    )
}

/** The same field holding a selection (a pre-filled name marked as a whole). */
@Composable
internal fun FormField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    placeholder: String,
    lines: Int,
    danger: Boolean,
    readOnly: Boolean,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    modifier: Modifier = Modifier,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        readOnly = readOnly,
        modifier = formFieldModifier(if (danger) Term.Danger else Term.InkFaint).then(modifier),
        singleLine = lines == 1,
        maxLines = lines,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Term.Ink),
        cursorBrush = SolidColor(Term.Ink),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        decorationBox = { inner -> FormFieldBox(value.text.isEmpty(), placeholder, danger, inner) },
    )
}

private fun formFieldModifier(border: Color): Modifier = Modifier
    .fillMaxWidth()
    .heightIn(min = ClaudeRowHeight)
    .border(1.dp, border, RectangleShape)

@Composable
private fun FormFieldBox(empty: Boolean, placeholder: String, danger: Boolean, inner: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxWidth().heightIn(min = ClaudeRowHeight).padding(horizontal = 10.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (empty) Placeholder(placeholder, if (danger) Term.Danger else null)
        inner()
    }
}

@Composable
internal fun FormNote(text: String) {
    Text(text, color = Term.Danger, style = MaterialTheme.typography.bodySmall)
}
