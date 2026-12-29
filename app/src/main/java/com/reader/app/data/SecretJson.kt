package com.reader.app.data

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Шифрование паролей внутри JSON-значений DataStore (`kosync_settings`, `opds_catalogs`).
 * Зашифрованный пароль помечается префиксом [PREFIX]; старые открытые значения
 * читаются и при миграции заменяются шифротекстом.
 *
 * Если шифротекст удалось только сохранить, но не расшифровать (потерян ключ
 * Android Keystore), пароль в памяти остаётся пустым с флагом `passwordUnavailable`,
 * а исходный шифротекст не затирается при следующем сохранении.
 */
object SecretJson {
    const val PREFIX = "vault:"
    private val json = Json { ignoreUnknownKeys = true }

    fun encodeKosync(settings: KosyncSettings, encrypt: (String) -> String): String =
        json.encodeToString(
            settings.copy(
                password = encryptField(settings.password, encrypt),
                passwordUnavailable = false,
            ),
        )

    /** Возвращает настройки с расшифрованным паролем и признак найденного открытого пароля. */
    fun decodeKosync(
        raw: String?,
        decrypt: (String) -> String?,
    ): Pair<KosyncSettings, Boolean> {
        if (raw == null) return KosyncSettings() to false
        val decoded = runCatching { json.decodeFromString<KosyncSettings>(raw) }.getOrNull()
            ?: return KosyncSettings() to false
        val rawPassword = decoded.password
        val legacy = rawPassword.isNotEmpty() && !rawPassword.startsWith(PREFIX)
        val (password, unavailable) = decodePassword(rawPassword, decrypt)
        return decoded.copy(password = password, passwordUnavailable = unavailable) to legacy
    }

    fun encodeOpds(catalogs: List<OpdsCatalog>, encrypt: (String) -> String): String =
        json.encodeToString(catalogs.map { catalog ->
            catalog.copy(
                password = encryptField(catalog.password, encrypt),
                passwordUnavailable = false,
            )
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
            val (password, unavailable) = decodePassword(catalog.password, decrypt)
            catalog.copy(
                url = url,
                password = password,
                passwordUnavailable = unavailable,
            )
        }
        return result to legacy
    }

    /** Преобразует хранимый JSON в открытый для снапшота настроек Drive. */
    fun kosyncStorageToPlain(raw: String, decrypt: (String) -> String?): String {
        val (settings, _) = decodeKosync(raw, decrypt)
        if (settings.passwordUnavailable) {
            // Не отправляем пустой пароль в облако вместо нерасшифрованного шифротекста.
            AppLog.warn("SecretJson", "Пароль KOSync не расшифрован; синхронизация настроек пропускает открытый пароль")
            return raw
        }
        return json.encodeToString(settings)
    }

    fun opdsStorageToPlain(raw: String, decrypt: (String) -> String?): String {
        val (catalogs, _) = decodeOpds(raw, decrypt)
        if (catalogs.any { it.passwordUnavailable }) {
            AppLog.warn("SecretJson", "Пароль OPDS не расшифрован; синхронизация настроек пропускает открытый пароль")
            return raw
        }
        return json.encodeToString(catalogs)
    }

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

    /** Исходный шифротекст пароля KOSync из хранимого JSON (для сохранения при сбое ключа). */
    fun rawEncryptedKosyncPassword(raw: String?): String? {
        if (raw == null) return null
        val password = runCatching { json.decodeFromString<KosyncSettings>(raw) }.getOrNull()?.password
        return password?.takeIf { it.startsWith(PREFIX) }
    }

    /** Исходные шифротексты паролей OPDS по id каталога. */
    fun rawEncryptedOpdsPasswords(raw: String?): Map<String, String> {
        if (raw == null) return emptyMap()
        val catalogs = runCatching { json.decodeFromString<List<OpdsCatalog>>(raw) }.getOrNull()
            ?: return emptyMap()
        return catalogs.mapNotNull { catalog ->
            catalog.password.takeIf { it.startsWith(PREFIX) }?.let { catalog.id to it }
        }.toMap()
    }

    private fun decodePassword(value: String, decrypt: (String) -> String?): Pair<String, Boolean> =
        when {
            value.isEmpty() -> "" to false
            value.startsWith(PREFIX) -> {
                val plain = decrypt(value.removePrefix(PREFIX))
                if (plain == null) "" to true else plain to false
            }
            else -> value to false
        }

    private fun encryptField(password: String, encrypt: (String) -> String): String = when {
        password.isEmpty() -> ""
        password.startsWith(PREFIX) -> password
        else -> PREFIX + encrypt(password)
    }
}
