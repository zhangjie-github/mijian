package com.mijian.keepass.core.io

import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.channels.FileChannel
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

/**
 * Writes a file through a sibling temporary file, keeps a `.bak` copy of the
 * previous content, and replaces the target atomically when the file system
 * supports it.
 *
 * If the replacement fails, the backup is restored so the caller never loses
 * the last known-good file.
 */
object AtomicFileWriter {

    fun write(
        target: Path,
        beforeCommit: () -> Boolean = { true },
        write: (OutputStream) -> Unit
    ) {
        val absoluteTarget = target.toAbsolutePath()
        val parent = absoluteTarget.parent
            ?: throw IOException("Target has no parent directory: $target")
        Files.createDirectories(parent)

        val temp = parent.resolve("${absoluteTarget.fileName}.tmp")
        val backup = parent.resolve("${absoluteTarget.fileName}.bak")

        var backupCreated = false
        try {
            FileOutputStream(temp.toFile()).use { output ->
                write(output)
            }
            // The writer may close the stream itself; reopen and force the file
            // instead of flushing a potentially closed FileOutputStream.
            FileChannel.open(temp, StandardOpenOption.WRITE).use { channel ->
                channel.force(true)
            }

            if (Files.exists(absoluteTarget)) {
                Files.copy(
                    absoluteTarget,
                    backup,
                    StandardCopyOption.REPLACE_EXISTING
                )
                backupCreated = true
            }

            if (!beforeCommit()) {
                throw IOException("Write cancelled before commit: $target")
            }

            try {
                Files.move(
                    temp,
                    absoluteTarget,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp, absoluteTarget, StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (e: Exception) {
            if (backupCreated) {
                runCatching {
                    Files.copy(
                        backup,
                        absoluteTarget,
                        StandardCopyOption.REPLACE_EXISTING
                    )
                }
            }
            throw e
        } finally {
            Files.deleteIfExists(temp)
        }
    }
}
