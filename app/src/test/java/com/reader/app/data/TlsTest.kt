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
    fun `custom fingerprint and insecure mode configure connection without enabling by default`() {
        val custom = connection()
        val before = custom.sslSocketFactory
        CertificateTrust.apply(custom, CertificateTrustMode.Custom, "00".repeat(32))
        assertTrue(custom.sslSocketFactory !== before)

        val insecure = connection()
        CertificateTrust.apply(insecure, CertificateTrustMode.Insecure, "")
        assertTrue(insecure.hostnameVerifier.verify("example.invalid", null))
    }
}
