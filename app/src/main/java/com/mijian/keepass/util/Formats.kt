package com.mijian.keepass.util

import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object Formats {

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())

    fun relativeTime(millis: Long): String {
        if (millis <= 0L) return "尚未打开"
        val diff = System.currentTimeMillis() - millis
        return when {
            diff < TimeUnit.MINUTES.toMillis(1) -> "刚刚"
            diff < TimeUnit.HOURS.toMillis(1) -> "${TimeUnit.MILLISECONDS.toMinutes(diff)} 分钟前"
            diff < TimeUnit.DAYS.toMillis(1) -> "${TimeUnit.MILLISECONDS.toHours(diff)} 小时前"
            diff < TimeUnit.DAYS.toMillis(7) -> "${TimeUnit.MILLISECONDS.toDays(diff)} 天前"
            else -> dateFormat.format(Date(millis))
        }
    }

    fun date(millis: Long): String = dateFormat.format(Date(millis))

    fun fileSize(bytes: Long): String {
        return when {
            bytes >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0)
            bytes >= 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }

    fun hostOf(url: String): String? {
        if (url.isBlank()) return null
        return try {
            val normalized = if (url.contains("://")) url else "https://$url"
            URI(normalized).host?.removePrefix("www.")?.lowercase(Locale.ROOT)
        } catch (_: Exception) {
            null
        }
    }
}
