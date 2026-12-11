package com.mijian.keepass.vault.kdbx

import com.mijian.keepass.core.vault.DatabaseRef
import com.mijian.keepass.core.vault.EntryDraft
import com.mijian.keepass.core.vault.FieldDraft
import com.mijian.keepass.core.vault.UnlockCredential
import com.mijian.keepass.core.vault.VaultRepositoryImpl
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path

class GroupCrudAndDetailsTest {

    @TempDir
    lateinit var tempDir: Path

    private fun copyFixture(name: String): File {
        val target = tempDir.resolve(name).toFile()
        requireNotNull(javaClass.getResourceAsStream("/$name")).use { input ->
            target.outputStream().use { input.copyTo(it) }
        }
        return target
    }

    private fun open(file: File, cache: String): VaultRepositoryImpl {
        val repository = VaultRepositoryImpl(KdbxVaultEngine(tempDir.resolve(cache).toFile()))
        runBlocking {
            repository.unlock(
                DatabaseRef(file.name, file.nameWithoutExtension, file.absolutePath),
                UnlockCredential("kdbxrs".toCharArray())
            )
        }
        return repository
    }

    @Test
    fun `creates renames and deletes groups with nested entries across reopen`(): Unit = runBlocking {
        val file = copyFixture("kdbx4-argon2id.kdbx")
        val repo = open(file, "cache-1")

        val rootId = repo.snapshot().rootGroupId
        assertNotNull(rootId)

        val work = repo.createGroup(null, "Work")
        val sub = repo.createGroup(work.id, "Cloud")
        val renamed = repo.renameGroup(sub.id, "Cloud Prod")
        assertEquals("Cloud Prod", renamed.title)

        val pwd = "p".toCharArray()
        try {
            repo.createEntry(
                EntryDraft(
                    groupId = renamed.id,
                    title = "AWS Root",
                    username = "admin",
                    password = pwd,
                    url = "https://aws.amazon.com",
                    notes = "",
                    standardIconId = null,
                    extraFields = listOf(
                        FieldDraft("Region", "us-east-1", protected = false),
                        FieldDraft("SecretPin", "9876", protected = true)
                    )
                )
            )
        } finally {
            pwd.fill('\u0000')
        }
        repo.lock()

        val reopened = open(file, "cache-2")
        val snap = reopened.snapshot()
        assertTrue(snap.groups.any { it.id == work.id && it.title == "Work" })
        assertTrue(snap.groups.any { it.id == renamed.id && it.title == "Cloud Prod" && it.parentId == work.id })
        val aws = snap.entries.first { it.title == "AWS Root" }
        assertEquals(renamed.id, aws.groupId)
        assertEquals("us-east-1", aws.extraFields.first { it.name == "Region" }.plainValue)
        assertNull(
            aws.extraFields.first { it.name == "SecretPin" }.plainValue,
            "protected custom field value must not be stored in snapshot"
        )
        val fullFields = reopened.readExtraFields(aws.id)
        assertEquals("9876", fullFields.first { it.name == "SecretPin" }.value)

        // Delete parent group and ensure nested subgroup + entry vanish on reopen.
        reopened.deleteGroup(work.id)
        reopened.lock()

        val afterDelete = open(file, "cache-3")
        val afterSnap = afterDelete.snapshot()
        assertFalse(afterSnap.groups.any { it.id == work.id || it.id == renamed.id })
        assertFalse(afterSnap.entries.any { it.title == "AWS Root" })
        afterDelete.lock()
    }

    @Test
    fun `refuses to delete the root group`(): Unit = runBlocking {
        val file = copyFixture("kdbx4-argon2id.kdbx")
        val repo = open(file, "cache-1")
        val rootId = repo.snapshot().rootGroupId!!

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repo.deleteGroup(rootId) }
        }
        repo.lock()
    }

    @Test
    fun `reads live totp code on demand from otp fixture`(): Unit = runBlocking {
        val file = copyFixture("keepassxc-otp.kdbx")
        val repo = open(file, "cache-1")

        val otpEntry = repo.snapshot().entries.firstOrNull { it.hasTotp }
        assertNotNull(otpEntry, "fixture should contain an entry with TOTP")

        val code = repo.readTotp(otpEntry!!.id)
        assertNotNull(code, "readTotp must compute a live token")
        assertTrue(code!!.token.length >= 6)
        assertTrue(code.periodSeconds > 0)
        assertTrue(code.secondsRemaining in 0..code.periodSeconds)
        repo.lock()
    }
}
