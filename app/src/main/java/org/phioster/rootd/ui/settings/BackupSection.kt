package org.phioster.rootd.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.unit.dp
import java.time.ZoneId
import kotlinx.coroutines.launch
import org.phioster.rootd.core.NEWER_LINE
import org.phioster.rootd.core.NOT_A_BACKUP_LINE
import org.phioster.rootd.core.SAFE_START_LINE
import org.phioster.rootd.core.SAVED_FULL_LINE
import org.phioster.rootd.core.SAVE_FAILED_LINE
import org.phioster.rootd.core.StateMeta
import org.phioster.rootd.core.stateTimeLabel
import org.phioster.rootd.data.Backups
import org.phioster.rootd.data.Loaded
import org.phioster.rootd.data.RESTORE_FAILED_LINE
import org.phioster.rootd.ui.term.TerminalButton
import org.phioster.rootd.ui.theme.Term

private val FAILURE_LINES = setOf(SAVED_FULL_LINE, SAVE_FAILED_LINE, NOT_A_BACKUP_LINE, NEWER_LINE, RESTORE_FAILED_LINE)

/**
 * The settings section `backup` (spec 7.18): `[save now]`, its line, then the states newest first. A tap on a
 * row unfolds its actions under it (one at a time); `[delete]` acts at once, without asking, and folds.
 * `[restore]` (not during safe start) checks the state file; one that cannot come back says why in the section
 * and the settings stay; otherwise the restore runs in the app scope and [onClose] closes the settings at once.
 */
@Composable
internal fun BackupSection(backups: Backups, safeStart: Boolean, onClose: () -> Unit) {
    val states by backups.states.collectAsState()
    val backupLine by backups.line.collectAsState()
    // Why the last `[restore]` was refused (`not a rootd backup`, `made by a newer version`); gone with the next action.
    var refused by remember { mutableStateOf<String?>(null) }
    // A `[restore]` whose file is being checked: a second tap meanwhile does nothing.
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val line = refused ?: backupLine
    var unfolded by remember { mutableStateOf<StateMeta?>(null) }
    val zone = remember { ZoneId.systemDefault() }
    val now = System.currentTimeMillis()

    Column(Modifier.fillMaxWidth()) {
        TerminalButton("save now", { refused = null; backups.saveNow() }, Modifier.heightIn(min = 48.dp))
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
                                    loading = true
                                    refused = null
                                    unfolded = null
                                    scope.launch {
                                        try {
                                            when (val loaded = backups.load(meta)) {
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
