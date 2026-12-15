package com.mijian.keepass.platform.desktop

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class RecentFilesStoreTest {

    @TempDir
    lateinit var tempDir: Path

    private fun store() = RecentFilesStore(
        localFile = tempDir.resolve("recent.txt"),
        remoteFile = tempDir.resolve("recent-remote.properties")
    )

    @Test
    fun `remembers a local database`() {
        val db = tempDir.resolve("demo.kdbx").toFile().apply { writeText("x") }
        val store = store()

        store.remember(db)

        assertEquals(db.absolutePath, store.lastOpened()?.absolutePath)
        assertNull(store.lastRemote())
    }

    @Test
    fun `remembers a webdav database and drops the marker when a local one is chosen`() {
        val work = tempDir.resolve("work.kdbx").toFile().apply { writeText("x") }
        val local = tempDir.resolve("local.kdbx").toFile().apply { writeText("y") }
        val store = store()

        store.rememberRemote(work, "https://dav.example.com/dav", "/keepass/work.kdbx", "alice")
        val remote = store.lastRemote()
        assertNotNull(remote)
        assertEquals(work.absolutePath, remote!!.file.absolutePath)
        assertEquals("https://dav.example.com/dav", remote.serverUrl)
        assertEquals("/keepass/work.kdbx", remote.remotePath)
        assertEquals("alice", remote.username)

        store.remember(local)

        assertNull(store.lastRemote())
        assertEquals(local.absolutePath, store.lastOpened()?.absolutePath)
    }

    @Test
    fun `ignores a remote marker whose working copy is gone`() {
        val work = tempDir.resolve("gone.kdbx").toFile().apply { writeText("x") }
        val store = store()
        store.rememberRemote(work, "https://dav.example.com/dav", "/work.kdbx", "alice")

        work.delete()

        assertNull(store.lastRemote())
    }

    @Test
    fun `never writes credentials into the remote marker`() {
        val work = tempDir.resolve("work.kdbx").toFile().apply { writeText("x") }
        val marker = tempDir.resolve("recent-remote.properties")
        val store = RecentFilesStore(tempDir.resolve("recent.txt"), marker)

        // rememberRemote takes no password argument; the password stays in
        // WebDavSettingsStore behind DPAPI.
        store.rememberRemote(work, "https://dav.example.com/dav", "/work.kdbx", "alice")

        val text = marker.toFile().readText()
        assertFalse(text.contains("password"), "the recent marker must not carry credentials")
    }
}
