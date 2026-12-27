package com.reader.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Пароль нужен, но не задан: зашифрованные файлы в Drive нельзя прочитать. */
class SyncPasswordRequiredException : IOException("Требуется пароль синхронизации")

/** Не удалось расшифровать файл: неверный пароль или повреждённые данные. */
open class SyncDecryptionException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** Пароль не подошёл: тег AES-GCM не сошёлся, данные, скорее всего, целы. */
class SyncWrongPasswordException : SyncDecryptionException("Неверный пароль синхронизации")

/**
 * Конверт файла синхронизации в Google Drive.
 *
 * Служебные поля (вид данных, устройство, время) остаются открытыми, а полезная
 * нагрузка — JSON с данными — при заданном пароле шифруется AES-256-GCM. Ключ
 * получается из пароля через PBKDF2-HMAC-SHA256 со случайной солью, поэтому один
 * и тот же пароль на разных устройствах даёт разные файлы, но расшифровывается
 * на любом из них.
 */
@Serializable
data class SyncEnvelope(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val kind: String,
    val deviceId: String,
    val updatedAt: Long,
    val encrypted: Boolean = false,
    val kdf: String? = null,
    val iterations: Int? = null,
    val salt: String? = null,
    val iv: String? = null,
    val cipher: String? = null,
    /** Открытый JSON или base64 шифротекста. */
    val payload: String,
) {
    companion object {
        const val FORMAT = "murreader-sync"
        const val VERSION = 1
    }
}

/** Заголовок бинарного файла синхронизации (книги, обложки, картинки фотоцитат). */
@Serializable
data class SyncBinaryHeader(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val encrypted: Boolean = false,
    val kdf: String? = null,
    val iterations: Int? = null,
    val salt: String? = null,
    val iv: String? = null,
    val cipher: String? = null,
) {
    companion object {
        const val FORMAT = "murreader-sync-binary"
        const val VERSION = 1
    }
}

/** Содержимое расшифрованного JSON-конверта. */
data class SyncEnvelopeData(
    val kind: String,
    val deviceId: String,
    val updatedAt: Long,
    val payload: String,
)

object DriveSyncCrypto {

    private const val KDF = "PBKDF2WithHmacSHA256"
    private const val CIPHER = "AES/GCM/NoPadding"
    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val GCM_TAG_BITS = 128

    /** Число итераций PBKDF2: заметно замедляет перебор пароля в облаке. */
    const val PBKDF2_ITERATIONS = 210_000

    // При расшифровке допускаем только безопасный диапазон: старые файлы с меньшим
    // числом итераций останутся читаемыми после повышения PBKDF2_ITERATIONS, а
    // подменённый файл не сможет заставить устройство считать миллиарды итераций.
    private const val PBKDF2_MIN_ITERATIONS = 100_000
    private const val PBKDF2_MAX_ITERATIONS = 1_000_000

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val random = SecureRandom()

    fun encryptEnvelope(
        kind: String,
        deviceId: String,
        updatedAt: Long,
        payloadJson: String,
        password: String?,
    ): SyncEnvelope {
        val secret = password?.takeIf { it.isNotEmpty() }
            ?: return SyncEnvelope(
                kind = kind,
                deviceId = deviceId,
                updatedAt = updatedAt,
                payload = payloadJson,
            )
        val salt = randomBytes(SALT_BYTES)
        val iv = randomBytes(IV_BYTES)
        val cipher = cipher(Cipher.ENCRYPT_MODE, secret, salt, PBKDF2_ITERATIONS, iv)
        val encrypted = cipher.doFinal(payloadJson.toByteArray(Charsets.UTF_8))
        return SyncEnvelope(
            kind = kind,
            deviceId = deviceId,
            updatedAt = updatedAt,
            encrypted = true,
            kdf = KDF,
            iterations = PBKDF2_ITERATIONS,
            salt = Base64.getEncoder().encodeToString(salt),
            iv = Base64.getEncoder().encodeToString(iv),
            cipher = CIPHER,
            payload = Base64.getEncoder().encodeToString(encrypted),
        )
    }

    fun encodeEnvelope(envelope: SyncEnvelope): String =
        json.encodeToString(envelope)

    fun decodeEnvelope(text: String): SyncEnvelope {
        val envelope = runCatching { json.decodeFromString<SyncEnvelope>(text) }.getOrElse { e ->
            throw SyncDecryptionException("Файл синхронизации повреждён", e)
        }
        if (envelope.format != SyncEnvelope.FORMAT || envelope.version != SyncEnvelope.VERSION) {
            throw SyncDecryptionException("Неподдерживаемый формат файла синхронизации")
        }
        return envelope
    }

    /** Расшифровывает конверт и возвращает исходный JSON. */
    fun decryptEnvelope(envelope: SyncEnvelope, password: String?): SyncEnvelopeData {
        if (!envelope.encrypted) {
            return SyncEnvelopeData(envelope.kind, envelope.deviceId, envelope.updatedAt, envelope.payload)
        }
        val secret = password?.takeIf { it.isNotEmpty() }
            ?: throw SyncPasswordRequiredException()
        val salt = envelope.salt?.decodeBase64("соль") ?: throw SyncDecryptionException("Нет соли")
        val iv = envelope.iv?.decodeBase64("вектор") ?: throw SyncDecryptionException("Нет вектора")
        val data = envelope.payload.decodeBase64("шифротекст")
        validateEncryptionParameters(envelope.kdf, envelope.cipher, envelope.iterations, salt, iv)
        val iterations = envelope.iterations
            ?: throw SyncDecryptionException("Неподдерживаемые параметры шифрования")
        val cipher = cipher(Cipher.DECRYPT_MODE, secret, salt, iterations, iv)
        val plain = try {
            cipher.doFinal(data)
        } catch (e: AEADBadTagException) {
            throw SyncWrongPasswordException()
        } catch (e: Exception) {
            throw SyncDecryptionException("Не удалось расшифровать данные", e)
        }
        return SyncEnvelopeData(
            kind = envelope.kind,
            deviceId = envelope.deviceId,
            updatedAt = envelope.updatedAt,
            payload = String(plain, Charsets.UTF_8),
        )
    }

    /**
     * Пишет бинарный файл: строка JSON-заголовка, перевод строки, затем содержимое
     * (при пароле — шифротекст AES/GCM). Так книги любого размера шифруются потоково
     * и не требуют держать файл целиком в памяти.
     */
    fun encryptBinary(input: File, output: File, password: String?) {
        val secret = password?.takeIf { it.isNotEmpty() }
        val header: SyncBinaryHeader
        val cipher: Cipher?
        if (secret == null) {
            header = SyncBinaryHeader()
            cipher = null
        } else {
            val salt = randomBytes(SALT_BYTES)
            val iv = randomBytes(IV_BYTES)
            cipher = cipher(Cipher.ENCRYPT_MODE, secret, salt, PBKDF2_ITERATIONS, iv)
            header = SyncBinaryHeader(
                encrypted = true,
                kdf = KDF,
                iterations = PBKDF2_ITERATIONS,
                salt = Base64.getEncoder().encodeToString(salt),
                iv = Base64.getEncoder().encodeToString(iv),
                cipher = CIPHER,
            )
        }
        val headerLine = (json.encodeToString(header) + "\n").toByteArray(Charsets.UTF_8)
        output.parentFile?.mkdirs()
        FileOutputStream(output).use { out ->
            out.write(headerLine)
            if (cipher == null) {
                input.inputStream().use { it.copyTo(out) }
            } else {
                val cos = CipherOutputStream(out, cipher)
                input.inputStream().use { it.copyTo(cos) }
                cos.close()
            }
        }
    }

    /** Читает бинарный файл, записанный [encryptBinary]; при ошибке удаляет output. */
    fun decryptBinary(input: File, output: File, password: String?) {
        output.parentFile?.mkdirs()
        try {
            BufferedInputStream(FileInputStream(input)).use { stream ->
                val headerBytes = readHeaderLine(stream)
                val header = runCatching {
                    json.decodeFromString<SyncBinaryHeader>(String(headerBytes, Charsets.UTF_8))
                }.getOrElse { e ->
                    throw SyncDecryptionException("Файл синхронизации повреждён", e)
                }
                if (header.format != SyncBinaryHeader.FORMAT || header.version != SyncBinaryHeader.VERSION) {
                    throw SyncDecryptionException("Неподдерживаемый формат файла синхронизации")
                }
                if (!header.encrypted) {
                    FileOutputStream(output).use { out -> stream.copyTo(out) }
                    return
                }
                val secret = password?.takeIf { it.isNotEmpty() }
                    ?: throw SyncPasswordRequiredException()
                val salt = header.salt?.decodeBase64("соль") ?: throw SyncDecryptionException("Нет соли")
                val iv = header.iv?.decodeBase64("вектор") ?: throw SyncDecryptionException("Нет вектора")
                validateEncryptionParameters(header.kdf, header.cipher, header.iterations, salt, iv)
                val iterations = header.iterations
                    ?: throw SyncDecryptionException("Неподдерживаемые параметры шифрования")
                val cipher = cipher(Cipher.DECRYPT_MODE, secret, salt, iterations, iv)
                val cipherStream = CipherInputStream(stream, cipher)
                try {
                    FileOutputStream(output).use { out -> cipherStream.copyTo(out) }
                } catch (e: IOException) {
                    throw wrapDecryptError(e)
                }
            }
        } catch (e: Throwable) {
            output.delete()
            throw when (e) {
                is SyncPasswordRequiredException, is SyncDecryptionException -> e
                is IOException -> wrapDecryptError(e)
                else -> SyncDecryptionException("Не удалось расшифровать файл", e)
            }
        }
    }

    fun sha256Hex(file: File): String = withDigest {
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                it.update(buffer, 0, read)
            }
        }
    }

    fun sha256Hex(bytes: ByteArray): String = withDigest { it.update(bytes) }

    fun md5Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun withDigest(update: (MessageDigest) -> Unit): String {
        val digest = MessageDigest.getInstance("SHA-256")
        update(digest)
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun readHeaderLine(stream: BufferedInputStream): ByteArray {
        val buffer = java.io.ByteArrayOutputStream()
        while (true) {
            val b = stream.read()
            if (b < 0) throw SyncDecryptionException("Файл синхронизации повреждён")
            if (b == '\n'.code) return buffer.toByteArray()
            if (buffer.size() > 4096) throw SyncDecryptionException("Слишком длинный заголовок файла")
            buffer.write(b)
        }
    }

    private fun wrapDecryptError(e: IOException): SyncDecryptionException {
        val cause = generateSequence<Throwable>(e) { it.cause }.firstOrNull { it is AEADBadTagException }
        return if (cause != null) {
            SyncWrongPasswordException()
        } else {
            SyncDecryptionException("Не удалось расшифровать файл", e)
        }
    }

    private fun validateEncryptionParameters(
        kdf: String?,
        algorithm: String?,
        iterations: Int?,
        salt: ByteArray,
        iv: ByteArray,
    ) {
        if (kdf != KDF || algorithm != CIPHER ||
            iterations == null || iterations !in PBKDF2_MIN_ITERATIONS..PBKDF2_MAX_ITERATIONS ||
            salt.size != SALT_BYTES || iv.size != IV_BYTES
        ) {
            throw SyncDecryptionException("Неподдерживаемые параметры шифрования")
        }
    }

    private fun cipher(
        mode: Int,
        password: String,
        salt: ByteArray,
        iterations: Int,
        iv: ByteArray,
    ): Cipher {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, KEY_BITS)
        val keyBytes = SecretKeyFactory.getInstance(KDF).generateSecret(spec).encoded
        val key = SecretKeySpec(keyBytes, "AES")
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(mode, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher
    }

    private fun randomBytes(size: Int): ByteArray = ByteArray(size).also { random.nextBytes(it) }

    private fun String.decodeBase64(what: String): ByteArray =
        runCatching { Base64.getDecoder().decode(this) }
            .getOrElse { throw SyncDecryptionException("Повреждённая $what") }
}
