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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.async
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
            // Cast before the pending flag is taken: nothing that can throw stands between taking it and the
            // coroutine whose finally gives it back.
            val app = applicationContext as RootdApp
            // Only unparcelled so far: no call into the request's binder before the pending check. One decision
            // at a time, process-wide. A forged binder that never answers is given up after MAX_WAIT_MS (the next
            // request may run), but its thread stays taken until the call returns: at most MAX_RUNNING calls are
            // ever out, beyond that every request is refused at once without touching its binder.
            if (request == null || !decisionPending.compareAndSet(false, true)) {
                line.value = pinLine(PinOutcome.INVALID, "")
            } else if (running.incrementAndGet() > MAX_RUNNING) {
                running.decrementAndGet()
                decisionPending.set(false)
                line.value = pinLine(PinOutcome.INVALID, "")
            } else {
                app.appScope.launch {
                    // Not a child: a hung binder call cannot hold this coroutine past the wait.
                    val call = app.appScope.async(decisionThreads) {
                        try {
                            app.shortcutRepository.accept(request)
                        } catch (t: Throwable) {
                            Log.w("PinActivity", "pin request failed: ${t.javaClass.name}")
                            PinOutcome.INVALID to ""
                        } finally {
                            running.decrementAndGet() // also when it returns after it was given up
                        }
                    }
                    val result = try {
                        withTimeoutOrNull(MAX_WAIT_MS) { call.await() }
                    } finally {
                        decisionPending.set(false)
                    }
                    if (result == null) Log.w("PinActivity", "pin request gave no answer")
                    line.value = pinLine(result?.first ?: PinOutcome.INVALID, result?.second ?: "")
                }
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

        /** Live calls plus given-up ones that still hold a thread. */
        const val MAX_RUNNING = 3

        /** Process-wide: a pin decision is awaited (set before its first binder call, cleared on its answer or after MAX_WAIT_MS). */
        val decisionPending = AtomicBoolean(false)

        /** Pin decision calls that have not returned yet, given up or not. */
        val running = AtomicInteger(0)

        /** At most [MAX_RUNNING] IO threads are ever spent on pin decisions. */
        @OptIn(ExperimentalCoroutinesApi::class)
        val decisionThreads = Dispatchers.IO.limitedParallelism(MAX_RUNNING)
    }
}
