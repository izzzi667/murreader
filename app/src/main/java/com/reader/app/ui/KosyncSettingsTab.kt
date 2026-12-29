package com.reader.app.ui

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.reader.app.data.KosyncChecksum
import com.reader.app.data.KosyncConflict
import com.reader.app.data.KosyncHttpException
import com.reader.app.data.KosyncRepository
import com.reader.app.data.KosyncSettings
import com.reader.app.data.NetworkPolicy
import com.reader.app.data.kosyncServerMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Причина неудачи синхронизации: текст подбирает экран, а не ViewModel. */
enum class KosyncFailure { NotConfigured, Unauthorized, NotFound, Network, Server }

/** Результат проверки или сохранения настроек KOSync. */
sealed interface KosyncStatus {
    data object Saved : KosyncStatus
    data class Connected(val username: String) : KosyncStatus
    data class Failed(val reason: KosyncFailure, val detail: String? = null) : KosyncStatus
}

/** Настройки синхронизации прогресса по протоколу KOReader. */
class KosyncSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = KosyncRepository.get(application)

    val settings: StateFlow<KosyncSettings> = repository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, KosyncSettings())

    private val _status = MutableStateFlow<KosyncStatus?>(null)
    val status: StateFlow<KosyncStatus?> = _status.asStateFlow()

    fun save(settings: KosyncSettings) {
        viewModelScope.launch {
            runCatching { repository.saveSettings(settings) }
                .onSuccess { _status.value = KosyncStatus.Saved }
                .onFailure { _status.value = KosyncStatus.Failed(KosyncFailure.Server, it.message) }
        }
    }

    fun check(settings: KosyncSettings) {
        viewModelScope.launch {
            _status.value = null
            // Проверяем введённые значения, не заменяя ими сохранённые до успеха.
            try {
                val username = repository.checkConnection(settings)
                _status.value = KosyncStatus.Connected(username)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _status.value = e.toStatus()
            }
        }
    }

    private fun Throwable.toStatus(): KosyncStatus.Failed = when (this) {
        is KosyncHttpException -> when (code) {
            401, 403 -> KosyncStatus.Failed(KosyncFailure.Unauthorized)
            404 -> KosyncStatus.Failed(KosyncFailure.NotFound)
            else -> KosyncStatus.Failed(KosyncFailure.Server, kosyncServerMessage(detail) ?: "HTTP $code")
        }

        is UnknownHostException, is ConnectException, is SocketTimeoutException ->
            KosyncStatus.Failed(KosyncFailure.Network)

        is IOException -> KosyncStatus.Failed(KosyncFailure.Network, message)
        is IllegalArgumentException -> if (message.orEmpty().contains("Заполните")) {
            KosyncStatus.Failed(KosyncFailure.NotConfigured)
        } else {
            KosyncStatus.Failed(KosyncFailure.Server, message)
        }

        else -> KosyncStatus.Failed(KosyncFailure.Server, message)
    }
}

@Composable
fun KosyncSettingsTab(viewModel: KosyncSettingsViewModel = viewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()

    var server by remember(settings) { mutableStateOf(settings.serverUrl) }
    var username by remember(settings) { mutableStateOf(settings.username) }
    var password by remember(settings) { mutableStateOf(settings.password) }
    var enabled by remember(settings) { mutableStateOf(settings.enabled) }
    var conflict by remember(settings) { mutableStateOf(settings.conflict) }
    var checksum by remember(settings) { mutableStateOf(settings.checksum) }
    var allowInsecureHttp by remember(settings) { mutableStateOf(settings.allowInsecureHttp) }
    var passwordVisible by remember { mutableStateOf(false) }

    fun edited() = KosyncSettings(
        serverUrl = server,
        username = username,
        password = password,
        enabled = enabled,
        conflict = conflict,
        checksum = checksum,
        allowInsecureHttp = allowInsecureHttp,
        passwordUnavailable = settings.passwordUnavailable && password.isEmpty(),
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.kosync), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.kosync_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OutlinedTextField(
            value = server,
            onValueChange = { server = it },
            label = { Text(stringResource(R.string.kosync_server)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (NetworkPolicy.requiresInsecureConfirmation(server)) {
            Text(
                stringResource(R.string.network_http_password_warning),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = allowInsecureHttp,
                    onCheckedChange = { allowInsecureHttp = it },
                )
                Text(stringResource(R.string.network_http_confirm))
            }
        }
        if (settings.passwordUnavailable && password.isEmpty()) {
            Text(
                stringResource(R.string.kosync_password_unavailable),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text(stringResource(R.string.kosync_login)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text(stringResource(R.string.kosync_password)) },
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

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.kosync_enabled))
                Text(
                    stringResource(R.string.kosync_enabled_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = enabled, onCheckedChange = { enabled = it })
        }

        Text(stringResource(R.string.kosync_conflict), style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = conflict == KosyncConflict.Newest,
                onClick = { conflict = KosyncConflict.Newest },
                label = { Text(stringResource(R.string.kosync_conflict_newest)) },
            )
            FilterChip(
                selected = conflict == KosyncConflict.Ask,
                onClick = { conflict = KosyncConflict.Ask },
                label = { Text(stringResource(R.string.kosync_conflict_ask)) },
            )
        }
        Text(
            stringResource(R.string.kosync_conflict_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Text(stringResource(R.string.kosync_checksum), style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = checksum == KosyncChecksum.Content,
                onClick = { checksum = KosyncChecksum.Content },
                label = { Text(stringResource(R.string.kosync_checksum_content)) },
            )
            FilterChip(
                selected = checksum == KosyncChecksum.FileName,
                onClick = { checksum = KosyncChecksum.FileName },
                label = { Text(stringResource(R.string.kosync_checksum_filename)) },
            )
        }
        Text(
            stringResource(R.string.kosync_checksum_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { viewModel.save(edited()) }) {
                Text(stringResource(R.string.save))
            }
            TextButton(onClick = { viewModel.check(edited()) }) {
                Text(stringResource(R.string.kosync_check))
            }
        }

        status?.let { value ->
            val (text, error) = when (value) {
                KosyncStatus.Saved -> stringResource(R.string.kosync_saved) to false
                is KosyncStatus.Connected -> stringResource(R.string.kosync_connected, value.username) to false
                is KosyncStatus.Failed -> when (value.reason) {
                    KosyncFailure.NotConfigured ->
                        stringResource(R.string.kosync_error_not_configured) to true

                    KosyncFailure.Unauthorized ->
                        stringResource(R.string.kosync_error_unauthorized) to true

                    KosyncFailure.NotFound ->
                        stringResource(R.string.kosync_error_not_found) to true

                    KosyncFailure.Network ->
                        stringResource(R.string.kosync_error_network) to true

                    KosyncFailure.Server ->
                        stringResource(R.string.kosync_error_server, value.detail ?: "?") to true
                }
            }
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
        }
    }
}
