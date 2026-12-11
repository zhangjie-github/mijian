package com.mijian.keepass.platform.android

import com.mijian.keepass.core.vault.DatabaseRef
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

    fun toRef(): DatabaseRef = DatabaseRef(id = id, name = name, filePath = filePath)
}
