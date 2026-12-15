package org.phioster.rootd.ui.home

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import org.phioster.rootd.RootdApp
import org.phioster.rootd.core.AppEntry
import org.phioster.rootd.core.AppHit
import org.phioster.rootd.core.CallHit
import org.phioster.rootd.core.Hit
import org.phioster.rootd.core.OpenResult
import org.phioster.rootd.core.Published
import org.phioster.rootd.core.RootdSettings
import org.phioster.rootd.core.ShortcutHit
import org.phioster.rootd.core.Target
import org.phioster.rootd.core.TargetHit
import org.phioster.rootd.core.TargetKind
import org.phioster.rootd.core.TargetTile
import org.phioster.rootd.core.Tile
import org.phioster.rootd.core.drawnTiles
import org.phioster.rootd.core.nameLine
import org.phioster.rootd.core.nameTarget
import org.phioster.rootd.core.openLine
import org.phioster.rootd.core.target
import org.phioster.rootd.core.tileToggleLine
import org.phioster.rootd.core.toggleTargetTile
import org.phioster.rootd.data.TargetOpener

/** What the home screen needs for hits and target tiles (spec 7.17); see [rememberTargetActions]. */
internal class TargetActions(
    /** Opens a target (a tile tap, a target or shortcut hit); a second one while one runs says `busy`. */
    val openTarget: (Target) -> Unit,
    /** `PromptAction.Open`'s hit. */
    val openHit: (Hit) -> Unit,
    /** `[tile]` from the prompt's hold panel: toggles, says and returns the line. */
    val tileTarget: (Target) -> String?,
    /** `[name]` + Enter: names, says and returns the line (null: nothing changed, nothing said). */
    val nameTarget: (Target, String) -> String?,
    /** The repository's list, empty until the prompt's first focus; stable instances for the prompt's hits. */
    val published: List<Published>,
    val tiledIds: Set<String>,
    /** The status row's tiles as drawn ([drawnTiles]). */
    val statusTiles: List<Tile>,
    /** The prompt gained focus: from now on the repository is used; it loads by its own rule. */
    val promptFocused: () -> Unit,
)

/**
 * Hits and target tiles. Opening runs in the app's scope (a slow document provider may take seconds; the prompt's
 * panel closing must not cancel it), one at a time. A folder nothing can view opens the system picker there (the
 * launcher is registered here, so call this unconditionally); the picked file is opened with a read grant. The
 * lines of `[tile]` and `[name]` come from the stored value after the change. [say]: text and whether it is an ok-line.
 */
@Composable
internal fun rememberTargetActions(
    app: RootdApp,
    settings: RootdSettings,
    launchApp: (AppEntry) -> Unit,
    say: (String, Boolean) -> Unit,
): TargetActions {
    val context = LocalContext.current
    val store = app.settingsStore
    var opening by remember { mutableStateOf(false) }
    var pickedFor by remember { mutableStateOf("") }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val uri = r.data?.data
        if (r.resultCode == Activity.RESULT_OK && uri != null) openLine(app.targetOpener.openPicked(uri), pickedFor)?.let { say(it, false) }
    }
    val openTarget: (Target) -> Unit = { t ->
        if (opening) {
            say("busy", false)
        } else {
            opening = true
            app.appScope.launch {
                try {
                    when (val r = app.targetOpener.open(t)) {
                        is TargetOpener.Opened.Done -> openLine(r.result, t.shown)?.let { say(it, false) }
                        TargetOpener.Opened.PickFolder -> {
                            val intent = app.targetOpener.folderPickerIntent(t)
                            if (intent == null) openLine(OpenResult.FAILED, t.shown)?.let { say(it, false) }
                            else {
                                pickedFor = t.shown
                                runCatching { folderPicker.launch(intent) }
                                    .onFailure { openLine(OpenResult.NO_APP, t.shown)?.let { say(it, false) } }
                            }
                        }
                    }
                } finally {
                    opening = false
                }
            }
        }
    }
    val openHit: (Hit) -> Unit = { hit ->
        when (hit) {
            is TargetHit -> openTarget(hit.target)
            is ShortcutHit -> openTarget(hit.shortcut.asTarget())
            // From the prompt's hits: the dialler with the number, no call permission needed.
            is CallHit -> runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", hit.number.number, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }.onFailure { openLine(OpenResult.NO_APP, hit.contact.name)?.let { say(it, false) } }
            is AppHit -> launchApp(hit.app)
        }
    }
    val tileTarget: (Target) -> String? = { t ->
        val before = store.settings.value
        store.update { s -> s.toggleTargetTile(s.target(t.id) ?: t) }
        if (t.kind == TargetKind.SHORTCUT) app.shortcutRepository.syncPins(t.pkg)
        val (line, ok) = tileToggleLine(before, store.settings.value, t)
        say(line, ok)
        line
    }
    val nameTargetLine: (Target, String) -> String? = { t, text ->
        val before = store.settings.value
        store.update { s -> s.nameTarget(s.target(t.id) ?: t, text) }
        if (t.kind == TargetKind.SHORTCUT) app.shortcutRepository.syncPins(t.pkg)
        nameLine(before, store.settings.value, t, text)?.let { (line, ok) -> say(line, ok); line }
    }
    // The repository is touched only from the prompt's first focus on (RootdApp: created by the owner's action,
    // never at start).
    var shortcutsUsed by remember { mutableStateOf(false) }
    val published = if (shortcutsUsed) app.shortcutRepository.published.collectAsState().value else emptyList()
    val tiledIds = remember(settings.tiles) {
        settings.tiles.mapNotNullTo(HashSet()) { (it as? TargetTile)?.targetId }
    }
    val statusTiles = remember(settings.tiles, settings.targets) { drawnTiles(settings) }
    return TargetActions(
        openTarget = openTarget,
        openHit = openHit,
        tileTarget = tileTarget,
        nameTarget = nameTargetLine,
        published = published,
        tiledIds = tiledIds,
        statusTiles = statusTiles,
        promptFocused = { shortcutsUsed = true; app.shortcutRepository.promptFocused() },
    )
}
