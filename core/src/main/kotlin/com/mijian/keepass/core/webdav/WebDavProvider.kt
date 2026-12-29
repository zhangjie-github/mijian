package com.mijian.keepass.core.webdav

import java.util.Locale

/**
 * 常用 WebDAV 服务商预设。
 *
 * 选择预设服务商（如 [JIANGUOYUN]）时自动使用其默认服务器地址，无需手动输入；
 * 选择 [CUSTOM] 时使用用户自定义的服务器地址。
 */
enum class WebDavProvider(
    val displayName: String,
    val defaultServerUrl: String?
) {
    JIANGUOYUN(
        displayName = "坚果云",
        defaultServerUrl = "https://dav.jianguoyun.com/dav/"
    ),
    CUSTOM(
        displayName = "自定义服务器",
        defaultServerUrl = null
    );

    /**
     * 解析当前生效的服务器地址。
     */
    fun resolveServerUrl(customServerUrl: String): String =
        defaultServerUrl ?: customServerUrl.trim()

    companion object {
        const val JIANGUOYUN_DEFAULT_URL = "https://dav.jianguoyun.com/dav/"

        /**
         * 根据已有服务器地址推导应选中的服务商：
         * - 空值或空白：默认选中 [JIANGUOYUN]
         * - 匹配某预设默认地址（忽略首尾空格、末尾斜杠与大小写）：选中该预设
         * - 其他地址：选中 [CUSTOM]
         */
        fun fromServerUrl(serverUrl: String?): WebDavProvider {
            val normalized = normalizeUrl(serverUrl)
            if (normalized.isEmpty()) return JIANGUOYUN
            return entries.firstOrNull { preset ->
                preset.defaultServerUrl != null && normalizeUrl(preset.defaultServerUrl) == normalized
            } ?: CUSTOM
        }

        /**
         * 返回用于填充自定义地址输入框的初始值。
         * 当 [serverUrl] 命中预设或为空时返回空字符串，仅自定义地址原样回填。
         */
        fun initialCustomUrl(serverUrl: String?): String =
            if (fromServerUrl(serverUrl) == CUSTOM) serverUrl.orEmpty().trim() else ""

        /**
         * 规范化 WebDAV 服务器地址以便比较（去首尾空格、末尾斜杠并转小写）。
         */
        fun normalizeUrl(serverUrl: String?): String =
            serverUrl.orEmpty().trim().trimEnd('/').lowercase(Locale.ROOT)
    }
}
