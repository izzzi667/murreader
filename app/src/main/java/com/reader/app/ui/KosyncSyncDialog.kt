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
import androidx.compose.material3.HorizontalDivider
import com.reader.app.R
import com.reader.app.data.DriveSyncSettings
import com.reader.app.data.DriveSyncStatus
import com.reader.app.data.KosyncSettings
import kotlin.math.roundToInt

/** Есть ли что показать в диалоге синхронизации: настроенные и включённые сервисы. */
fun hasVisibleSyncServices(kosync: KosyncSettings, drive: DriveSyncSettings): Boolean =
    kosync.configured && kosync.enabled || driveSyncVisible(drive)

private fun driveSyncVisible(drive: DriveSyncSettings): Boolean =
    drive.enabled && drive.connected &&
        (drive.syncLibrary || drive.syncSettings || drive.syncProgress ||
            drive.syncStats || drive.syncNotes)

/**
 * Общий диалог синхронизации (читалка и библиотека): показывает только
 * настроенные и включённые сервисы — KOSync и Google Drive.
 */
@Composable
fun UnifiedSyncDialog(
    kosync: KosyncSettings,
    drive: DriveSyncSettings,
    driveStatus: DriveSyncStatus,
    fastSyncEnabled: Boolean,
    kosyncSyncing: Boolean,
    kosyncMessage: String?,
    onToggleKosync: (Boolean) -> Unit,
    onToggleFastSync: (Boolean) -> Unit,
    onSyncKosync: () -> Unit,
    onSyncDrive: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val showKosync = kosync.configured && kosync.enabled
    val showDrive = driveSyncVisible(drive)
    val driveRunning = driveStatus is DriveSyncStatus.Running
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sync_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!showKosync && !showDrive) {
                    Text(
                        stringResource(R.string.sync_dialog_nothing_configured),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.fast_sync_title),
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Switch(
                            checked = fastSyncEnabled,
                            onCheckedChange = onToggleFastSync,
                        )
                    }
                    Text(
                        stringResource(R.string.fast_sync_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    HorizontalDivider(Modifier.fillMaxWidth())
                }
                if (showKosync) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.kosync), Modifier.weight(1f))
                        Switch(checked = kosync.enabled, onCheckedChange = onToggleKosync)
                    }
                    if (kosyncSyncing) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    kosyncMessage?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    TextButton(
                        onClick = onSyncKosync,
                        enabled = !kosyncSyncing,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.kosync_sync_now))
                    }
                }
                if (showKosync && showDrive) {
                    HorizontalDivider(Modifier.fillMaxWidth())
                }
                if (showDrive) {
                    Text(stringResource(R.string.drive_sync_title), style = MaterialTheme.typography.titleSmall)
                    if (driveRunning) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    val statusText = when (val status = driveStatus) {
                        DriveSyncStatus.Idle -> null
                        is DriveSyncStatus.Running -> stageText(context, status.stage)
                        is DriveSyncStatus.Success -> context.getString(R.string.drive_sync_done)
                        is DriveSyncStatus.Error -> driveFailureMessage(context, status.failure, status.detail)
                    }
                    statusText?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (driveStatus is DriveSyncStatus.Error) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                        )
                    }
                    TextButton(
                        onClick = onSyncDrive,
                        enabled = !driveRunning,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            stringResource(
                                if (driveRunning) R.string.drive_sync_syncing
                                else R.string.drive_sync_sync_now,
                            ),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        },
    )
}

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
