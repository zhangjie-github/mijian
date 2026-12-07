package com.mijian.keepass.platform.desktop

import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties

data class WebDavConnection(
    val serverUrl: String,
    val remotePath: String,
    val username: String,
    val password: String = ""
)

/**
 * Desktop WebDAV connection settings.
 *
 * The password is encrypted with Windows DPAPI when available; on other
 * platforms it is not written to disk at all, so the user re-enters it.
 */
class WebDavSettingsStore(
    private val file: Path = DesktopPaths.ensureAppDir().resolve("webdav.properties")
) {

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
            username = props.getProperty("username").orEmpty(),
            password = SecretStore.unprotect(props.getProperty("passwordProtected")).orEmpty()
        )
    }.getOrNull()

    fun save(connection: WebDavConnection) {
        runCatching {
            file.parent?.let { Files.createDirectories(it) }
            val props = Properties()
            props.setProperty("serverUrl", connection.serverUrl)
            props.setProperty("remotePath", connection.remotePath)
            props.setProperty("username", connection.username)
            SecretStore.protect(connection.password)?.let { encrypted ->
                props.setProperty("passwordProtected", encrypted)
            }
            Files.newOutputStream(file).use { props.store(it, "Mijian WebDAV") }
        }
    }

    /** True when the platform can store the password encrypted. */
    fun canPersistPassword(): Boolean = SecretStore.isAvailable()
}
