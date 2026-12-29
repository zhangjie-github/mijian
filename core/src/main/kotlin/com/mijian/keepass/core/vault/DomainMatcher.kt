package com.mijian.keepass.core.vault

import java.net.URI
import java.util.Locale

/**
 * 域名提取与精确匹配工具（用于自动填充），规避公共后缀（如 `com.cn`、`co.uk`）导致的跨站误匹配。
 */
object DomainMatcher {

    private val MULTI_PART_SUFFIXES = setOf(
        "com.cn", "net.cn", "org.cn", "gov.cn", "edu.cn", "ac.cn",
        "com.hk", "org.hk", "edu.hk", "gov.hk",
        "com.tw", "org.tw", "edu.tw", "gov.tw", "idv.tw",
        "co.uk", "org.uk", "ac.uk", "gov.uk",
        "co.jp", "ne.jp", "or.jp", "ac.jp", "go.jp",
        "com.au", "net.au", "org.au", "edu.au",
        "com.sg", "com.my", "co.kr", "com.br", "co.in"
    )

    private val IPV4_REGEX = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")

    /**
     * 从 URL 或纯域名中提取规范化后的小写主机名（去掉端口、路径和末尾点）。
     */
    fun extractHost(rawUrl: String?): String? {
        val trimmed = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (trimmed.startsWith("androidapp://", ignoreCase = true)) return null
        val candidate = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        val host = runCatching { URI(candidate).host }.getOrNull()
            ?.trim()
            ?.trimEnd('.')
            ?.lowercase(Locale.ROOT)
        return host?.takeIf { it.isNotEmpty() }
    }

    /**
     * 计算可注册主域名（eTLD+1 近似值）。
     * IPv4 与单段主机名原样返回。
     */
    fun registrableDomain(host: String): String {
        val clean = host.trim().trimEnd('.').lowercase(Locale.ROOT)
        if (clean.isEmpty() || IPV4_REGEX.matches(clean) || !clean.contains('.')) {
            return clean
        }
        val labels = clean.split('.').filter { it.isNotEmpty() }
        if (labels.size <= 2) return labels.joinToString(".")
        val lastTwo = "${labels[labels.size - 2]}.${labels.last()}"
        return if (lastTwo in MULTI_PART_SUFFIXES && labels.size >= 3) {
            "${labels[labels.size - 3]}.$lastTwo"
        } else {
            lastTwo
        }
    }

    /**
     * 判断条目 URL 与目标网页域名是否属于同一站点：
     * - 精确相等（`login.github.com` == `login.github.com`）
     * - 同主域名（`login.github.com` <-> `github.com`、`mail.qq.com` <-> `wx.qq.com`）
     * - 不会因公共后缀误匹配（`a.com.cn` 与 `b.com.cn` 不匹配；`com.cn` 本身不匹配任何站）
     */
    fun matchesWebDomain(entryUrlOrHost: String?, targetWebDomain: String?): Boolean {
        val entryHost = extractHost(entryUrlOrHost) ?: return false
        val targetHost = extractHost(targetWebDomain) ?: return false
        if (entryHost == targetHost) return true

        // 防止条目只填了公共后缀（如 `com.cn`）导致通配所有国内网站
        if (entryHost in MULTI_PART_SUFFIXES || targetHost in MULTI_PART_SUFFIXES) return false
        if (IPV4_REGEX.matches(entryHost) || IPV4_REGEX.matches(targetHost)) return false

        val entryDomain = registrableDomain(entryHost)
        val targetDomain = registrableDomain(targetHost)
        if (!entryDomain.contains('.') || !targetDomain.contains('.')) return false
        return entryDomain == targetDomain
    }
}
