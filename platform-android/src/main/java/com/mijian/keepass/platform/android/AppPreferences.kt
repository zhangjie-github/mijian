package com.mijian.keepass.platform.android

import android.app.Activity
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.view.WindowManager

/**
 * 应用级安全与同步偏好（防截屏、备注遮罩、后台静默同步、仅 Wi-Fi 同步等）。
 */
class AppPreferences(context: Context) {

    private val prefs = context.getSharedPreferences("app_preferences", Context.MODE_PRIVATE)

    /** 禁止截屏、录屏及系统最近任务缩略图预览（默认开启）。 */
    var blockScreenshots: Boolean
        get() = prefs.getBoolean(KEY_BLOCK_SCREENSHOTS, true)
        set(value) {
            prefs.edit().putBoolean(KEY_BLOCK_SCREENSHOTS, value).apply()
        }

    /** 查看条目详情时默认遮罩备注内容，需手动展开查看。 */
    var maskNotes: Boolean
        get() = prefs.getBoolean(KEY_MASK_NOTES, false)
        set(value) {
            prefs.edit().putBoolean(KEY_MASK_NOTES, value).apply()
        }

    /** 已配置 WebDAV 时，本地保存修改后在后台异步自动同步云端（默认开启）。 */
    var autoBackgroundSync: Boolean
        get() = prefs.getBoolean(KEY_AUTO_BACKGROUND_SYNC, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO_BACKGROUND_SYNC, value).apply()
        }

    /** 自动后台同步仅在 Wi-Fi 网络下执行（手动点击同步不受影响）。 */
    var wifiOnlySync: Boolean
        get() = prefs.getBoolean(KEY_WIFI_ONLY_SYNC, false)
        set(value) {
            prefs.edit().putBoolean(KEY_WIFI_ONLY_SYNC, value).apply()
        }

    fun lastSyncTime(databaseId: String): Long =
        prefs.getLong("last_sync_$databaseId", 0L)

    fun recordSyncTime(databaseId: String, timestampMillis: Long = System.currentTimeMillis()) {
        prefs.edit().putLong("last_sync_$databaseId", timestampMillis).apply()
    }

    fun clearSyncTime(databaseId: String) {
        prefs.edit().remove("last_sync_$databaseId").apply()
    }

    private companion object {
        const val KEY_BLOCK_SCREENSHOTS = "block_screenshots"
        const val KEY_MASK_NOTES = "mask_notes"
        const val KEY_AUTO_BACKGROUND_SYNC = "auto_background_sync"
        const val KEY_WIFI_ONLY_SYNC = "wifi_only_sync"
    }
}

/**
 * 动态设置或清除窗口的 `FLAG_SECURE` 防截屏与多任务遮罩。
 */
fun Activity.applyScreenSecurity(blockScreenshots: Boolean) {
    if (blockScreenshots) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    } else {
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
}

/**
 * 网络连通性与 Wi-Fi 状态检测（用于「仅 Wi-Fi 自动同步」）。
 */
object NetworkStatus {

    fun isWifiConnected(context: Context): Boolean {
        return runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(false)
    }

    fun isOnline(context: Context): Boolean {
        return runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(true)
    }
}
