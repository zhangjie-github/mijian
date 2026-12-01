package com.mijian.keepass.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

/**
 * 管理应用私有目录中的 KDBX 文件，并在本地记录最近打开时间。
 */
class DatabaseStore(private val context: Context) {

    private val prefs = context.getSharedPreferences("databases", Context.MODE_PRIVATE)
    private val remoteMap = context.getSharedPreferences("remote_databases", Context.MODE_PRIVATE)

    val databasesDir: File
        get() = File(context.filesDir, "databases").apply { mkdirs() }

    fun list(): List<DatabaseRecord> {
        val files = databasesDir.listFiles()
            ?.filter { it.isFile && it.name.lowercase().let { name -> name.endsWith(".kdbx") || name.endsWith(".kdb") } }
            ?: emptyList()
        return files.map { file ->
            DatabaseRecord(
                id = file.name,
                name = file.nameWithoutExtension,
                filePath = file.absolutePath,
                lastOpened = prefs.getLong(keyLastOpened(file.name), 0L)
            )
        }.sortedByDescending { it.lastOpened }
    }

    fun touch(record: DatabaseRecord) {
        prefs.edit().putLong(keyLastOpened(record.id), System.currentTimeMillis()).apply()
    }

    fun lastOpenedRecord(): DatabaseRecord? = list().firstOrNull()

    /**
     * 通过 SAF 导入数据库：复制到应用私有目录，避免后续失去 URI 权限。
     */
    fun import(uri: Uri): DatabaseRecord {
        val resolver = context.contentResolver
        val displayName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
            ?: "database.kdbx"

        var safeName = displayName.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^\\p{L}\\p{N}._-]"), "_")
            .ifBlank { "database.kdbx" }
        if (!safeName.lowercase().endsWith(".kdbx") && !safeName.lowercase().endsWith(".kdb")) {
            safeName += ".kdbx"
        }

        val target = uniqueTarget(safeName)

        resolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: throw IllegalStateException("无法读取所选文件")

        val record = DatabaseRecord(
            id = target.name,
            name = target.nameWithoutExtension,
            filePath = target.absolutePath,
            lastOpened = System.currentTimeMillis()
        )
        touch(record)
        return record
    }

    fun delete(record: DatabaseRecord): Boolean {
        prefs.edit().remove(keyLastOpened(record.id)).apply()
        return record.file.delete()
    }

    fun sanitizeFileName(rawName: String): String {
        var name = rawName.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^\\p{L}\\p{N}._-]"), "_")
            .ifBlank { "database.kdbx" }
        if (!name.lowercase().endsWith(".kdbx") && !name.lowercase().endsWith(".kdb")) {
            name += ".kdbx"
        }
        return name
    }

    fun uniqueTarget(fileName: String): File {
        var target = File(databasesDir, fileName)
        var index = 1
        while (target.exists()) {
            val base = fileName.substringBeforeLast('.')
            val ext = fileName.substringAfterLast('.')
            target = File(databasesDir, "$base ($index).$ext")
            index++
        }
        return target
    }

    fun mappedFile(remoteUrl: String): File? {
        val name = remoteMap.getString(remoteKey(remoteUrl), null) ?: return null
        return File(databasesDir, name).takeIf { it.exists() }
    }

    fun setRemoteMapping(remoteUrl: String, fileName: String) {
        remoteMap.edit().putString(remoteKey(remoteUrl), fileName).apply()
    }

    private fun remoteKey(remoteUrl: String) = "remote_$remoteUrl"

    private fun keyLastOpened(id: String) = "last_opened_$id"
}
