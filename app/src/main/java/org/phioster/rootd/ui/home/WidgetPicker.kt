package org.phioster.rootd.ui.home

import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.phioster.rootd.core.AppEntry
import org.phioster.rootd.core.CellSpan
import org.phioster.rootd.core.WidgetChoice
import org.phioster.rootd.core.WidgetSection
import org.phioster.rootd.core.defaultSpan
import org.phioster.rootd.core.toggledSection
import org.phioster.rootd.core.widgetCountLabel
import org.phioster.rootd.core.widgetSections
import org.phioster.rootd.data.IconCache
import org.phioster.rootd.data.WidgetHost
import org.phioster.rootd.ui.term.AppIconImage
import org.phioster.rootd.ui.theme.Term

private const val TAG = "WidgetPicker"
private val Margin = 16.dp
private val SectionIcon = 28.dp
private val AppRowHeight = 56.dp
private val Gap = 8.dp
private val ChevronSize = 12.dp
private const val OPEN_MS = 150

/**
 * `[+ widget]` (home menu) and `+ widget` (edit panel): every widget of every app, over the whole screen in
 * the drawer's look, as an accordion. One filled row per app (sorted by app label, see [widgetSections]):
 * a drawn chevron, the app's tinted icon (when it is in the app list), its name and, dimmed on the right,
 * how many widgets it has. A tap on the row opens it: its widgets show right under it, one filled panel each
 * with the widget's label and its default size in cells for [rows] rows (the page it goes to; see
 * [defaultSpan]); at most one app is open (a tap on another closes the first, a tap on the open one closes
 * it), and the opened row scrolls to the top. An app with only one widget has no chevron: its row shows that
 * widget's label and size, and a tap adds it at once. All closed when the picker opens.
 *
 * Picking a widget closes this at once and hands the widget and its size to [onPick]; only the first tap
 * counts (no second add flow from a quick double tap). Back closes it ([onClose]) whatever is open. The list
 * loads off the main thread; meanwhile only the title.
 */
@Composable
fun WidgetPicker(
    host: WidgetHost,
    apps: List<AppEntry>,
    icons: IconCache,
    tintIcons: Boolean,
    metrics: GridMetrics,
    rows: Int,
    onPick: (ComponentName, CellSpan) -> Unit,
    onClose: () -> Unit,
) {
    BackHandler { onClose() }
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val sections by produceState<List<WidgetSection>?>(null, host, density) {
        value = withContext(Dispatchers.IO) { widgetSections(loadChoices(context, host, density)) }
    }
    val appsByPackage = remember(apps) { apps.groupBy { it.packageName }.mapValues { it.value.first() } }
    val cellDp = (metrics.cellPx / density).roundToInt()
    val insetDp = (metrics.insetPx / density).roundToInt()
    fun spanOf(choice: WidgetChoice) = defaultSpan(
        choice.minWidthDp, choice.minHeightDp, choice.targetCellWidth, choice.targetCellHeight, cellDp, insetDp, rows,
    )

    var open by remember { mutableStateOf<String?>(null) }
    // Set by the first pick, before anything recomposes: a second tap in the same moment does nothing.
    val picked = remember { booleanArrayOf(false) }
    fun pick(choice: WidgetChoice, span: CellSpan) {
        if (picked[0]) return
        picked[0] = true
        val provider = ComponentName.unflattenFromString(choice.provider)
        onClose()
        if (provider != null) onPick(provider, span)
    }

    val listState = rememberLazyListState()
    LaunchedEffect(open) {
        val pkg = open ?: return@LaunchedEffect
        val index = sections?.indexOfFirst { it.packageName == pkg } ?: -1
        if (index < 0) return@LaunchedEffect
        // Header to the top (after the title item); once more when it has opened, for a row near the end
        // that could not go up before its entries were there.
        listState.animateScrollToItem(index + 1)
        delay(OPEN_MS.toLong())
        listState.animateScrollToItem(index + 1)
    }

    Box(
        Modifier
            .fillMaxSize()
            // Swallows touches so nothing on the home screen underneath reacts to them.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
            .background(Term.Background.copy(alpha = 0.96f))
            .systemBarsPadding()
    ) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(Margin),
            verticalArrangement = Arrangement.spacedBy(Gap),
        ) {
            item(key = "title") {
                Text("widgets", color = Term.InkDim, style = MaterialTheme.typography.bodySmall)
            }
            val list = sections
            if (list != null && list.isEmpty()) {
                item(key = "empty") {
                    Text("no widgets found", color = Term.Ink, style = MaterialTheme.typography.bodyLarge)
                }
            }
            items(list.orEmpty(), key = { "app:${it.packageName}" }) { section ->
                val app = appsByPackage[section.packageName]
                val single = section.single
                if (single != null) {
                    val span = spanOf(single)
                    AppRow(section, app, icons, tintIcons, chevron = null, detail = single.label, right = "${span.x}×${span.y}") {
                        pick(single, span)
                    }
                } else Column {
                    val isOpen = open == section.packageName
                    AppRow(section, app, icons, tintIcons, chevron = isOpen, detail = null, right = widgetCountLabel(section.count)) {
                        open = toggledSection(open, section.packageName)
                    }
                    AnimatedVisibility(
                        visible = isOpen,
                        enter = expandVertically(tween(OPEN_MS)) + fadeIn(tween(OPEN_MS)),
                        exit = shrinkVertically(tween(OPEN_MS)) + fadeOut(tween(OPEN_MS)),
                    ) {
                        Column(Modifier.padding(top = Gap), verticalArrangement = Arrangement.spacedBy(Gap)) {
                            for (choice in section.choices) {
                                val span = spanOf(choice)
                                WidgetEntry(choice, span) { pick(choice, span) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * One app's filled row: [chevron] (null: none, the app has one widget; false: closed, pointing right; true:
 * open, pointing down), its tinted icon when it is in the app list, its name, [detail] dimmed after it, and
 * [right] dimmed on the right.
 */
@Composable
private fun AppRow(
    section: WidgetSection,
    app: AppEntry?,
    icons: IconCache,
    tintIcons: Boolean,
    chevron: Boolean?,
    detail: String?,
    right: String,
    onTap: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(AppRowHeight)
            .background(Term.Surface.copy(alpha = Term.TileAlpha), RectangleShape)
            .clickable(onClick = onTap)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (chevron != null) Chevron(open = chevron) else Spacer(Modifier.width(ChevronSize))
        Spacer(Modifier.width(10.dp))
        if (app != null) {
            AppIconImage(app, icons, tintIcons, SectionIcon)
            Spacer(Modifier.width(8.dp))
        }
        Text(
            section.appLabel,
            color = Term.Ink,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = detail == null),
        )
        if (detail != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                detail,
                color = Term.InkDim,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(right, color = Term.InkDim, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
    }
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

/** A filled panel: the widget's label, its size in cells on the right. */
@Composable
private fun WidgetEntry(choice: WidgetChoice, span: CellSpan, onTap: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .background(Term.Surface.copy(alpha = Term.TileAlpha), RectangleShape)
            .clickable(onClick = onTap)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            choice.label,
            color = Term.Ink,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Text("${span.x}×${span.y}", color = Term.InkDim, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
    }
}

/**
 * The installed providers as the picker lists them (IO thread): labels from the package manager, sizes
 * converted from px to dp with [density]. A provider whose details fail to load is left out.
 */
private fun loadChoices(context: Context, host: WidgetHost, density: Float): List<WidgetChoice> {
    val pm = context.packageManager
    val appLabels = HashMap<String, String>()
    fun dp(px: Int) = (px / density).roundToInt()
    return host.providers().mapNotNull { info ->
        runCatching {
            val pkg = info.provider.packageName
            val appLabel = appLabels.getOrPut(pkg) {
                runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }
                    .getOrNull()?.takeIf { it.isNotBlank() } ?: pkg
            }
            val label = runCatching { info.loadLabel(pm) }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: info.provider.shortClassName
            WidgetChoice(
                pkg, appLabel, label, info.provider.flattenToString(),
                dp(info.minWidth), dp(info.minHeight), info.targetCellWidth, info.targetCellHeight,
            )
        }.onFailure { Log.w(TAG, "could not read a widget provider", it) }.getOrNull()
    }
}
