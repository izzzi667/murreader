package com.reader.app.data

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class DriveSyncCryptoTest {

    private lateinit var dir: File

    @Before
    fun setUp() {
        dir = File(System.getProperty("java.io.tmpdir"), "murreader-crypto-test-${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun envelopeEncryptedRoundTrip() {
        val payload = """{"books":[{"id":"b1","title":"Кот"}]}"""
        val envelope = DriveSyncCrypto.encryptEnvelope(
            kind = "library",
            deviceId = "device-a",
            updatedAt = 12345L,
            payloadJson = payload,
            password = "правильный пароль",
        )
        assertTrue(envelope.encrypted)
        assertNotEquals(payload, envelope.payload)
        val restored = DriveSyncCrypto.decodeEnvelope(DriveSyncCrypto.encodeEnvelope(envelope))
        val data = DriveSyncCrypto.decryptEnvelope(restored, "правильный пароль")
        assertEquals("library", data.kind)
        assertEquals("device-a", data.deviceId)
        assertEquals(12345L, data.updatedAt)
        assertEquals(payload, data.payload)
    }

    @Test
    fun envelopeWithoutPasswordIsPlain() {
        val payload = """{"theme":"Dark"}"""
        val envelope = DriveSyncCrypto.encryptEnvelope(
            kind = "settings",
            deviceId = "device-a",
            updatedAt = 1L,
            payloadJson = payload,
            password = null,
        )
        assertFalse(envelope.encrypted)
        assertEquals(payload, envelope.payload)
        val data = DriveSyncCrypto.decryptEnvelope(envelope, null)
        assertEquals(payload, data.payload)
        // Пароль на незашифрованном файле не мешает чтению.
        assertEquals(payload, DriveSyncCrypto.decryptEnvelope(envelope, "любой").payload)
    }

    @Test(expected = SyncPasswordRequiredException::class)
    fun encryptedEnvelopeRequiresPassword() {
        val envelope = DriveSyncCrypto.encryptEnvelope("progress", "d", 1L, "{}", "secret")
        DriveSyncCrypto.decryptEnvelope(envelope, null)
    }

    @Test(expected = SyncWrongPasswordException::class)
    fun encryptedEnvelopeRejectsWrongPassword() {
        val envelope = DriveSyncCrypto.encryptEnvelope("notes", "d", 1L, "{\"a\":1}", "secret")
        DriveSyncCrypto.decryptEnvelope(envelope, "не тот пароль")
    }

    @Test
    fun envelopeRejectsUnknownFormat() {
        val bad = """{"format":"other","version":1,"kind":"x","deviceId":"d","updatedAt":0,"payload":"{}"}"""
        try {
            DriveSyncCrypto.decodeEnvelope(bad)
            throw AssertionError("Ожидалась ошибка формата")
        } catch (e: SyncDecryptionException) {
            assertTrue(e.message.orEmpty().contains("формат", ignoreCase = true))
        }
    }

    @Test
    fun binaryEncryptedAndPlainRoundTrip() {
        val source = File(dir, "source.bin")
        val bytes = ByteArray(128 * 1024) { (it * 31 + 7).toByte() }
        source.writeBytes(bytes)

        val plainOut = File(dir, "plain.bin")
        DriveSyncCrypto.encryptBinary(source, File(dir, "plain.enc"), null)
        DriveSyncCrypto.decryptBinary(File(dir, "plain.enc"), plainOut, null)
        assertArrayEquals(bytes, plainOut.readBytes())

        val encrypted = File(dir, "book.enc")
        DriveSyncCrypto.encryptBinary(source, encrypted, "secret")
        assertTrue(encrypted.length() > bytes.size.toLong()) // заголовок + тег GCM
        val decrypted = File(dir, "decrypted.bin")
        DriveSyncCrypto.decryptBinary(encrypted, decrypted, "secret")
        assertArrayEquals(bytes, decrypted.readBytes())

        val wrongOut = File(dir, "wrong.bin")
        try {
            DriveSyncCrypto.decryptBinary(encrypted, wrongOut, "wrong")
            throw AssertionError("Ожидалась ошибка пароля")
        } catch (e: SyncWrongPasswordException) {
            assertFalse(wrongOut.exists())
        }
    }

    @Test(expected = SyncPasswordRequiredException::class)
    fun encryptedBinaryRequiresPassword() {
        val source = File(dir, "source.bin").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val encrypted = File(dir, "source.enc")
        DriveSyncCrypto.encryptBinary(source, encrypted, "secret")
        DriveSyncCrypto.decryptBinary(encrypted, File(dir, "out.bin"), null)
    }

    @Test
    fun envelopeRejectsUntrustedKdfParametersBeforeDecryption() {
        val envelope = DriveSyncCrypto.encryptEnvelope("progress", "d", 1L, "{}", "secret").copy(
            iterations = Int.MAX_VALUE,
        )
        val error = runCatching { DriveSyncCrypto.decryptEnvelope(envelope, "secret") }.exceptionOrNull()
        assertTrue(error is SyncDecryptionException)
        assertTrue(error !is SyncWrongPasswordException)
        assertTrue(error?.message.orEmpty().contains("параметры", ignoreCase = true))
    }

    @Test
    fun hashesAreStable() {
        val file = File(dir, "hash.bin").apply { writeBytes("котик".toByteArray()) }
        assertEquals(DriveSyncCrypto.sha256Hex(file), DriveSyncCrypto.sha256Hex("котик".toByteArray()))
        assertEquals(64, DriveSyncCrypto.sha256Hex(file).length)
        assertEquals(32, DriveSyncCrypto.md5Hex("abc".toByteArray()).length)
    }

    @Test
    fun envelopeAcceptsOlderIterationCount() {
        // Файл, записанный до повышения PBKDF2_ITERATIONS, должен остаться читаемым.
        val envelope = envelopeWithIterations(100_000)
        assertEquals("{}", DriveSyncCrypto.decryptEnvelope(envelope, "secret").payload)
    }

    @Test
    fun envelopeRejectsIterationsOutsideSafeRange() {
        val valid = DriveSyncCrypto.encryptEnvelope("progress", "d", 1L, "{}", "secret")
        listOf(99_999, 1_000_001).forEach { iterations ->
            val error = runCatching {
                DriveSyncCrypto.decryptEnvelope(valid.copy(iterations = iterations), "secret")
            }.exceptionOrNull()
            assertTrue(error is SyncDecryptionException)
            assertTrue(error !is SyncWrongPasswordException)
        }
    }

    private fun envelopeWithIterations(iterations: Int): SyncEnvelope {
        val payload = "{}"
        val password = "secret"
        val salt = ByteArray(16) { (it + 1).toByte() }
        val iv = ByteArray(12) { (it + 7).toByte() }
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        val keyBytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(keyBytes, "AES"),
            GCMParameterSpec(128, iv),
        )
        val encrypted = cipher.doFinal(payload.toByteArray(Charsets.UTF_8))
        return SyncEnvelope(
            kind = "progress",
            deviceId = "d",
            updatedAt = 1L,
            encrypted = true,
            kdf = "PBKDF2WithHmacSHA256",
            iterations = iterations,
            salt = Base64.getEncoder().encodeToString(salt),
            iv = Base64.getEncoder().encodeToString(iv),
            cipher = "AES/GCM/NoPadding",
            payload = Base64.getEncoder().encodeToString(encrypted),
        )
    }
}
