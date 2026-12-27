package com.reader.app.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

class DriveAuthTest {

    private fun tempDir(): File = Files.createTempDirectory("murreader-auth-test").toFile()

    private fun storeWithTokens(file: File): DesktopSettingsStore {
        val store = DesktopSettingsStore(file)
        store.update {
            it.copy(
                drive = it.drive.copy(
                    refreshToken = "refresh-token",
                    accessToken = "access-token",
                    accessTokenExpiresAt = 123L,
                ),
            )
        }
        return store
    }

    @Test
    fun disconnectClearsLocalTokensBeforeFailedRevoke() {
        val file = File(tempDir(), "settings.json")
        val store = storeWithTokens(file)
        var revokedToken: String? = null
        val auth = DriveAuth(store) { token ->
            revokedToken = token
            // Локальная очистка уже произошла: отключение не должно зависеть от сети.
            assertEquals("", store.current.drive.refreshToken)
            assertEquals("", store.current.drive.accessToken)
            assertEquals(0L, store.current.drive.accessTokenExpiresAt)
            throw IOException("нет сети")
        }

        val error = runCatching { auth.disconnect() }.exceptionOrNull()

        assertEquals("refresh-token", revokedToken)
        assertTrue(error is IOException)
        assertTrue(error?.message.orEmpty().contains("локально"))
        assertEquals("", store.current.drive.refreshToken)
        assertEquals("", store.current.drive.accessToken)
        assertEquals(0L, store.current.drive.accessTokenExpiresAt)
        // Очистка должна сохраниться на диск, а не только в памяти.
        val reopened = DesktopSettingsStore(file)
        assertEquals("", reopened.current.drive.refreshToken)
        assertEquals("", reopened.current.drive.accessToken)
    }

    @Test
    fun disconnectRevokesTokenAndClearsLocalState() {
        val store = storeWithTokens(File(tempDir(), "settings.json"))
        val revoked = mutableListOf<String>()
        val auth = DriveAuth(store) { revoked += it }

        auth.disconnect()

        assertEquals(listOf("refresh-token"), revoked)
        assertEquals("", store.current.drive.refreshToken)
        assertEquals("", store.current.drive.accessToken)
        assertEquals(0L, store.current.drive.accessTokenExpiresAt)
    }

    @Test
    fun disconnectWithoutTokenDoesNotCallRevoke() {
        val store = DesktopSettingsStore(File(tempDir(), "settings.json"))
        var called = false
        val auth = DriveAuth(store) { called = true }

        auth.disconnect()

        assertTrue(!called)
    }
}
