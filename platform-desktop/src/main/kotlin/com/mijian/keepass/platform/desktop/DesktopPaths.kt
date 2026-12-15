package com.mijian.keepass.platform.desktop

import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties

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
 * A WebDAV database opened last time.
 *
 * Identifies the working copy and where it came from. The password is never
 * stored here: it stays in `WebDavSettingsStore` behind DPAPI.
 */
data class RecentRemote(
    val file: File,
    val serverUrl: String,
    val remotePath: String,
    val username: String
)

/**
 * Remembers the most recently opened database path, whether it was a local
 * file or a WebDAV working copy.
 */
class RecentFilesStore(
    private val localFile: Path = DesktopPaths.recentFile,
    private val remoteFile: Path = DesktopPaths.ensureAppDir().resolve("recent-remote.properties")
) {

    fun lastOpened(): File? = runCatching {
        if (!Files.exists(localFile)) return null
        val lines = Files.readAllLines(localFile)
        lines.firstOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let(::File)
            ?.takeIf { it.isFile }
    }.getOrNull()

    fun remember(file: File) {
        runCatching {
            DesktopPaths.ensureAppDir()
            Files.writeString(localFile, file.absolutePath + System.lineSeparator())
            // A local database becomes the default again; drop the WebDAV marker
            // so the next start does not prefer the old remote copy.
            Files.deleteIfExists(remoteFile)
        }
    }

    /** Marks a WebDAV database as the default for the next start. */
    fun rememberRemote(file: File, serverUrl: String, remotePath: String, username: String) {
        runCatching {
            DesktopPaths.ensureAppDir()
            val props = Properties()
            props.setProperty("file", file.absolutePath)
            props.setProperty("serverUrl", serverUrl)
            props.setProperty("remotePath", remotePath)
            props.setProperty("username", username)
            Files.newOutputStream(remoteFile).use { props.store(it, "Mijian recent WebDAV database") }
        }
    }

    fun lastRemote(): RecentRemote? = runCatching {
        if (!Files.exists(remoteFile)) return null
        val props = Properties()
        Files.newInputStream(remoteFile).use { props.load(it) }
        val file = props.getProperty("file")
            ?.takeIf { it.isNotBlank() }
            ?.let(::File)
            ?.takeIf { it.isFile }
            ?: return null
        val serverUrl = props.getProperty("serverUrl")
            ?.takeIf { it.isNotBlank() }
            ?: return null
        RecentRemote(
            file = file,
            serverUrl = serverUrl,
            remotePath = props.getProperty("remotePath").orEmpty(),
            username = props.getProperty("username").orEmpty()
        )
    }.getOrNull()
}
