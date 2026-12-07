package com.mijian.keepass.data

import android.content.Context
import com.kunzisoft.keepass.database.element.Entry
import com.kunzisoft.keepass.database.element.Group
import com.mijian.keepass.core.vault.DatabaseRef
import com.mijian.keepass.core.vault.EntryDraft
import com.mijian.keepass.core.vault.EntryItem
import com.mijian.keepass.core.vault.UnlockCredential
import com.mijian.keepass.core.vault.VaultRepositoryImpl
import com.mijian.keepass.core.vault.VaultSnapshot
import com.mijian.keepass.core.vault.VaultState
import com.mijian.keepass.vault.kdbx.KdbxVaultEngine
import com.mijian.keepass.vault.kdbx.KdbxVaultSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Android 侧的共享会话入口。
 *
 * 解锁、保存、锁定与条目增删改统一委托给 [VaultRepositoryImpl]，
 * 底层引擎是与桌面端共用的 [KdbxVaultEngine]；
 * 主界面和自动填充共享同一个会话。
 */
object VaultRepository {

    private lateinit var appContext: Context

    private val repository: VaultRepositoryImpl by lazy {
        VaultRepositoryImpl(
            KdbxVaultEngine(File(appContext.cacheDir, "binary_cache"))
        )
    }

    fun initialize(context: Context) {
        appContext = context.applicationContext
    }

    val state: StateFlow<VaultState>?
        get() = repositoryOrNull()?.state

    val session: KdbxVaultSession?
        get() = repositoryOrNull()?.currentSession() as? KdbxVaultSession

    suspend fun unlock(
        record: DatabaseRecord,
        password: CharArray,
        keyFileData: ByteArray?
    ): KdbxVaultSession = withContext(Dispatchers.IO) {
        val session = requireRepository().unlock(
            record.toRef(),
            UnlockCredential(password, keyFileData)
        )
        session as KdbxVaultSession
    }

    suspend fun save(target: KdbxVaultSession? = session) {
        val active = target ?: throw IllegalStateException("数据库尚未解锁")
        withContext(Dispatchers.IO) {
            requireRepository().save(active)
        }
    }

    suspend fun lock() {
        withContext(Dispatchers.IO) {
            repositoryOrNull()?.lock()
        }
    }

    fun rootGroup(): Group? = session?.database?.rootGroup

    fun topGroups(): List<Group> = rootGroup()?.getChildGroups() ?: emptyList()

    fun allEntries(): List<Entry> {
        val root = rootGroup() ?: return emptyList()
        return collectEntries(root)
    }

    fun collectEntries(group: Group): List<Entry> {
        val result = ArrayList<Entry>()
        result.addAll(group.getChildEntries())
        group.getChildGroups().forEach { result.addAll(collectEntries(it)) }
        return result
    }

    suspend fun snapshot(): VaultSnapshot = withContext(Dispatchers.IO) {
        requireRepository().snapshot()
    }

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

    private fun requireRepository(): VaultRepositoryImpl =
        repositoryOrNull() ?: throw IllegalStateException("VaultRepository 未初始化")

    private fun repositoryOrNull(): VaultRepositoryImpl? =
        if (::appContext.isInitialized) repository else null
}

private fun DatabaseRecord.toRef(): DatabaseRef =
    DatabaseRef(id = id, name = name, filePath = filePath)
