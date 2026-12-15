package org.phioster.rootd.ui.home

import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.phioster.rootd.ui.theme.Term

/**
 * `> filter`: the keyboard opens only on a tap into it; its done key closes the keyboard, then calls [onDone]
 * (nothing else by default).
 */
@Composable
internal fun FilterLine(query: String, onQuery: (String) -> Unit, onDone: () -> Unit = {}) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    Row(
        Modifier.fillMaxWidth().height(ClaudeRowHeight).padding(bottom = 2.dp),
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
            keyboardActions = KeyboardActions(onDone = { keyboard?.hide(); focus.clearFocus(); onDone() }),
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

@Composable
internal fun Placeholder(text: String, color: Color? = null) {
    Text(
        text,
        color = color ?: Term.Ink.copy(alpha = 0.35f),
        style = MaterialTheme.typography.bodyLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
