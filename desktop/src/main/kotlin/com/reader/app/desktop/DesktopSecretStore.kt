package com.reader.app.desktop

import java.io.File
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Шифрование секретов в `settings.json` ключом из `secret.key` (права 0600).
 *
 * Защищает пароли API, KOSync, OPDS и OAuth-токены Google Drive от чтения
 * файла настроек посторонними на диске и в резервных копиях каталога.
 * Это не Keystore: ключ лежит рядом, но отдельным файлом с ограниченным доступом.
 */
internal object DesktopSecretStore {
    private const val PREFIX = "enc:v1:"
    private const val ALGORITHM = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private val random = SecureRandom()

    private val keyFile: File get() = File(AppDirs.data, "secret.key")

    private fun key(): SecretKeySpec {
        val file = keyFile
        val bytes = if (file.isFile) {
            runCatching { file.readBytes() }.getOrNull()
        } else {
            null
        }
        val keyBytes = if (bytes != null && bytes.size == 32) {
            bytes
        } else {
            ByteArray(32).also {
                random.nextBytes(it)
                file.parentFile?.mkdirs()
                runCatching {
                    file.writeBytes(it)
                    restrictToOwner(file)
                }
            }
        }
        return SecretKeySpec(keyBytes, "AES")
    }

    fun encrypt(value: String): String {
        if (value.isEmpty() || value.startsWith(PREFIX)) return value
        return runCatching {
            val iv = ByteArray(IV_BYTES).also(random::nextBytes)
            val cipher = Cipher.getInstance(ALGORITHM)
            cipher.init(Cipher.ENCRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
            val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
            val payload = Base64.getEncoder().encodeToString(iv + encrypted)
            PREFIX + payload
        }.getOrDefault(value)
    }

    private fun protectSecret(value: String): String = when {
        value.isEmpty() || value.startsWith(PREFIX) -> value
        else -> encrypt(value)
    }

    private fun unprotectSecret(value: String): String = when {
        value.startsWith(PREFIX) -> decrypt(value)
        else -> value
    }

    fun decrypt(value: String): String {
        if (!value.startsWith(PREFIX)) return value
        return runCatching {
            val raw = Base64.getDecoder().decode(value.removePrefix(PREFIX))
            val iv = raw.copyOfRange(0, IV_BYTES)
            val encrypted = raw.copyOfRange(IV_BYTES, raw.size)
            val cipher = Cipher.getInstance(ALGORITHM)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        }.getOrElse { error ->
            // Ключ потерян/повреждён: не подменяем секрет пустой строкой, иначе
            // следующее сохранение настроек затрёт шифротекст. вернём маркер как есть.
            com.reader.app.data.AppLog.warn(
                "DesktopSecretStore",
                "Не удалось расшифровать секрет в settings.json",
                error,
            )
            value
        }
    }

    /** Шифрует секретные поля настроек перед записью в файл. */
    fun protect(settings: DesktopSettings): DesktopSettings = settings.copy(
        reader = settings.reader.copy(
            ttsApiKey = encrypt(settings.reader.ttsApiKey),
            deeplApiKey = encrypt(settings.reader.deeplApiKey),
            yandexApiKey = encrypt(settings.reader.yandexApiKey),
            libreTranslateApiKey = encrypt(settings.reader.libreTranslateApiKey),
        ),
        kosync = settings.kosync.copy(password = encrypt(settings.kosync.password)),
        drive = settings.drive.copy(
            clientSecret = encrypt(settings.drive.clientSecret),
            refreshToken = encrypt(settings.drive.refreshToken),
            accessToken = encrypt(settings.drive.accessToken),
            encryptionPassword = encrypt(settings.drive.encryptionPassword),
            // В базе слияния настроек могут лежать ключи API и пароли OPDS/KOSync.
            settingsSyncBase = settings.drive.settingsSyncBase.mapValues { encrypt(it.value) },
        ),
        opdsCatalogs = settings.opdsCatalogs.map { catalog ->
            catalog.copy(password = protectSecret(catalog.password))
        },
    )

    /** Расшифровывает секретные поля после чтения файла настроек. */
    fun unprotect(settings: DesktopSettings): DesktopSettings = settings.copy(
        reader = settings.reader.copy(
            ttsApiKey = decrypt(settings.reader.ttsApiKey),
            deeplApiKey = decrypt(settings.reader.deeplApiKey),
            yandexApiKey = decrypt(settings.reader.yandexApiKey),
            libreTranslateApiKey = decrypt(settings.reader.libreTranslateApiKey),
        ),
        kosync = settings.kosync.copy(password = decrypt(settings.kosync.password)),
        drive = settings.drive.copy(
            clientSecret = decrypt(settings.drive.clientSecret),
            refreshToken = decrypt(settings.drive.refreshToken),
            accessToken = decrypt(settings.drive.accessToken),
            encryptionPassword = decrypt(settings.drive.encryptionPassword),
            settingsSyncBase = settings.drive.settingsSyncBase.mapValues { decrypt(it.value) },
        ),
        opdsCatalogs = settings.opdsCatalogs.map { catalog ->
            catalog.copy(password = unprotectSecret(catalog.password))
        },
    )
}
