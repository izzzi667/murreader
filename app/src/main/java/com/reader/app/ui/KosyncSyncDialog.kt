package com.reader.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.reader.app.R
import com.reader.app.data.KosyncSettings
import kotlin.math.roundToInt

/** Быстрый диалог синхронизации в читалке: переключатель и принудительная отправка. */
@Composable
fun KosyncSyncDialog(
    settings: KosyncSettings,
    syncing: Boolean,
    message: String?,
    onToggle: (Boolean) -> Unit,
    onSync: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.kosync)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.kosync_enabled), Modifier.weight(1f))
                    Switch(checked = settings.enabled, onCheckedChange = onToggle)
                }
                if (!settings.configured) {
                    Text(
                        stringResource(R.string.kosync_not_configured),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (syncing) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                message?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onSync, enabled = settings.configured && !syncing) {
                Text(stringResource(R.string.kosync_sync_now))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        },
    )
}

/** Конфликт версий прогресса: какую позицию оставить. */
@Composable
fun KosyncConflictDialog(
    conflict: SyncConflict,
    onUseServer: () -> Unit,
    onUseLocal: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.kosync_conflict_title)) },
        text = {
            Text(
                stringResource(
                    R.string.kosync_conflict_text,
                    (conflict.remote.percentage.coerceIn(0f, 1f) * 100).roundToInt(),
                    conflict.remote.device ?: stringResource(R.string.kosync_other_device),
                    (conflict.localPercent.coerceIn(0f, 1f) * 100).roundToInt(),
                ),
            )
        },
        confirmButton = {
            TextButton(onClick = onUseServer) { Text(stringResource(R.string.kosync_keep_server)) }
        },
        dismissButton = {
            TextButton(onClick = onUseLocal) { Text(stringResource(R.string.kosync_keep_local)) }
        },
    )
}
