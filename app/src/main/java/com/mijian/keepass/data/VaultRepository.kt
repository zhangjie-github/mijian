package com.mijian.keepass.data

import android.content.Context
import com.kunzisoft.keepass.database.crypto.kdf.Limits
import com.kunzisoft.keepass.database.element.Database
import com.kunzisoft.keepass.database.element.Entry
import com.kunzisoft.keepass.database.element.Field
import com.kunzisoft.keepass.database.element.Group
import com.kunzisoft.keepass.database.element.MasterCredential
import com.kunzisoft.keepass.database.element.entry.EntryKDBX
import com.kunzisoft.keepass.database.element.icon.IconImage
import com.kunzisoft.keepass.database.element.icon.IconImageStandard
import com.kunzisoft.keepass.database.element.node.NodeIdUUID
import com.kunzisoft.keepass.database.element.security.ProtectedString
import com.mijian.keepass.core.io.AtomicFileWriter
import com.mijian.keepass.core.vault.DatabaseRef
import com.mijian.keepass.core.vault.EntryDraft
import com.mijian.keepass.core.vault.EntryItem
import com.mijian.keepass.core.vault.EntryMutation
import com.mijian.keepass.core.vault.GroupItem
import com.mijian.keepass.core.vault.SaveOptions
import com.mijian.keepass.core.vault.UnlockCredential
import com.mijian.keepass.core.vault.VaultEngine
import com.mijian.keepass.core.vault.VaultRepositoryImpl
import com.mijian.keepass.core.vault.VaultSession as CoreVaultSession
import com.mijian.keepass.core.vault.VaultSnapshot
import com.mijian.keepass.core.vault.VaultState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.util.UUID

class VaultSession(
    val record: DatabaseRecord,
    val database: Database,
    val credential: MasterCredential
) : CoreVaultSession {

    override val ref: DatabaseRef
        get() = DatabaseRef(record.id, record.name, record.filePath)
}

/**
 * Android 侧的共享会话入口。
 *
 * 解锁、保存、锁定与条目增删改统一委托给 [VaultRepositoryImpl]；
 * 主界面和自动填充共享同一个会话。
 */
object VaultRepository {

    private lateinit var appContext: Context

    private val repository: VaultRepositoryImpl by lazy {
        VaultRepositoryImpl(AndroidVaultEngine(appContext))
    }

    fun initialize(context: Context) {
        appContext = context.applicationContext
    }

    val state: StateFlow<VaultState>?
        get() = repositoryOrNull()?.state

    val session: VaultSession?
        get() = repositoryOrNull()?.currentSession() as? VaultSession

    suspend fun unlock(
        record: DatabaseRecord,
        password: CharArray,
        keyFileData: ByteArray?
    ): VaultSession = withContext(Dispatchers.IO) {
        val session = requireRepository().unlock(
            record.toRef(),
            UnlockCredential(password, keyFileData)
        )
        session as VaultSession
    }

    suspend fun save(target: VaultSession? = session) {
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

private class AndroidVaultEngine(
    private val context: Context
) : VaultEngine {

    private val cacheDirectory = File(context.cacheDir, "binary_cache").apply { mkdirs() }

    override suspend fun unlock(
        ref: DatabaseRef,
        credential: UnlockCredential
    ): CoreVaultSession {
        val record = DatabaseRecord(
            id = ref.id,
            name = ref.name,
            filePath = ref.filePath
        )
        val database = Database()
        val masterCredential = MasterCredential(
            credential.password,
            credential.keyFileData
        )

        try {
            FileInputStream(record.file).use { input ->
                database.loadData(
                    databaseStream = input,
                    masterCredential = masterCredential,
                    challengeResponseRetriever = { _, _ -> ByteArray(0) },
                    // 允许后续写回：新增条目依赖可写标记
                    readOnly = false,
                    allowUserVerification = true,
                    cacheDirectory = cacheDirectory,
                    limits = buildLimits(),
                    fixDuplicateUUID = true,
                    progressTaskUpdater = null
                )
            }
        } catch (error: Exception) {
            runCatching { database.clearAndClose(cacheDirectory) }
            masterCredential.clear()
            throw error
        }

        return VaultSession(record, database, masterCredential)
    }

    override fun snapshot(session: CoreVaultSession): VaultSnapshot {
        val active = session as? VaultSession
            ?: throw IllegalArgumentException("不支持的会话类型")
        val groups = mutableListOf<GroupItem>()
        val entries = mutableListOf<EntryItem>()
        fun visit(group: Group) {
            groups += group.toItem()
            group.getChildEntries().forEach { entries += it.toItem() }
            group.getChildGroups().forEach { visit(it) }
        }
        active.database.rootGroup?.let { visit(it) }
        return VaultSnapshot(groups = groups, entries = entries)
    }

    override fun createEntry(
        session: CoreVaultSession,
        draft: EntryDraft
    ): EntryMutation {
        val active = session as? VaultSession
            ?: throw IllegalArgumentException("不支持的会话类型")
        val database = active.database
        val group = draft.groupId
            ?.let { database.findGroup(it) }
            ?: database.rootGroup
            ?: throw IllegalStateException("数据库根分组不可用")

        val entry = Entry(EntryKDBX())
        applyDraft(entry, draft, isNew = true)
        group.addChildEntry(entry)
        entry.parent = group
        entry.touch(modified = true, touchParents = true)

        return EntryMutation(entry.toItem()) {
            group.removeChildEntry(entry)
            group.touch(modified = true, touchParents = true)
        }
    }

    override fun updateEntry(
        session: CoreVaultSession,
        entryId: String,
        draft: EntryDraft
    ): EntryMutation {
        val active = session as? VaultSession
            ?: throw IllegalArgumentException("不支持的会话类型")
        val database = active.database
        val entry = database.findEntry(entryId)
            ?: throw IllegalStateException("条目不存在")

        val oldTitle = entry.title
        val oldUsername = entry.username
        val oldPassword = entry.password.copyOf()
        val oldUrl = entry.url
        val oldNotes = entry.notes
        val oldIcon = entry.icon
        val oldParent = entry.parent
        val oldEditableFields = ExtraFields.editable(entry).map { Field(it) }

        applyDraft(entry, draft, isNew = false)
        val targetGroupId = draft.groupId
        if (targetGroupId != null) {
            val targetGroup = database.findGroup(targetGroupId)
            val currentParent = entry.parent
            if (targetGroup != null &&
                currentParent?.nodeIdKDBX?.id?.toString() != targetGroupId
            ) {
                currentParent?.removeChildEntry(entry)
                currentParent?.touch(modified = true, touchParents = true)
                targetGroup.addChildEntry(entry)
                entry.parent = targetGroup
            }
        }
        entry.touch(modified = true, touchParents = true)

        return EntryMutation(
            item = entry.toItem(),
            rollback = {
                entry.title = oldTitle
                entry.username = oldUsername
                entry.password = oldPassword.copyOf()
                entry.url = oldUrl
                entry.notes = oldNotes
                entry.icon = oldIcon
                entry.getExtraFields()
                    .filterNot { ExtraFields.isReserved(it.name) }
                    .forEach { entry.entryKDBX?.removeField(it.name) }
                oldEditableFields.forEach { entry.putExtraField(Field(it)) }

                val currentParent = entry.parent
                if (oldParent != null && currentParent?.nodeId != oldParent.nodeId) {
                    currentParent?.removeChildEntry(entry)
                    currentParent?.touch(modified = true, touchParents = true)
                    oldParent.addChildEntry(entry)
                    entry.parent = oldParent
                }
                entry.touch(modified = true, touchParents = true)
                oldPassword.fill('\u0000')
            },
            commit = {
                oldPassword.fill('\u0000')
            }
        )
    }

    override fun deleteEntry(
        session: CoreVaultSession,
        entryId: String
    ): EntryMutation {
        val active = session as? VaultSession
            ?: throw IllegalArgumentException("不支持的会话类型")
        val entry = active.database.findEntry(entryId)
            ?: throw IllegalStateException("条目不存在")
        val parent = entry.parent
            ?: throw IllegalStateException("条目不属于任何分组")

        parent.removeChildEntry(entry)
        parent.touch(modified = true, touchParents = true)
        return EntryMutation(entry.toItem()) {
            parent.addChildEntry(entry)
            entry.parent = parent
            parent.touch(modified = true, touchParents = true)
        }
    }

    private fun applyDraft(entry: Entry, draft: EntryDraft, isNew: Boolean) {
        entry.title = draft.title.trim()
        entry.username = draft.username.trim()
        entry.password = draft.password.copyOf()
        entry.url = draft.url.trim()
        entry.notes = draft.notes.trim()

        val iconId = draft.standardIconId
        if (isNew) {
            entry.icon = IconImage(IconImageStandard(iconId ?: IconImageStandard.KEY_ID))
        } else if (iconId != null) {
            entry.icon = IconImage(IconImageStandard(iconId))
        }

        if (!isNew) {
            // 仅替换可编辑字段，OTP / KP2A 等保留字段原样保留
            entry.getExtraFields()
                .filterNot { ExtraFields.isReserved(it.name) }
                .forEach { entry.entryKDBX?.removeField(it.name) }
        }
        draft.extraFields.filter { it.name.isNotBlank() }.forEach {
            entry.putExtraField(
                Field(it.name.trim(), ProtectedString(it.protected, it.value))
            )
        }
    }

    private fun Entry.toItem(): EntryItem = EntryItem(
        id = nodeId.id.toString(),
        groupId = parent?.nodeIdKDBX?.id?.toString(),
        title = title,
        username = username,
        url = url,
        notes = notes,
        tags = tags.toStringList(),
        standardIconId = icon.standard.id,
        customIconId = icon.custom.uuid
            .takeIf { !icon.custom.isUnknown }
            ?.toString(),
        hasTotp = getOtpElement() != null,
        isExpired = expires && expiryTime.isCurrentlyExpire()
    )

    private fun Group.toItem(): GroupItem = GroupItem(
        id = nodeIdKDBX.id.toString(),
        title = title,
        parentId = parent?.nodeIdKDBX?.id?.toString(),
        standardIconId = icon.standard.id,
        customIconId = icon.custom.uuid
            .takeIf { !icon.custom.isUnknown }
            ?.toString(),
        tags = tags.toStringList()
    )

    private fun Database.findEntry(entryId: String): Entry? = runCatching {
        getEntryById(NodeIdUUID(UUID.fromString(entryId)))
    }.getOrNull()

    private fun Database.findGroup(groupId: String): Group? = runCatching {
        getGroupById(NodeIdUUID(UUID.fromString(groupId)))
    }.getOrNull()

    override suspend fun save(
        session: CoreVaultSession,
        options: SaveOptions,
        beforeCommit: () -> Boolean
    ) {
        val active = session as? VaultSession
            ?: throw IllegalArgumentException("不支持的会话类型")
        val databaseFile = active.record.file
        if (!databaseFile.exists()) throw IllegalStateException("本地数据库文件不存在")

        val cacheFile = File(context.cacheDir, "kdbx_save_${System.currentTimeMillis()}.cache")
        try {
            AtomicFileWriter.write(databaseFile.toPath(), beforeCommit) { output ->
                active.database.saveData(
                    cacheFile = cacheFile,
                    databaseOutputStream = { output },
                    masterCredential = null,
                    challengeResponseRetriever = { _, _ -> ByteArray(0) },
                    limits = buildLimits()
                )
            }
        } finally {
            if (cacheFile.exists()) cacheFile.delete()
        }
    }

    override suspend fun lock(session: CoreVaultSession) {
        val active = session as? VaultSession ?: return
        runCatching { active.database.clearAndClose(cacheDirectory) }
        active.credential.clear()
    }

    private fun buildLimits(): Limits = Limits(
        isMemorySufficient = { wanted, type ->
            val ratio = if (type == Limits.LimitOperationType.KDF) 0.7 else 0.3
            wanted.toLong() <= (Runtime.getRuntime().maxMemory() * ratio).toLong()
        },
        parallelism = Runtime.getRuntime().availableProcessors().toLong().coerceAtLeast(1)
    )
}
