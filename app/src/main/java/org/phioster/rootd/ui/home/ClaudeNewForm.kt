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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import org.phioster.rootd.core.claudeNameProblem
import org.phioster.rootd.ui.term.TerminalButton
import org.phioster.rootd.ui.theme.Term

/**
 * `name`, `[create]` `[cancel]` (7.19: no description; Glenn Code asks for the first message itself). `[create]`
 * with a bad name ([claudeNameProblem]) only marks the field with its line, no intent; a good one goes to
 * [onCreate] (the hand-over to Glenn Code, whose helper makes the folder). Where it does not fit (a small window,
 * a large font, the keyboard up) it scrolls inside the panel, the buttons included.
 */
@Composable
internal fun ColumnScope.NewForm(onCreate: (String) -> Unit, onList: () -> Unit) {
    var name by remember { mutableStateOf("") }
    // The line under the name field (`name needs letters or digits`, `name is too long`); it also marks the field.
    var nameLine by remember { mutableStateOf<String?>(null) }

    fun create() {
        val problem = claudeNameProblem(name)
        if (problem != null) nameLine = problem else onCreate(name)
    }

    Column(
        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).fillMaxWidth().padding(bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FormField(
            value = name,
            onValueChange = { name = it; nameLine = null },
            placeholder = "name",
            lines = 1,
            danger = nameLine != null,
            readOnly = false,
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Done,
            ),
            // The keyboard's Done does what `[create]` does (short ways: no second tap needed).
            keyboardActions = KeyboardActions(onDone = { create() }),
        )
        nameLine?.let { FormNote(it) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TerminalButton("create", { create() }, Modifier.heightIn(min = ClaudeRowHeight))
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
