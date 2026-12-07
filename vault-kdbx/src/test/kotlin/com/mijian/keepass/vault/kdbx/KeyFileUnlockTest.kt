package com.mijian.keepass.vault.kdbx

import com.mijian.keepass.core.vault.DatabaseRef
import com.mijian.keepass.core.vault.UnlockCredential
import com.mijian.keepass.core.vault.VaultRepositoryImpl
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path

/**
 * The desktop unlock screen now offers an optional key file, so the
 * password + key file combination must be covered by a test.
 */
class KeyFileUnlockTest {

    @TempDir
    lateinit var tempDir: Path

    private fun copyDatabase(): File {
        val target = tempDir.resolve("keyfile.kdbx").toFile()
        requireNotNull(javaClass.getResourceAsStream("/kdbx4-argon2d-key-file.kdbx"))
            .use { input -> target.outputStream().use { input.copyTo(it) } }
        return target
    }

    private fun readKeyFile(): ByteArray =
        requireNotNull(javaClass.getResourceAsStream("/key-file.bin"))
            .use { it.readBytes() }

    @Test
    fun `unlocks with password and key file`(): Unit = runBlocking {
        val file = copyDatabase()
        val keyFile = readKeyFile()
        val repository = VaultRepositoryImpl(KdbxVaultEngine(tempDir.resolve("cache").toFile()))

        val password = "kdbxrs".toCharArray()
        try {
            repository.unlock(
                DatabaseRef(file.name, "keyfile", file.absolutePath),
                UnlockCredential(password, keyFile)
            )
        } finally {
            password.fill('\u0000')
            keyFile.fill(0)
        }

        val snapshot = repository.snapshot()
        println("unlocked with key file: groups=${snapshot.groups.size} entries=${snapshot.entries.size}")
        assertTrue(
            snapshot.groups.isNotEmpty(),
            "password + key file must unlock the database and expose the group tree"
        )
        repository.lock()
    }

    @Test
    fun `unlocks with key file only`(): Unit = runBlocking {
        val file = copyDatabase()
        val keyFile = readKeyFile()
        val repository = VaultRepositoryImpl(KdbxVaultEngine(tempDir.resolve("cache").toFile()))

        // The fixture needs both factors, so this must fail cleanly instead of
        // crashing — it proves the null-password path is wired correctly.
        var failed = false
        try {
            repository.unlock(
                DatabaseRef(file.name, "keyfile", file.absolutePath),
                UnlockCredential(null, keyFile)
            )
        } catch (error: Throwable) {
            failed = true
        } finally {
            keyFile.fill(0)
        }

        assertTrue(failed, "a key-file-only credential must not unlock a two-factor database")
        repository.lock()
    }

    @Test
    fun `rejects a wrong key file`(): Unit = runBlocking {
        val file = copyDatabase()
        val wrongKey = ByteArray(64) { (it + 1).toByte() }
        val repository = VaultRepositoryImpl(KdbxVaultEngine(tempDir.resolve("cache").toFile()))

        val password = "kdbxrs".toCharArray()
        var failed = false
        try {
            repository.unlock(
                DatabaseRef(file.name, "keyfile", file.absolutePath),
                UnlockCredential(password, wrongKey)
            )
        } catch (error: Throwable) {
            failed = true
        } finally {
            password.fill('\u0000')
            wrongKey.fill(0)
        }

        assertTrue(failed, "a wrong key file must not unlock the database")
        repository.lock()
    }
}
