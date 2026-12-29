package com.reader.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Небольшой сейф для одного секрета (пароля шифрования синхронизации):
 * шифрует его ключом Android Keystore (AES-256-GCM), поэтому в DataStore
 * пароль не лежит открытым текстом и не попадает в резервные копии как есть.
 */
class SecretVault(
    private val context: Context,
    private val alias: String = DRIVE_PASSWORD_ALIAS,
) {

    fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + encrypted.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)
        return Base64.getEncoder().encodeToString(combined)
    }

    fun decrypt(encoded: String): String? = runCatching {
        val combined = Base64.getDecoder().decode(encoded)
        if (combined.isEmpty()) return@runCatching null
        val ivSize = combined[0].toInt()
        if (ivSize <= 0 || combined.size <= 1 + ivSize) return@runCatching null
        val iv = combined.copyOfRange(1, 1 + ivSize)
        val data = combined.copyOfRange(1 + ivSize, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(data), Charsets.UTF_8)
    }.getOrNull()

    fun clear() {
        runCatching {
            val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
            if (store.containsAlias(alias)) store.deleteEntry(alias)
        }
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (store.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    companion object {
        const val DRIVE_PASSWORD_ALIAS = "murreader_drive_sync_password"
        const val KOSYNC_PASSWORD_ALIAS = "murreader_kosync_password"
        const val OPDS_PASSWORD_ALIAS = "murreader_opds_passwords"

        private const val PROVIDER = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
