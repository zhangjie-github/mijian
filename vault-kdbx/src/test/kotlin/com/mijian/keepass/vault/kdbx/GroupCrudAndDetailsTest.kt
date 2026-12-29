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

    @Test
    fun `moves entries across groups and safely dissolves group keeping entries`(): Unit = runBlocking {
        val dbFile = tempDir.resolve("group-move.kdbx").toFile()
        KdbxVaultEngine(tempDir.resolve("c0").toFile())
            .createDatabase(dbFile, "Vault", UnlockCredential("pwd".toCharArray()))

        val ref = DatabaseRef(dbFile.name, "Vault", dbFile.absolutePath)
        val repo1 = VaultRepositoryImpl(KdbxVaultEngine(tempDir.resolve("c1").toFile()))
        repo1.unlock(ref, UnlockCredential("pwd".toCharArray()))

        val work = repo1.createGroup(null, "工作")
        val dev = repo1.createGroup(work.id, "开发")
        val personal = repo1.createGroup(null, "个人")

        val e1 = repo1.createEntry(
            EntryDraft(personal.id, "GitHub", "u1", "p1".toCharArray(), "", "", null, null)
        )
        val e2 = repo1.createEntry(
            EntryDraft(personal.id, "GitLab", "u2", "p2".toCharArray(), "", "", null, null)
        )

        repo1.moveEntries(listOf(e1.id, e2.id), dev.id)
        val afterMove = repo1.snapshot()
        assertEquals(dev.id, afterMove.entryById(e1.id)?.groupId)
        assertEquals(dev.id, afterMove.entryById(e2.id)?.groupId)

        val tree = afterMove.orderedTreeGroups()
        assertEquals(listOf("个人", "工作", "开发"), tree.map { it.group.title })
        assertEquals(listOf(0, 0, 1), tree.map { it.depth })

        repo1.deleteGroup(dev.id, moveEntriesToParent = true)
        repo1.lock()

        val repo2 = VaultRepositoryImpl(KdbxVaultEngine(tempDir.resolve("c2").toFile()))
        repo2.unlock(ref, UnlockCredential("pwd".toCharArray()))
        val reopened = repo2.snapshot()
        assertNull(reopened.groupById(dev.id))
        assertEquals(work.id, reopened.entryById(e1.id)?.groupId)
        assertEquals(work.id, reopened.entryById(e2.id)?.groupId)
        repo2.lock()
    }
}
