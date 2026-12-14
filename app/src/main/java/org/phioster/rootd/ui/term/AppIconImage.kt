package org.phioster.rootd.ui.term

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.unit.Dp
import org.phioster.rootd.core.AppEntry
import org.phioster.rootd.data.AppIcon
import org.phioster.rootd.data.IconCache
import org.phioster.rootd.ui.theme.Term

/**
 * The icon of [app] at [size], loaded off the main thread through [icons]. With [tint], every icon is a
 * mask (the app's monochrome layer or one derived from its colours) drawn in the palette accent
 * (re-tinted on every palette change, no reload); only when deriving fails, and for all apps when [tint]
 * is off, the full-colour icon shows. A mask is never drawn without the tint: it would be invisible.
 */
@Composable
fun AppIconImage(app: AppEntry, icons: IconCache, tint: Boolean, size: Dp) {
    val generation = icons.generation // read here, so an eviction (app updated) reloads this icon
    val icon by produceState<AppIcon?>(initialValue = icons.peek(app, tint), app.key, tint, generation) {
        // The keys may have changed since the first frame: never keep another app's or mode's icon.
        value = icons.peek(app, tint) ?: icons.icon(app, tint)
    }
    Box(Modifier.size(size)) {
        icon?.let {
            Image(
                it.bitmap,
                contentDescription = null,
                modifier = Modifier.size(size),
                colorFilter = if (it.monochrome) ColorFilter.tint(Term.Ink) else null,
                filterQuality = FilterQuality.Medium,
            )
        }
    }
}
