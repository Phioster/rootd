package org.phioster.rootd.ui.settings

import android.app.role.RoleManager
import android.content.Context
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.phioster.rootd.core.AppEntry
import org.phioster.rootd.core.HomeLayout
import org.phioster.rootd.core.pageCount
import org.phioster.rootd.core.RootdSettings
import org.phioster.rootd.core.TileId
import org.phioster.rootd.core.moveDock
import org.phioster.rootd.core.moveTile
import org.phioster.rootd.core.toggleTile
import org.phioster.rootd.core.unhide
import org.phioster.rootd.crash.findFallback
import org.phioster.rootd.ui.term.SectionHeader
import org.phioster.rootd.ui.term.TermPanel
import org.phioster.rootd.ui.term.TerminalButton
import org.phioster.rootd.ui.term.TerminalSlider
import org.phioster.rootd.ui.term.TerminalToggle
import org.phioster.rootd.ui.theme.PALETTES
import org.phioster.rootd.ui.theme.Term

/** Whether RootD currently is the home app, and how to ask for it. Re-checked whenever the activity resumes. */
class HomeRole(val held: Boolean, val request: () -> Unit)

private fun isHomeRoleHeld(context: Context): Boolean = runCatching {
    context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)
}.getOrDefault(true) // when the question cannot be asked, do not nag

@Composable
fun rememberHomeRole(): HomeRole {
    val context = LocalContext.current
    var held by remember { mutableStateOf(isHomeRoleHeld(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        held = isHomeRoleHeld(context)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) held = isHomeRoleHeld(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return remember(held) {
        HomeRole(held) {
            runCatching {
                val intent = context.getSystemService(RoleManager::class.java)
                    .createRequestRoleIntent(RoleManager.ROLE_HOME)
                launcher.launch(intent)
            }.onFailure { Log.w("SettingsScreen", "could not request the home role", it) }
        }
    }
}

private const val CRASH_FILE = "last-crash.txt"
private const val CRASH_MAX_CHARS = 4000

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SettingsScreen(
    settings: RootdSettings,
    apps: List<AppEntry>,
    layout: HomeLayout,
    onChange: ((RootdSettings) -> RootdSettings) -> Unit,
    onResetLayout: () -> Unit,
    onClose: () -> Unit,
) {
    BackHandler { onClose() }
    val context = LocalContext.current
    val homeRole = rememberHomeRole()
    val scope = rememberCoroutineScope()
    fun nameOf(key: String) = apps.firstOrNull { it.key == key }?.displayName ?: key

    val fallback by produceState<String?>(initialValue = null) {
        value = withContext(Dispatchers.IO) { findFallback(context)?.packageName ?: "" }
    }
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    }
    var crashText by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .background(Term.Background)
            .pointerInput(Unit) { detectTapGestures { } } // nothing below this screen may react
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("> settings", color = Term.Ink, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TerminalButton("close", onClose)
        }

        SectionHeader("theme")
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PALETTES.forEach { p ->
                val active = p.id == settings.paletteId
                TerminalButton(
                    label = (if (active) "> " else "") + p.label.lowercase(),
                    onClick = { onChange { it.copy(paletteId = p.id) } },
                    modifier = Modifier.fillMaxWidth(),
                    accent = if (active) Term.Ink else Term.InkDim,
                )
            }
        }

        SectionHeader("tiles")
        val ordered = settings.tiles + TileId.values().filter { it !in settings.tiles }
        ordered.forEach { tile ->
            val shown = tile in settings.tiles
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                TerminalToggle(
                    label = tile.name.lowercase(),
                    checked = shown,
                    onChange = { onChange { it.toggleTile(tile) } },
                    modifier = Modifier.weight(1f),
                )
                if (shown) {
                    Spacer(Modifier.width(8.dp))
                    TerminalButton("↑", { onChange { it.moveTile(tile, -1) } })
                    Spacer(Modifier.width(4.dp))
                    TerminalButton("↓", { onChange { it.moveTile(tile, 1) } })
                }
            }
        }
        TerminalSlider("opacity", settings.tileAlpha, { v -> onChange { it.copy(tileAlpha = v.coerceIn(0f, 1f)) } })

        SectionHeader("dock")
        if (settings.dock.isEmpty()) {
            Text("dock empty", color = Term.InkDim, style = MaterialTheme.typography.bodyMedium)
        }
        settings.dock.forEach { key ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    nameOf(key),
                    color = Term.Ink,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                TerminalButton("↑", { onChange { it.moveDock(key, -1) } })
                Spacer(Modifier.width(4.dp))
                TerminalButton("↓", { onChange { it.moveDock(key, 1) } })
                Spacer(Modifier.width(4.dp))
                TerminalButton("x", { onChange { s -> s.copy(dock = s.dock - key) } }, accent = Term.Danger)
            }
        }

        SectionHeader("drawer")
        TerminalToggle("icons", settings.drawerIcons, { v -> onChange { it.copy(drawerIcons = v) } })
        TerminalToggle("tint icons", settings.tintIcons, { v -> onChange { it.copy(tintIcons = v) } })
        Text(
            "hidden apps",
            color = Term.InkDim,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
        )
        if (settings.hidden.isEmpty()) {
            Text("none", color = Term.InkDim, style = MaterialTheme.typography.bodyMedium)
        }
        settings.hidden.sortedBy { nameOf(it).lowercase() }.forEach { key ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    nameOf(key),
                    color = Term.Ink,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                TerminalButton("show", { onChange { it.unhide(key) } })
            }
        }

        SectionHeader("home")
        HomeLayoutSection(layout, onResetLayout)

        SectionHeader("system")
        TerminalButton(
            "set as home app",
            { homeRole.request() },
            enabled = !homeRole.held,
            modifier = Modifier.fillMaxWidth(),
        )
        when (val f = fallback) {
            null -> Unit
            "" -> Text(
                "fallback: none found",
                color = Term.Danger,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
            else -> Text(
                "fallback: $f",
                color = Term.InkDim,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        TerminalButton(
            "last crash",
            {
                if (crashText != null) crashText = null
                else scope.launch {
                    crashText = withContext(Dispatchers.IO) {
                        runCatching { File(context.filesDir, CRASH_FILE).readText().take(CRASH_MAX_CHARS) }
                            .getOrNull()?.takeIf { it.isNotBlank() } ?: "no crash recorded"
                    }
                }
            },
            modifier = Modifier.padding(top = 8.dp).fillMaxWidth(),
        )
        // The revealed crash text is scrolled into view, it usually lies below the screen's edge.
        val crashView = remember { BringIntoViewRequester() }
        LaunchedEffect(crashText) {
            if (crashText != null) {
                withFrameNanos { } // the panel is laid out by then
                crashView.bringIntoView()
            }
        }
        crashText?.let {
            TermPanel(Modifier.fillMaxWidth().padding(top = 6.dp).bringIntoViewRequester(crashView)) {
                Text(it, color = Term.InkDim, style = MaterialTheme.typography.bodySmall)
            }
        }
        Text(
            "rootd $version",
            color = Term.InkDim,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 14.dp, bottom = 8.dp),
        )
    }
}

/**
 * The home grid: how many pages and items it has, and `[reset home layout]`, which asks once
 * (`[really reset?]`, the whole layout goes) and then calls [onReset]. Settings stay open afterwards.
 */
@Composable
private fun HomeLayoutSection(layout: HomeLayout, onReset: () -> Unit) {
    var armed by remember { mutableStateOf(false) }
    Text(
        "pages: ${layout.pageCount} · items: ${layout.items.size}",
        color = Term.InkDim,
        style = MaterialTheme.typography.bodyMedium,
    )
    TerminalButton(
        if (armed) "really reset?" else "reset home layout",
        {
            if (armed) {
                armed = false
                onReset()
            } else armed = true
        },
        modifier = Modifier.padding(top = 8.dp).fillMaxWidth(),
        accent = if (armed) Term.Danger else Term.Ink,
    )
}
