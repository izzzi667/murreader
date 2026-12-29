package com.reader.app.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkPolicyTest {

    @Test
    fun `http requires explicit confirmation while https is allowed`() {
        assertTrue(NetworkPolicy.requiresInsecureConfirmation("http://example.org/opds"))
        assertFalse(NetworkPolicy.requiresInsecureConfirmation("https://example.org/opds"))
        NetworkPolicy.requireAllowed("https://example.org/opds", allowInsecureHttp = false)
        NetworkPolicy.requireAllowed("http://example.org/opds", allowInsecureHttp = true)
    }

    @Test
    fun `unconfirmed http fails with clear error`() {
        val error = assertThrows(InsecureHttpException::class.java) {
            NetworkPolicy.requireAllowed("http://example.org/opds", allowInsecureHttp = false)
        }
        assertTrue(error.message.orEmpty().contains("HTTP"))
        assertTrue(error.message.orEmpty().contains("незашифрованный", ignoreCase = true))
    }
}
