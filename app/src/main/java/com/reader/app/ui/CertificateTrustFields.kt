package com.reader.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.reader.app.R
import com.reader.app.data.CertificateTrustMode

/** Единый выбор режима проверки TLS-сертификата для OPDS и Silero API. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CertificateTrustFields(
    mode: CertificateTrustMode,
    customCertificate: String,
    onModeChange: (CertificateTrustMode) -> Unit,
    onCustomChange: (String) -> Unit,
) {
    Text(
        stringResource(R.string.tls_mode_title),
        style = MaterialTheme.typography.titleSmall,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CertificateTrustMode.entries.forEach { option ->
            FilterChip(
                selected = mode == option,
                onClick = { onModeChange(option) },
                label = { Text(stringResource(tlsModeLabelRes(option))) },
            )
        }
    }
    when (mode) {
        CertificateTrustMode.System -> Text(
            stringResource(R.string.tls_mode_system_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        CertificateTrustMode.Custom -> {
            OutlinedTextField(
                value = customCertificate,
                onValueChange = onCustomChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.tls_custom_label)) },
                minLines = 2,
                maxLines = 5,
            )
            Text(
                stringResource(R.string.tls_mode_custom_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        CertificateTrustMode.Insecure -> Text(
            stringResource(R.string.tls_insecure_warning),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

private fun tlsModeLabelRes(mode: CertificateTrustMode): Int = when (mode) {
    CertificateTrustMode.System -> R.string.tls_mode_system
    CertificateTrustMode.Custom -> R.string.tls_mode_custom
    CertificateTrustMode.Insecure -> R.string.tls_mode_insecure
}
