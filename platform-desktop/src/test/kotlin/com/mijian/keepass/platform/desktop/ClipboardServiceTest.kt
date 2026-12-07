package com.mijian.keepass.platform.desktop

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.awt.datatransfer.Clipboard
import java.awt.datatransfer.ClipboardOwner
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable

class ClipboardServiceTest {

    @Test
    fun `copies and clears after the scheduled delay`() {
        val clipboard = MemoryClipboard()
        var pending: (() -> Unit)? = null
        val service = ClipboardService(clipboard) { _, action -> pending = action }

        service.copySensitive("s3cret", 1000)
        assertEquals("s3cret", clipboard.currentText())

        val action = pending ?: error("clear action was not scheduled")
        action()
        assertEquals("", clipboard.currentText())
    }

    @Test
    fun `keeps a newer value copied by the user`() {
        val clipboard = MemoryClipboard()
        var pending: (() -> Unit)? = null
        val service = ClipboardService(clipboard) { _, action -> pending = action }

        service.copySensitive("s3cret", 1000)
        clipboard.setContents(StringSelection("user-value"), null)

        val action = pending ?: error("clear action was not scheduled")
        action()
        assertEquals("user-value", clipboard.currentText())
    }

    @Test
    fun `clearing an already empty clipboard is harmless`() {
        val clipboard = MemoryClipboard()
        var pending: (() -> Unit)? = null
        val service = ClipboardService(clipboard) { _, action -> pending = action }

        service.copySensitive("s3cret", 1000)
        clipboard.setContents(StringSelection(""), null)

        val action = pending ?: error("clear action was not scheduled")
        action()
        assertEquals("", clipboard.currentText())
    }

    private class MemoryClipboard : Clipboard(null) {
        private var text: String? = null

        fun currentText(): String? = text

        override fun setContents(contents: Transferable?, owner: ClipboardOwner?) {
            text = contents?.let {
                runCatching { it.getTransferData(DataFlavor.stringFlavor) as? String }
                    .getOrNull()
            }
        }

        override fun getData(flavor: DataFlavor): Transferable =
            StringSelection(text ?: "")
    }
}
