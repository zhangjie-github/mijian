package com.mijian.keepass.platform.android

import android.content.Context
import com.mijian.keepass.core.webdav.SyncBaseline
import com.mijian.keepass.core.webdav.WebDavConfig

/**
 * 按数据库保存 WebDAV 配置与同步基线（ETag / Last-Modified / SHA-256），
 * 密码使用 Keystore 加密。
 */
class SyncConfigStore(context: Context) {

    private val prefs = context.getSharedPreferences("sync_config", Context.MODE_PRIVATE)
    private val secrets = SecurePrefs(context, "sync_secrets")

    fun load(databaseId: String): WebDavConfig? {
        val server = prefs.getString("server_$databaseId", null) ?: return null
        val remotePath = prefs.getString("path_$databaseId", null) ?: ""
        val username = prefs.getString("user_$databaseId", null) ?: ""
        val password = secrets.get("pass_$databaseId") ?: ""
        return WebDavConfig(server, remotePath, username, password)
    }

    fun save(databaseId: String, config: WebDavConfig) {
        val previous = load(databaseId)
        val endpointChanged = previous != null &&
            (previous.serverUrl.trim().trimEnd('/') != config.serverUrl.trim().trimEnd('/') ||
                previous.remotePath.trim().trim('/') != config.remotePath.trim().trim('/'))
        prefs.edit()
            .putString("server_$databaseId", config.serverUrl.trim())
            .putString("path_$databaseId", config.remotePath.trim())
            .putString("user_$databaseId", config.username.trim())
            .apply()
        if (endpointChanged) {
            clearBaseline(databaseId)
        }
        if (config.password.isEmpty()) {
            secrets.remove("pass_$databaseId")
        } else {
            secrets.put("pass_$databaseId", config.password)
        }
        rememberConnection(config.serverUrl, config.username, config.password)
    }

    fun loadBaseline(databaseId: String): SyncBaseline? {
        val hasAny = prefs.contains("base_etag_$databaseId") ||
            prefs.contains("base_rmod_$databaseId") ||
            prefs.contains("base_sha_$databaseId")
        if (!hasAny) return null
        val etag = prefs.getString("base_etag_$databaseId", null)
        val remoteMod = if (prefs.contains("base_rmod_$databaseId")) {
            prefs.getLong("base_rmod_$databaseId", 0L).takeIf { it > 0L }
        } else {
            null
        }
        val localMod = prefs.getLong("base_lmod_$databaseId", 0L)
        val sha = prefs.getString("base_sha_$databaseId", null)
        return SyncBaseline(
            etag = etag,
            remoteLastModified = remoteMod,
            localLastModified = localMod,
            localSha256 = sha
        )
    }

    fun saveBaseline(databaseId: String, baseline: SyncBaseline) {
        val etag = baseline.etag
        val remoteLastModified = baseline.remoteLastModified
        val localSha256 = baseline.localSha256
        prefs.edit().apply {
            if (etag != null) putString("base_etag_$databaseId", etag)
            else remove("base_etag_$databaseId")

            if (remoteLastModified != null) {
                putLong("base_rmod_$databaseId", remoteLastModified)
            } else {
                remove("base_rmod_$databaseId")
            }

            putLong("base_lmod_$databaseId", baseline.localLastModified)

            if (localSha256 != null) putString("base_sha_$databaseId", localSha256)
            else remove("base_sha_$databaseId")
        }.apply()
    }

    fun clearBaseline(databaseId: String) {
        prefs.edit()
            .remove("base_etag_$databaseId")
            .remove("base_rmod_$databaseId")
            .remove("base_lmod_$databaseId")
            .remove("base_sha_$databaseId")
            .apply()
    }

    fun rememberConnection(serverUrl: String, username: String, password: String) {
        prefs.edit()
            .putString(KEY_LAST_SERVER, serverUrl.trim())
            .putString(KEY_LAST_USER, username.trim())
            .apply()
        if (password.isEmpty()) {
            secrets.remove(KEY_LAST_PASSWORD)
        } else {
            secrets.put(KEY_LAST_PASSWORD, password)
        }
    }

    fun lastConnection(): WebDavConfig? {
        val server = prefs.getString(KEY_LAST_SERVER, null)?.takeIf { it.isNotBlank() } ?: return null
        val username = prefs.getString(KEY_LAST_USER, null) ?: ""
        val password = secrets.get(KEY_LAST_PASSWORD) ?: ""
        return WebDavConfig(
            serverUrl = server,
            remotePath = "",
            username = username,
            password = password
        )
    }

    fun remove(databaseId: String) {
        prefs.edit()
            .remove("server_$databaseId")
            .remove("path_$databaseId")
            .remove("user_$databaseId")
            .apply()
        clearBaseline(databaseId)
        secrets.remove("pass_$databaseId")
    }

    fun hasConfig(databaseId: String): Boolean =
        !prefs.getString("server_$databaseId", null).isNullOrBlank()

    private companion object {
        const val KEY_LAST_SERVER = "last_server"
        const val KEY_LAST_USER = "last_user"
        const val KEY_LAST_PASSWORD = "last_password"
    }
}
