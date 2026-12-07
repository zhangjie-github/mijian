package com.mijian.keepass.platform.desktop

import java.awt.Toolkit
import java.awt.datatransfer.Clipboard
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.util.Timer
import java.util.TimerTask

/**
 * Copies sensitive text to the system clipboard and clears it again later.
 *
 * The clear only happens when the clipboard still holds the same value, so a
 * newer copy made by the user is never wiped out.
 */
class ClipboardService(
    private val clipboard: Clipboard = Toolkit.getDefaultToolkit().systemClipboard,
    private val schedule: (delayMillis: Long, action: () -> Unit) -> Unit = { delay, action ->
        sharedTimer.schedule(
            object : TimerTask() {
                override fun run() {
                    // An uncaught exception would kill the shared timer thread and
                    // silently disable every later clipboard clear.
                    runCatching { action() }
                }
            },
            delay
        )
    }
) {

    fun copySensitive(text: String, clearAfterMillis: Long = DEFAULT_CLEAR_MILLIS) {
        clipboard.setContents(StringSelection(text), null)
        schedule(clearAfterMillis) {
            if (readText() == text) {
                clipboard.setContents(StringSelection(""), null)
            }
        }
    }

    private fun readText(): String? = runCatching {
        val contents = clipboard.getData(DataFlavor.stringFlavor) as? Transferable
        contents?.getTransferData(DataFlavor.stringFlavor) as? String
    }.getOrNull()

    companion object {
        const val DEFAULT_CLEAR_MILLIS = 30_000L

        private val sharedTimer = Timer("mijian-clipboard-clear", true)
    }
}
