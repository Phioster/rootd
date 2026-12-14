package org.phioster.rootd.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.phioster.rootd.ui.theme.Term

private val ButtonHeight = 36.dp
private val TouchHeight = 48.dp

/** Shown above the dock while RootD is not the home app: [onSet] asks for the role, [onLater] hides it for good. */
@Composable
fun HomeAppCard(onSet: () -> Unit, onLater: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .background(Term.Panel.copy(alpha = Term.TileAlpha), RectangleShape)
            .border(1.dp, Term.Ink.copy(alpha = 0.35f), RectangleShape)
            // Taps and long presses on the card stay on the card (no home menu behind it).
            .pointerInput(Unit) { detectTapGestures(onPress = { }, onLongPress = { }) }
            // 6 dp less at the bottom: taken up by the buttons' larger touch targets.
            .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 6.dp),
    ) {
        Text(
            "rootd is not your home app yet",
            color = Term.Ink,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "the home button still opens the old launcher",
            color = Term.InkDim,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp, lineHeight = 14.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
        Row(
            // 6 dp less on top: the buttons' touch targets reach 6 dp above and below what is drawn.
            Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CardButton(
                "set as home",
                textColor = Term.Background,
                face = Modifier.background(Term.Ink, RectangleShape),
                modifier = Modifier.weight(1f),
                onClick = onSet,
            )
            CardButton(
                "later",
                textColor = Term.Ink,
                face = Modifier.border(1.dp, Term.Ink, RectangleShape),
                modifier = Modifier.weight(1f),
                onClick = onLater,
            )
        }
    }
}

/** Drawn [ButtonHeight] high with [face] (fill or border); the touch target is [TouchHeight] high. */
@Composable
private fun CardButton(label: String, textColor: Color, face: Modifier, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(TouchHeight).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.fillMaxWidth().height(ButtonHeight).then(face), contentAlignment = Alignment.Center) {
            Text(label, color = textColor, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        }
    }
}

/**
 * Shown above the dock after a safe start (a crash just before, or a retry out of the crash loop) while
 * paused widgets are on the home screen: one line with `[load widgets]`, which shows them all again for
 * this process ([onLoad]); then the line goes. Overlays the grid like the card above.
 */
@Composable
fun WidgetsPausedLine(onLoad: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .background(Term.Panel.copy(alpha = Term.TileAlpha), RectangleShape)
            .border(1.dp, Term.Ink.copy(alpha = 0.35f), RectangleShape)
            .pointerInput(Unit) { detectTapGestures(onPress = { }, onLongPress = { }) }
            .padding(start = 12.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "widgets paused after a crash",
            color = Term.Ink,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Box(
            Modifier.height(TouchHeight).clickable(onClick = onLoad),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.height(ButtonHeight).border(1.dp, Term.Ink, RectangleShape).padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("[load widgets]", color = Term.Ink, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            }
        }
    }
}
