package org.phioster.rootd.ui.settings

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.phioster.rootd.RootdApp
import org.phioster.rootd.ui.home.FilterLine
import org.phioster.rootd.core.claudeFolderFilter
import org.phioster.rootd.core.ClaudeFolderChoice
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalFocusManager
import org.phioster.rootd.data.TermuxBridge
import org.phioster.rootd.data.ClaudeRepository
import org.phioster.rootd.core.claudeFolderOffer
import org.phioster.rootd.core.claudeFolderLine
import org.phioster.rootd.core.addClaudeFolder
import org.phioster.rootd.core.ClaudeFolderAnswer
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.clickable
import org.phioster.rootd.core.BackgroundMode
import org.phioster.rootd.core.HomeLayout
import org.phioster.rootd.core.RootdSettings
import org.phioster.rootd.core.TargetKind
import org.phioster.rootd.core.TargetTile
import org.phioster.rootd.core.Tile
import org.phioster.rootd.core.TileId
import org.phioster.rootd.core.target
import org.phioster.rootd.core.tileRowLabel
import org.phioster.rootd.core.toggleTargetTile
import org.phioster.rootd.core.claudeFolderLabel
import org.phioster.rootd.core.claudePinRows
import org.phioster.rootd.core.removeClaudeFolder
import org.phioster.rootd.core.claudeTermuxLine
import org.phioster.rootd.core.moveDock
import org.phioster.rootd.core.moveTile
import org.phioster.rootd.core.pageCount
import org.phioster.rootd.core.toggleTile
import org.phioster.rootd.core.unhide
import org.phioster.rootd.crash.findFallback
import org.phioster.rootd.ui.term.TermPanel
import org.phioster.rootd.ui.term.TerminalButton
import org.phioster.rootd.ui.term.TerminalSlider
import org.phioster.rootd.ui.term.TerminalToggle
import org.phioster.rootd.ui.theme.PALETTES
import org.phioster.rootd.ui.theme.Term

/** A change of the settings, as [SettingsScreen] hands it on to the store. */
typealias SettingsChange = ((RootdSettings) -> RootdSettings) -> Unit

private const val CRASH_FILE = "last-crash.txt"
private const val CRASH_MAX_CHARS = 4000

/** The background buttons' labels, in the order shown (spec 7.12a). */
private val BACKGROUND_LABELS = listOf(
    BackgroundMode.PRESET to "preset",
    BackgroundMode.OLED to "OLED black",
    BackgroundMode.ANTHRACITE to "anthracite",
)

/** The palette list, then `background` with its three choices and what they do. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ThemeSection(settings: RootdSettings, onChange: SettingsChange) {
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
    Text(
        "background",
        color = Term.InkDim,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(top = 14.dp, bottom = 6.dp),
    )
    // Each button as wide as its label, never cut; side by side at 420 dp, what does not fit (a larger
    // system font) wraps onto a second line. 48 dp touch height each.
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BACKGROUND_LABELS.forEach { (mode, label) ->
            TerminalButton(
                label = label,
                onClick = { onChange { it.copy(backgroundMode = mode) } },
                modifier = Modifier.heightIn(min = 48.dp),
                filled = mode == settings.backgroundMode,
            )
        }
    }
    Text(
        "\"preset\" keeps each palette's own background. \"OLED black\" makes the large areas and the home " +
            "panels true black; list rows stay a shade above. \"anthracite\" is the neutral dark grey.",
        color = Term.InkDim,
        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
        modifier = Modifier.padding(top = 6.dp),
    )
}

/**
 * Every tile in its order, the owner's target tiles among them (`whatsapp: mama`), then the fixed tiles that are
 * off. Switching a target tile off removes it (it is put on again from the prompt or `shortcuts`); a shortcut's
 * entry may go with it, so its pinned set follows.
 */
@Composable
internal fun TilesSection(settings: RootdSettings, onChange: SettingsChange) {
    val context = LocalContext.current
    val ordered: List<Tile> = settings.tiles + TileId.values().filter { it !in settings.tiles }
    ordered.forEach { tile ->
        val shown = tile in settings.tiles
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            TerminalToggle(
                label = tileRowLabel(tile, settings),
                checked = shown,
                onChange = {
                    if (tile is TargetTile) {
                        val t = settings.target(tile.targetId)
                        onChange { s -> s.target(tile.targetId)?.let { s.toggleTargetTile(it) } ?: s.toggleTile(tile) }
                        if (t?.kind == TargetKind.SHORTCUT) (context.applicationContext as RootdApp).shortcutRepository.syncPins(t.pkg)
                    } else {
                        onChange { it.toggleTile(tile) }
                    }
                },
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
}

@Composable
internal fun DockSection(settings: RootdSettings, nameOf: (String) -> String, onChange: SettingsChange) {
    if (settings.dock.isEmpty()) {
        Text("dock empty", color = Term.InkDim, style = MaterialTheme.typography.bodyMedium)
    }
    settings.dock.forEach { key ->
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            AppName(nameOf(key), Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            TerminalButton("↑", { onChange { it.moveDock(key, -1) } })
            Spacer(Modifier.width(4.dp))
            TerminalButton("↓", { onChange { it.moveDock(key, 1) } })
            Spacer(Modifier.width(4.dp))
            TerminalButton("x", { onChange { s -> s.copy(dock = s.dock - key) } }, accent = Term.Danger)
        }
    }
}

@Composable
internal fun DrawerSection(settings: RootdSettings, nameOf: (String) -> String, onChange: SettingsChange) {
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
            AppName(nameOf(key), Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            TerminalButton("show", { onChange { it.unhide(key) } })
        }
    }
}

/**
 * The settings section `glenn` (still `SettingsSection.CLAUDE` inside, 7.19): the pinned entries, each with
 * `[unpin]` (at once, no question; pins only order the list), then the list's folders, each with `[remove]`
 * (at once), then the Termux state with `[check]` (asks for the list again, the one Termux call here). Composed
 * only while the section is open, so merely opening settings reads nothing. The tile itself is switched and
 * sorted in `tiles`.
 */
@Composable
internal fun ClaudeSection(settings: RootdSettings, onChange: SettingsChange) {
    val repository = (LocalContext.current.applicationContext as RootdApp).claudeRepository
    val state by repository.state.collectAsState()
    val rows = claudePinRows(settings.claudePins, state.entries)
    if (rows.isEmpty()) {
        Text("none pinned", color = Term.InkDim, style = MaterialTheme.typography.bodyMedium)
    }
    rows.forEach { row ->
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            AppName(row.label, Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            TerminalButton(
                "unpin",
                { onChange { s -> s.copy(claudePins = s.claudePins - row.key) } },
                Modifier.heightIn(min = 48.dp),
            )
        }
    }
    // The folders the list shows a project row for, pinned or not; `remove` acts at once.
    Text(
        "folders",
        color = Term.InkDim,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(top = 8.dp),
    )
    if (settings.claudeFolders.isEmpty()) {
        Text("no folders", color = Term.InkDim, style = MaterialTheme.typography.bodyMedium)
    }
    settings.claudeFolders.forEach { dir ->
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            AppName(claudeFolderLabel(dir), Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            TerminalButton("remove", { onChange { s -> s.removeClaudeFolder(dir) } }, Modifier.heightIn(min = 48.dp))
        }
    }
    ClaudeFolderAdd(settings, onChange, repository)
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            claudeTermuxLine(state.problem, state.loading, state.fresh),
            color = if (state.problem != null && !state.loading) Term.Danger else Term.InkDim,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        TerminalButton("check", { repository.refresh(force = true) }, Modifier.heightIn(min = 48.dp))
    }
}

/**
 * `[+ folder]` under the folders: a tap unfolds right below it the folders directly in the Termux home that are
 * not in the list yet (asked by this tap only, `rootd-claude folders`; `loading…` meanwhile, `no more folders`,
 * or the section's own line for a Termux problem); a tap on one adds it and folds up; a second tap on
 * `[+ folder]` folds up without adding. Nothing is kept once the section closes. Once loaded, a `filter` field
 * over the rows narrows them as typed ([claudeFolderFilter]; `no match`); it takes no focus by itself, is kept
 * above the keyboard while focused, and its done key adds the one row left, if exactly one. Every fold clears it.
 */
@Composable
private fun ClaudeFolderAdd(settings: RootdSettings, onChange: SettingsChange, repository: ClaudeRepository) {
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var answer by remember { mutableStateOf<ClaudeFolderAnswer?>(null) }
    // Each unfolding's own ask: an answer that comes after a fold (or a newer ask) is dropped.
    var ask by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    fun fold() {
        ask++
        open = false
        answer = null
        query = ""
        keyboard?.hide()
        focus.clearFocus()
    }
    TerminalButton(
        "+ folder",
        {
            if (open) {
                fold()
            } else {
                ask++
                query = ""
                open = true
                answer = null
                val mine = ask
                scope.launch {
                    val got = repository.folders()
                    if (ask == mine) answer = got
                }
            }
        },
        Modifier.padding(top = 4.dp).heightIn(min = 48.dp),
    )
    if (!open) return
    val a = answer
    val offer = if (a is ClaudeFolderAnswer.Names) claudeFolderOffer(a.names, TermuxBridge.TERMUX_HOME, settings.claudeFolders) else emptyList()
    claudeFolderLine(a, offer.size)?.let { line ->
        Text(
            line,
            color = if (a is ClaudeFolderAnswer.Failed) Term.Danger else Term.InkDim,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(vertical = 4.dp),
        )
    }
    fun add(choice: ClaudeFolderChoice) {
        onChange { s -> s.addClaudeFolder(choice.dir) }
        fold()
    }
    val shown = claudeFolderFilter(offer, query)
    if (offer.isNotEmpty()) {
        KeptInView {
            FilterLine(query, { query = it }, onDone = { shown.singleOrNull()?.let(::add) })
        }
        if (shown.isEmpty()) {
            Text("no match", color = Term.InkDim, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 4.dp))
        }
    }
    shown.forEach { choice ->
        val pick = { add(choice) }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = pick).padding(vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppName(choice.name, Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            TerminalButton("add", pick, Modifier.heightIn(min = 48.dp))
        }
    }
}

@Composable
private fun AppName(name: String, modifier: Modifier) {
    Text(
        name,
        color = Term.Ink,
        style = MaterialTheme.typography.bodyMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/**
 * Home: the toggle `double tap locks` (a double tap on free space of a home page locks the phone through RootD
 * lock, [org.phioster.rootd.core.doubleTapAction]), then the home grid: how many pages and items it has, and
 * `[reset home layout]`, which asks once ([armed]:
 * `[really reset?]`, the whole layout goes) and then calls [onReset]. Settings stay open afterwards. When the
 * question goes away again (4 s, another touch, the section closing) is up to [SettingsScreen].
 */
@Composable
internal fun HomeSection(
    settings: RootdSettings,
    onChange: SettingsChange,
    layout: HomeLayout,
    armed: Boolean,
    onArmedChange: (Boolean) -> Unit,
    onReset: () -> Unit,
    buttonModifier: Modifier,
) {
    // A double tap on free space of a home page locks the phone (needs RootD lock in Android's accessibility settings).
    TerminalToggle("double tap locks", settings.doubleTapLocks, { v -> onChange { it.copy(doubleTapLocks = v) } })
    Text(
        "pages: ${layout.pageCount} · items: ${layout.items.size}",
        color = Term.InkDim,
        style = MaterialTheme.typography.bodyMedium,
    )
    TerminalButton(
        if (armed) "really reset?" else "reset home layout",
        {
            if (armed) {
                onArmedChange(false)
                onReset()
            } else onArmedChange(true)
        },
        modifier = Modifier.padding(top = 8.dp).then(buttonModifier).fillMaxWidth(),
        accent = if (armed) Term.Danger else Term.Ink,
    )
}

/** Set as home app, the fallback launcher, the last crash, the version. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SystemSection(homeRole: HomeRole, version: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fallback by produceState<String?>(initialValue = null) {
        value = withContext(Dispatchers.IO) { findFallback(context)?.packageName ?: "" }
    }
    var crashText by remember { mutableStateOf<String?>(null) }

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
        TermPanel(Modifier.fillMaxWidth().padding(top = 6.dp).bringIntoViewRequester(crashView), fill = Term.Surface) {
            Text(it, color = Term.InkDim, style = MaterialTheme.typography.bodySmall)
        }
    }
    Text(
        "rootd $version",
        color = Term.InkDim,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(top = 14.dp),
    )
}
