package org.phioster.rootd.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.phioster.rootd.core.AppEntry
import org.phioster.rootd.data.IconCache
import org.phioster.rootd.ui.theme.Term

private val TileSize = 60.dp
private val IconSize = 38.dp

/**
 * One row of dock apps, one slot per dock entry, spread over the full width. A null slot (app list
 * still loading) is an empty tile, so the layout does not jump. No entries at all: nothing is drawn.
 * A tap launches. A long press shows a small `[from dock]` panel under the row; tapping that calls
 * [onLongPress] (the confirmed removal), so no dialog is needed.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Dock(
    apps: List<AppEntry?>,
    icons: IconCache,
    onLaunch: (AppEntry) -> Unit,
    onLongPress: (AppEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (apps.isEmpty()) return
    var confirm by remember { mutableStateOf<AppEntry?>(null) }
    val fill = Term.Surface.copy(alpha = Term.TileAlpha)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            // First and last tile sit on the margins; a single tile is centred.
            horizontalArrangement = if (apps.size > 1) Arrangement.SpaceBetween else Arrangement.Center,
        ) {
            apps.forEach { app ->
                val tile = Modifier.size(TileSize).background(fill, RectangleShape)
                if (app == null) {
                    Box(tile)
                } else {
                    Box(
                        tile.combinedClickable(
                            onClick = { confirm = null; onLaunch(app) },
                            onLongClick = { confirm = if (confirm == app) null else app },
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        DockIcon(app, icons)
                    }
                }
            }
        }
        confirm?.takeIf { it in apps }?.let { app ->
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .background(fill, RectangleShape)
                    .clickable { confirm = null; onLongPress(app) }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "> ${app.displayName} [from dock]",
                    color = Term.Ink,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun DockIcon(app: AppEntry, icons: IconCache) {
    val icon by produceState(initialValue = icons.peek(app), app.key) {
        if (value == null) value = icons.icon(app)
    }
    Box(Modifier.size(IconSize)) {
        icon?.let {
            Image(it, contentDescription = null, modifier = Modifier.size(IconSize), filterQuality = FilterQuality.Medium)
        }
    }
}
