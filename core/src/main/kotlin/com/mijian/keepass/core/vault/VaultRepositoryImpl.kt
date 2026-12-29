package com.mijian.keepass.core.vault

import com.mijian.keepass.core.passkey.PasskeyMeta
import com.mijian.keepass.core.passkey.PasskeyRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Default [VaultRepository] implementation.
 *
 * Unlock, save and lock are serialized with a [Mutex]. Every successful unlock
 * increments a generation; a save is committed only if its generation is still
 * current, so a concurrent lock can never resurrect a stale session.
 */
class VaultRepositoryImpl(
    private val engine: VaultEngine
) : VaultRepository {

    private val mutex = Mutex()

    @Volatile
    private var current: VaultSession? = null

    private var generation = 0L

    private val mutableState = MutableStateFlow<VaultState>(VaultState.Locked)
    override val state: StateFlow<VaultState> = mutableState.asStateFlow()

    override fun currentSession(): VaultSession? = current

    override suspend fun unlock(
        ref: DatabaseRef,
        credential: UnlockCredential
    ): VaultSession = mutex.withLock {
        mutableState.value = VaultState.Unlocking(ref)
        try {
            val session = engine.unlock(ref, credential)
            generation++
            current = session
            mutableState.value = VaultState.Unlocked(ref, generation)
            session
        } catch (error: Exception) {
            mutableState.value = VaultState.Error(
                error.message ?: "无法解锁数据库"
            )
            throw error
        } finally {
            credential.close()
        }
    }

    override suspend fun snapshot(): VaultSnapshot = mutex.withLock {
        val session = current ?: throw IllegalStateException("数据库尚未解锁")
        engine.snapshot(session)
    }

    override suspend fun createEntry(draft: EntryDraft): EntryItem =
        mutateEntry(draft) { session ->
            engine.createEntry(session, draft)
        }

    override suspend fun updateEntry(entryId: String, draft: EntryDraft): EntryItem =
        mutateEntry(draft) { session ->
            engine.updateEntry(session, entryId, draft)
        }

    override suspend fun deleteEntry(entryId: String) {
        mutex.withLock {
            val session = current ?: throw IllegalStateException("数据库尚未解锁")
            val expectedGeneration = generation
            val mutation = engine.deleteEntry(session, entryId)
            try {
                engine.save(session, SaveOptions()) {
                    generation == expectedGeneration && current === session
                }
                mutation.commit()
            } catch (error: Exception) {
                runCatching { mutation.rollback() }
                throw error
            }
        }
    }

    override suspend fun createGroup(
        parentGroupId: String?,
        title: String,
        standardIconId: Int?
    ): GroupItem = mutateGroup { session ->
        engine.createGroup(session, parentGroupId, title, standardIconId)
    }

    override suspend fun renameGroup(groupId: String, newTitle: String): GroupItem =
        mutateGroup { session ->
            engine.renameGroup(session, groupId, newTitle)
        }

    override suspend fun deleteGroup(
        groupId: String,
        moveEntriesToParent: Boolean
    ) {
        mutex.withLock {
            val session = current ?: throw IllegalStateException("数据库尚未解锁")
            val expectedGeneration = generation
            val mutation = engine.deleteGroup(session, groupId, moveEntriesToParent)
            try {
                engine.save(session, SaveOptions()) {
                    generation == expectedGeneration && current === session
                }
                mutation.commit()
            } catch (error: Exception) {
                runCatching { mutation.rollback() }
                throw error
            }
        }
    }

    override suspend fun moveEntries(
        entryIds: List<String>,
        targetGroupId: String?
    ) {
        if (entryIds.isEmpty()) return
        mutex.withLock {
            val session = current ?: throw IllegalStateException("数据库尚未解锁")
            val expectedGeneration = generation
            val mutation = engine.moveEntries(session, entryIds, targetGroupId)
            try {
                engine.save(session, SaveOptions()) {
                    generation == expectedGeneration && current === session
                }
                mutation.commit()
            } catch (error: Exception) {
                runCatching { mutation.rollback() }
                throw error
            }
        }
    }

    override suspend fun readPassword(entryId: String): CharArray? = mutex.withLock {
        val session = current ?: throw IllegalStateException("数据库尚未解锁")
        engine.readPassword(session, entryId)
    }

    override suspend fun readExtraFields(entryId: String): List<FieldDraft> = mutex.withLock {
        val session = current ?: throw IllegalStateException("数据库尚未解锁")
        engine.readExtraFields(session, entryId)
    }

    override suspend fun readTotp(entryId: String): TotpCode? = mutex.withLock {
        val session = current ?: throw IllegalStateException("数据库尚未解锁")
        engine.readTotp(session, entryId)
    }

    override suspend fun readPasskey(entryId: String): PasskeyRecord? = mutex.withLock {
        val session = current ?: throw IllegalStateException("数据库尚未解锁")
        engine.readPasskey(session, entryId)
    }

    override suspend fun savePasskey(
        entryId: String?,
        title: String,
        url: String,
        passkey: PasskeyMeta,
        privateKeyPem: CharArray
    ): EntryItem {
        return try {
            mutex.withLock {
                val session = current ?: throw IllegalStateException("数据库尚未解锁")
                val expectedGeneration = generation
                val mutation = engine.savePasskey(
                    session = session,
                    entryId = entryId,
                    title = title,
                    url = url,
                    passkey = passkey,
                    privateKeyPem = privateKeyPem
                )
                try {
                    engine.save(session, SaveOptions()) {
                        generation == expectedGeneration && current === session
                    }
                    mutation.commit()
                } catch (error: Exception) {
                    runCatching { mutation.rollback() }
                    throw error
                }
                mutation.item ?: throw IllegalStateException("保存通行密钥未返回条目")
            }
        } finally {
            privateKeyPem.fill('\u0000')
        }
    }

    private suspend fun mutateEntry(
        draft: EntryDraft,
        block: (VaultSession) -> EntryMutation
    ): EntryItem {
        return try {
            mutex.withLock {
                val session = current ?: throw IllegalStateException("数据库尚未解锁")
                val expectedGeneration = generation
                val mutation = block(session)
                try {
                    engine.save(session, SaveOptions()) {
                        generation == expectedGeneration && current === session
                    }
                    mutation.commit()
                } catch (error: Exception) {
                    runCatching { mutation.rollback() }
                    throw error
                }
                mutation.item
                    ?: throw IllegalStateException("条目操作未返回结果")
            }
        } finally {
            draft.close()
        }
    }

    private suspend fun mutateGroup(
        block: (VaultSession) -> GroupMutation
    ): GroupItem = mutex.withLock {
        val session = current ?: throw IllegalStateException("数据库尚未解锁")
        val expectedGeneration = generation
        val mutation = block(session)
        try {
            engine.save(session, SaveOptions()) {
                generation == expectedGeneration && current === session
            }
            mutation.commit()
        } catch (error: Exception) {
            runCatching { mutation.rollback() }
            throw error
        }
        mutation.item
            ?: throw IllegalStateException("分组操作未返回结果")
    }

    override suspend fun save(session: VaultSession, options: SaveOptions) {
        mutex.withLock {
            val active = current
                ?: throw IllegalStateException("数据库尚未解锁")
            if (active !== session) {
                throw IllegalStateException("会话已失效，请重新解锁")
            }
            val expectedGeneration = generation
            engine.save(active, options) {
                generation == expectedGeneration && current === active
            }
        }
    }

    override suspend fun lock() {
        mutex.withLock {
            val active = current
            if (active == null) {
                mutableState.value = VaultState.Locked
                return@withLock
            }
            generation++
            current = null
            runCatching { engine.lock(active) }
            mutableState.value = VaultState.Locked
        }
    }
}
