package com.reader.app.ui

import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.reader.app.R
import com.reader.app.data.DriveConnectResult
import com.reader.app.data.DriveSyncConfigException
import com.reader.app.data.DriveSyncFailure
import com.reader.app.data.DriveSyncRepository
import com.reader.app.data.DriveSyncSettings
import com.reader.app.data.DriveSyncStage
import com.reader.app.data.DriveSyncStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** Сообщение под кнопками вкладки синхронизации. */
data class DriveNotice(val text: String, val isError: Boolean = false)

/** Настройки и состояние синхронизации с Google Drive. */
class DriveSyncSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = DriveSyncRepository.get(application)

    val settings: StateFlow<DriveSyncSettings> = repository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, DriveSyncSettings())

    val status: StateFlow<DriveSyncStatus> = repository.status

    private val _notice = MutableStateFlow<DriveNotice?>(null)
    val notice: StateFlow<DriveNotice?> = _notice.asStateFlow()

    private val _resolution = MutableStateFlow<PendingIntent?>(null)
    val resolution: StateFlow<PendingIntent?> = _resolution.asStateFlow()

    /** Растёт после успешного сохранения: по нему поле пароля очищается. */
    private val _savedTick = MutableStateFlow(0)
    val savedTick: StateFlow<Int> = _savedTick.asStateFlow()

    fun connect() {
        viewModelScope.launch {
            _notice.value = null
            when (val result = repository.connect()) {
                DriveConnectResult.Connected ->
                    _notice.value = DriveNotice(app.getString(R.string.drive_sync_connected))

                is DriveConnectResult.Resolution -> _resolution.value = result.pendingIntent
                is DriveConnectResult.Failed ->
                    _notice.value = DriveNotice(
                        driveFailureMessage(app, result.failure, result.detail),
                        isError = true,
                    )
            }
        }
    }

    fun consumeResolution() {
        _resolution.value = null
    }

    fun completeAuthorization(data: Intent?) {
        viewModelScope.launch {
            val ok = repository.completeConnect(data)
            if (!ok) {
                _notice.value = DriveNotice(
                    app.getString(R.string.drive_sync_error_auth_failed),
                    isError = true,
                )
            }
        }
    }

    fun disconnect() {
        viewModelScope.launch {
            repository.disconnect()
            _notice.value = null
        }
    }

    fun save(settings: DriveSyncSettings, password: String) {
        viewModelScope.launch {
            runCatching { repository.saveSettings(settings, password.ifEmpty { null }) }
                .onSuccess {
                    _notice.value = DriveNotice(app.getString(R.string.drive_sync_saved))
                    _savedTick.value += 1
                }
                .onFailure { error ->
                    _notice.value = DriveNotice(saveErrorText(app, error), isError = true)
                }
        }
    }

    fun clearPassword(settings: DriveSyncSettings) {
        viewModelScope.launch {
            runCatching { repository.saveSettings(settings.copy(syncCredentials = false), "") }
                .onSuccess {
                    _notice.value = DriveNotice(app.getString(R.string.drive_sync_saved))
                    _savedTick.value += 1
                }
                .onFailure { error ->
                    _notice.value = DriveNotice(saveErrorText(app, error), isError = true)
                }
        }
    }

    /** Сохраняет видимые переключатели и сразу запускает синхронизацию с ними. */
    fun saveAndSync(settings: DriveSyncSettings, password: String) {
        viewModelScope.launch {
            _notice.value = null
            runCatching { repository.saveSettings(settings, password.ifEmpty { null }) }
                .onSuccess {
                    _savedTick.value += 1
                    repository.syncNow()
                }
                .onFailure { error ->
                    _notice.value = DriveNotice(saveErrorText(app, error), isError = true)
                }
        }
    }

    private val app: Application get() = getApplication()
}

private fun saveErrorText(context: Context, error: Throwable): String =
    if (error is DriveSyncConfigException) {
        context.getString(R.string.drive_sync_error_config, error.message ?: "?")
    } else {
        context.getString(R.string.drive_sync_error_server, error.message ?: "?")
    }

internal fun driveFailureMessage(context: Context, failure: DriveSyncFailure, detail: String?): String =
    when (failure) {
        DriveSyncFailure.NotConnected -> context.getString(R.string.drive_sync_error_not_connected)
        DriveSyncFailure.AuthRequired -> context.getString(R.string.drive_sync_error_auth)
        DriveSyncFailure.PasswordRequired -> context.getString(R.string.drive_sync_error_password_required)
        DriveSyncFailure.BadPassword -> context.getString(R.string.drive_sync_error_bad_password)
        DriveSyncFailure.Network -> context.getString(R.string.drive_sync_error_network)
        DriveSyncFailure.WifiOnly -> context.getString(R.string.drive_sync_error_wifi_only)
        DriveSyncFailure.Server -> context.getString(R.string.drive_sync_error_server, detail ?: "?")
        DriveSyncFailure.Config -> context.getString(R.string.drive_sync_error_config, detail ?: "?")
    }

internal fun stageText(context: Context, stage: DriveSyncStage): String = when (stage) {
    DriveSyncStage.Listing -> context.getString(R.string.drive_sync_stage_listing)
    DriveSyncStage.Library -> context.getString(R.string.drive_sync_stage_library)
    DriveSyncStage.Settings -> context.getString(R.string.drive_sync_stage_settings)
    DriveSyncStage.Progress -> context.getString(R.string.drive_sync_stage_progress)
    DriveSyncStage.Stats -> context.getString(R.string.drive_sync_stage_stats)
    DriveSyncStage.Notes -> context.getString(R.string.drive_sync_stage_notes)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DriveSyncSettingsTab(viewModel: DriveSyncSettingsViewModel = viewModel()) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val resolution by viewModel.resolution.collectAsStateWithLifecycle()
    val savedTick by viewModel.savedTick.collectAsStateWithLifecycle()

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        viewModel.completeAuthorization(result.data)
    }
    LaunchedEffect(resolution) {
        val pending = resolution ?: return@LaunchedEffect
        viewModel.consumeResolution()
        launcher.launch(IntentSenderRequest.Builder(pending).build())
    }

    var enabled by remember(settings.enabled) { mutableStateOf(settings.enabled) }
    var syncLibrary by remember(settings.syncLibrary) { mutableStateOf(settings.syncLibrary) }
    var syncSettings by remember(settings.syncSettings) { mutableStateOf(settings.syncSettings) }
    var syncCredentials by remember(settings.syncCredentials) { mutableStateOf(settings.syncCredentials) }
    var syncProgress by remember(settings.syncProgress) { mutableStateOf(settings.syncProgress) }
    var syncStats by remember(settings.syncStats) { mutableStateOf(settings.syncStats) }
    var syncNotes by remember(settings.syncNotes) { mutableStateOf(settings.syncNotes) }
    var syncInterval by remember(settings.syncIntervalMinutes) {
        mutableStateOf(settings.syncIntervalMinutes)
    }
    var wifiOnly by remember(settings.wifiOnly) { mutableStateOf(settings.wifiOnly) }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(savedTick) }
    LaunchedEffect(savedTick) {
        if (savedTick != tick) {
            tick = savedTick
            password = ""
        }
    }

    fun draft() = settings.copy(
        enabled = enabled,
        syncLibrary = syncLibrary,
        syncSettings = syncSettings,
        syncCredentials = syncCredentials && syncSettings,
        syncProgress = syncProgress,
        syncStats = syncStats,
        syncNotes = syncNotes,
        syncIntervalMinutes = syncInterval,
        wifiOnly = wifiOnly,
    )

    val intervalOptions = listOf(
        0 to stringResource(R.string.drive_sync_interval_manual),
        15 to stringResource(R.string.drive_sync_interval_15),
        60 to stringResource(R.string.drive_sync_interval_60),
        360 to stringResource(R.string.drive_sync_interval_360),
        1440 to stringResource(R.string.drive_sync_interval_1440),
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.drive_sync_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.drive_sync_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (settings.connected) {
                Text(
                    stringResource(R.string.drive_sync_connected),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { viewModel.connect() }) {
                    Text(stringResource(R.string.drive_sync_reconnect))
                }
                TextButton(onClick = { viewModel.disconnect() }) {
                    Text(stringResource(R.string.drive_sync_disconnect))
                }
            } else {
                Button(
                    onClick = { viewModel.connect() },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.drive_sync_connect))
                }
            }
        }

        DriveSwitchRow(
            title = stringResource(R.string.drive_sync_enabled),
            hint = stringResource(R.string.drive_sync_enabled_hint),
            checked = enabled,
            onCheckedChange = { enabled = it },
        )
        DriveSwitchRow(
            title = stringResource(R.string.drive_sync_library),
            hint = stringResource(R.string.drive_sync_library_hint),
            checked = syncLibrary,
            enabled = enabled,
            onCheckedChange = { syncLibrary = it },
        )
        DriveSwitchRow(
            title = stringResource(R.string.drive_sync_settings),
            hint = stringResource(R.string.drive_sync_settings_hint),
            checked = syncSettings,
            enabled = enabled,
            onCheckedChange = {
                syncSettings = it
                if (!it) syncCredentials = false
            },
        )
        DriveSwitchRow(
            title = stringResource(R.string.drive_sync_credentials),
            hint = stringResource(R.string.drive_sync_credentials_hint),
            checked = syncCredentials && syncSettings,
            enabled = enabled && syncSettings,
            onCheckedChange = { syncCredentials = it },
        )
        DriveSwitchRow(
            title = stringResource(R.string.drive_sync_progress),
            hint = stringResource(R.string.drive_sync_progress_hint),
            checked = syncProgress,
            enabled = enabled,
            onCheckedChange = { syncProgress = it },
        )
        DriveSwitchRow(
            title = stringResource(R.string.drive_sync_stats),
            hint = stringResource(R.string.drive_sync_stats_hint),
            checked = syncStats,
            enabled = enabled,
            onCheckedChange = { syncStats = it },
        )
        DriveSwitchRow(
            title = stringResource(R.string.drive_sync_notes),
            hint = stringResource(R.string.drive_sync_notes_hint),
            checked = syncNotes,
            enabled = enabled,
            onCheckedChange = { syncNotes = it },
        )

        HorizontalDivider(Modifier.fillMaxWidth())

        Text(
            stringResource(R.string.drive_sync_interval),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            stringResource(R.string.drive_sync_interval_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            intervalOptions.forEach { (minutes, label) ->
                FilterChip(
                    selected = syncInterval == minutes,
                    onClick = { syncInterval = minutes },
                    label = { Text(label) },
                    enabled = enabled,
                )
            }
        }
        DriveSwitchRow(
            title = stringResource(R.string.drive_sync_wifi_only),
            hint = stringResource(R.string.drive_sync_wifi_only_hint),
            checked = wifiOnly,
            enabled = enabled,
            onCheckedChange = { wifiOnly = it },
        )

        HorizontalDivider(Modifier.fillMaxWidth())

        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text(stringResource(R.string.drive_sync_password)) },
            singleLine = true,
            visualTransformation = if (passwordVisible) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            trailingIcon = {
                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                    AppIcon(
                        if (passwordVisible) MurIcons.VisibilityOff else MurIcons.Visibility,
                        contentDescription = stringResource(
                            if (passwordVisible) R.string.kosync_hide_password else R.string.kosync_show_password,
                        ),
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            stringResource(R.string.drive_sync_password_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (settings.hasPassword) {
            Text(
                stringResource(R.string.drive_sync_password_saved),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { viewModel.save(draft(), password) }) {
                Text(stringResource(R.string.drive_sync_save))
            }
            if (settings.hasPassword) {
                TextButton(onClick = { viewModel.clearPassword(draft().copy(syncCredentials = false)) }) {
                    Text(stringResource(R.string.drive_sync_clear_password))
                }
            }
        }

        notice?.let { value ->
            Text(
                value.text,
                style = MaterialTheme.typography.bodySmall,
                color = if (value.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
        }

        HorizontalDivider(Modifier.fillMaxWidth())

        val running = status is DriveSyncStatus.Running
        Button(
            onClick = { viewModel.saveAndSync(draft(), password) },
            enabled = settings.connected && enabled && !running,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                stringResource(
                    if (running) R.string.drive_sync_syncing else R.string.drive_sync_sync_now,
                ),
            )
        }

        when (val current = status) {
            DriveSyncStatus.Idle -> Unit
            is DriveSyncStatus.Running -> Text(
                stageText(context, current.stage),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            is DriveSyncStatus.Success -> Text(
                stringResource(R.string.drive_sync_done),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )

            is DriveSyncStatus.Error -> Text(
                driveFailureMessage(context, current.failure, current.detail),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        val lastSync = maxOf(settings.lastSyncAt, (status as? DriveSyncStatus.Success)?.at ?: 0L)
        if (lastSync > 0L) {
            Text(
                stringResource(
                    R.string.drive_sync_last_at,
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(lastSync)),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DriveSwitchRow(
    title: String,
    hint: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(
                hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
        )
    }
}
