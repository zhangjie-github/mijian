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
import java.io.File
import java.io.FileInputStream

class VaultSession(
    val record: DatabaseRecord,
    val database: Database,
    val credential: MasterCredential
)

/**
 * 全局解锁会话：主界面与自动填充服务共享（同一进程）。
 */
object VaultRepository {

    @Volatile
    var session: VaultSession? = null
        private set

    @Synchronized
    fun unlock(
        context: Context,
        record: DatabaseRecord,
        password: CharArray,
        keyFileData: ByteArray?
    ): VaultSession {
        val database = Database()
        val credential = MasterCredential(password, keyFileData)

        FileInputStream(record.file).use { input ->
            database.loadData(
                databaseStream = input,
                masterCredential = credential,
                challengeResponseRetriever = { _, _ -> ByteArray(0) },
                // 允许后续写回：新增条目依赖可写标记
                readOnly = false,
                allowUserVerification = true,
                cacheDirectory = File(context.cacheDir, "binary_cache").apply { mkdirs() },
                limits = buildLimits(),
                fixDuplicateUUID = true,
                progressTaskUpdater = null
            )
        }

        return VaultSession(record, database, credential).also { session = it }
    }

    @Synchronized
    fun lock() {
        session = null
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

    /**
     * 在指定分组下新建条目。仅修改内存中的数据库，落盘需调用 [save]。
     */
    fun createEntry(
        group: Group,
        title: String,
        username: String,
        password: CharArray,
        url: String,
        notes: String,
        iconId: Int = IconImageStandard.KEY_ID,
        extraFields: List<Field> = emptyList()
    ): Entry {
        val entry = Entry(EntryKDBX())
        entry.title = title.trim()
        entry.username = username.trim()
        entry.password = password.copyOf()
        entry.url = url.trim()
        entry.notes = notes.trim()
        entry.icon = IconImage(IconImageStandard(iconId))
        extraFields.filter { it.name.isNotBlank() }.forEach {
            entry.putExtraField(Field(it.name.trim(), it.protectedValue))
        }
        group.addChildEntry(entry)
        entry.parent = group
        entry.touch(modified = true, touchParents = true)
        return entry
    }

    /**
     * 更新条目字段；[group] 与当前父分组不同则一并移动到该分组。
     * 仅修改内存中的数据库，落盘需调用 [save]。
     */
    fun updateEntry(
        entry: Entry,
        group: Group?,
        title: String,
        username: String,
        password: CharArray,
        url: String,
        notes: String,
        iconId: Int? = null,
        extraFields: List<Field>? = null
    ) {
        entry.title = title.trim()
        entry.username = username.trim()
        entry.password = password.copyOf()
        entry.url = url.trim()
        entry.notes = notes.trim()
        if (iconId != null) {
            entry.icon = IconImage(IconImageStandard(iconId))
        }
        if (extraFields != null) {
            // 仅替换可编辑字段，OTP / KP2A 等保留字段原样保留
            entry.getExtraFields()
                .filterNot { ExtraFields.isReserved(it.name) }
                .forEach { entry.entryKDBX?.removeField(it.name) }
            extraFields.filter { it.name.isNotBlank() }.forEach {
                entry.putExtraField(Field(it.name.trim(), it.protectedValue))
            }
        }

        val currentParent = entry.parent
        if (group != null && currentParent?.nodeId != group.nodeId) {
            currentParent?.removeChildEntry(entry)
            currentParent?.touch(modified = true, touchParents = true)
            group.addChildEntry(entry)
            entry.parent = group
        }
        entry.touch(modified = true, touchParents = true)
    }

    /**
     * 从所属分组中移除条目。仅修改内存中的数据库，落盘需调用 [save]。
     */
    fun deleteEntry(entry: Entry) {
        val parent = entry.parent ?: return
        parent.removeChildEntry(entry)
        parent.touch(modified = true, touchParents = true)
    }

    /**
     * 把内存中的数据库写回本地文件。
     *
     * masterCredential 传 null，KDBX 会复用解锁时缓存的复合密钥，
     * 因此保存不需要用户再次输入主密码。写入先落到同目录临时文件，
     * 成功后再替换原文件，避免中途失败损坏数据库。
     */
    @Synchronized
    fun save(context: Context, target: VaultSession? = session) {
        val active = target ?: throw IllegalStateException("数据库尚未解锁")
        val databaseFile = active.record.file
        if (!databaseFile.exists()) throw IllegalStateException("本地数据库文件不存在")

        val cacheFile = File(context.cacheDir, "kdbx_save_${System.currentTimeMillis()}.cache")
        val tempFile = File(databaseFile.parentFile, "${databaseFile.name}.saving")

        try {
            active.database.saveData(
                cacheFile = cacheFile,
                databaseOutputStream = { tempFile.outputStream() },
                masterCredential = null,
                challengeResponseRetriever = { _, _ -> ByteArray(0) },
                limits = buildLimits()
            )
            if (!tempFile.renameTo(databaseFile)) {
                tempFile.copyTo(databaseFile, overwrite = true)
            }
        } finally {
            if (cacheFile.exists()) cacheFile.delete()
            if (tempFile.exists()) tempFile.delete()
        }
    }

    private fun buildLimits(): Limits = Limits(
        isMemorySufficient = { wanted, type ->
            val ratio = if (type == Limits.LimitOperationType.KDF) 0.7 else 0.3
            wanted.toLong() <= (Runtime.getRuntime().maxMemory() * ratio).toLong()
        },
        parallelism = Runtime.getRuntime().availableProcessors().toLong().coerceAtLeast(1)
    )
}
