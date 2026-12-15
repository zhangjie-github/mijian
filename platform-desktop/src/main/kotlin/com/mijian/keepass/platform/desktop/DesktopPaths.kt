package com.mijian.keepass.platform.desktop

import java.io.File
import java.nio.file.Files
import java.nio.file.Path

/**
 * Desktop file locations.
 *
 * Databases stay wherever the user keeps them; the app only owns its cache and
 * recent-file list, which live under LOCALAPPDATA on Windows and under the home
 * directory elsewhere.
 */
object DesktopPaths {

    private val appDir: Path = run {
        val localAppData = System.getenv("LOCALAPPDATA")
        if (!localAppData.isNullOrBlank()) {
            Path.of(localAppData, "MijianKeepass")
        } else {
            Path.of(System.getProperty("user.home"), ".mijiankeepass")
        }
    }

    val cacheDir: File
        get() = appDir.resolve("cache").toFile().apply { mkdirs() }

    /**
     * Downloaded databases (WebDAV working copies).
     *
     * Kept outside [cacheDir] on purpose: locking a vault or a failed unlock
     * clears the engine cache recursively (see `Database.clearAndClose`), and
     * a WebDAV copy has to survive that so the unlock page can reopen it
     * without making the user browse the server again.
     */
    val webDavDir: File
        get() = appDir.resolve("webdav").toFile().apply { mkdirs() }

    val recentFile: Path
        get() = appDir.resolve("recent.txt")

    fun ensureAppDir(): Path {
        Files.createDirectories(appDir)
        return appDir
    }
}

/**
 * Remembers the most recently opened database path.
 */
class RecentFilesStore {

    fun lastOpened(): File? = runCatching {
        val path = DesktopPaths.recentFile
        if (!Files.exists(path)) return null
        val lines = Files.readAllLines(path)
        lines.firstOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let(::File)
            ?.takeIf { it.isFile }
    }.getOrNull()

    fun remember(file: File) {
        runCatching {
            DesktopPaths.ensureAppDir()
            Files.writeString(
                DesktopPaths.recentFile,
                file.absolutePath + System.lineSeparator()
            )
        }
    }
}
