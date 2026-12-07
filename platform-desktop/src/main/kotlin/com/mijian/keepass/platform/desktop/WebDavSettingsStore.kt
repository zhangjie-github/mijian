package com.mijian.keepass.platform.desktop

import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties

data class WebDavConnection(
    val serverUrl: String,
    val remotePath: String,
    val username: String
)

/**
 * Desktop WebDAV connection settings.
 *
 * The password is deliberately not persisted yet: until the DPAPI-backed store
 * lands, it is re-entered per session instead of being written to disk in clear.
 */
class WebDavSettingsStore {

    private val file: Path
        get() = DesktopPaths.ensureAppDir().resolve("webdav.properties")

    fun load(): WebDavConnection? = runCatching {
        if (!Files.exists(file)) return null
        val props = Properties()
        Files.newInputStream(file).use { props.load(it) }
        val server = props.getProperty("serverUrl")
            ?.takeIf { it.isNotBlank() }
            ?: return null
        WebDavConnection(
            serverUrl = server,
            remotePath = props.getProperty("remotePath").orEmpty(),
            username = props.getProperty("username").orEmpty()
        )
    }.getOrNull()

    fun save(connection: WebDavConnection) {
        runCatching {
            DesktopPaths.ensureAppDir()
            val props = Properties()
            props.setProperty("serverUrl", connection.serverUrl)
            props.setProperty("remotePath", connection.remotePath)
            props.setProperty("username", connection.username)
            Files.newOutputStream(file).use { props.store(it, "Mijian WebDAV") }
        }
    }
}
