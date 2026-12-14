package org.phioster.rootd.ui.home

import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.phioster.rootd.core.AppEntry
import org.phioster.rootd.core.CellSpan
import org.phioster.rootd.core.WidgetChoice
import org.phioster.rootd.core.WidgetSection
import org.phioster.rootd.core.defaultSpan
import org.phioster.rootd.core.widgetSections
import org.phioster.rootd.data.IconCache
import org.phioster.rootd.data.WidgetHost
import org.phioster.rootd.ui.term.AppIconImage
import org.phioster.rootd.ui.theme.Term

private const val TAG = "WidgetPicker"
private val Margin = 16.dp
private val SectionIcon = 28.dp

/**
 * `[+ widget]` (home menu) and `+ widget` (edit panel): every widget of every app, over the whole screen in
 * the drawer's look. One section line per app (its tinted icon when it is in the app list, its name), under
 * it one filled panel per widget with the widget's label and its default size in cells, for [rows] rows
 * (the page it goes to; see [defaultSpan]). The list loads off the main thread; meanwhile only the title.
 * A tap closes this at once and hands the widget and its size to [onPick]; Back closes it ([onClose]).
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
            contentPadding = PaddingValues(Margin),
            verticalArrangement = Arrangement.spacedBy(8.dp),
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
            for (section in list.orEmpty()) {
                item(key = "app:${section.packageName}") {
                    SectionLine(section, appsByPackage[section.packageName], icons, tintIcons)
                }
                items(section.choices, key = { "widget:${it.provider}" }) { choice ->
                    val span = defaultSpan(
                        choice.minWidthDp, choice.minHeightDp, choice.targetCellWidth, choice.targetCellHeight,
                        cellDp, insetDp, rows,
                    )
                    WidgetEntry(choice, span) {
                        val provider = ComponentName.unflattenFromString(choice.provider)
                        onClose()
                        if (provider != null) onPick(provider, span)
                    }
                }
            }
        }
    }
}

/** The app's tinted icon (when it is in the app list) and its name. */
@Composable
private fun SectionLine(section: WidgetSection, app: AppEntry?, icons: IconCache, tintIcons: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
            modifier = Modifier.weight(1f),
        )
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
