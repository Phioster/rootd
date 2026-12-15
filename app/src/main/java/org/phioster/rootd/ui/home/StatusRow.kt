package org.phioster.rootd.ui.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.Settings
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.phioster.rootd.core.Target
import org.phioster.rootd.core.TargetTile
import org.phioster.rootd.core.Tile as TileModel
import org.phioster.rootd.core.TileId
import org.phioster.rootd.core.TileSpanStyle
import org.phioster.rootd.core.TileText
import org.phioster.rootd.core.tileSpans
import org.phioster.rootd.core.tileUnitSp
import org.phioster.rootd.core.targetTileLabel
import org.phioster.rootd.core.tileLabel
import org.phioster.rootd.core.tileValueSp
import org.phioster.rootd.data.StatusSnapshot
import org.phioster.rootd.ui.theme.Term

private const val COLUMNS = 3
private val TileHeight = 62.dp
private val Gap = 8.dp

/** Space above the status tiles on page 0. */
internal val StatusTopMargin = 16.dp

/**
 * The status row's height with its top margin: tiles have a fixed height, so it follows from their count
 * alone (rows of [COLUMNS]); the home grid on page 0 starts here.
 */
internal fun statusRowHeight(tileCount: Int): Dp {
    val rows = (tileCount + COLUMNS - 1) / COLUMNS
    return StatusTopMargin + TileHeight * rows + Gap * (rows - 1).coerceAtLeast(0)
}

/**
 * The status tiles in the order of [tiles], as a grid of three equal columns; a short last row stays
 * left-aligned. [onWeatherTap] handles the weather tile (permission request or refresh); [claudeValue] and
 * [onClaudeTap] are the claude tile's value and its panel; the other tiles open system screens. With [enabled] false (the edit mode) they look the same but take no touch, so a
 * tap on them is a tap on the free space behind. A target tile shows [targetOf]'s entry and opens it with
 * [onTargetTap]; one whose entry is missing (between two writes) draws nothing and takes no cell.
 */
@Composable
fun StatusRow(
    snapshot: StatusSnapshot,
    tiles: List<TileModel>,
    modifier: Modifier = Modifier,
    onWeatherTap: () -> Unit = {},
    claudeValue: String = "",
    onClaudeTap: () -> Unit = {},
    enabled: Boolean = true,
    targetOf: (String) -> Target? = { null },
    onTargetTap: (Target) -> Unit = {},
) {
    val context = LocalContext.current
    val drawn = tiles.filter { it !is TargetTile || targetOf(it.targetId) != null }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Gap)) {
        drawn.chunked(COLUMNS).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Gap)) {
                row.forEach { id ->
                    val cell = Modifier.weight(1f)
                    when (id) {
                        is TargetTile -> targetOf(id.targetId)?.let { t ->
                            Tile(targetTileLabel(t), TileText(t.shown), cell, enabled) { onTargetTap(t) }
                        }
                        is TileId -> when (id) {
                            TileId.CLOCK -> Tile(id, TileText(snapshot.clock), cell, enabled) { open(context, Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
                            TileId.DATE -> Tile(id, TileText(snapshot.date), cell, enabled) { openCalendar(context) }
                            TileId.WEATHER -> Tile(id, TileText(snapshot.weather), cell, enabled, onClick = onWeatherTap)
                            TileId.BATTERY -> Tile(id, snapshot.battery, cell, enabled) { open(context, Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) }
                            TileId.RAM -> Tile(id, snapshot.ram, cell, enabled, onClick = null)
                            TileId.CLAUDE -> Tile(id, TileText(claudeValue), cell, enabled, onClick = onClaudeTap)
                            TileId.STORAGE -> Tile(id, snapshot.storage, cell, enabled) {
                                open(context, Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
                            }
                        }
                    }
                }
                repeat(COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * Label on top, value below; filled with the panel colour ([Term.Panel]) at the tile opacity, no border. Not
 * [enabled]: no click handling at all (not a disabled clickable), so the touch goes to what lies behind.
 */
@Composable
private fun Tile(id: TileId, value: TileText, modifier: Modifier, enabled: Boolean, onClick: (() -> Unit)?) =
    Tile(tileLabel(id), value, modifier, enabled, onClick)

@Composable
private fun Tile(label: String, value: TileText, modifier: Modifier, enabled: Boolean, onClick: (() -> Unit)?) {
    val base = modifier
        .height(TileHeight)
        .background(Term.Panel.copy(alpha = Term.TileAlpha), RectangleShape)
    Column(
        (if (onClick != null && enabled) base.clickable(onClick = onClick) else base).padding(10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            label,
            color = Term.Ink.copy(alpha = 0.70f),
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp, lineHeight = 12.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val valueSp = tileValueSp(value)
        val style = MaterialTheme.typography.bodyLarge.copy(
            // Long values (e.g. `12° cloudy`) get smaller instead of being cut; line height stays, so tiles keep their height.
            fontSize = valueSp.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.Normal,
        )
        if (!value.hasUnit) {
            // Clock, date, weather, claude: exactly as before 0.4.1.
            Text(value.value, color = Term.Ink, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else {
            // Battery, ram, storage: the number as above, then the unit at 60 % of its size in the dim ink, on the
            // same baseline; the `%` in the device's sans-serif, everything else of the unit in the mono font.
            val unitSize = tileUnitSp(valueSp).sp
            val text = buildAnnotatedString {
                tileSpans(value).forEach { span ->
                    when (span.style) {
                        TileSpanStyle.VALUE -> append(span.text)
                        TileSpanStyle.UNIT_MONO -> withStyle(SpanStyle(color = Term.InkDim, fontSize = unitSize)) { append(span.text) }
                        TileSpanStyle.UNIT_SANS -> withStyle(
                            SpanStyle(color = Term.InkDim, fontSize = unitSize, fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal),
                        ) { append(span.text) }
                    }
                }
            }
            Text(
                text,
                color = Term.Ink,
                style = style,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { contentDescription = value.spoken },
            )
        }
    }
}

private fun open(context: Context, intent: Intent) {
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { Log.w("StatusRow", "could not open ${intent.action}", it) }
}

/** The calendar on today's date; failing that, whatever app is the calendar. */
private fun openCalendar(context: Context) {
    val today = Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time/" + System.currentTimeMillis()))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(today) }.onFailure { first ->
        Log.w("StatusRow", "could not open the calendar on today", first)
        open(context, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR))
    }
}
