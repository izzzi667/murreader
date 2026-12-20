package com.reader.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reader.app.R
import com.reader.app.data.CertificateTrustMode

/** Аккуратный компактный переключатель режима проверки TLS-сертификата. */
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
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        CertificateTrustMode.entries.forEach { option ->
            val selected = mode == option
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(
                        if (selected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surface,
                    )
                    .clickable { onModeChange(option) }
                    .padding(horizontal = 4.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(tlsModeLabelRes(option)),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    when (mode) {
        CertificateTrustMode.System -> Text(
            stringResource(R.string.tls_mode_system_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        CertificateTrustMode.Custom -> Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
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
