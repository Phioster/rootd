package org.phioster.rootd.ui.settings

import android.provider.DocumentsContract
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.ZoneId
import kotlinx.coroutines.launch
import org.phioster.rootd.core.NEWER_LINE
import org.phioster.rootd.core.NOT_A_BACKUP_LINE
import org.phioster.rootd.core.SAFE_START_LINE
import org.phioster.rootd.core.SAVED_FULL_LINE
import org.phioster.rootd.core.SAVE_FAILED_LINE
import org.phioster.rootd.core.StateMeta
import org.phioster.rootd.core.exportFileName
import org.phioster.rootd.core.stateTimeLabel
import org.phioster.rootd.data.Backups
import org.phioster.rootd.data.Loaded
import org.phioster.rootd.data.RESTORE_FAILED_LINE
import org.phioster.rootd.ui.term.TerminalButton
import org.phioster.rootd.ui.theme.Term

private val FAILURE_LINES = setOf(SAVED_FULL_LINE, SAVE_FAILED_LINE, NOT_A_BACKUP_LINE, NEWER_LINE, RESTORE_FAILED_LINE)

/**
 * The settings section `backup` (spec 7.18): `[save now] [export] [import]`, its line, then the states newest
 * first. A tap on a row unfolds its actions under it (one at a time); `[delete]` acts at once, without asking, and folds.
 * `[restore]` (not during safe start) checks the state file; one that cannot come back says why in the section
 * and the settings stay; otherwise the restore runs in the app scope and [onClose] closes the settings at once.
 * `[export]` writes the state now through Android's "save as" (in the app scope; a failed one leaves no file);
 * `[import]` (not during safe start) reads a file from the picker and brings it back like a `[restore]`. A
 * cancelled picker changes nothing; no lasting access to the file is kept.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BackupSection(backups: Backups, safeStart: Boolean, onClose: () -> Unit) {
    val states by backups.states.collectAsState()
    val backupLine by backups.line.collectAsState()
    // Why the last `[restore]` / `[import]` was refused (`not a rootd backup`, `made by a newer version`), or that a
    // picker could not start; gone with the next action.
    var refused by remember { mutableStateOf<String?>(null) }
    // A `[restore]` / `[import]` whose file is being checked: a second one meanwhile does nothing.
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val resolver = LocalContext.current.applicationContext.contentResolver

    /** Checks the state [load] gives; refused -> its line, the settings stay; accepted -> restore and close. */
    fun bringBack(load: suspend () -> Loaded) {
        if (loading) return
        loading = true
        refused = null
        scope.launch {
            try {
                when (val loaded = load()) {
                    is Loaded.Refused -> refused = loaded.line
                    is Loaded.Ok -> {
                        backups.restore(loaded.body)
                        onClose()
                    }
                }
            } finally {
                loading = false
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        // In the app scope: ends even when the settings close; an export that fails after opening the document
        // removes it (an unopened one, perhaps an earlier export, is left alone).
        if (uri != null) {
            backups.exportTo(discard = { DocumentsContract.deleteDocument(resolver, uri) }) {
                resolver.openOutputStream(uri, "wt")
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !safeStart) bringBack { backups.load { resolver.openInputStream(uri) } }
    }
    val line = refused ?: backupLine
    var unfolded by remember { mutableStateOf<StateMeta?>(null) }
    val zone = remember { ZoneId.systemDefault() }
    val now = System.currentTimeMillis()

    Column(Modifier.fillMaxWidth()) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TerminalButton("save now", { refused = null; backups.saveNow() }, Modifier.heightIn(min = 48.dp))
            TerminalButton(
                "export",
                {
                    refused = null
                    if (!startPicker { exportLauncher.launch(exportFileName(System.currentTimeMillis(), zone)) }) {
                        refused = SAVE_FAILED_LINE
                    }
                },
                Modifier.heightIn(min = 48.dp),
            )
            if (!safeStart) {
                TerminalButton(
                    "import",
                    {
                        refused = null
                        if (!startPicker { importLauncher.launch(arrayOf("*/*")) }) refused = NOT_A_BACKUP_LINE
                    },
                    Modifier.heightIn(min = 48.dp),
                )
            }
        }
        line?.let {
            Text(
                it,
                color = if (it in FAILURE_LINES) Term.Danger else Term.InkDim,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        if (safeStart) {
            Text(
                SAFE_START_LINE,
                color = Term.InkDim,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        Spacer(Modifier.height(4.dp))
        for (meta in states) {
            val isUnfolded = unfolded == meta
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { unfolded = if (isUnfolded) null else meta },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stateTimeLabel(meta.at, now, zone),
                    color = Term.Ink,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    meta.kind.label,
                    color = Term.InkDim,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                )
            }
            if (isUnfolded) {
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    if (!safeStart) {
                        TerminalButton(
                            "restore",
                            {
                                if (!loading) {
                                    unfolded = null
                                    bringBack { backups.load(meta) }
                                }
                            },
                            Modifier.heightIn(min = 48.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                    }
                    TerminalButton(
                        "delete",
                        {
                            refused = null
                            backups.delete(meta)
                            unfolded = null
                        },
                        Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }
    }
}

/** Starts a documents picker; false when none can start (no documents UI). Nothing of the target is logged. */
private fun startPicker(launch: () -> Unit): Boolean = try {
    launch()
    true
} catch (t: Throwable) {
    Log.w("BackupSection", "no documents picker: ${t.javaClass.simpleName}")
    false
}
