package com.mijian.keepass.vault.kdbx

import com.kunzisoft.keepass.database.element.Database
import com.kunzisoft.keepass.database.element.Entry
import com.kunzisoft.keepass.database.element.Group
import com.mijian.keepass.core.vault.DatabaseRef
import com.mijian.keepass.core.vault.EntryDraft
import com.mijian.keepass.core.vault.UnlockCredential
import com.mijian.keepass.core.vault.VaultRepositoryImpl
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path

/**
 * The MVP explicitly does not edit OTP or attachments, but saving must not lose
 * them. These tests edit an entry normally and assert the special fields survive
 * a real save + reopen.
 */
class FieldPreservationTest {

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

    private fun session(repository: VaultRepositoryImpl): KdbxVaultSession =
        repository.currentSession() as KdbxVaultSession

    private fun flatten(group: Group): List<Entry> =
        group.getChildEntries() + group.getChildGroups().flatMap { flatten(it) }

    private fun entries(database: Database): List<Entry> =
        database.rootGroup?.let { flatten(it) }.orEmpty()

    private fun Entry.fieldValue(name: String): String? =
        getExtraFields()
            .firstOrNull { it.name.equals(name, ignoreCase = true) }
            ?.protectedValue
            ?.charArrayValue
            ?.concatToString()

    @Test
    fun `otp field survives an entry edit`(): Unit = runBlocking {
        val file = copyFixture("keepassxc-otp.kdbx")
        val repository = open(file, "cache-1")

        val before = entries(session(repository).database)
            .mapNotNull { entry ->
                entry.fieldValue("otp")?.let { entry to it }
            }
            .firstOrNull()
        assertNotNull(before, "fixture should contain an entry with an otp field")

        val (entry, otpBefore) = before!!
        val entryId = entry.nodeId.id.toString()

        val password = "edited-password".toCharArray()
        try {
            repository.updateEntry(
                entryId,
                EntryDraft(
                    groupId = null,
                    title = "OTP-EDITED",
                    username = entry.username,
                    password = password,
                    url = entry.url,
                    notes = entry.notes,
                    standardIconId = null,
                    extraFields = null
                )
            )
        } finally {
            password.fill('\u0000')
        }
        repository.lock()

        val reopened = open(file, "cache-2")
        val after = entries(session(reopened).database)
            .firstOrNull { it.title == "OTP-EDITED" }
        assertNotNull(after, "edited entry must still exist")
        assertEquals(
            otpBefore,
            after!!.fieldValue("otp"),
            "otp seed must survive an edit that does not touch it"
        )
        reopened.lock()
    }

    @Test
    fun `kp2a url field survives an entry edit`(): Unit = runBlocking {
        val file = copyFixture("kdbx4-argon2id.kdbx")
        val repository = open(file, "cache-1")

        val target = entries(session(repository).database).first()
        val entryId = target.nodeId.id.toString()
        // Inject a KP2A field the way another client would.
        target.putExtraField(
            com.kunzisoft.keepass.database.element.Field(
                "KP2A_URL_1",
                com.kunzisoft.keepass.database.element.security.ProtectedString(
                    false,
                    "https://example.org"
                )
            )
        )

        val password = "x".toCharArray()
        try {
            repository.updateEntry(
                entryId,
                EntryDraft(
                    groupId = null,
                    title = "KP2A-EDITED",
                    username = target.username,
                    password = password,
                    url = target.url,
                    notes = target.notes,
                    standardIconId = null,
                    extraFields = null
                )
            )
        } finally {
            password.fill('\u0000')
        }
        repository.lock()

        val reopened = open(file, "cache-2")
        val after = entries(session(reopened).database)
            .firstOrNull { it.title == "KP2A-EDITED" }
        assertNotNull(after)
        assertEquals(
            "https://example.org",
            after!!.fieldValue("KP2A_URL_1"),
            "KP2A url fields are managed outside the edit form and must survive"
        )
        reopened.lock()
    }

    @Test
    fun `passkey custom fields survive an entry edit with custom field changes`(): Unit = runBlocking {
        val file = copyFixture("kdbx4-argon2id.kdbx")
        val repository = open(file, "cache-1")

        val target = entries(session(repository).database).first()
        val entryId = target.nodeId.id.toString()
        target.putExtraField(
            com.kunzisoft.keepass.database.element.Field(
                "KPEX_PASSKEY_PRIVATE_KEY_PEM",
                com.kunzisoft.keepass.database.element.security.ProtectedString(true, "PEM-DATA")
            )
        )
        target.putExtraField(
            com.kunzisoft.keepass.database.element.Field(
                "KPEX_PASSKEY_CREDENTIAL_ID",
                com.kunzisoft.keepass.database.element.security.ProtectedString(true, "CRED-123")
            )
        )
        target.putExtraField(
            com.kunzisoft.keepass.database.element.Field(
                "KPEX_PASSKEY_RELYING_PARTY",
                com.kunzisoft.keepass.database.element.security.ProtectedString(false, "example.com")
            )
        )

        val password = "x".toCharArray()
        try {
            repository.updateEntry(
                entryId,
                EntryDraft(
                    groupId = null,
                    title = "PASSKEY-EDITED",
                    username = target.username,
                    password = password,
                    url = target.url,
                    notes = target.notes,
                    standardIconId = null,
                    extraFields = listOf(
                        com.mijian.keepass.core.vault.FieldDraft("CustomNote", "hello", false)
                    )
                )
            )
        } finally {
            password.fill('\u0000')
        }
        repository.lock()

        val reopened = open(file, "cache-2")
        val after = entries(session(reopened).database)
            .firstOrNull { it.title == "PASSKEY-EDITED" }
        assertNotNull(after)
        assertEquals("PEM-DATA", after!!.fieldValue("KPEX_PASSKEY_PRIVATE_KEY_PEM"))
        assertEquals("CRED-123", after.fieldValue("KPEX_PASSKEY_CREDENTIAL_ID"))
        assertEquals("example.com", after.fieldValue("KPEX_PASSKEY_RELYING_PARTY"))
        assertEquals("hello", after.fieldValue("CustomNote"))
        reopened.lock()
    }
}
