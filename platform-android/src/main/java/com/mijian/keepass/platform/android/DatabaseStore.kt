package com.mijian.keepass.platform.android

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.mijian.keepass.core.io.AtomicFileWriter
import com.mijian.keepass.core.webdav.WebDavSyncService
import java.io.File
import java.io.IOException

/**
 * 单密码库存储管理：整个应用有且仅有一个生效的 KDBX 密码库。
 *
 * - 首次启动未设置密码库时 [currentVault] 返回 null；
 * - 从旧版多库升级时，首次读取会自动沿用最近打开的那个密码库；
 * - 更换或移除密码库时，清理旧密码库文件与备份，确保应用内始终只有一个密码库。
 */
class DatabaseStore(private val context: Context) {

    private val prefs = context.getSharedPreferences("databases", Context.MODE_PRIVATE)

    val databasesDir: File
        get() = File(context.filesDir, "databases").apply { mkdirs() }

    /** WebDAV 同步冲突副本存放目录，与当前生效密码库隔离。 */
    val conflictsDir: File
        get() = File(context.filesDir, "conflicts").apply { mkdirs() }

    fun currentVault(): DatabaseRecord? {
        val activeId = prefs.getString(KEY_ACTIVE_VAULT, null)
        if (!activeId.isNullOrBlank()) {
            val file = File(databasesDir, activeId)
            if (file.isFile) {
                return buildRecord(file)
            }
            prefs.edit().remove(KEY_ACTIVE_VAULT).apply()
            return null
        }

        if (!prefs.getBoolean(KEY_SINGLE_VAULT_MIGRATED, false)) {
            val legacy = findLegacyCandidate()
            prefs.edit().apply {
                putBoolean(KEY_SINGLE_VAULT_MIGRATED, true)
                if (legacy != null) putString(KEY_ACTIVE_VAULT, legacy.id)
            }.apply()
            return legacy
        }

        return null
    }

    fun hasVault(): Boolean = currentVault() != null

    fun touch(record: DatabaseRecord) {
        prefs.edit().putLong(keyLastOpened(record.id), System.currentTimeMillis()).apply()
    }

    fun resolveDisplayName(uri: Uri): String {
        val fromCursor = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        }.getOrNull()
        return fromCursor?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "vault.kdbx"
    }

    /**
     * 通过 SAF 导入本地 .kdbx 文件并设为唯一密码库。
     * 先校验文件头为有效 KDBX，避免误选非密码库文件破坏已有密码库。
     */
    fun replaceWithImported(uri: Uri): DatabaseRecord {
        val resolver = context.contentResolver
        val displayName = resolveDisplayName(uri)

        val safeName = sanitizeFileName(displayName)
        val temp = File(databasesDir, ".import_${System.currentTimeMillis()}.tmp")
        try {
            resolver.openInputStream(uri)?.use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IOException("无法读取所选文件")

            if (!WebDavSyncService.isKdbxFile(temp)) {
                throw IOException("所选文件不是有效的 KDBX 密码库")
            }
            return installVaultFile(temp, safeName)
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    /**
     * 将已校验的临时 KDBX 文件（如 WebDAV 下载或新建库）安装为应用唯一密码库。
     */
    fun replaceWithFile(
        sourceFile: File,
        displayFileName: String,
        lastModified: Long? = null
    ): DatabaseRecord {
        if (!WebDavSyncService.isKdbxFile(sourceFile)) {
            throw IOException("文件不是有效的 KDBX 密码库")
        }
        return installVaultFile(sourceFile, sanitizeFileName(displayFileName), lastModified)
    }

    /**
     * 移除当前密码库文件及备份，返回被移除的密码库 ID（便于上层清理指纹与同步配置）。
     */
    fun clearVault(): String? {
        val previousId = currentVault()?.id ?: prefs.getString(KEY_ACTIVE_VAULT, null)
        databasesDir.listFiles()?.forEach { file ->
            if (file.isFile && isVaultRelatedFile(file.name)) {
                file.delete()
            }
        }
        prefs.edit().apply {
            remove(KEY_ACTIVE_VAULT)
            putBoolean(KEY_SINGLE_VAULT_MIGRATED, true)
            if (previousId != null) remove(keyLastOpened(previousId))
        }.apply()
        return previousId
    }

    fun sanitizeFileName(rawName: String): String {
        var name = rawName.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^\\p{L}\\p{N}._-]"), "_")
            .ifBlank { "vault.kdbx" }
        if (!name.lowercase().endsWith(".kdbx") && !name.lowercase().endsWith(".kdb")) {
            name += ".kdbx"
        }
        return name
    }

    private fun installVaultFile(
        sourceFile: File,
        fileName: String,
        lastModified: Long? = null
    ): DatabaseRecord {
        val previousId = prefs.getString(KEY_ACTIVE_VAULT, null)
        val target = File(databasesDir, fileName)

        AtomicFileWriter.write(target.toPath()) { output ->
            sourceFile.inputStream().use { it.copyTo(output) }
        }
        if (lastModified != null && lastModified > 0L) {
            target.setLastModified(lastModified)
        }

        // 确保目录中只保留当前这一个密码库文件（及自身的备份）
        databasesDir.listFiles()?.forEach { existing ->
            if (existing.isFile &&
                existing.name != target.name &&
                existing.name != "${target.name}.bak" &&
                isVaultRelatedFile(existing.name)
            ) {
                existing.delete()
            }
        }

        val now = System.currentTimeMillis()
        prefs.edit().apply {
            if (previousId != null && previousId != target.name) {
                remove(keyLastOpened(previousId))
            }
            putString(KEY_ACTIVE_VAULT, target.name)
            putBoolean(KEY_SINGLE_VAULT_MIGRATED, true)
            putLong(keyLastOpened(target.name), now)
        }.apply()

        return DatabaseRecord(
            id = target.name,
            name = target.nameWithoutExtension,
            filePath = target.absolutePath,
            lastOpened = now
        )
    }

    private fun findLegacyCandidate(): DatabaseRecord? {
        val files = databasesDir.listFiles()
            ?.filter { file ->
                file.isFile && file.name.lowercase().let { name ->
                    (name.endsWith(".kdbx") || name.endsWith(".kdb")) && !name.contains(".conflict-")
                }
            }
            ?: emptyList()
        return files.map { buildRecord(it) }
            .sortedByDescending { it.lastOpened }
            .firstOrNull()
    }

    private fun buildRecord(file: File): DatabaseRecord = DatabaseRecord(
        id = file.name,
        name = file.nameWithoutExtension,
        filePath = file.absolutePath,
        lastOpened = prefs.getLong(keyLastOpened(file.name), 0L)
    )

    private fun isVaultRelatedFile(name: String): Boolean {
        val lower = name.lowercase()
        return lower.endsWith(".kdbx") ||
            lower.endsWith(".kdb") ||
            lower.endsWith(".kdbx.bak") ||
            lower.endsWith(".kdb.bak")
    }

    private fun keyLastOpened(id: String) = "last_opened_$id"

    private companion object {
        const val KEY_ACTIVE_VAULT = "active_vault_id"
        const val KEY_SINGLE_VAULT_MIGRATED = "single_vault_migrated"
    }
}
