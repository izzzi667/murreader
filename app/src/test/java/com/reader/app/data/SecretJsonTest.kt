package com.reader.app.data

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretJsonTest {

    private val json = Json { ignoreUnknownKeys = true }
    private fun encrypt(value: String): String =
        "ENC(" + java.util.Base64.getEncoder().encodeToString(value.toByteArray()) + ")"
    private fun decrypt(value: String): String? = runCatching {
        val raw = value.removePrefix("ENC(").removeSuffix(")")
        String(java.util.Base64.getDecoder().decode(raw))
    }.getOrNull()

    @Test
    fun `kosync legacy plaintext password is migrated and restored`() {
        val legacy = KosyncSettings(serverUrl = "https://sync.example", username = "u", password = "old-secret")
        val raw = json.encodeToString(legacy)
        val (decodedLegacy, needsMigration) = SecretJson.decodeKosync(raw, ::decrypt)
        assertTrue(needsMigration)
        assertEquals("old-secret", decodedLegacy.password)

        val storage = SecretJson.encodeKosync(decodedLegacy, ::encrypt)
        assertFalse("В DataStore не должно быть открытого пароля", storage.contains("old-secret"))
        val (restored, migratedAgain) = SecretJson.decodeKosync(storage, ::decrypt)
        assertFalse(migratedAgain)
        assertEquals("old-secret", restored.password)
        assertEquals("https://sync.example", restored.serverUrl)
    }

    @Test
    fun `failed decryption keeps ciphertext and marks password unavailable`() {
        val original = json.encodeToString(
            KosyncSettings(serverUrl = "https://sync.example", username = "u", password = "secret"),
        )
        val storage = SecretJson.encodeKosync(
            json.decodeFromString<KosyncSettings>(original),
            ::encrypt,
        )
        val brokenKey: (String) -> String? = { null }
        val (decoded, legacy) = SecretJson.decodeKosync(storage, brokenKey)
        assertFalse(legacy)
        assertEquals("", decoded.password)
        assertTrue(decoded.passwordUnavailable)
        // Шифротекст из старой записи возвращается для сохранения без потери.
        val cipher = SecretJson.rawEncryptedKosyncPassword(storage)
        assertTrue(cipher != null && cipher.startsWith(SecretJson.PREFIX))
        // Синхронизация настроек не отправляет пустой пароль вместо шифротекста.
        assertEquals(storage, SecretJson.kosyncStorageToPlain(storage, brokenKey))
    }

    @Test
    fun `unreadable opds password is marked and ciphertext can be preserved`() {
        val catalogs = listOf(
            OpdsCatalog(id = "c1", name = "One", url = "https://one.example", password = "p1"),
        )
        val storage = SecretJson.encodeOpds(catalogs, ::encrypt)
        val brokenKey: (String) -> String? = { null }
        val (decoded, _) = SecretJson.decodeOpds(storage, brokenKey)
        assertEquals("", decoded.single().password)
        assertTrue(decoded.single().passwordUnavailable)
        val cipher = SecretJson.rawEncryptedOpdsPasswords(storage)["c1"]
        val preserved = SecretJson.encodeOpds(
            decoded.map { it.copy(password = cipher ?: "") },
            ::encrypt,
        )
        assertEquals(storage, preserved)
    }

    @Test
    fun `opds catalog passwords are encrypted and plaintext view for drive sync works`() {
        val catalogs = listOf(
            OpdsCatalog(id = "c1", name = "One", url = "https://one.example/opds", username = "u", password = "p1"),
            OpdsCatalog(id = "c2", name = "Two", url = "https://two.example/opds", password = ""),
        )
        val plain = json.encodeToString(catalogs)
        val storage = SecretJson.encodeOpds(catalogs, ::encrypt)
        assertFalse(storage.contains("p1"))
        val (restored, legacy) = SecretJson.decodeOpds(storage, ::decrypt)
        assertFalse(legacy)
        assertEquals(listOf("p1", ""), restored.map { it.password })

        val plainForSync = SecretJson.opdsStorageToPlain(storage, ::decrypt)
        assertTrue(plainForSync.contains("p1"))
        val storageAgain = SecretJson.opdsPlainToStorage(plainForSync, ::encrypt)
        assertFalse(storageAgain.contains("p1"))
        assertEquals(catalogs, SecretJson.decodeOpds(storageAgain, ::decrypt).first)
        // Исходный открытый JSON так же распознаётся как legacy.
        assertTrue(SecretJson.decodeOpds(plain, ::decrypt).second)
    }
}
