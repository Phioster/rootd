package org.phioster.rootd.ui.settings

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.phioster.rootd.RootdApp
import org.phioster.rootd.core.MAX_LINK
import org.phioster.rootd.core.MAX_TARGET_TILES
import org.phioster.rootd.core.NewTarget
import org.phioster.rootd.core.OpenResult
import org.phioster.rootd.core.RootdSettings
import org.phioster.rootd.core.Target
import org.phioster.rootd.core.TargetKind
import org.phioster.rootd.core.TargetTile
import org.phioster.rootd.core.addTarget
import org.phioster.rootd.core.isTargetTiled
import org.phioster.rootd.core.nameTarget
import org.phioster.rootd.core.newDocument
import org.phioster.rootd.core.newLink
import org.phioster.rootd.core.removeTarget
import org.phioster.rootd.core.target
import org.phioster.rootd.core.targetRowTag
import org.phioster.rootd.core.toggleTargetTile
import org.phioster.rootd.ui.home.FormField
import org.phioster.rootd.ui.home.FormNote
import org.phioster.rootd.ui.term.TerminalButton
import org.phioster.rootd.ui.theme.Term

private val RowHeight = 48.dp

/** A slow document provider (cloud storage) gets this long to say a picked document's name and type. */
private const val DESCRIBE_TIMEOUT_MS = 3_000L

/** Which row's `[name]` field is unfolded; [fresh]: just added from a picker (pre-filled, marked, keyboard up). */
private data class Naming(val id: String, val fresh: Boolean)

/**
 * The settings section `shortcuts` (spec 7.17): what the owner named, put on a tile or added himself, one row
 * each with `[name] [tile] [remove]` (wrapping under the name when the width is short), then
 * `[+ link] [+ file] [+ folder]`. Every action acts at once and folds what it unfolded (7.13). Opening the
 * section loads the published shortcuts (the repository's rule) and asks the entries' states once.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ShortcutsSection(settings: RootdSettings, onChange: SettingsChange, homeRole: HomeRole) {
    val context = LocalContext.current
    val app = context.applicationContext as RootdApp
    val repository = app.shortcutRepository
    val opener = app.targetOpener
    // The store itself, never the composition's snapshot: right after an `onChange` only the store has the change.
    fun now(): RootdSettings = app.settingsStore.settings.value
    val host by repository.hostPermission.collectAsState()
    var states by remember { mutableStateOf<Map<String, OpenResult>>(emptyMap()) }
    var naming by remember { mutableStateOf<Naming?>(null) }
    var linkOpen by remember { mutableStateOf(false) }
    // The line under one row (`tiles full (6)`), and the one under the add buttons (`could not add`, …).
    var rowNote by remember { mutableStateOf<Pair<String, String>?>(null) }
    var addNote by remember { mutableStateOf<String?>(null) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current

    LaunchedEffect(Unit) {
        repository.sectionOpened()
        states = opener.states(now().targets)
    }

    /** Every change of an entry; a shortcut's pinned set follows the list (Task 5's contract). */
    fun change(t: Target, edit: (RootdSettings) -> RootdSettings) {
        onChange(edit)
        if (t.kind == TargetKind.SHORTCUT) repository.syncPins(t.pkg)
    }

    fun fold() {
        keyboard?.hide()
        focus.clearFocus()
    }

    /** A document from a picker: lasting read grant, name and type (bounded in time), entry, its name field. */
    fun picked(kind: TargetKind, uri: Uri) {
        addNote = null
        // The app's scope: closing the section meanwhile must not leave a taken grant without its entry.
        app.appScope.launch {
            if (!withContext(Dispatchers.IO) { opener.takeRead(uri) }) {
                addNote = "could not add"
                return@launch
            }
            val (name, mime) = withTimeoutOrNull(DESCRIBE_TIMEOUT_MS) {
                app.appScope.async(Dispatchers.IO) { opener.describe(uri) }.await()
            } ?: (null to null)
            val probe = Target(kind, label = "", uri = uri.toString())
            when (val r = newDocument(kind, uri.toString(), name, mime, now().targets)) {
                is NewTarget.Added -> {
                    onChange { it.addTarget(r.target) }
                    if (now().target(r.target.id) != null) {
                        linkOpen = false
                        naming = Naming(r.target.id, fresh = true)
                    } else {
                        addNote = "could not add"
                        opener.release(probe)
                    }
                }
                is NewTarget.Refused -> {
                    addNote = r.line
                    // `already there` keeps the grant: the entry that is there holds the same one.
                    if (now().target(probe.id) == null) opener.release(probe)
                }
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val uri = r.data?.data
        if (r.resultCode == Activity.RESULT_OK && uri != null) picked(TargetKind.FILE, uri)
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val uri = r.data?.data
        if (r.resultCode == Activity.RESULT_OK && uri != null) picked(TargetKind.FOLDER, uri)
    }

    if (host == false && !homeRole.held) {
        Text("not the home app: app shortcuts are off", color = Term.Danger, style = MaterialTheme.typography.bodyMedium)
        TerminalButton(
            "set as home",
            { homeRole.request() },
            Modifier.padding(top = 6.dp, bottom = 12.dp).heightIn(min = RowHeight),
        )
    }

    if (settings.targets.isEmpty()) {
        Text(
            "nothing yet: long press a hit, or add below",
            color = Term.InkDim,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(vertical = 8.dp),
        )
    }

    settings.targets.forEach { t -> key(t.id) {
        val tiled = settings.isTargetTiled(t.id)
        TargetRow(
            target = t,
            tag = targetRowTag(t, states[t.id]),
            tiled = tiled,
            onName = {
                rowNote = null
                // A second tap folds it again.
                if (naming?.id == t.id) {
                    naming = null
                    fold()
                } else {
                    naming = Naming(t.id, fresh = false)
                }
            },
            onTile = {
                if (!now().isTargetTiled(t.id) && now().tiles.count { it is TargetTile } >= MAX_TARGET_TILES) {
                    rowNote = t.id to "tiles full ($MAX_TARGET_TILES)"
                } else {
                    rowNote = null
                    change(t) { it.toggleTargetTile(t) }
                }
            },
            onRemove = {
                if (naming?.id == t.id) {
                    naming = null
                    fold()
                }
                rowNote = null
                change(t) { it.removeTarget(t.id) }
                if (t.kind == TargetKind.FILE || t.kind == TargetKind.FOLDER) opener.release(t)
            },
        )
        rowNote?.takeIf { it.first == t.id }?.let { FormNote(it.second) }
        val n = naming
        if (n != null && n.id == t.id) {
            NameField(
                target = t,
                fresh = n.fresh,
                onDone = { value ->
                    fold()
                    naming = null
                    now().target(t.id)?.let { stored -> change(stored) { it.nameTarget(stored, value) } }
                },
                onFold = {
                    fold()
                    naming = null
                },
            )
        }
    } }

    FlowRow(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TerminalButton(
            "+ link",
            {
                addNote = null
                if (linkOpen) fold()
                linkOpen = !linkOpen
            },
            Modifier.heightIn(min = RowHeight),
            filled = linkOpen,
        )
        TerminalButton("+ file", { addNote = launchPicker(filePicker, fileIntent()) }, Modifier.heightIn(min = RowHeight))
        TerminalButton("+ folder", { addNote = launchPicker(folderPicker, folderIntent()) }, Modifier.heightIn(min = RowHeight))
    }
    addNote?.let { Box(Modifier.padding(top = 6.dp)) { FormNote(it) } }
    if (linkOpen) {
        LinkForm(
            context = context,
            targets = { now().targets },
            onAdd = { t ->
                onChange { it.addTarget(t) }
                fold()
                linkOpen = false
            },
            onFold = {
                fold()
                linkOpen = false
            },
        )
    }
}

private fun fileIntent() = Intent(Intent.ACTION_OPEN_DOCUMENT)
    .addCategory(Intent.CATEGORY_OPENABLE)
    .setType("*/*")
    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)

private fun folderIntent() = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)

/** Starts a picker for its result; the line to show (null: none). */
private fun launchPicker(launcher: ActivityResultLauncher<Intent>, intent: Intent): String? = try {
    launcher.launch(intent)
    null
} catch (t: Throwable) {
    Log.w("ShortcutsSection", "no picker: ${t.javaClass.name}")
    "could not add"
}

/** Name, below it dim what it is (and what is wrong); `[name] [tile] [remove]` on the right or, short of width, below. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TargetRow(target: Target, tag: String, tiled: Boolean, onName: () -> Unit, onTile: () -> Unit, onRemove: () -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Column(
            Modifier.heightIn(min = RowHeight).padding(end = 8.dp).align(Alignment.CenterVertically),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                target.shown,
                color = Term.Ink,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                tag,
                color = Term.InkDim,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        FlowRow(
            Modifier.align(Alignment.CenterVertically),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TerminalButton("name", onName, Modifier.heightIn(min = RowHeight))
            TerminalButton("tile", onTile, Modifier.heightIn(min = RowHeight), filled = tiled)
            TerminalButton("remove", onRemove, Modifier.heightIn(min = RowHeight))
        }
    }
}

/**
 * `[name]` unfolded under its row with the current name. Enter saves and folds; Back folds without a change.
 * Only a [fresh] one (just added from a picker) comes marked and with the keyboard up.
 */
@Composable
private fun NameField(target: Target, fresh: Boolean, onDone: (String) -> Unit, onFold: () -> Unit) {
    BackHandler { onFold() }
    var value by remember(target.id) {
        val n = target.name
        mutableStateOf(TextFieldValue(n, if (fresh) TextRange(0, n.length) else TextRange(n.length)))
    }
    val requester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(target.id) {
        if (!fresh) return@LaunchedEffect
        withFrameNanos { }
        runCatching { requester.requestFocus() }
        keyboard?.show()
    }
    Box(Modifier.padding(top = 2.dp, bottom = 8.dp)) {
        KeptInView {
            FormField(
                value = value,
                onValueChange = { value = it },
                placeholder = target.label.ifEmpty { "name" },
                lines = 1,
                danger = false,
                readOnly = false,
                keyboardOptions = KeyboardOptions(
                    autoCorrectEnabled = false,
                    capitalization = KeyboardCapitalization.None,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { onDone(value.text) }),
                modifier = Modifier.focusRequester(requester),
            )
        }
    }
}

/**
 * `[+ link]` unfolded: `name`, `link` with `[paste]` beside it (the clipboard is read on that tap only),
 * `[add]`. [newLink] decides; a refusal's line shows here and the text stays; success adds and folds.
 */
@Composable
private fun LinkForm(context: Context, targets: () -> List<Target>, onAdd: (Target) -> Unit, onFold: () -> Unit) {
    BackHandler { onFold() }
    var name by remember { mutableStateOf("") }
    var link by remember { mutableStateOf("") }
    var line by remember { mutableStateOf<String?>(null) }

    fun add() {
        when (val r = newLink(name, link, targets())) {
            is NewTarget.Added -> onAdd(r.target)
            is NewTarget.Refused -> line = r.line
        }
    }

    fun paste() {
        val text = try {
            val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip
            if (clip == null) null
            else (0 until clip.itemCount).firstNotNullOfOrNull { clip.getItemAt(it)?.text }
        } catch (t: Throwable) {
            Log.w("ShortcutsSection", "no clipboard: ${t.javaClass.name}")
            null
        } ?: return
        // Cut by code points: a surrogate pair is never split.
        val s = text.toString()
        link = if (s.codePointCount(0, s.length) > MAX_LINK) s.substring(0, s.offsetByCodePoints(0, MAX_LINK)) else s
        line = null
    }

    Column(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        KeptInView {
            FormField(
                value = name,
                onValueChange = { name = it; line = null },
                placeholder = "name",
                lines = 1,
                danger = false,
                readOnly = false,
                keyboardOptions = KeyboardOptions(
                    autoCorrectEnabled = false,
                    capitalization = KeyboardCapitalization.None,
                    imeAction = ImeAction.Next,
                ),
            )
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                KeptInView {
                    FormField(
                        value = link,
                        onValueChange = { link = it; line = null },
                        placeholder = "link",
                        lines = 1,
                        danger = false,
                        readOnly = false,
                        keyboardOptions = KeyboardOptions(
                            autoCorrectEnabled = false,
                            capitalization = KeyboardCapitalization.None,
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Go,
                        ),
                        keyboardActions = KeyboardActions(onGo = { add() }),
                    )
                }
            }
            TerminalButton("paste", { paste() }, Modifier.padding(start = 6.dp).heightIn(min = RowHeight))
        }
        line?.let { FormNote(it) }
        TerminalButton("add", { add() }, Modifier.heightIn(min = RowHeight))
    }
}
