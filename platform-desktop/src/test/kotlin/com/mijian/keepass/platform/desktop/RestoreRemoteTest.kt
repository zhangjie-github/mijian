package com.mijian.keepass.platform.desktop

import com.mijian.keepass.core.webdav.SyncBaseline
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class RestoreRemoteTest {

    @TempDir
    lateinit var tempDir: Path

    private fun recents() = RecentFilesStore(
        tempDir.resolve("recent.txt"),
        tempDir.resolve("recent-remote.properties")
    )

    private fun settings() = WebDavSettingsStore(tempDir.resolve("webdav.properties"))

    private fun syncState() = WebDavSyncStateStore(tempDir.resolve("webdav-sync.properties"))

    private fun workCopy() = tempDir.resolve("demo.kdbx").toFile().apply { writeText("kdbx") }

    private fun seedConnection(
        server: String = "https://dav.example/dav",
        user: String = "alice",
        password: String = "s3cret"
    ) {
        settings().save(WebDavConnection(server, "/keepass", user, password))
    }

    @Test
    fun `restores a webdav source when settings still match`() {
        assumeTrue(SecretStore.isAvailable(), "needs DPAPI to round-trip the stored password")
        val work = workCopy()
        val store = recents()
        store.rememberRemote(work, "https://dav.example/dav", "/keepass/demo.kdbx", "alice")
        seedConnection()
        syncState().save(
            "https://dav.example/dav/keepass/demo.kdbx",
            SyncBaseline(
                etag = "e1",
                remoteLastModified = 100L,
                localLastModified = 200L,
                localSha256 = "aa"
            )
        )

        val restored = restoreRemote(store, settings(), syncState())

        assertNotNull(restored)
        assertEquals(work.absolutePath, restored!!.file.absolutePath)
        assertEquals("https://dav.example/dav", restored.config.serverUrl)
        assertEquals("/keepass/demo.kdbx", restored.config.remotePath)
        assertEquals("alice", restored.config.username)
        assertEquals("s3cret", restored.config.password)
        assertEquals("e1", restored.baseline?.etag)
    }

    @Test
    fun `returns null when the working copy is gone`() {
        val work = workCopy()
        val store = recents()
        store.rememberRemote(work, "https://dav.example/dav", "/keepass/demo.kdbx", "alice")
        seedConnection()
        work.delete()

        assertNull(restoreRemote(store, settings(), syncState()))
    }

    @Test
    fun `returns null when the stored password is missing`() {
        val work = workCopy()
        val store = recents()
        store.rememberRemote(work, "https://dav.example/dav", "/keepass/demo.kdbx", "alice")
        seedConnection(password = "")

        assertNull(restoreRemote(store, settings(), syncState()))
    }

    @Test
    fun `returns null when the stored connection points at another server`() {
        val work = workCopy()
        val store = recents()
        store.rememberRemote(work, "https://dav.example/dav", "/keepass/demo.kdbx", "alice")
        seedConnection(server = "https://other.example/dav")

        assertNull(restoreRemote(store, settings(), syncState()))
    }

    @Test
    fun `returns null when no webdav database was remembered`() {
        val local = tempDir.resolve("local.kdbx").toFile().apply { writeText("kdbx") }
        val store = recents()
        store.remember(local)
        seedConnection()

        assertNull(restoreRemote(store, settings(), syncState()))
    }
}
