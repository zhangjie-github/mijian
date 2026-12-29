package com.mijian.keepass.platform.desktop

import com.mijian.keepass.core.webdav.SyncBaseline
import com.mijian.keepass.core.webdav.WebDavConfig
import java.io.File

/**
 * A WebDAV database that can be reopened straight away on the next start.
 */
data class RestorableRemote(
    val file: File,
    val config: WebDavConfig,
    val baseline: SyncBaseline?
)

/**
 * Rebuilds a WebDAV source from the recent marker.
 *
 * The password comes only from [WebDavSettingsStore] (DPAPI-protected); the
 * marker is accepted only when the stored connection still points at the same
 * server and user, so a changed connection never unlocks with stale settings.
 * Returns null on any mismatch, letting the caller fall back to a local
 * database or the start page.
 */
fun restoreRemote(
    recents: RecentFilesStore,
    settings: WebDavSettingsStore,
    syncState: WebDavSyncStateStore
): RestorableRemote? {
    val remote = recents.lastRemote() ?: return null
    val connection = settings.load() ?: return null
    if (connection.password.isBlank()) return null
    if (connection.serverUrl.trim().trimEnd('/') != remote.serverUrl.trim().trimEnd('/')) return null
    if (connection.username != remote.username) return null

    val config = WebDavConfig(
        serverUrl = remote.serverUrl,
        remotePath = remote.remotePath,
        username = remote.username,
        password = connection.password
    )
    if (!config.isValid()) return null

    return RestorableRemote(
        file = remote.file,
        config = config,
        baseline = syncState.load(config.fullUrl)
    )
}
