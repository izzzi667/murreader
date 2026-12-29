package com.reader.app.data

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Шифрование паролей внутри JSON-значений DataStore (`kosync_settings`, `opds_catalogs`).
 * Зашифрованный пароль помечается префиксом [PREFIX]; старые открытые значения
 * читаются и при миграции заменяются шифротекстом.
 */
object SecretJson {
    const val PREFIX = "vault:"
    private val json = Json { ignoreUnknownKeys = true }

    fun encodeKosync(settings: KosyncSettings, encrypt: (String) -> String): String =
        json.encodeToString(settings.copy(password = encryptField(settings.password, encrypt)))

    /** Возвращает настройки с расшифрованным паролем и признак найденного открытого пароля. */
    fun decodeKosync(
        raw: String?,
        decrypt: (String) -> String?,
    ): Pair<KosyncSettings, Boolean> {
        if (raw == null) return KosyncSettings() to false
        val decoded = runCatching { json.decodeFromString<KosyncSettings>(raw) }.getOrNull()
            ?: return KosyncSettings() to false
        val legacy = decoded.password.isNotEmpty() && !decoded.password.startsWith(PREFIX)
        return decoded.copy(password = decryptField(decoded.password, decrypt)) to legacy
    }

    fun encodeOpds(catalogs: List<OpdsCatalog>, encrypt: (String) -> String): String =
        json.encodeToString(catalogs.map { catalog ->
            catalog.copy(password = encryptField(catalog.password, encrypt))
        })

    fun decodeOpds(
        raw: String?,
        decrypt: (String) -> String?,
    ): Pair<List<OpdsCatalog>, Boolean> {
        if (raw == null) return emptyList<OpdsCatalog>() to false
        val decoded = runCatching { json.decodeFromString<List<OpdsCatalog>>(raw) }.getOrNull()
            ?: return emptyList<OpdsCatalog>() to false
        var legacy = false
        val result = decoded.map { catalog ->
            val url = if (catalog.url == "http://lib.ru/opds/") "https://lib.ru/opds/" else catalog.url
            if (url != catalog.url) legacy = true
            if (catalog.password.isNotEmpty() && !catalog.password.startsWith(PREFIX)) legacy = true
            catalog.copy(
                url = url,
                password = decryptField(catalog.password, decrypt),
            )
        }
        return result to legacy
    }

    /** Преобразует хранимый JSON в открытый для снапшота настроек Drive. */
    fun kosyncStorageToPlain(raw: String, decrypt: (String) -> String?): String =
        json.encodeToString(decodeKosync(raw, decrypt).first)

    fun opdsStorageToPlain(raw: String, decrypt: (String) -> String?): String =
        json.encodeToString(decodeOpds(raw, decrypt).first)

    fun kosyncPlainToStorage(raw: String, encrypt: (String) -> String): String {
        val settings = runCatching { json.decodeFromString<KosyncSettings>(raw) }.getOrNull()
            ?: return raw
        return encodeKosync(settings, encrypt)
    }

    fun opdsPlainToStorage(raw: String, encrypt: (String) -> String): String {
        val catalogs = runCatching { json.decodeFromString<List<OpdsCatalog>>(raw) }.getOrNull()
            ?: return raw
        return encodeOpds(catalogs, encrypt)
    }

    private fun encryptField(password: String, encrypt: (String) -> String): String = when {
        password.isEmpty() -> ""
        password.startsWith(PREFIX) -> password
        else -> PREFIX + encrypt(password)
    }

    private fun decryptField(value: String, decrypt: (String) -> String?): String = when {
        value.startsWith(PREFIX) -> decrypt(value.removePrefix(PREFIX)).orEmpty()
        else -> value
    }
}
