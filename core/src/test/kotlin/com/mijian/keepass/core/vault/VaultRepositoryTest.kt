package com.mijian.keepass.core.vault

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException
import kotlin.test.assertIs

class VaultRepositoryTest {

    private val ref = DatabaseRef("db", "vault", "vault.kdbx")

    @Test
    fun `unlock emits unlocked state and clears the credential`() = runTest {
        val engine = FakeEngine()
        val repository = VaultRepositoryImpl(engine)
        val credential = UnlockCredential("secret".toCharArray(), byteArrayOf(1, 2, 3))
        val expectedPassword = credential.password!!.copyOf()

        val session = repository.unlock(ref, credential)

        assertEquals(VaultState.Unlocked(ref, 1), repository.state.value)
        assertSame(session, repository.currentSession())
        assertEquals(1, engine.unlockCount)
        assertArrayEquals(expectedPassword, engine.seenPassword)
        assertNull(credential.password)
        assertNull(credential.keyFileData)
    }

    @Test
    fun `failed unlock emits error and clears the credential`() = runTest {
        val engine = FakeEngine().apply { failUnlock = true }
        val repository = VaultRepositoryImpl(engine)
        val credential = UnlockCredential("secret".toCharArray())

        val error = runCatching { repository.unlock(ref, credential) }.exceptionOrNull()

        assertIs<IllegalStateException>(error)
        assertIs<VaultState.Error>(repository.state.value)
        assertNull(repository.currentSession())
        assertNull(credential.password)
    }

    @Test
    fun `save forwards options and the commit guard`() = runTest {
        val engine = FakeEngine()
        val repository = VaultRepositoryImpl(engine)
        val session = repository.unlock(ref, UnlockCredential("secret".toCharArray()))
        val options = SaveOptions(createBackup = false)

        repository.save(session, options)

        assertEquals(1, engine.saveCount)
        assertEquals(options, engine.lastOptions)
        assertEquals(true, engine.lastBeforeCommit?.invoke())
    }

    @Test
    fun `save after lock is rejected`() = runTest {
        val engine = FakeEngine()
        val repository = VaultRepositoryImpl(engine)
        val session = repository.unlock(ref, UnlockCredential("secret".toCharArray()))

        repository.lock()
        assertEquals(VaultState.Locked, repository.state.value)
        assertNull(repository.currentSession())
        assertEquals(1, engine.lockCount)

        val error = runCatching { repository.save(session) }.exceptionOrNull()
        assertIs<IllegalStateException>(error)
        assertEquals(0, engine.saveCount)
    }

    @Test
    fun `each successful unlock increments the generation`() = runTest {
        val repository = VaultRepositoryImpl(FakeEngine())

        repository.unlock(ref, UnlockCredential("first".toCharArray()))
        val first = repository.state.value as VaultState.Unlocked
        repository.lock()
        repository.unlock(ref, UnlockCredential("second".toCharArray()))
        val second = repository.state.value as VaultState.Unlocked

        assertEquals(first.generation + 2, second.generation)
    }

    @Test
    fun `lock without an active session is safe`() = runTest {
        val repository = VaultRepositoryImpl(FakeEngine())

        repository.lock()

        assertEquals(VaultState.Locked, repository.state.value)
    }

    @Test
    fun `create entry saves and clears the draft password`() = runTest {
        val engine = FakeEngine()
        val repository = VaultRepositoryImpl(engine)
        repository.unlock(ref, UnlockCredential("secret".toCharArray()))
        val draft = newDraft(title = "Title")

        val item = repository.createEntry(draft)

        assertEquals("Title", item.title)
        assertEquals(listOf(item), engine.entries)
        assertEquals(0, draft.password.size)
    }

    @Test
    fun `create entry rolls back when saving fails`() = runTest {
        val engine = FakeEngine().apply { failSave = true }
        val repository = VaultRepositoryImpl(engine)
        repository.unlock(ref, UnlockCredential("secret".toCharArray()))
        val draft = newDraft(title = "Title")

        val error = runCatching { repository.createEntry(draft) }.exceptionOrNull()

        assertIs<IOException>(error)
        assertTrue(engine.entries.isEmpty())
        assertEquals(0, draft.password.size)
    }

    @Test
    fun `update entry rolls back when saving fails`() = runTest {
        val engine = FakeEngine()
        val repository = VaultRepositoryImpl(engine)
        repository.unlock(ref, UnlockCredential("secret".toCharArray()))
        val created = repository.createEntry(newDraft(title = "Old"))
        engine.failSave = true

        val error = runCatching {
            repository.updateEntry(created.id, newDraft(title = "New"))
        }.exceptionOrNull()

        assertIs<IOException>(error)
        assertEquals("Old", engine.entries.single().title)
    }

    @Test
    fun `delete entry rolls back when saving fails`() = runTest {
        val engine = FakeEngine()
        val repository = VaultRepositoryImpl(engine)
        repository.unlock(ref, UnlockCredential("secret".toCharArray()))
        val created = repository.createEntry(newDraft(title = "Keep"))
        engine.failSave = true

        val error = runCatching { repository.deleteEntry(created.id) }.exceptionOrNull()

        assertIs<IOException>(error)
        assertEquals(created.id, engine.entries.single().id)
    }

    @Test
    fun `group create rename and delete roll back when saving fails`() = runTest {
        val engine = FakeEngine()
        val repository = VaultRepositoryImpl(engine)
        repository.unlock(ref, UnlockCredential("secret".toCharArray()))

        val created = repository.createGroup(null, "Work")
        assertEquals(listOf("Work"), engine.groups.map { it.title })

        val renamed = repository.renameGroup(created.id, "Finance")
        assertEquals("Finance", renamed.title)

        engine.failSave = true
        assertIs<IOException>(runCatching { repository.createGroup(null, "Lost") }.exceptionOrNull())
        assertEquals(1, engine.groups.size)

        assertIs<IOException>(runCatching { repository.renameGroup(created.id, "Broken") }.exceptionOrNull())
        assertEquals("Finance", engine.groups.single().title)

        assertIs<IOException>(runCatching { repository.deleteGroup(created.id) }.exceptionOrNull())
        assertEquals(1, engine.groups.size)

        engine.failSave = false
        repository.deleteGroup(created.id)
        assertTrue(engine.groups.isEmpty())
    }

    @Test
    fun `snapshot reflects entry mutations`() = runTest {
        val repository = VaultRepositoryImpl(FakeEngine())
        repository.unlock(ref, UnlockCredential("secret".toCharArray()))
        assertEquals(0, repository.snapshot().entries.size)

        repository.createEntry(newDraft(title = "One"))

        assertEquals(1, repository.snapshot().entries.size)
    }

    @Test
    fun `snapshot is rejected after lock`() = runTest {
        val repository = VaultRepositoryImpl(FakeEngine())
        repository.unlock(ref, UnlockCredential("secret".toCharArray()))
        repository.lock()

        val error = runCatching { repository.snapshot() }.exceptionOrNull()

        assertIs<IllegalStateException>(error)
    }

    private fun newDraft(title: String) = EntryDraft(
        groupId = null,
        title = title,
        username = "user",
        password = "password".toCharArray(),
        url = "https://example.com",
        notes = "notes",
        standardIconId = 1
    )

    private class FakeSession(override val ref: DatabaseRef) : VaultSession

    private class FakeEngine : VaultEngine {
        var unlockCount = 0
        var saveCount = 0
        var lockCount = 0
        var failUnlock = false
        var failSave = false
        var seenPassword: CharArray? = null
        var lastOptions: SaveOptions? = null
        var lastBeforeCommit: (() -> Boolean)? = null
        val groups = mutableListOf<GroupItem>()
        val entries = mutableListOf<EntryItem>()
        private var nextGroupId = 1
        private var nextEntryId = 1

        override suspend fun unlock(
            ref: DatabaseRef,
            credential: UnlockCredential
        ): VaultSession {
            unlockCount++
            seenPassword = credential.password?.copyOf()
            if (failUnlock) throw IllegalStateException("bad password")
            return FakeSession(ref)
        }

        override fun snapshot(session: VaultSession): VaultSnapshot =
            VaultSnapshot(groups = groups.toList(), entries = entries.toList())

        override fun readPassword(session: VaultSession, entryId: String): CharArray? =
            entries.firstOrNull { it.id == entryId }?.let { "secret".toCharArray() }

        override fun readExtraFields(session: VaultSession, entryId: String): List<FieldDraft> =
            emptyList()

        override fun readTotp(session: VaultSession, entryId: String): TotpCode? = null

        override fun createEntry(session: VaultSession, draft: EntryDraft): EntryMutation {
            val item = EntryItem(
                id = "entry-${nextEntryId++}",
                groupId = draft.groupId,
                title = draft.title,
                username = draft.username,
                url = draft.url,
                notes = draft.notes,
                tags = emptyList(),
                standardIconId = draft.standardIconId ?: 1,
                customIconId = null,
                hasTotp = false,
                isExpired = false
            )
            entries += item
            return EntryMutation(item) {
                entries.removeAll { it.id == item.id }
            }
        }

        override fun updateEntry(
            session: VaultSession,
            entryId: String,
            draft: EntryDraft
        ): EntryMutation {
            val index = entries.indexOfFirst { it.id == entryId }
            require(index >= 0) { "Entry not found: $entryId" }
            val oldItem = entries[index]
            val updated = oldItem.copy(
                groupId = draft.groupId ?: oldItem.groupId,
                title = draft.title,
                username = draft.username,
                url = draft.url,
                notes = draft.notes,
                standardIconId = draft.standardIconId ?: oldItem.standardIconId
            )
            entries[index] = updated
            return EntryMutation(updated) {
                entries[index] = oldItem
            }
        }

        override fun deleteEntry(session: VaultSession, entryId: String): EntryMutation {
            val index = entries.indexOfFirst { it.id == entryId }
            require(index >= 0) { "Entry not found: $entryId" }
            val removed = entries.removeAt(index)
            return EntryMutation(removed) {
                entries.add(index, removed)
            }
        }

        override fun createGroup(
            session: VaultSession,
            parentGroupId: String?,
            title: String,
            standardIconId: Int?
        ): GroupMutation {
            val item = GroupItem(
                id = "group-${nextGroupId++}",
                title = title,
                parentId = parentGroupId,
                standardIconId = standardIconId ?: KeepassIcons.DEFAULT_FOLDER_ID,
                customIconId = null,
                tags = emptyList()
            )
            groups += item
            return GroupMutation(item) {
                groups.removeAll { it.id == item.id }
            }
        }

        override fun renameGroup(
            session: VaultSession,
            groupId: String,
            newTitle: String
        ): GroupMutation {
            val index = groups.indexOfFirst { it.id == groupId }
            require(index >= 0) { "Group not found: $groupId" }
            val old = groups[index]
            val updated = old.copy(title = newTitle)
            groups[index] = updated
            return GroupMutation(updated) {
                groups[index] = old
            }
        }

        override fun deleteGroup(session: VaultSession, groupId: String): GroupMutation {
            val index = groups.indexOfFirst { it.id == groupId }
            require(index >= 0) { "Group not found: $groupId" }
            val removed = groups.removeAt(index)
            return GroupMutation(removed) {
                groups.add(index, removed)
            }
        }

        override suspend fun save(
            session: VaultSession,
            options: SaveOptions,
            beforeCommit: () -> Boolean
        ) {
            saveCount++
            lastOptions = options
            lastBeforeCommit = beforeCommit
            if (!beforeCommit()) throw IllegalStateException("stale session")
            if (failSave) throw IOException("save failed")
        }

        override suspend fun lock(session: VaultSession) {
            lockCount++
        }
    }
}
