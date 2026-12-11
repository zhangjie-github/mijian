package com.mijian.keepass.ui.components

import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mijian.keepass.core.vault.EntryItem

private val customIconCache = HashMap<String, ImageBitmap?>()

/**
 * 显示 KDBX 条目自带的图标：
 * 优先使用自定义图标（来自不可变 [VaultSnapshot.customIcons]），否则使用标准图标 ID（0..68）。
 */
@Composable
fun EntryIcon(
    entry: EntryItem,
    customIcons: Map<String, ByteArray> = emptyMap(),
    size: Dp = 48.dp,
    corner: Dp = 16.dp
) {
    val customUuid = entry.customIconId
    val customBytes = customUuid?.let { customIcons[it] }
    val customIcon = remember(customUuid, customBytes) {
        if (customUuid != null && customBytes != null) {
            decodeCustomIcon(customUuid, customBytes)
        } else {
            null
        }
    }
    val standardIcon = remember(entry.standardIconId) {
        keepassStandardIcon(entry.standardIconId)
    }

    EntryAvatar(
        title = entry.title,
        url = entry.url,
        size = size,
        corner = corner,
        icon = if (customIcon == null) standardIcon else null,
        customIcon = customIcon
    )
}

private fun decodeCustomIcon(uuid: String, bytes: ByteArray): ImageBitmap? {
    if (customIconCache.containsKey(uuid)) return customIconCache[uuid]
    val bitmap = runCatching {
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()
    customIconCache[uuid] = bitmap
    return bitmap
}
