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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.ZoneId
import org.phioster.rootd.core.NEWER_LINE
import org.phioster.rootd.core.NOT_A_BACKUP_LINE
import org.phioster.rootd.core.SAFE_START_LINE
import org.phioster.rootd.core.SAVED_FULL_LINE
import org.phioster.rootd.core.SAVE_FAILED_LINE
import org.phioster.rootd.core.StateMeta
import org.phioster.rootd.core.stateTimeLabel
import org.phioster.rootd.data.Backups
import org.phioster.rootd.ui.term.TerminalButton
import org.phioster.rootd.ui.theme.Term

private val FAILURE_LINES = setOf(SAVED_FULL_LINE, SAVE_FAILED_LINE, NOT_A_BACKUP_LINE, NEWER_LINE)

/**
 * The settings section `backup` (spec 7.18): `[save now]`, its line, then the states newest first. A tap on a
 * row unfolds its actions under it (one at a time); `[delete]` acts at once, without asking, and folds.
 * [onClose] closes the settings (used by `[restore]`, Task 5).
 */
@Composable
internal fun BackupSection(backups: Backups, safeStart: Boolean, @Suppress("UNUSED_PARAMETER") onClose: () -> Unit) {
    val states by backups.states.collectAsState()
    val line by backups.line.collectAsState()
    var unfolded by remember { mutableStateOf<StateMeta?>(null) }
    val zone = remember { ZoneId.systemDefault() }
    val now = System.currentTimeMillis()

    Column(Modifier.fillMaxWidth()) {
        TerminalButton("save now", { backups.saveNow() }, Modifier.heightIn(min = 48.dp))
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
                    TerminalButton(
                        "delete",
                        {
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
