package org.phioster.rootd.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.phioster.rootd.core.Target
import org.phioster.rootd.ui.term.TerminalButton
import org.phioster.rootd.ui.theme.Term

/** The tag takes at most this share of a hit row: the title always keeps 40 % of the width. */
private const val TAG_SHARE = 0.6f

/**
 * One hit of the prompt, as 0.4.1 drew it (`▸ ` and the ink for the top hit, two spaces and the dim ink for the
 * others), with [tag] small and dim at the right end. The row alone takes its touches (the same `combinedClickable`
 * as the drawer's rows): a press here never reaches the home screen's long press or double tap. [onLongClick]
 * null: no long press at all. [minHeight] (null: none, the 0.4.1 look of the plain search) makes the row at least
 * that tall with the text centred (the command mode's rows: 48 dp).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HitRow(
    title: String, tag: String, top: Boolean, onClick: () -> Unit, onLongClick: (() -> Unit)?, minHeight: Dp? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (minHeight != null) Modifier.heightIn(min = minHeight) else Modifier)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            (if (top) "▸ " else "  ") + title,
            color = if (top) Term.Ink else Term.InkDim,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (tag.isNotEmpty()) {
            Text(
                tag,
                color = Term.InkDim,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .layout { measurable, constraints ->
                        // Measured with the row's whole width (the title is weighted, so measured after it).
                        val cap = (constraints.maxWidth * TAG_SHARE).toInt()
                        val p = measurable.measure(constraints.copy(minWidth = 0, maxWidth = cap.coerceAtLeast(0)))
                        layout(p.width, p.height) { p.place(0, 0) }
                    }
                    .padding(start = 8.dp),
            )
        }
    }
}

/** `[name] [tile]` under a long-pressed hit; `[tile]` reads `[untile]` while [target] has a tile. */
@Composable
internal fun HitActions(target: Target, tiled: Boolean, onName: () -> Unit, onTile: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TerminalButton("name", onName)
        TerminalButton(if (tiled) "untile" else "tile", onTile)
    }
}
