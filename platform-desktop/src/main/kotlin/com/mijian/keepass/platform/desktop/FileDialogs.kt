package com.mijian.keepass.platform.desktop

import java.io.File
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

/**
 * Native file chooser for KDBX databases.
 */
fun pickKdbxFile(currentDirectory: File? = null): File? {
    val chooser = JFileChooser(currentDirectory).apply {
        dialogTitle = "打开 KDBX 数据库"
        fileFilter = FileNameExtensionFilter("KeePass 数据库 (*.kdbx)", "kdbx")
        isAcceptAllFileFilterUsed = false
        fileSelectionMode = JFileChooser.FILES_ONLY
    }
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
        chooser.selectedFile
    } else {
        null
    }
}

/**
 * A key file picked by the user.
 *
 * Holds the raw bytes because KeePass accepts arbitrary files as key files; the
 * caller must [close] it after building the credential to wipe the buffer.
 */
class KeyFileChoice(
    val name: String,
    val bytes: ByteArray
) : AutoCloseable {
    override fun close() {
        bytes.fill(0)
    }
}

/**
 * Native file chooser for key files. Unlike databases, any file can be a key
 * file, so "all files" stays selectable.
 */
fun pickKeyFile(currentDirectory: File? = null): KeyFileChoice? {
    val chooser = JFileChooser(currentDirectory).apply {
        dialogTitle = "选择密钥文件"
        fileFilter = FileNameExtensionFilter("密钥文件 (*.key, *.keyx)", "key", "keyx")
        isAcceptAllFileFilterUsed = true
        fileSelectionMode = JFileChooser.FILES_ONLY
    }
    if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return null
    val file = chooser.selectedFile ?: return null
    return runCatching { KeyFileChoice(file.name, file.readBytes()) }.getOrNull()
}
