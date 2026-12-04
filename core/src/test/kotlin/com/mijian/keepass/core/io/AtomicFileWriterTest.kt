package com.mijian.keepass.core.io

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

class AtomicFileWriterTest {

    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `writes a new file and removes the temporary file`() {
        val target = tempDir.resolve("vault.kdbx")

        AtomicFileWriter.write(target) { output ->
            output.write("new-content".toByteArray())
        }

        assertEquals("new-content", Files.readString(target))
        assertFalse(Files.exists(tempDir.resolve("vault.kdbx.tmp")))
        assertFalse(Files.exists(tempDir.resolve("vault.kdbx.bak")))
    }

    @Test
    fun `keeps previous content in a backup file`() {
        val target = tempDir.resolve("vault.kdbx")
        Files.writeString(target, "old-content")

        AtomicFileWriter.write(target) { output ->
            output.write("new-content".toByteArray())
        }

        assertEquals("new-content", Files.readString(target))
        assertEquals("old-content", Files.readString(tempDir.resolve("vault.kdbx.bak")))
    }

    @Test
    fun `writers that close the stream are supported`() {
        val target = tempDir.resolve("vault.kdbx")

        AtomicFileWriter.write(target) { output ->
            output.write("closed-writer".toByteArray())
            output.close()
        }

        assertEquals("closed-writer", Files.readString(target))
        assertFalse(Files.exists(tempDir.resolve("vault.kdbx.tmp")))
    }

    @Test
    fun `cancelled commit leaves the original file untouched`() {
        val target = tempDir.resolve("vault.kdbx")
        Files.writeString(target, "old-content")

        assertThrows(IOException::class.java) {
            AtomicFileWriter.write(target, beforeCommit = { false }) { output ->
                output.write("new-content".toByteArray())
            }
        }

        assertEquals("old-content", Files.readString(target))
        assertFalse(Files.exists(tempDir.resolve("vault.kdbx.tmp")))
    }

    @Test
    fun `failed write leaves the original and existing backup untouched`() {
        val target = tempDir.resolve("vault.kdbx")
        val backup = tempDir.resolve("vault.kdbx.bak")
        Files.writeString(target, "old-content")
        Files.writeString(backup, "older-backup")

        assertThrows(IOException::class.java) {
            AtomicFileWriter.write(target) {
                throw IOException("disk full")
            }
        }

        assertEquals("old-content", Files.readString(target))
        assertEquals("older-backup", Files.readString(backup))
        assertFalse(Files.exists(tempDir.resolve("vault.kdbx.tmp")))
    }
}
