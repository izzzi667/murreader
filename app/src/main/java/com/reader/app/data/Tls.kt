package com.reader.app.data

import kotlinx.serialization.Serializable
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/** Режим проверки TLS-сертификата сервера. */
@Serializable
enum class CertificateTrustMode {
    /** Стандартная проверка системными CA Android. */
    System,

    /** Доверие конкретному сертификату по SHA-256 отпечатку или своему CA (PEM). */
    Custom,

    /** Проверка отключена. Только явный выбор пользователя, никогда по умолчанию. */
    Insecure,
}

/** Ошибка настройки пользовательского сертификата (понятный текст для пользователя). */
class TlsConfigurationException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** Настройка SSL для соединения по выбранному режиму доверия сертификатам. */
object CertificateTrust {

    /**
     * Применяет режим только к HTTPS-соединению. Режим [CertificateTrustMode.Insecure]
     * должен выбираться пользователем явно и только для доверенного сервера.
     */
    fun apply(
        connection: HttpURLConnection,
        mode: CertificateTrustMode,
        customCertificate: String,
    ) {
        val https = connection as? HttpsURLConnection ?: return
        when (mode) {
            CertificateTrustMode.System -> Unit
            CertificateTrustMode.Custom -> applyCustom(https, customCertificate)
            CertificateTrustMode.Insecure -> {
                // Осознанно отключаем только проверку цепочки сертификата, но не имени
                // хоста: стандартный HostnameVerifier защищает от подмены сервера.
                https.sslSocketFactory = insecureContext.socketFactory
            }
        }
    }

    private fun applyCustom(https: HttpsURLConnection, raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) {
            throw TlsConfigurationException("Укажите SHA-256 отпечаток или PEM-сертификат")
        }
        if (text.contains("BEGIN CERTIFICATE")) {
            applyCustomCa(https, text)
        } else {
            applyFingerprint(https, text)
        }
    }

    private fun applyCustomCa(https: HttpsURLConnection, pem: String) {
        val certificates = try {
            val factory = CertificateFactory.getInstance("X.509")
            factory.generateCertificates(
                ByteArrayInputStream(pem.toByteArray(Charsets.UTF_8)),
            ).toList()
        } catch (e: Exception) {
            throw TlsConfigurationException("Не удалось прочитать PEM-сертификат", e)
        }
        if (certificates.isEmpty()) {
            throw TlsConfigurationException("В PEM нет сертификатов")
        }
        val keyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            certificates.forEachIndexed { index, certificate ->
                setCertificateEntry("ca$index", certificate)
            }
        }
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(keyStore)
        val context = SSLContext.getInstance("TLS")
        context.init(null, factory.trustManagers, SecureRandom())
        https.sslSocketFactory = context.socketFactory
    }

    private fun applyFingerprint(https: HttpsURLConnection, raw: String) {
        val manager = buildFingerprintTrustManager(raw)
        val context = SSLContext.getInstance("TLS")
        context.init(null, arrayOf<TrustManager>(manager), SecureRandom())
        https.sslSocketFactory = context.socketFactory
        // Имя хоста проверяет стандартный HostnameVerifier: закрепление отпечатка
        // подтверждает сертификат, но не должно отключать проверку имени сервера.
    }

    /** TrustManager для режима Custom с закреплением SHA-256 отпечатка листового сертификата. */
    internal fun buildFingerprintTrustManager(raw: String): X509TrustManager {
        val expected = parseSha256Fingerprint(raw)
            ?: throw TlsConfigurationException("Неверный SHA-256 отпечаток сертификата")
        return object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                val leaf = chain?.firstOrNull()
                    ?: throw CertificateException("Сервер не прислал сертификат")
                verifyFingerprint(leaf.encoded, expected)
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
    }

    internal fun verifyFingerprint(encodedCertificate: ByteArray, expected: ByteArray) {
        val actual = MessageDigest.getInstance("SHA-256").digest(encodedCertificate)
        if (!MessageDigest.isEqual(actual, expected)) {
            throw CertificateException("Отпечаток сертификата не совпадает")
        }
    }

    private fun parseSha256Fingerprint(raw: String): ByteArray? {
        val hex = raw.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }.lowercase()
        if (hex.length != 64) return null
        return ByteArray(32) { index ->
            hex.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    }

    private val insecureContext: SSLContext by lazy {
        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(trustAll), SecureRandom())
        }
    }
}
