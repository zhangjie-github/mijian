package com.mijian.keepass.vault.kdbx

import com.mijian.keepass.core.vault.DatabaseRef
import com.mijian.keepass.core.vault.EntryDraft
import com.mijian.keepass.core.vault.UnlockCredential
import com.mijian.keepass.core.vault.VaultRepositoryImpl
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path

/**
 * Create and delete paths must survive a real save + reopen, which also proves
 * the entry id index is maintained (a stale index makes updates fail later).
 */
class EntryCrudTest {

    @TempDir
    lateinit var tempDir: Path

    private fun copyFixture(): File {
        val target = tempDir.resolve("crud.kdbx").toFile()
        requireNotNull(javaClass.getResourceAsStream("/kdbx4-argon2id.kdbx")).use { input ->
            target.outputStream().use { input.copyTo(it) }
        }
        return target
    }

    private fun open(file: File, cache: String): VaultRepositoryImpl {
        val repository = VaultRepositoryImpl(
            KdbxVaultEngine(tempDir.resolve(cache).toFile())
        )
        runBlocking {
            repository.unlock(
                DatabaseRef(file.name, file.nameWithoutExtension, file.absolutePath),
                UnlockCredential("kdbxrs".toCharArray())
            )
        }
        return repository
    }

    @Test
    fun `created entry is persisted and visible after reopen`(): Unit = runBlocking {
        val file = copyFixture()

        val first = open(file, "cache-1")
        val before = first.snapshot().entries.size
        val password = "secret".toCharArray()
        try {
            first.createEntry(
                EntryDraft(
                    groupId = null,
                    title = "CRUD-NEW-ENTRY",
                    username = "crud-user",
                    password = password,
                    url = "https://crud.example",
                    notes = "created by test",
                    standardIconId = null
                )
            )
        } finally {
            password.fill('\u0000')
        }
        first.lock()

        val reopened = open(file, "cache-2")
        val entries = reopened.snapshot().entries
        assertEquals(before + 1, entries.size, "entry count must grow by one")
        assertTrue(
            entries.any { it.title == "CRUD-NEW-ENTRY" },
            "created entry must survive reopen, got ${entries.map { it.title }}"
        )
        reopened.lock()
    }

    @Test
    fun `deleted entry is gone after reopen`(): Unit = runBlocking {
        val file = copyFixture()

        val first = open(file, "cache-1")
        val target = first.snapshot().entries.first { it.title == "Basic Entry" }
        first.deleteEntry(target.id)
        first.lock()

        val reopened = open(file, "cache-2")
        val titles = reopened.snapshot().entries.map { it.title }
        assertFalse(
            titles.contains("Basic Entry"),
            "deleted entry must not come back, got $titles"
        )
        reopened.lock()
    }

    @Test
    fun `entry can be updated right after creation`(): Unit = runBlocking {
        val file = copyFixture()
        val repository = open(file, "cache-1")

        val createPassword = "first".toCharArray()
        val created = try {
            repository.createEntry(
                EntryDraft(
                    groupId = null,
                    title = "TEMP-TITLE",
                    username = "u",
                    password = createPassword,
                    url = "",
                    notes = "",
                    standardIconId = null
                )
            )
        } finally {
            createPassword.fill('\u0000')
        }

        // This is the regression: a missing id index made updateEntry fail here.
        val updatePassword = "second".toCharArray()
        try {
            repository.updateEntry(
                created.id,
                EntryDraft(
                    groupId = null,
                    title = "UPDATED-TITLE",
                    username = "u",
                    password = updatePassword,
                    url = "",
                    notes = "",
                    standardIconId = null,
                    extraFields = null
                )
            )
        } finally {
            updatePassword.fill('\u0000')
        }

        assertTrue(
            repository.snapshot().entries.any { it.title == "UPDATED-TITLE" },
            "the new entry must be updatable by id immediately"
        )
        repository.lock()
    }
}
