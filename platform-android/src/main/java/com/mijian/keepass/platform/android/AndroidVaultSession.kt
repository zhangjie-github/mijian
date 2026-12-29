package com.mijian.keepass.platform.android

import android.content.Context
import com.mijian.keepass.core.passkey.PasskeyMeta
import com.mijian.keepass.core.passkey.PasskeyRecord
import com.mijian.keepass.core.vault.DatabaseRef
import com.mijian.keepass.core.vault.EntryDraft
import com.mijian.keepass.core.vault.EntryItem
import com.mijian.keepass.core.vault.FieldDraft
import com.mijian.keepass.core.vault.GroupItem
import com.mijian.keepass.core.vault.TotpCode
import com.mijian.keepass.core.vault.UnlockCredential
import com.mijian.keepass.core.vault.VaultRepositoryImpl
import com.mijian.keepass.core.vault.VaultSnapshot
import com.mijian.keepass.core.vault.VaultState
import com.mijian.keepass.vault.kdbx.KdbxVaultEngine
import com.mijian.keepass.vault.kdbx.KdbxVaultSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Android 侧共享密码库会话门面。
 *
 * 仅向上层 `:app` 暴露 `:core` 的不可变模型与平台无关接口，
 * 彻底隔离 `com.kunzisoft.*` 数据库实现；主界面与自动填充服务共用同一会话。
 */
object AndroidVaultSession {

    private lateinit var appContext: Context

    private val engine: KdbxVaultEngine by lazy {
        KdbxVaultEngine(File(appContext.cacheDir, "binary_cache"))
    }

    private val repository: VaultRepositoryImpl by lazy {
        VaultRepositoryImpl(engine)
    }

    fun initialize(context: Context) {
        appContext = context.applicationContext
    }

    suspend fun createDatabase(
        targetFile: File,
        databaseName: String,
        password: CharArray,
        keyFileData: ByteArray? = null
    ) = withContext(Dispatchers.IO) {
        if (!::appContext.isInitialized) {
            throw IllegalStateException("AndroidVaultSession 未初始化")
        }
        engine.createDatabase(
            targetFile = targetFile,
            databaseName = databaseName,
            credential = UnlockCredential(password, keyFileData)
        )
    }

    val state: StateFlow<VaultState>?
        get() = repositoryOrNull()?.state

    val activeRef: DatabaseRef?
        get() = repositoryOrNull()?.currentSession()?.ref

    val isUnlocked: Boolean
        get() = activeRef != null

    /**
     * Copies the active session's unlock credential for biometric enrollment.
     * Caller MUST invoke [StoredUnlockCredential.clear] immediately after use.
     */
    fun copyActiveCredential(databaseId: String): StoredUnlockCredential? {
        val session = repositoryOrNull()?.currentSession() as? KdbxVaultSession ?: return null
        if (session.ref.id != databaseId) return null
        return StoredUnlockCredential(
            password = session.credential.password?.copyOf() ?: charArrayOf(),
            keyFileData = session.credential.keyFileData?.copyOf()
        )
    }

    suspend fun unlock(
        record: DatabaseRecord,
        password: CharArray,
        keyFileData: ByteArray?
    ): VaultSnapshot = withContext(Dispatchers.IO) {
        val repo = requireRepository()
        repo.unlock(record.toRef(), UnlockCredential(password, keyFileData))
        repo.snapshot()
    }

    suspend fun lock() {
        withContext(Dispatchers.IO) {
            repositoryOrNull()?.lock()
        }
    }

    suspend fun snapshot(): VaultSnapshot = withContext(Dispatchers.IO) {
        requireRepository().snapshot()
    }

    fun snapshotOrNullBlocking(): VaultSnapshot? = runCatching {
        val repo = repositoryOrNull() ?: return null
        if (repo.currentSession() == null) return null
        runBlocking { repo.snapshot() }
    }.getOrNull()

    suspend fun createEntry(draft: EntryDraft): EntryItem = withContext(Dispatchers.IO) {
        requireRepository().createEntry(draft)
    }

    suspend fun updateEntry(entryId: String, draft: EntryDraft): EntryItem =
        withContext(Dispatchers.IO) {
            requireRepository().updateEntry(entryId, draft)
        }

    suspend fun deleteEntry(entryId: String) = withContext(Dispatchers.IO) {
        requireRepository().deleteEntry(entryId)
    }

    suspend fun createGroup(
        parentGroupId: String?,
        title: String,
        standardIconId: Int? = null
    ): GroupItem = withContext(Dispatchers.IO) {
        requireRepository().createGroup(parentGroupId, title, standardIconId)
    }

    suspend fun renameGroup(groupId: String, newTitle: String): GroupItem =
        withContext(Dispatchers.IO) {
            requireRepository().renameGroup(groupId, newTitle)
        }

    suspend fun deleteGroup(
        groupId: String,
        moveEntriesToParent: Boolean = false
    ) = withContext(Dispatchers.IO) {
        requireRepository().deleteGroup(groupId, moveEntriesToParent)
    }

    suspend fun moveEntries(
        entryIds: List<String>,
        targetGroupId: String?
    ) = withContext(Dispatchers.IO) {
        requireRepository().moveEntries(entryIds, targetGroupId)
    }

    suspend fun readPassword(entryId: String): CharArray? = withContext(Dispatchers.IO) {
        requireRepository().readPassword(entryId)
    }

    fun readPasswordBlocking(entryId: String): CharArray? = runCatching {
        val repo = repositoryOrNull() ?: return null
        runBlocking { repo.readPassword(entryId) }
    }.getOrNull()

    suspend fun readExtraFields(entryId: String): List<FieldDraft> = withContext(Dispatchers.IO) {
        requireRepository().readExtraFields(entryId)
    }

    suspend fun readTotp(entryId: String): TotpCode? = withContext(Dispatchers.IO) {
        requireRepository().readTotp(entryId)
    }

    suspend fun readPasskey(entryId: String): PasskeyRecord? = withContext(Dispatchers.IO) {
        requireRepository().readPasskey(entryId)
    }

    suspend fun savePasskey(
        entryId: String?,
        title: String,
        url: String,
        passkey: PasskeyMeta,
        privateKeyPem: CharArray
    ): EntryItem = withContext(Dispatchers.IO) {
        requireRepository().savePasskey(entryId, title, url, passkey, privateKeyPem)
    }

    private fun requireRepository(): VaultRepositoryImpl =
        repositoryOrNull() ?: throw IllegalStateException("AndroidVaultSession 未初始化")

    private fun repositoryOrNull(): VaultRepositoryImpl? =
        if (::appContext.isInitialized) repository else null
}
