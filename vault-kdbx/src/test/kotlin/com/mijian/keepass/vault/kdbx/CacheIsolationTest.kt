package com.mijian.keepass.vault.kdbx

import com.mijian.keepass.core.vault.DatabaseRef
import com.mijian.keepass.core.vault.UnlockCredential
import com.mijian.keepass.core.vault.VaultRepositoryImpl
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path

/**
 * Locking a vault wipes the engine cache directory recursively
 * (`Database.clearAndClose`). WebDAV working copies are user data and must not
 * live inside that directory — this guards the regression where the webdav copy
 * was deleted on lock and the unlock page then reported a missing file.
 */
class CacheIsolationTest {

    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `locking wipes only the engine cache and keeps webdav working copies`(): Unit = runBlocking {
        val cacheDir = tempDir.resolve("cache").toFile().apply { mkdirs() }
        val workDir = tempDir.resolve("webdav").toFile().apply { mkdirs() }
        val dbFile = File(workDir, "demo.kdbx")
        requireNotNull(javaClass.getResourceAsStream("/kdbx4-argon2id.kdbx")).use { input ->
            dbFile.outputStream().use { input.copyTo(it) }
        }

        val repository = VaultRepositoryImpl(KdbxVaultEngine(cacheDir))
        repository.unlock(
            DatabaseRef(dbFile.name, "demo", dbFile.absolutePath),
            UnlockCredential("kdbxrs".toCharArray())
        )

        // Engine scratch file inside cacheDir, mimicking kdbx_save_*.cache.
        val scratch = File(cacheDir, "kdbx_save_dummy.cache").apply { writeText("scratch") }
        assertTrue(scratch.exists())

        repository.lock()

        assertTrue(
            dbFile.exists(),
            "WebDAV working copy must survive a lock, otherwise reopening reports a missing file"
        )
        assertFalse(
            scratch.exists(),
            "engine scratch files inside the cache dir should be wiped"
        )
    }
}
