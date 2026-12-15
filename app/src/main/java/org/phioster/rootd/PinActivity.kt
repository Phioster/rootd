package org.phioster.rootd

import android.content.pm.LauncherApps
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.phioster.rootd.core.BackgroundMode
import org.phioster.rootd.ui.home.spikeClean
import org.phioster.rootd.ui.home.spikeLabelStart
import org.phioster.rootd.ui.theme.RootdTheme
import org.phioster.rootd.ui.theme.Term
import org.phioster.rootd.ui.theme.paletteById

/**
 * "Add to home screen" from another app (`CONFIRM_PIN_SHORTCUT`), in its own task over that app. Spike form
 * (plan 5 Task 1): says what it would add for 1500 ms and accepts nothing. Touches none of [RootdApp]'s stores,
 * the widget host or the crash prefs: the default palette, the request read inside a catch, nothing written.
 */
class PinActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val line = try {
            describeRequest()
        } catch (t: Throwable) {
            "spike: no request"
        }
        try {
            setContent {
                RootdTheme(paletteById(null), BackgroundMode.PRESET, 1f) {
                    LaunchedEffect(Unit) {
                        delay(SHOW_MS)
                        finish()
                    }
                    Box(
                        Modifier
                            .fillMaxSize()
                            // A tap anywhere finishes at once; Back does by default.
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { finish() },
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Text(
                            line,
                            color = Term.Ink,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .navigationBarsPadding()
                                .padding(16.dp)
                                .fillMaxWidth()
                                .background(Term.Panel, RectangleShape)
                                .padding(horizontal = 12.dp, vertical = 14.dp),
                        )
                    }
                }
            }
        } catch (t: Throwable) {
            finish()
        }
    }

    /**
     * The request's line; never calls `accept()`. The label is cut to its first characters (the owner may send
     * a photo); the package name is the system's.
     */
    private fun describeRequest(): String {
        val request = runCatching { getSystemService(LauncherApps::class.java)?.getPinItemRequest(intent) }.getOrNull()
        val shortcut = request?.takeIf { it.requestType == LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT }?.shortcutInfo
            ?: return "spike: no request"
        val label = shortcut.shortLabel?.takeIf { it.isNotBlank() } ?: shortcut.longLabel
        return "spike: would add ${spikeLabelStart(label)} (${spikeClean(shortcut.`package`, 60)})"
    }

    private companion object {
        const val SHOW_MS = 1500L
    }
}
