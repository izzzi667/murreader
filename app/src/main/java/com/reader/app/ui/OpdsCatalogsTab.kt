package com.reader.app.ui

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.reader.app.R
import com.reader.app.data.CertificateTrustMode
import com.reader.app.data.NetworkPolicy
import com.reader.app.data.OpdsCatalog
import com.reader.app.data.OpdsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Управление списком OPDS-каталогов из настроек. */
class OpdsCatalogsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = OpdsRepository(application)

    val catalogs: StateFlow<List<OpdsCatalog>> = repository.catalogs()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun save(catalog: OpdsCatalog) {
        viewModelScope.launch {
            try {
                val saved = repository.saveCatalog(catalog)
                _message.value = text(R.string.opds_catalog_saved, saved.name)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _message.value = text(R.string.opds_catalog_save_failed, e.message ?: text(R.string.opds_error_unknown))
            }
        }
    }

    fun delete(catalog: OpdsCatalog) {
        viewModelScope.launch {
            try {
                repository.deleteCatalog(catalog.id)
                _message.value = text(R.string.opds_catalog_deleted)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _message.value = text(R.string.opds_catalog_delete_failed, e.message ?: text(R.string.opds_error_unknown))
            }
        }
    }

    fun consumeMessage() {
        _message.value = null
    }

    private fun text(id: Int, vararg args: Any): String =
        getApplication<Application>().getString(id, *args)
}

@Composable
fun OpdsCatalogsTab(viewModel: OpdsCatalogsViewModel = viewModel()) {
    val catalogs by viewModel.catalogs.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<OpdsCatalog?>(null) }
    var adding by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<OpdsCatalog?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.opds_catalogs), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.opds_catalogs_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (catalogs.isEmpty()) {
            Text(
                stringResource(R.string.opds_empty_catalogs),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            catalogs.forEach { catalog ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(
                        MurIcons.Cloud,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(catalog.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            catalog.url,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (catalog.passwordUnavailable) {
                            Text(
                                stringResource(R.string.opds_password_unavailable_short),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    IconButton(onClick = { editing = catalog }) {
                        AppIcon(MurIcons.Edit, contentDescription = stringResource(R.string.opds_edit_catalog))
                    }
                    IconButton(onClick = { pendingDelete = catalog }) {
                        AppIcon(MurIcons.Delete, contentDescription = stringResource(R.string.delete))
                    }
                }
                HorizontalDivider()
            }
        }

        OutlinedButton(onClick = { adding = true }) {
            AppIcon(MurIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.opds_add_catalog))
        }

        message?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
    }

    if (adding || editing != null) {
        CatalogEditorDialog(
            initial = editing,
            onDismiss = {
                adding = false
                editing = null
            },
            onSave = { catalog ->
                viewModel.save(catalog)
                adding = false
                editing = null
            },
        )
    }

    pendingDelete?.let { catalog ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.opds_delete_catalog)) },
            text = { Text(stringResource(R.string.opds_delete_catalog_confirm, catalog.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.delete(catalog)
                        pendingDelete = null
                    },
                ) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

/** Небольшой мостик, чтобы не тянуть lifecycle-импорт в каждый файл настроек. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CatalogEditorDialog(
    initial: OpdsCatalog?,
    onDismiss: () -> Unit,
    onSave: (OpdsCatalog) -> Unit,
) {
    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var url by remember(initial) { mutableStateOf(initial?.url ?: "https://") }
    var username by remember(initial) { mutableStateOf(initial?.username.orEmpty()) }
    var password by remember(initial) { mutableStateOf(initial?.password.orEmpty()) }
    var trustMode by remember(initial) {
        mutableStateOf(initial?.certificateTrust ?: CertificateTrustMode.System)
    }
    var customCertificate by remember(initial) {
        mutableStateOf(initial?.customCertificate.orEmpty())
    }
    var allowInsecureHttp by remember(initial) {
        mutableStateOf(initial?.allowInsecureHttp ?: false)
    }
    var passwordUnavailable by remember(initial) {
        mutableStateOf(initial?.passwordUnavailable ?: false)
    }
    var passwordVisible by remember { mutableStateOf(false) }
    val trimmedUrl = url.trim()
    val lowerUrl = trimmedUrl.lowercase()
    val hasValidScheme = !trimmedUrl.contains("://") ||
        lowerUrl.startsWith("http://") || lowerUrl.startsWith("https://")
    val urlRest = (if (trimmedUrl.contains("://")) trimmedUrl.substringAfter("://") else trimmedUrl).trim()
    val urlValid = hasValidScheme && urlRest.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (initial == null) R.string.opds_new_catalog else R.string.opds_edit_catalog,
                ),
            )
        },
        text = {
            Column(
                Modifier
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.opds_catalog_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.opds_catalog_url)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (NetworkPolicy.requiresInsecureConfirmation(trimmedUrl)) {
                    Text(
                        stringResource(R.string.network_http_warning),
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
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(R.string.opds_login)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (passwordUnavailable && password.isEmpty()) {
                    Text(
                        stringResource(R.string.opds_password_unavailable),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        if (it.isNotEmpty()) passwordUnavailable = false
                    },
                    label = { Text(stringResource(R.string.opds_password)) },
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
                                    if (passwordVisible) R.string.opds_hide_password else R.string.opds_show_password,
                                ),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                CertificateTrustFields(
                    mode = trustMode,
                    customCertificate = customCertificate,
                    onModeChange = { trustMode = it },
                    onCustomChange = { customCertificate = it },
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        OpdsCatalog(
                            id = initial?.id.orEmpty(),
                            name = name,
                            url = url,
                            username = username,
                            password = password,
                            certificateTrust = trustMode,
                            customCertificate = customCertificate.trim(),
                            allowInsecureHttp = allowInsecureHttp,
                            passwordUnavailable = passwordUnavailable && password.isEmpty(),
                        ),
                    )
                },
                enabled = urlValid &&
                    (!NetworkPolicy.requiresInsecureConfirmation(trimmedUrl) || allowInsecureHttp),
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
