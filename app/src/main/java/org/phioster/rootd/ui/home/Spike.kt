package org.phioster.rootd.ui.home

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Process
import android.os.SystemClock
import android.provider.DocumentsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.phioster.rootd.RootdApp
import org.phioster.rootd.core.TermuxOutcome
import org.phioster.rootd.data.TermuxBridge
import org.phioster.rootd.ui.term.SectionHeader
import org.phioster.rootd.ui.term.TerminalButton
import org.phioster.rootd.ui.theme.Term

/*
 * The 0.5.0 device spike (`:spike`, plan 5 Task 1): five platform facts tried on the owner's phone before
 * anything is built on them. Inert until opened: nothing here runs at start, on resume or on a safe start, and
 * nothing is stored. Only `[wifi off + on]` changes device state, and only on a tap. Nothing a foreign app
 * published (shortcut ids, labels, folder paths) is printed or logged: counts, package names and id shapes only.
 */

private const val YT_PACKAGE = "app.morphe.android.youtube"
private const val SP_PACKAGE = "com.spotify.music"
private const val WA_PACKAGE = "com.whatsapp"
private const val QUERY = "rootd test"
private const val WIFI_SCRIPT = "${TermuxBridge.TERMUX_BIN}/termux-wifi-enable"
private const val WIFI_TIMEOUT_MS = 8_000L
private const val WIFI_OFF_MS = 2_000L
private const val WIFI_SETTLE_MS = 3_000L
private const val SHORTCUT_FLAGS = LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
    LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
    LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED or
    LauncherApps.ShortcutQuery.FLAG_MATCH_CACHED

/** One Wi-Fi run per process: a second tap (also from a reopened panel) waits for nothing and starts nothing. */
private val wifiRunning = AtomicBoolean(false)

/** The class name of [t], for a result line (never its message: it may quote foreign data). */
internal fun spikeError(t: Throwable): String = t.javaClass.simpleName.ifEmpty { t.javaClass.name }

/**
 * [s] made safe for one line: control and format characters (bidi overrides, zero-width marks) dropped, any
 * whitespace a plain space, at most [max] characters; reads no more than a bounded part of a huge input.
 */
internal fun spikeClean(s: CharSequence?, max: Int): String {
    if (s == null) return ""
    val out = StringBuilder()
    val end = minOf(s.length, 4 * max + 64)
    for (i in 0 until end) {
        if (out.length >= max) break
        val c = s[i]
        if (Character.isISOControl(c) || Character.getType(c) == Character.FORMAT.toInt()) continue
        out.append(if (c.isWhitespace()) ' ' else c)
    }
    return out.toString().trim()
}

/** At most the first two characters (whole code points) of a cleaned label, then `…`: enough to recognise it. */
internal fun spikeLabelStart(label: CharSequence?): String {
    val clean = spikeClean(label, 60)
    if (clean.isEmpty()) return "(no label)"
    val cut = runCatching { clean.offsetByCodePoints(0, 2) }.getOrDefault(clean.length)
    return if (cut >= clean.length) clean else clean.substring(0, cut) + "…"
}

/** An id's shape: letters `a`, digits `9`, control and format characters `?`, others kept; cut to 40 first. */
internal fun idShape(id: String): String = id.take(40).map { c ->
    when {
        c.isLetter() -> 'a'
        c.isDigit() -> '9'
        Character.isISOControl(c) || Character.getType(c) == Character.FORMAT.toInt() -> '?'
        else -> c
    }
}.joinToString("")

/** Full-screen panel of probe buttons and their result lines; Back and Home (MainActivity) close it. */
@Composable
internal fun SpikePanel(onClose: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as RootdApp
    val scope = rememberCoroutineScope()
    val lines = remember { mutableStateMapOf<String, List<String>>() }
    val busy = remember { mutableStateMapOf<String, Boolean>() }
    // The picked folder: memory only, no permission persisted; gone with the panel.
    var tree by remember { mutableStateOf<Uri?>(null) }

    BackHandler { onClose() }

    /** Runs [block] once at a time per [key], off the main thread, every failure a line with its class name. */
    fun probe(key: String, block: suspend () -> List<String>) {
        if (busy[key] == true) return
        busy[key] = true
        lines[key] = listOf("running…")
        scope.launch {
            try {
                lines[key] = try {
                    withContext(Dispatchers.IO) { block() }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    listOf(spikeError(t))
                }
            } finally {
                busy[key] = false
            }
        }
    }

    /** Starts [intent] (in its own task, as every start from RootD); `started` or the exception's class. */
    fun start(key: String, label: String, intent: () -> Intent) {
        lines[key] = listOf(
            "$label: " + try {
                context.startActivity(intent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "started"
            } catch (t: Throwable) {
                spikeError(t)
            },
        )
    }

    val treePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        tree = uri
        lines["folder"] = listOf(if (uri == null) "no folder picked" else "folder picked")
    }
    // The tree's own document as a plain document URI (G3's `view document` form).
    fun documentUri(t: Uri): Uri = DocumentsContract.buildDocumentUri(t.authority, DocumentsContract.getTreeDocumentId(t))

    Box(
        Modifier
            .fillMaxSize()
            // Swallows touches so nothing on the home screen underneath reacts to them.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
            .background(Term.Panel)
            .systemBarsPadding()
    ) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("spike 0.5.0", color = Term.Ink, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
                SpikeButton("close") { onClose() }
            }

            SectionHeader("shortcuts")
            ButtonRow { SpikeButton("shortcuts", Modifier.weight(1f)) { probe("shortcuts") { shortcutLines(app) } } }
            ResultLines(lines["shortcuts"])

            SectionHeader("folder")
            ButtonRow {
                SpikeButton("folder", Modifier.weight(1f)) {
                    lines["folder"] = listOf(
                        try {
                            treePicker.launch(null)
                            "picker started"
                        } catch (t: Throwable) {
                            spikeError(t)
                        },
                    )
                }
            }
            ResultLines(lines["folder"])
            val picked = tree
            ButtonRow {
                SpikeButton("view tree", Modifier.weight(1f), enabled = picked != null) {
                    start("view", "view tree") { Intent(Intent.ACTION_VIEW).setDataAndType(picked, "vnd.android.document/directory") }
                }
                SpikeButton("view document", Modifier.weight(1f), enabled = picked != null) {
                    start("view", "view document") {
                        Intent(Intent.ACTION_VIEW).setDataAndType(documentUri(picked!!), "vnd.android.document/directory")
                    }
                }
            }
            ButtonRow {
                SpikeButton("picker here", Modifier.weight(1f), enabled = picked != null) {
                    start("view", "picker here") {
                        Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                            .putExtra(DocumentsContract.EXTRA_INITIAL_URI, documentUri(picked!!))
                    }
                }
            }
            ResultLines(lines["view"])

            SectionHeader("searches")
            ButtonRow {
                SpikeButton("yt a", Modifier.weight(1f)) {
                    start("search", "yt a") {
                        Intent(Intent.ACTION_SEARCH).setPackage(YT_PACKAGE).putExtra(SearchManager.QUERY, QUERY)
                    }
                }
                SpikeButton("yt b", Modifier.weight(1f)) {
                    start("search", "yt b") {
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=rootd+test"))
                            .setPackage(YT_PACKAGE)
                    }
                }
                SpikeButton("yt c", Modifier.weight(1f)) {
                    start("search", "yt c") {
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=rootd+test"))
                    }
                }
            }
            ButtonRow {
                SpikeButton("sp a", Modifier.weight(1f)) {
                    start("search", "sp a") {
                        Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:rootd%20test")).setPackage(SP_PACKAGE)
                    }
                }
                SpikeButton("sp b", Modifier.weight(1f)) {
                    start("search", "sp b") { Intent(Intent.ACTION_VIEW, Uri.parse("https://open.spotify.com/search/rootd%20test")) }
                }
            }
            ResultLines(lines["search"])

            SectionHeader("wifi")
            ButtonRow { SpikeButton("wifi off + on", Modifier.weight(1f)) { probe("wifi") { wifiLines(app) } } }
            ResultLines(lines["wifi"])
        }
    }
}

@Composable
private fun ButtonRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
private fun SpikeButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    TerminalButton(label = label, onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 48.dp))
}

@Composable
private fun ResultLines(lines: List<String>?) {
    lines?.forEach { line ->
        Text(
            line,
            color = Term.InkDim,
            style = MaterialTheme.typography.bodySmall,
            // A Termux refusal may need more than one line to be read; never more than four.
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
        )
    }
}

/**
 * `[shortcuts]`: one query for every package and kind. Counts, package names, category strings (cleaned) and
 * the shape of up to three WhatsApp and Spotify ids; never a label or an id.
 */
private fun shortcutLines(context: Context): List<String> {
    val launcherApps = context.getSystemService(LauncherApps::class.java) ?: return listOf("no launcher apps service")
    val out = mutableListOf<String>()
    out += "host " + try {
        if (launcherApps.hasShortcutHostPermission()) "yes" else "no"
    } catch (t: Throwable) {
        spikeError(t)
    }
    val query = LauncherApps.ShortcutQuery().setQueryFlags(SHORTCUT_FLAGS)
    val t0 = SystemClock.elapsedRealtime()
    val all = try {
        launcherApps.getShortcuts(query, Process.myUserHandle()).orEmpty()
    } catch (t: Throwable) {
        out += "query: " + spikeError(t)
        return out
    }
    val ms = SystemClock.elapsedRealtime() - t0
    out += "total ${all.size} in $ms ms"
    out += "manifest ${all.count { it.isDeclaredInManifest }} / dynamic ${all.count { it.isDynamic }} / " +
        "pinned ${all.count { it.isPinned }} / cached ${all.count { it.isCached }}"
    out += "packages:"
    all.groupingBy { it.`package` }.eachCount().entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .take(12)
        .forEach { out += "  ${spikeClean(it.key, 60)}: ${it.value}" }
    val categories = all.flatMap { it.categories.orEmpty() }.groupingBy { spikeClean(it, 60) }.eachCount()
    out += if (categories.isEmpty()) "categories: none" else "categories:"
    categories.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .forEach { out += "  ${it.key}: ${it.value}" }
    for (pkg in listOf(WA_PACKAGE, SP_PACKAGE)) {
        val shapes = all.filter { it.`package` == pkg }.take(3).map { idShape(it.id) }
        out += "$pkg ids: " + if (shapes.isEmpty()) "none" else shapes.joinToString("  ")
    }
    return out
}

/**
 * `[wifi off + on]`, run in the app scope: closing the panel cancels only the wait for its lines, never the
 * sequence, so Wi-Fi is always switched back on (in a `finally`, after the 2 s, also when the off step failed).
 */
private suspend fun wifiLines(app: RootdApp): List<String> {
    if (!wifiRunning.compareAndSet(false, true)) return listOf("already running")
    val job = app.appScope.async(Dispatchers.IO) {
        try {
            wifiSequence(app)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            listOf(spikeError(t))
        } finally {
            wifiRunning.set(false)
        }
    }
    return job.await()
}

private suspend fun wifiSequence(app: RootdApp): List<String> {
    val wifi = app.getSystemService(WifiManager::class.java)
    fun state(): String = try {
        when (wifi?.isWifiEnabled) {
            true -> "on"
            false -> "off"
            null -> "no wifi service"
        }
    } catch (t: Throwable) {
        spikeError(t)
    }
    val before = "wifi before: ${state()}"
    val bridge = app.termuxBridge
    var off = "off: not run"
    var on = "on: not run"
    try {
        off = "off: " + outcomeLine(bridge.run(listOf("false"), WIFI_TIMEOUT_MS, script = WIFI_SCRIPT))
        delay(WIFI_OFF_MS)
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        off = "off: " + spikeError(t)
    } finally {
        on = withContext(NonCancellable) {
            "on: " + try {
                outcomeLine(bridge.run(listOf("true"), WIFI_TIMEOUT_MS, script = WIFI_SCRIPT))
            } catch (t: Throwable) {
                spikeError(t)
            }
        }
    }
    delay(WIFI_SETTLE_MS)
    return listOf(before, off, on, "wifi after: ${state()}")
}

/** Exit code, timed out, `err`, and Termux's own message (cleaned, short) so a refusal reads as one line. */
private fun outcomeLine(o: TermuxOutcome): String {
    val base = "exit ${o.exitCode ?: "-"}, timed out ${if (o.timedOut) "yes" else "no"}, err ${o.err ?: "-"}"
    val msg = spikeClean(o.errmsg, 80)
    return if (msg.isEmpty()) base else "$base, $msg"
}
