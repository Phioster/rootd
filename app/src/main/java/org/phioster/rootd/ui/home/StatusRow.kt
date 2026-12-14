package org.phioster.rootd.ui.home

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.provider.Settings
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.phioster.rootd.core.TileId
import org.phioster.rootd.data.StatusSnapshot
import org.phioster.rootd.ui.theme.Term

/**
 * The status tiles in the order of [tiles]. [onWeatherTap] handles the weather tile
 * (permission request or refresh); the other tiles open system screens.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatusRow(
    snapshot: StatusSnapshot,
    tiles: List<TileId>,
    modifier: Modifier = Modifier,
    onWeatherTap: () -> Unit = {},
) {
    val context = LocalContext.current
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (id in tiles) {
            when (id) {
                TileId.CLOCK -> Tile(snapshot.clock, big = true) { open(context, Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
                TileId.DATE -> Tile(snapshot.date) { open(context, Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
                TileId.WEATHER -> Tile(snapshot.weather, onClick = onWeatherTap)
                TileId.BATTERY -> Tile(snapshot.battery) { open(context, Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) }
                TileId.RAM -> Tile(snapshot.ram, onClick = null)
                TileId.STORAGE -> Tile(snapshot.storage) { open(context, Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) }
            }
        }
    }
}

@Composable
private fun Tile(text: String, big: Boolean = false, onClick: (() -> Unit)?) {
    val base = Modifier
        .border(1.dp, Term.InkFaint, RectangleShape)
        .background(Term.Surface.copy(alpha = Term.TileAlpha), RectangleShape)
    Text(
        text,
        color = Term.Ink,
        style = if (big) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
        maxLines = 1,
        modifier = (if (onClick != null) base.clickable(onClick = onClick) else base)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

private fun open(context: Context, intent: Intent) {
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { Log.w("StatusRow", "could not open ${intent.action}", it) }
}
