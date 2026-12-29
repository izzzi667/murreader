package com.reader.app.data

import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URL
import javax.net.ssl.HttpsURLConnection

class TlsTest {

    private fun connection() =
        URL("https://example.invalid/").openConnection() as HttpsURLConnection

    @Test
    fun `custom mode rejects empty certificate`() {
        assertThrows(TlsConfigurationException::class.java) {
            CertificateTrust.apply(connection(), CertificateTrustMode.Custom, "   ")
        }
    }

    @Test
    fun `custom mode rejects malformed fingerprint`() {
        assertThrows(TlsConfigurationException::class.java) {
            CertificateTrust.apply(connection(), CertificateTrustMode.Custom, "not-a-fingerprint")
        }
    }

    @Test
    fun `custom fingerprint and insecure mode configure connection but keep hostname verification`() {
        val custom = connection()
        val before = custom.sslSocketFactory
        val defaultVerifier = custom.hostnameVerifier
        CertificateTrust.apply(custom, CertificateTrustMode.Custom, "00".repeat(32))
        assertTrue(custom.sslSocketFactory !== before)
        assertTrue(custom.hostnameVerifier === defaultVerifier)

        val insecure = connection()
        val insecureBefore = insecure.sslSocketFactory
        val insecureVerifier = insecure.hostnameVerifier
        CertificateTrust.apply(insecure, CertificateTrustMode.Insecure, "")
        assertTrue(insecure.sslSocketFactory !== insecureBefore)
        assertTrue(insecure.hostnameVerifier === insecureVerifier)
    }

    @Test
    fun `custom fingerprint trust manager rejects certificate with wrong fingerprint`() {
        val manager = CertificateTrust.buildFingerprintTrustManager("01".repeat(32))
        val fake = object : java.security.cert.X509Certificate() {
            override fun getEncoded(): ByteArray = byteArrayOf(1, 2, 3, 4)
            override fun checkValidity() = Unit
            override fun checkValidity(date: java.util.Date?) = Unit
            override fun getVersion(): Int = 3
            override fun getSerialNumber(): java.math.BigInteger = java.math.BigInteger.ONE
            override fun getIssuerDN(): javax.security.auth.x500.X500Principal =
                javax.security.auth.x500.X500Principal("CN=Test")
            override fun getSubjectDN(): javax.security.auth.x500.X500Principal =
                javax.security.auth.x500.X500Principal("CN=Test")
            override fun getNotBefore(): java.util.Date = java.util.Date(0)
            override fun getNotAfter(): java.util.Date = java.util.Date(0)
            override fun getTBSCertificate(): ByteArray = byteArrayOf()
            override fun getSignature(): ByteArray = byteArrayOf()
            override fun getSigAlgName(): String = "SHA256withRSA"
            override fun getSigAlgOID(): String = "1.2.840.113549.1.1.11"
            override fun getSigAlgParams(): ByteArray? = null
            override fun getIssuerUniqueID(): BooleanArray? = null
            override fun getSubjectUniqueID(): BooleanArray? = null
            override fun getKeyUsage(): BooleanArray? = null
            override fun getExtendedKeyUsage(): MutableList<String>? = null
            override fun getBasicConstraints(): Int = -1
            override fun getSubjectAlternativeNames(): MutableCollection<MutableList<*>>? = null
            override fun getIssuerAlternativeNames(): MutableCollection<MutableList<*>>? = null
            override fun getPublicKey(): java.security.PublicKey = throw UnsupportedOperationException()
            override fun hasUnsupportedCriticalExtension(): Boolean = false
            override fun getCriticalExtensionOIDs(): MutableSet<String>? = null
            override fun getNonCriticalExtensionOIDs(): MutableSet<String>? = null
            override fun getExtensionValue(oid: String?): ByteArray? = null
            override fun verify(key: java.security.PublicKey) = Unit
            override fun verify(key: java.security.PublicKey, sigProvider: String?) = Unit
            override fun toString(): String = "FakeCertificate"
        }
        val error = assertThrows(java.security.cert.CertificateException::class.java) {
            manager.checkServerTrusted(arrayOf(fake), "RSA")
        }
        assertTrue(error.message.orEmpty().contains("отпечаток", ignoreCase = true))
    }
}
