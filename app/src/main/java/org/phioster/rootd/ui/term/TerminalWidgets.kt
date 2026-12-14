package org.phioster.rootd.ui.term

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import org.phioster.rootd.ui.theme.Term

/** `-- LABEL -----------` section rule that gives the UI its terminal feel. */
@Composable
fun SectionHeader(label: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("──", color = Term.InkDim, style = MaterialTheme.typography.bodySmall)
        Text(" ${label.uppercase()} ", color = Term.Ink, style = MaterialTheme.typography.labelSmall)
        Box(Modifier.weight(1f).height(1.dp).background(Term.InkFaint))
    }
}

@Composable
fun TerminalButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Color = Term.Ink,
    /** Filled in [accent], the label in the background colour: the chosen one of a row of choices. */
    filled: Boolean = false,
) {
    val tint = if (enabled) accent else Term.InkFaint
    Box(
        modifier = modifier
            .border(1.dp, tint, RectangleShape)
            .background(
                when {
                    !enabled -> Color.Transparent
                    filled -> accent
                    else -> Term.SurfaceHi
                },
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "[$label]",
            color = if (enabled && filled) Term.Background else tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

/** Label and live value on one line, slider (0..1) underneath. */
@Composable
fun TerminalSlider(
    label: String,
    value: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label.uppercase(), color = Term.InkDim, style = MaterialTheme.typography.bodySmall)
            Text(String.format(Locale.US, "%.2f", value), color = Term.Ink, style = MaterialTheme.typography.bodySmall)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = 0f..1f,
            colors = SliderDefaults.colors(
                thumbColor = Term.Ink,
                activeTrackColor = Term.InkDim,
                inactiveTrackColor = Term.InkFaint,
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
            ),
        )
    }
}

@Composable
fun TerminalToggle(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label.uppercase(), color = Term.InkDim, style = MaterialTheme.typography.bodySmall)
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Term.Background,
                checkedTrackColor = Term.Ink,
                uncheckedThumbColor = Term.InkDim,
                uncheckedTrackColor = Term.Surface,
                uncheckedBorderColor = Term.InkFaint,
            ),
        )
    }
}

/**
 * Bordered, translucent panel: the wallpaper shows through according to [Term.TileAlpha]. Over the home
 * screen in [Term.Panel]; on a full-screen layer pass [fill] (e.g. [Term.Surface]).
 */
@Composable
fun TermPanel(
    modifier: Modifier = Modifier,
    title: String? = null,
    fill: Color = Term.Panel,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .border(1.dp, Term.InkFaint, RectangleShape)
            .background(fill.copy(alpha = Term.TileAlpha), RectangleShape)
            .padding(10.dp),
    ) {
        if (title != null) {
            Text(
                "┌ $title",
                color = Term.InkDim,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        content()
    }
}
