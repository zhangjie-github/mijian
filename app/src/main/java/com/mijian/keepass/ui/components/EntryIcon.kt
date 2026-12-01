package com.mijian.keepass.ui.components

import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kunzisoft.keepass.database.element.Entry
import com.mijian.keepass.data.VaultRepository
import java.util.UUID

private val customIconCache = HashMap<String, ImageBitmap?>()

/**
 * 显示 KDBX 条目自带的图标：
 * 优先使用自定义图标（数据库内嵌入的图片），否则使用标准图标 ID（0..68）。
 */
@Composable
fun EntryIcon(
    entry: Entry,
    size: Dp = 48.dp,
    corner: Dp = 16.dp
) {
    val iconImage = remember(entry) { entry.icon }
    val customUuid = iconImage.custom.uuid.takeIf { !iconImage.custom.isUnknown }
    val customIcon = remember(customUuid) {
        customUuid?.let { loadCustomIcon(it) }
    }
    val standardIcon = remember(iconImage.standard.id) {
        keepassStandardIcon(iconImage.standard.id)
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

private fun loadCustomIcon(uuid: UUID): ImageBitmap? {
    val session = VaultRepository.session ?: return null
    val cacheKey = "${session.record.id}:$uuid"
    if (customIconCache.containsKey(cacheKey)) return customIconCache[cacheKey]

    val bitmap = runCatching {
        val binary = session.database.getBinaryForCustomIcon(uuid)
            ?: return@runCatching null
        val bytes = binary.getUnGzipInputDataStream(session.database.binaryCache)
            .use { it.readBytes() }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()

    customIconCache[cacheKey] = bitmap
    return bitmap
}
