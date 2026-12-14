package org.phioster.rootd.ui.home

import android.content.Context
import android.content.ContextWrapper
import android.app.Activity
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.IntrinsicSize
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
private fun homeMenuEntries(context: Context, openSettings: () -> Unit): List<HomeMenuEntry> = listOf(
    HomeMenuEntry("settings", openSettings),
    HomeMenuEntry("wallpaper") {
        runCatching {
            val chooser = Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), null)
            if (context.findActivity() == null) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
        }
    },
)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Small panel above the dock, opened by a long press on a free spot of the home screen. */
@Composable
fun HomeMenu(openSettings: () -> Unit, onClose: () -> Unit) {
    BackHandler { onClose() }
    val context = LocalContext.current
    val entries = homeMenuEntries(context, openSettings)
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { onClose() } } // tap outside closes
            .systemBarsPadding(),
    ) {
        TermPanel(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 180.dp)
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
