package com.mijian.keepass.data

import android.content.Context
import com.mijian.keepass.core.webdav.WebDavConfig

/**
 * 按数据库保存 WebDAV 配置，密码使用 Keystore 加密。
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
        prefs.edit()
            .putString("server_$databaseId", config.serverUrl.trim())
            .putString("path_$databaseId", config.remotePath.trim())
            .putString("user_$databaseId", config.username.trim())
            .apply()
        if (config.password.isEmpty()) {
            secrets.remove("pass_$databaseId")
        } else {
            secrets.put("pass_$databaseId", config.password)
        }
        rememberConnection(config.serverUrl, config.username, config.password)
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
