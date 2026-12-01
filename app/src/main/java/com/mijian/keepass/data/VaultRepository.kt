package com.mijian.keepass.data

import android.content.Context
import com.kunzisoft.keepass.database.crypto.kdf.Limits
import com.kunzisoft.keepass.database.element.Database
import com.kunzisoft.keepass.database.element.Entry
import com.kunzisoft.keepass.database.element.Group
import com.kunzisoft.keepass.database.element.MasterCredential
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
        val limits = Limits(
            isMemorySufficient = { wanted, type ->
                val ratio = if (type == Limits.LimitOperationType.KDF) 0.7 else 0.3
                wanted.toLong() <= (Runtime.getRuntime().maxMemory() * ratio).toLong()
            },
            parallelism = Runtime.getRuntime().availableProcessors().toLong().coerceAtLeast(1)
        )

        FileInputStream(record.file).use { input ->
            database.loadData(
                databaseStream = input,
                masterCredential = credential,
                challengeResponseRetriever = { _, _ -> ByteArray(0) },
                readOnly = true,
                allowUserVerification = true,
                cacheDirectory = File(context.cacheDir, "binary_cache").apply { mkdirs() },
                limits = limits,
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
}
