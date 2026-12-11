package com.mijian.keepass.platform.desktop

import com.mijian.keepass.core.webdav.SyncBaseline
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class WebDavSyncStateStoreTest {

    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `persists and reloads baselines keyed by remote url`() {
        val store = WebDavSyncStateStore(tempDir.resolve("sync.properties"))
        val urlA = "https://dav.example.com/a.kdbx"
        val urlB = "https://dav.example.com/b.kdbx"

        assertNull(store.load(urlA))

        val baselineA = SyncBaseline(
            etag = "\"v1\"",
            remoteLastModified = 123456789L,
            localLastModified = 123456800L,
            localSha256 = "abcdef"
        )
        store.save(urlA, baselineA)

        assertEquals(baselineA, store.load(urlA))
        assertNull(store.load(urlB))
    }
}
