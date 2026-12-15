package org.phioster.rootd.ui.news

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.phioster.rootd.core.NewsItem
import org.phioster.rootd.core.NewsRowKind
import org.phioster.rootd.ui.theme.Term

/** The square picture slot on the right of a thumbnail row. */
internal val NewsThumbSize = 80.dp

/** The hero picture's height (full width) on top of the first row. */
internal val NewsHeroHeight = 160.dp

private val RowPadding = 12.dp

/**
 * One headline (spec 7.15, variant B): source and [age] on one dim line, the title in full (up to 6 lines; the
 * ellipsis only guards against an absurd title), in a
 * [Term.Panel] panel without a border (mockup B). [kind] decides where a picture goes: [NewsRowKind.HERO] full width above the text,
 * [NewsRowKind.THUMB] square on the right (the age then follows the source), [NewsRowKind.TEXT] none (the age
 * on the right). [image] fills the picture slot; it is only called for the first two kinds.
 */
@Composable
internal fun NewsRow(
    item: NewsItem,
    age: String,
    kind: NewsRowKind,
    onOpen: () -> Unit,
    image: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            // Opaque, whatever the tiles' opacity setting: the page is read, not looked through.
            .background(Term.Panel, RectangleShape)
            .newsTap(onOpen),
    ) {
        if (kind == NewsRowKind.HERO) {
            Box(Modifier.fillMaxWidth().height(NewsHeroHeight)) { image() }
        }
        // Top-aligned: a thumbnail stays at the top right however tall the title makes the row.
        Row(Modifier.fillMaxWidth().padding(RowPadding), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    Text(
                        item.source,
                        color = Term.InkDim,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (kind == NewsRowKind.THUMB) Modifier.weight(1f, fill = false) else Modifier.weight(1f),
                    )
                    if (kind == NewsRowKind.THUMB) Spacer(Modifier.width(12.dp))
                    Text(age, color = Term.InkDim, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
                Text(
                    item.title,
                    color = Term.Ink,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (kind == NewsRowKind.THUMB) {
                Spacer(Modifier.width(RowPadding))
                Box(Modifier.size(NewsThumbSize)) { image() }
            }
        }
    }
}
