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
