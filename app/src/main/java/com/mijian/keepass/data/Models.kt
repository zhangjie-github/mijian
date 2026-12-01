package com.mijian.keepass.data

import java.io.File

/**
 * 一个已导入到应用私有目录的数据库文件。
 */
data class DatabaseRecord(
    val id: String,
    val name: String,
    val filePath: String,
    val lastOpened: Long = 0L
) {
    val file: File get() = File(filePath)
}

/**
 * WebDAV 同步配置。
 */
data class WebDavConfig(
    val serverUrl: String,
    val remotePath: String,
    val username: String,
    val password: String
) {
    val fullUrl: String
        get() {
            val base = serverUrl.trim().trimEnd('/')
            val path = remotePath.trim().trimStart('/')
            return if (path.isEmpty()) base else "$base/$path"
        }

    fun isValid(): Boolean =
        serverUrl.startsWith("http://") || serverUrl.startsWith("https://")
}
