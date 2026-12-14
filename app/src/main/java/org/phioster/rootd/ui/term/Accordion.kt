package org.phioster.rootd.ui.term

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.phioster.rootd.ui.theme.Term

/** Open/close time of an accordion section; no bounce. */
const val ACCORDION_MS = 150
val AccordionRowHeight = 56.dp
val AccordionGap = 8.dp
private val ChevronSize = 12.dp

/**
 * An accordion's filled row (the widget picker's apps, the settings' sections): [chevron] (null: none; false:
 * closed, pointing right; true: open, pointing down), then [content]. The whole row is the touch target.
 */
@Composable
fun AccordionRow(
    chevron: Boolean?,
    fill: Color,
    onTap: () -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(AccordionRowHeight)
            .background(fill, RectangleShape)
            .clickable(onClick = onTap)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (chevron != null) Chevron(open = chevron) else Spacer(Modifier.width(ChevronSize))
        Spacer(Modifier.width(10.dp))
        content()
    }
}

/** What an open row shows under it: in and out in [ACCORDION_MS], growing and shrinking from the row. */
@Composable
fun AccordionBody(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(tween(ACCORDION_MS)) + fadeIn(tween(ACCORDION_MS)),
        exit = shrinkVertically(tween(ACCORDION_MS)) + fadeOut(tween(ACCORDION_MS)),
    ) { content() }
}

/** A drawn chevron in the accent colour: pointing right when closed, down when [open]. */
@Composable
private fun Chevron(open: Boolean) {
    val ink = Term.Ink
    Canvas(Modifier.size(ChevronSize)) {
        val w = size.width
        val h = size.height
        val stroke = 1.5.dp.toPx()
        if (open) {
            drawLine(ink, Offset(w * 0.1f, h * 0.3f), Offset(w * 0.5f, h * 0.75f), stroke)
            drawLine(ink, Offset(w * 0.5f, h * 0.75f), Offset(w * 0.9f, h * 0.3f), stroke)
        } else {
            drawLine(ink, Offset(w * 0.3f, h * 0.1f), Offset(w * 0.75f, h * 0.5f), stroke)
            drawLine(ink, Offset(w * 0.75f, h * 0.5f), Offset(w * 0.3f, h * 0.9f), stroke)
        }
    }
}

/**
 * Scrolls a just opened row ([index]) to the top of the list; once more when it has opened ([ACCORDION_MS]),
 * for a row near the end that could not go up before its content was there. The second scroll is left out
 * when the user has dragged the list meanwhile (it would snap the list back); a drag during the first one
 * cancels it.
 */
suspend fun LazyListState.scrollOpenedToTop(index: Int) = coroutineScope {
    var touched = false
    val watch = launch {
        interactionSource.interactions.collect { if (it is DragInteraction.Start) touched = true }
    }
    try {
        animateScrollToItem(index)
        delay(ACCORDION_MS.toLong())
        if (!touched && !isScrollInProgress) animateScrollToItem(index)
    } finally {
        watch.cancel()
    }
}
