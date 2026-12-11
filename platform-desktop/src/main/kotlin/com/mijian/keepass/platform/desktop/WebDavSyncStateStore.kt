package com.mijian.keepass.platform.desktop

import com.mijian.keepass.core.webdav.SyncBaseline
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.Properties

/**
 * Persists per-remote-URL [SyncBaseline] metadata on desktop so conflict
 * detection works across app restarts.
 */
class WebDavSyncStateStore(
    private val file: Path = DesktopPaths.ensureAppDir().resolve("webdav-sync.properties")
) {

    fun load(remoteUrl: String): SyncBaseline? = runCatching {
        if (!Files.exists(file)) return null
        val props = Properties()
        Files.newInputStream(file).use { props.load(it) }
        val key = keyPrefix(remoteUrl)
        val etag = props.getProperty("$key.etag")?.takeIf { it.isNotBlank() }
        val remoteMod = props.getProperty("$key.remoteMod")?.toLongOrNull()
        val localMod = props.getProperty("$key.localMod")?.toLongOrNull() ?: 0L
        val sha = props.getProperty("$key.sha")?.takeIf { it.isNotBlank() }
        if (etag == null && remoteMod == null && sha == null) return null
        SyncBaseline(
            etag = etag,
            remoteLastModified = remoteMod,
            localLastModified = localMod,
            localSha256 = sha
        )
    }.getOrNull()

    fun save(remoteUrl: String, baseline: SyncBaseline) {
        runCatching {
            file.parent?.let { Files.createDirectories(it) }
            val props = Properties()
            if (Files.exists(file)) {
                Files.newInputStream(file).use { props.load(it) }
            }
            val key = keyPrefix(remoteUrl)
            val etag = baseline.etag
            if (etag != null) props.setProperty("$key.etag", etag) else props.remove("$key.etag")

            val remoteMod = baseline.remoteLastModified
            if (remoteMod != null) props.setProperty("$key.remoteMod", remoteMod.toString())
            else props.remove("$key.remoteMod")

            props.setProperty("$key.localMod", baseline.localLastModified.toString())

            val sha = baseline.localSha256
            if (sha != null) props.setProperty("$key.sha", sha) else props.remove("$key.sha")
            Files.newOutputStream(file).use { props.store(it, "Mijian WebDAV Sync Baselines") }
        }
    }

    private fun keyPrefix(remoteUrl: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(remoteUrl.trim().toByteArray(Charsets.UTF_8))
        return "r_" + digest.take(12).joinToString("") { "%02x".format(it) }
    }
}
