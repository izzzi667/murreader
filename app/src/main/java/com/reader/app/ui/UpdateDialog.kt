package com.reader.app.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reader.app.R
import com.reader.app.data.ReleaseInfo
import com.reader.app.data.UpdateController
import com.reader.app.data.UpdateErrorKind
import com.reader.app.data.UpdateState
import kotlin.math.roundToInt

/** Сообщение об ошибке обновления по типу ошибки. */
@StringRes
fun updateErrorMessage(kind: UpdateErrorKind): Int = when (kind) {
    UpdateErrorKind.Network -> R.string.updates_error_network
    UpdateErrorKind.NoApk -> R.string.updates_error_no_apk
    UpdateErrorKind.BadResponse -> R.string.updates_error_bad_response
    UpdateErrorKind.Download -> R.string.updates_error_download
    UpdateErrorKind.Checksum -> R.string.updates_error_digest
    UpdateErrorKind.Signature -> R.string.updates_error_signature
    UpdateErrorKind.Install -> R.string.updates_error_install
    UpdateErrorKind.Unknown -> R.string.updates_error_unknown
}

private fun UpdateState.releaseOrNull(): ReleaseInfo? = when (this) {
    is UpdateState.Available -> release
    is UpdateState.Downloading -> release
    is UpdateState.NeedsPermission -> release
    is UpdateState.Error -> release
    else -> null
}

private fun UpdateState.currentVersionOrNull(): String? = when (this) {
    is UpdateState.Available -> currentVersion
    is UpdateState.Downloading -> currentVersion
    is UpdateState.NeedsPermission -> currentVersion
    is UpdateState.Error -> currentVersion.takeIf { it.isNotBlank() }
    else -> null
}

/**
 * Диалог обновления поверх любого экрана приложения: показывается, когда есть
 * новая версия, идёт скачивание или нужна установка/повтор после ошибки.
 */
@Composable
fun UpdateDialogHost(
    controller: UpdateController = UpdateController.get(LocalContext.current.applicationContext),
) {
    val state by controller.state.collectAsStateWithLifecycle(initialValue = UpdateState.Idle)
    val dialogState = when (val current = state) {
        is UpdateState.Available,
        is UpdateState.Downloading,
        is UpdateState.NeedsPermission,
        -> current
        is UpdateState.Error -> current.takeIf { it.release != null }
        else -> null
    } ?: return
    val release = dialogState.releaseOrNull() ?: return
    val currentVersion = dialogState.currentVersionOrNull().orEmpty()

    AlertDialog(
        onDismissRequest = controller::close,
        title = { Text(stringResource(R.string.update_dialog_title, release.version)) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (currentVersion.isNotBlank()) {
                    Text(
                        stringResource(R.string.update_dialog_current, currentVersion),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (release.notes.isNotBlank()) {
                    Text(
                        stringResource(R.string.update_dialog_notes_title),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(release.notes, style = MaterialTheme.typography.bodySmall)
                }
                when (dialogState) {
                    is UpdateState.Downloading -> {
                        val fraction = if (dialogState.total > 0L) {
                            (dialogState.downloaded.toFloat() / dialogState.total).coerceIn(0f, 1f)
                        } else {
                            null
                        }
                        if (fraction != null) {
                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                stringResource(
                                    R.string.update_downloading_progress,
                                    (fraction * 100f).roundToInt(),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(
                                stringResource(R.string.update_downloading),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }

                    is UpdateState.NeedsPermission -> {
                        Text(
                            stringResource(R.string.update_permission_needed),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }

                    is UpdateState.Error -> {
                        Text(
                            stringResource(updateErrorMessage(dialogState.kind)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    else -> Unit
                }
            }
        },
        confirmButton = {
            when (dialogState) {
                is UpdateState.Available -> TextButton(onClick = controller::downloadAndInstall) {
                    Text(stringResource(R.string.update_download_install))
                }

                is UpdateState.NeedsPermission -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = controller::openInstallPermissionSettings) {
                            Text(stringResource(R.string.update_open_settings))
                        }
                        TextButton(onClick = controller::retryInstall) {
                            Text(stringResource(R.string.update_install))
                        }
                    }
                }

                is UpdateState.Error -> {
                    if (dialogState.kind == UpdateErrorKind.Signature ||
                        dialogState.kind == UpdateErrorKind.Install
                    ) {
                        TextButton(onClick = { controller.openReleasePage(release) }) {
                            Text(stringResource(R.string.update_open_release))
                        }
                    } else {
                        TextButton(onClick = controller::downloadAndInstall) {
                            Text(stringResource(R.string.update_retry))
                        }
                    }
                }

                else -> Unit
            }
        },
        dismissButton = {
            when (dialogState) {
                is UpdateState.Downloading -> TextButton(onClick = controller::close) {
                    Text(stringResource(R.string.update_cancel))
                }

                is UpdateState.Available, is UpdateState.NeedsPermission -> TextButton(
                    onClick = controller::dismiss,
                ) {
                    Text(stringResource(R.string.update_later))
                }

                is UpdateState.Error -> TextButton(onClick = controller::close) {
                    Text(stringResource(R.string.update_close))
                }

                else -> Unit
            }
        },
    )
}
