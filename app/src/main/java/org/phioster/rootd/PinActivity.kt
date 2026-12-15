package org.phioster.rootd

import android.content.pm.LauncherApps
import android.os.Bundle
import android.util.Log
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.phioster.rootd.core.BackgroundMode
import org.phioster.rootd.core.PinOutcome
import org.phioster.rootd.core.pinLine
import org.phioster.rootd.ui.theme.RootdTheme
import org.phioster.rootd.ui.theme.Term
import org.phioster.rootd.ui.theme.paletteById

/**
 * "Add to home screen" from another app (`CONFIRM_PIN_SHORTCUT`), in its own task over that app: the request is
 * decided off the main thread ([org.phioster.rootd.data.ShortcutRepository.accept], in the process scope, so a tap
 * that closes the window early does not lose it), then its line shows for 1500 ms in RootD's font. Exported, so any
 * app can start it with any intent: nothing here throws, nothing is accepted without a valid shortcut request, and
 * it always finishes. Touches only the settings (through the repository), never the widget host, the layout store or
 * the crash prefs; the crash guard does not count it ([RootdApp]'s tracker skips it) and it works in bypass too.
 */
class PinActivity : ComponentActivity() {
    private val line = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            // A recreation (rotation) shows nothing and decides nothing twice: the request was handled.
            if (savedInstanceState != null) {
                finish()
                return
            }
            val request = try {
                getSystemService(LauncherApps::class.java)?.getPinItemRequest(intent)
            } catch (t: Throwable) {
                null
            }
            val app = applicationContext as RootdApp
            app.appScope.launch {
                val (outcome, name) = withContext(Dispatchers.IO) {
                    try {
                        if (request == null) PinOutcome.INVALID to "" else app.shortcutRepository.accept(request)
                    } catch (t: Throwable) {
                        Log.w("PinActivity", "pin request failed: ${t.javaClass.name}")
                        PinOutcome.INVALID to ""
                    }
                }
                line.value = pinLine(outcome, name)
            }
            setContent {
                RootdTheme(paletteById(null), BackgroundMode.PRESET, 1f) {
                    val shown = line.value
                    LaunchedEffect(Unit) {
                        // Bounded even if the decision never comes back.
                        delay(MAX_WAIT_MS)
                        finish()
                    }
                    LaunchedEffect(shown) {
                        if (shown != null) {
                            delay(SHOW_MS)
                            finish()
                        }
                    }
                    Box(
                        Modifier
                            .fillMaxSize()
                            // A tap anywhere finishes at once; Back does by default.
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { finish() },
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        if (shown != null) {
                            Text(
                                shown,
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
            }
        } catch (t: Throwable) {
            Log.w("PinActivity", "pin window failed: ${t.javaClass.name}")
            finish()
        }
    }

    private companion object {
        const val SHOW_MS = 1500L
        const val MAX_WAIT_MS = 8_000L
    }
}
