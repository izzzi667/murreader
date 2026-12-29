package com.reader.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reader.app.R
import com.reader.app.data.NetworkPolicy
import com.reader.app.data.ReaderSettings
import com.reader.app.data.TranslationClient
import com.reader.app.data.TranslationEngine
import com.reader.app.data.TranslationException
import com.reader.app.data.TranslationFailure
import com.reader.app.data.TranslationLanguage
import com.reader.app.data.TranslationResult
import com.reader.app.data.translationConfig
import kotlinx.coroutines.CancellationException
import java.io.IOException

// ---------- Названия языков ----------

@Composable
internal fun translationLanguageLabel(language: TranslationLanguage): String =
    stringResource(
        when (language) {
            TranslationLanguage.Russian -> R.string.language_russian
            TranslationLanguage.English -> R.string.language_english
            TranslationLanguage.German -> R.string.language_german
            TranslationLanguage.French -> R.string.language_french
            TranslationLanguage.Spanish -> R.string.language_spanish
            TranslationLanguage.Italian -> R.string.language_italian
            TranslationLanguage.Portuguese -> R.string.language_portuguese
            TranslationLanguage.Polish -> R.string.language_polish
            TranslationLanguage.Ukrainian -> R.string.language_ukrainian
            TranslationLanguage.Turkish -> R.string.language_turkish
            TranslationLanguage.Chinese -> R.string.language_chinese
            TranslationLanguage.Japanese -> R.string.language_japanese
            TranslationLanguage.Korean -> R.string.language_korean
        },
    )

/** Язык по коду ответа сервера (`en`, `zh-CN`, `DE` и т. п.). */
internal fun translationLanguageForCode(code: String?): TranslationLanguage? {
    val normalized = code?.trim()?.lowercase()?.substringBefore('-') ?: return null
    if (normalized.isEmpty()) return null
    return TranslationLanguage.entries.firstOrNull {
        it.code.substringBefore('-').lowercase() == normalized
    }
}

/** Кнопка выбора языка перевода с выпадающим списком. */
@Composable
internal fun TranslationLanguageDropdown(
    selected: TranslationLanguage,
    onSelect: (TranslationLanguage) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        TextButton(onClick = { open = true }) {
            Text(
                stringResource(R.string.translate_to) + ": " + translationLanguageLabel(selected),
            )
            AppIcon(
                MurIcons.ChevronRight,
                contentDescription = null,
                modifier = Modifier
                    .padding(start = 4.dp)
                    .size(18.dp)
                    .rotate(90f),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            TranslationLanguage.entries.forEach { language ->
                DropdownMenuItem(
                    text = { Text(translationLanguageLabel(language)) },
                    onClick = {
                        open = false
                        onSelect(language)
                    },
                )
            }
        }
    }
}

// ---------- Лист перевода выделенного текста ----------

private sealed interface TranslationSheetState {
    data object Loading : TranslationSheetState
    data class Done(val result: TranslationResult) : TranslationSheetState
    data class Failed(val error: Throwable) : TranslationSheetState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranslationSheet(
    text: String,
    settings: ReaderSettings,
    onTargetChange: (TranslationLanguage) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val client = remember { TranslationClient() }
    var attempt by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<TranslationSheetState>(TranslationSheetState.Loading) }
    var copied by remember { mutableStateOf(false) }
    val config = settings.translationConfig()

    LaunchedEffect(text, config, attempt) {
        state = TranslationSheetState.Loading
        copied = false
        state = try {
            val result = client.translate(text, config)
            com.reader.app.data.ReadingStatsRepository.get(context)
                .recordFeature(com.reader.app.data.ProgressFeature.Translation)
            TranslationSheetState.Done(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TranslationSheetState.Failed(e)
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(
                    MurIcons.Translate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.size(10.dp))
                Text(
                    stringResource(R.string.translate_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) {
                    AppIcon(MurIcons.Close, contentDescription = stringResource(R.string.close))
                }
            }
            Text(
                text,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TranslationLanguageDropdown(
                selected = settings.translationTarget,
                onSelect = onTargetChange,
            )
            HorizontalDivider()
            when (val current = state) {
                TranslationSheetState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Spacer(Modifier.size(10.dp))
                    Text(
                        stringResource(R.string.translate_loading),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                is TranslationSheetState.Failed -> Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        translationErrorMessage(current.error),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = { attempt++ }) {
                        Text(stringResource(R.string.translate_retry))
                    }
                }

                is TranslationSheetState.Done -> {
                    val result = current.result
                    val detected = translationLanguageForCode(result.detectedSource)
                    if (detected != null && detected != settings.translationTarget) {
                        Text(
                            stringResource(
                                R.string.translate_detected,
                                translationLanguageLabel(detected),
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    SelectionContainer {
                        Text(result.text, style = MaterialTheme.typography.bodyLarge)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(result.text))
                                copied = true
                            },
                        ) {
                            AppIcon(
                                MurIcons.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                stringResource(
                                    if (copied) R.string.translate_copied else R.string.copy,
                                ),
                                Modifier.padding(start = 6.dp),
                            )
                        }
                        TextButton(onClick = { shareText(context, result.text) }) {
                            AppIcon(
                                MurIcons.Share,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(stringResource(R.string.share), Modifier.padding(start = 6.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun translationErrorMessage(error: Throwable): String = when (error) {
    is TranslationException -> when (error.failure) {
        TranslationFailure.MissingConfig -> stringResource(R.string.translate_error_config)
        TranslationFailure.Unauthorized -> stringResource(R.string.translate_error_auth)
        TranslationFailure.RateLimited -> stringResource(R.string.translate_error_rate)
        TranslationFailure.BadResponse -> stringResource(R.string.translate_error_bad)
        TranslationFailure.Server -> when {
            error.httpCode != null && !error.detail.isNullOrBlank() ->
                stringResource(R.string.translate_error_server_detail, error.httpCode, error.detail)

            error.httpCode != null ->
                stringResource(R.string.translate_error_server, error.httpCode)

            else -> stringResource(R.string.translate_error_unknown)
        }
    }

    is IOException -> stringResource(R.string.translate_error_network)
    else -> stringResource(R.string.translate_error_unknown)
}

// ---------- Настройки перевода ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TranslationSettingsSection(settings: ReaderSettings, actions: SettingsActions) {
    var deeplKey by rememberSaveable { mutableStateOf(settings.deeplApiKey) }
    var yandexKey by rememberSaveable { mutableStateOf(settings.yandexApiKey) }
    var yandexFolder by rememberSaveable { mutableStateOf(settings.yandexFolderId) }
    var libreUrl by rememberSaveable { mutableStateOf(settings.libreTranslateUrl) }
    var libreKey by rememberSaveable { mutableStateOf(settings.libreTranslateApiKey) }

    LaunchedEffect(deeplKey) {
        if (deeplKey.trim() != settings.deeplApiKey) actions.setDeeplApiKey(deeplKey)
    }
    LaunchedEffect(yandexKey) {
        if (yandexKey.trim() != settings.yandexApiKey) actions.setYandexApiKey(yandexKey)
    }
    LaunchedEffect(yandexFolder) {
        if (yandexFolder.trim() != settings.yandexFolderId) actions.setYandexFolderId(yandexFolder)
    }
    LaunchedEffect(libreUrl) {
        if (libreUrl.trim() != settings.libreTranslateUrl) actions.setLibreTranslateUrl(libreUrl)
    }
    LaunchedEffect(libreKey) {
        if (libreKey.trim() != settings.libreTranslateApiKey) actions.setLibreTranslateApiKey(libreKey)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.translate_settings), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.translate_settings_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            stringResource(R.string.translate_engine_label),
            style = MaterialTheme.typography.titleSmall,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TranslationEngine.entries.forEach { engine ->
                FilterChip(
                    selected = settings.translationEngine == engine,
                    onClick = { actions.setTranslationEngine(engine) },
                    label = { Text(stringResource(translationEngineLabelRes(engine))) },
                )
            }
        }
        Text(
            stringResource(translationEngineHintRes(settings.translationEngine)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TranslationLanguageDropdown(
            selected = settings.translationTarget,
            onSelect = actions::setTranslationTarget,
        )
        when (settings.translationEngine) {
            TranslationEngine.Google -> Unit

            TranslationEngine.DeepL -> SecretField(
                value = deeplKey,
                onValueChange = { deeplKey = it },
                label = stringResource(R.string.translate_deepl_key),
            )

            TranslationEngine.Yandex -> {
                SecretField(
                    value = yandexKey,
                    onValueChange = { yandexKey = it },
                    label = stringResource(R.string.translate_yandex_key),
                )
                OutlinedTextField(
                    value = yandexFolder,
                    onValueChange = { yandexFolder = it },
                    label = { Text(stringResource(R.string.translate_yandex_folder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            TranslationEngine.LibreTranslate -> {
                OutlinedTextField(
                    value = libreUrl,
                    onValueChange = { libreUrl = it },
                    label = { Text(stringResource(R.string.translate_libre_url)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (NetworkPolicy.requiresInsecureConfirmation(libreUrl)) {
                    Text(
                        stringResource(R.string.network_http_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = settings.libreAllowInsecureHttp,
                            onCheckedChange = actions::setLibreAllowInsecureHttp,
                        )
                        Text(stringResource(R.string.network_http_confirm))
                    }
                }
                SecretField(
                    value = libreKey,
                    onValueChange = { libreKey = it },
                    label = stringResource(R.string.translate_libre_key),
                )
            }
        }
    }
}

@Composable
private fun SecretField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (visible) {
            VisualTransformation.None
        } else {
            PasswordVisualTransformation()
        },
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                AppIcon(
                    if (visible) MurIcons.VisibilityOff else MurIcons.Visibility,
                    contentDescription = stringResource(
                        if (visible) R.string.translate_hide_key else R.string.translate_show_key,
                    ),
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun translationEngineLabelRes(engine: TranslationEngine): Int = when (engine) {
    TranslationEngine.Google -> R.string.translate_engine_google
    TranslationEngine.DeepL -> R.string.translate_engine_deepl
    TranslationEngine.Yandex -> R.string.translate_engine_yandex
    TranslationEngine.LibreTranslate -> R.string.translate_engine_libre
}

private fun translationEngineHintRes(engine: TranslationEngine): Int = when (engine) {
    TranslationEngine.Google -> R.string.translate_engine_google_hint
    TranslationEngine.DeepL -> R.string.translate_engine_deepl_hint
    TranslationEngine.Yandex -> R.string.translate_engine_yandex_hint
    TranslationEngine.LibreTranslate -> R.string.translate_engine_libre_hint
}
