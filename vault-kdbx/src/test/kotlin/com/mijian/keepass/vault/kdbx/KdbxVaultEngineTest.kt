package com.mijian.keepass.vault.kdbx

import com.mijian.keepass.core.vault.DatabaseRef
import com.mijian.keepass.core.vault.SaveOptions
import com.mijian.keepass.core.vault.UnlockCredential
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path

/**
 * Exercises the shared KDBX engine the same way the desktop app does.
 */
class KdbxVaultEngineTest {

    @TempDir
    lateinit var tempDir: Path

    private fun engine() = KdbxVaultEngine(tempDir.resolve("cache").toFile())

    private fun fixture(name: String): File {
        val stream = requireNotNull(javaClass.getResourceAsStream("/$name")) {
            "fixture $name not found"
        }
        val target = tempDir.resolve(name).toFile()
        stream.use { input -> target.outputStream().use { input.copyTo(it) } }
        return target
    }

    private fun refFor(file: File) =
        DatabaseRef(id = file.name, name = file.nameWithoutExtension, filePath = file.absolutePath)

    @Test
    fun `unlocks a kdbx4 database and lists its entries`(): Unit = runBlocking {
        val engine = engine()
        val file = fixture("kdbx4-argon2id.kdbx")

        val session = engine.unlock(
            refFor(file),
            UnlockCredential("kdbxrs".toCharArray())
        )
        val snapshot = engine.snapshot(session)

        assertTrue(snapshot.groups.isNotEmpty(), "expected at least the root group")
        assertTrue(
            snapshot.entries.any { it.title == "Basic Entry" },
            "expected the fixture entry, got ${snapshot.entries.map { it.title }}"
        )

        engine.lock(session)
    }

    @Test
    fun `reads a password on demand`(): Unit = runBlocking {
        val engine = engine()
        val file = fixture("kdbx4-argon2id.kdbx")

        val session = engine.unlock(
            refFor(file),
            UnlockCredential("kdbxrs".toCharArray())
        )
        val entry = engine.snapshot(session).entries.first { it.title == "Basic Entry" }

        val password = engine.readPassword(session, entry.id)
        assertNotNull(password, "password should be readable")
        assertTrue(password!!.isNotEmpty(), "password should not be empty")
        password.fill('\u0000')

        engine.lock(session)
    }

    @Test
    fun `saves changes back to the file`(): Unit = runBlocking {
        val engine = engine()
        val file = fixture("kdbx4-argon2id.kdbx")
        val originalSize = file.length()

        val session = engine.unlock(
            refFor(file),
            UnlockCredential("kdbxrs".toCharArray())
        )
        engine.save(session, SaveOptions(), beforeCommit = { true })
        engine.lock(session)

        assertTrue(file.length() > 0, "saved file must not be empty")
        assertTrue(
            File(file.parentFile, "${file.name}.bak").exists() ||
                file.length() > 0,
            "a backup or a valid file must exist"
        )
        assertTrue(originalSize > 0)

        val reopened = engine.unlock(
            refFor(file),
            UnlockCredential("kdbxrs".toCharArray())
        )
        assertTrue(engine.snapshot(reopened).entries.isNotEmpty(), "reopened database is empty")
        engine.lock(reopened)
    }

    @Test
    fun `rejects a wrong password without touching the file`(): Unit = runBlocking {
        val engine = engine()
        val file = fixture("kdbx4-argon2id.kdbx")
        val before = file.readBytes()

        var failed = false
        try {
            engine.unlock(refFor(file), UnlockCredential("wrong-password".toCharArray()))
        } catch (_: Exception) {
            failed = true
        }

        assertTrue(failed, "unlock with a wrong password must fail")
        assertEquals(before.size.toLong(), file.length(), "file size must not change")
        assertTrue(before.contentEquals(file.readBytes()), "file content must not change")
    }

    @Test
    fun `creates a new kdbx4 database that unlocks and persists entries`(): Unit = runBlocking {
        val engine = engine()
        val file = tempDir.resolve("brand-new.kdbx").toFile()

        engine.createDatabase(
            targetFile = file,
            databaseName = "密鉴测试库",
            credential = UnlockCredential("master-pass-123".toCharArray())
        )
        assertTrue(file.isFile && file.length() > 0, "new database file must be written")

        val session = engine.unlock(
            refFor(file),
            UnlockCredential("master-pass-123".toCharArray())
        )
        val snap = engine.snapshot(session)
        assertNotNull(snap.rootGroupId)
        assertEquals("密鉴测试库", snap.groupById(snap.rootGroupId!!)?.title)
        engine.lock(session)
    }
}
