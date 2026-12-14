package org.phioster.rootd.ui.home

import android.content.ComponentName
import android.content.Context
import android.util.Log
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.phioster.rootd.ui.term.TermPanel
import org.phioster.rootd.ui.term.TerminalButton

private class HomeMenuEntry(val label: String, val action: () -> Unit)

/** The one list of home menu entries; later features add theirs here. */
private fun homeMenuEntries(
    context: Context, openWidgetPicker: () -> Unit, openAppPicker: () -> Unit, openSettings: () -> Unit,
): List<HomeMenuEntry> = listOf(
    HomeMenuEntry("+ widget", openWidgetPicker),
    HomeMenuEntry("+ app", openAppPicker),
    HomeMenuEntry("wallpaper") { openWallpaperPicker(context) },
    HomeMenuEntry("settings", openSettings),
)

private const val NOTHING_WALLPAPER_PACKAGE = "com.nothing.wallpaper"
private const val NOTHING_WALLPAPER_ACTIVITY = "com.android.customization.picker.CustomizationPickerActivity"

/** Straight to Nothing's own wallpaper screen; where that cannot start, the system chooser as before. */
private fun openWallpaperPicker(context: Context) {
    val nothing = Intent(Intent.ACTION_SET_WALLPAPER)
        .setComponent(ComponentName(NOTHING_WALLPAPER_PACKAGE, NOTHING_WALLPAPER_ACTIVITY))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    // Not installed, not exported, a SecurityException: any failure falls back to the chooser.
    runCatching { context.startActivity(nothing) }.onFailure { first ->
        Log.i("HomeMenu", "nothing wallpaper screen unavailable, using the chooser", first)
        runCatching {
            context.startActivity(
                Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure { Log.w("HomeMenu", "could not start wallpaper chooser", it) }
    }
}

/** Small panel centred in the free area, opened by a long press on a free spot of the home screen. */
@Composable
fun HomeMenu(openWidgetPicker: () -> Unit, openAppPicker: () -> Unit, openSettings: () -> Unit, onClose: () -> Unit) {
    BackHandler { onClose() }
    val context = LocalContext.current
    val entries = homeMenuEntries(context, openWidgetPicker, openAppPicker, openSettings)
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { onClose() } } // tap outside closes
            .systemBarsPadding()
            .imePadding(),
    ) {
        TermPanel(
            Modifier
                .align(Alignment.Center)
                .width(220.dp)
                .pointerInput(Unit) { detectTapGestures { } },
            title = "home",
        ) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                entries.forEach { e ->
                    TerminalButton(
                        e.label,
                        { onClose(); e.action() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
