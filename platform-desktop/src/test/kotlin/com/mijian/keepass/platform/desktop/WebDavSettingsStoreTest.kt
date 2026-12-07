package com.mijian.keepass.platform.desktop

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class WebDavSettingsStoreTest {

    @TempDir
    lateinit var tempDir: Path

    private fun store() = WebDavSettingsStore(tempDir.resolve("webdav.properties"))

    @Test
    fun `saves and reloads the connection`() {
        val store = store()
        store.save(
            WebDavConnection(
                serverUrl = "https://dav.example/dav",
                remotePath = "vault/passwords.kdbx",
                username = "alice",
                password = "s3cret"
            )
        )

        val loaded = store.load()
        assertNotNull(loaded)
        assertEquals("https://dav.example/dav", loaded?.serverUrl)
        assertEquals("vault/passwords.kdbx", loaded?.remotePath)
        assertEquals("alice", loaded?.username)

        if (SecretStore.isAvailable()) {
            assertEquals("s3cret", loaded?.password, "password should round trip via DPAPI")
        } else {
            assertEquals("", loaded?.password, "password must not be persisted off Windows")
        }
    }

    @Test
    fun `never writes the password in clear`() {
        val file = tempDir.resolve("webdav.properties")
        WebDavSettingsStore(file).save(
            WebDavConnection(
                serverUrl = "https://dav.example",
                remotePath = "",
                username = "alice",
                password = "super-secret-password"
            )
        )

        val content = Files.readString(file)
        assertFalse(
            content.contains("super-secret-password"),
            "settings file must not contain the plain password: $content"
        )
    }

    @Test
    fun `returns null when nothing was saved yet`() {
        assertEquals(null, store().load())
    }

    @Test
    fun `reports whether the platform can persist passwords`() {
        val store = store()
        assertEquals(SecretStore.isAvailable(), store.canPersistPassword())
    }
}
