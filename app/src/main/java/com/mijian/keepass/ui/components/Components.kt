package com.mijian.keepass.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mijian.keepass.ui.theme.BrandGradient
import com.mijian.keepass.ui.theme.BrandGradientBlue
import com.mijian.keepass.ui.theme.MintGradient
import com.mijian.keepass.ui.theme.WarmGradient
import kotlin.math.absoluteValue

private data class AvatarStyle(
    val gradient: List<Color>,
    val icon: ImageVector?
)

private val avatarPalettes = listOf(
    listOf(Color(0xFF4E8CFF), Color(0xFF6A5CFF)),
    listOf(Color(0xFF7B5CFF), Color(0xFFB06BFF)),
    listOf(Color(0xFF00C2A8), Color(0xFF00A8E8)),
    listOf(Color(0xFFFF9F43), Color(0xFFFF6B6B)),
    listOf(Color(0xFFFF6B9A), Color(0xFFFF8E72)),
    listOf(Color(0xFF20B2AA), Color(0xFF4E8CFF)),
    listOf(Color(0xFF5A6CFF), Color(0xFF00C2A8))
)

private fun styleFor(title: String, url: String): AvatarStyle {
    val text = "$title $url".lowercase()
    val icon = when {
        listOf("mail", "email", "邮箱", "gmail", "outlook", "qq mail").any { text.contains(it) } ->
            Icons.Rounded.Email
        listOf("bank", "pay", "alipay", "wallet", "银行", "支付", "支付宝", "微信支付").any { text.contains(it) } ->
            Icons.Rounded.AccountBalanceWallet
        listOf("金融", "证券", "fund", "stock").any { text.contains(it) } ->
            Icons.Rounded.AccountBalance
        listOf("chat", "wechat", "weixin", "qq", "telegram", "微信", "社交").any { text.contains(it) } ->
            Icons.Rounded.ChatBubble
        listOf("work", "office", "公司", "工作", "slack", "jira").any { text.contains(it) } ->
            Icons.Rounded.Work
        listOf("github", "gitlab", "code", "server", "ssh", "开发", "服务器").any { text.contains(it) } ->
            Icons.Rounded.Code
        listOf("netflix", "video", "bilibili", "youtube", "影视", "视频").any { text.contains(it) } ->
            Icons.Rounded.Movie
        listOf("shop", "taobao", "jd", "amazon", "购物", "淘宝", "京东").any { text.contains(it) } ->
            Icons.Rounded.ShoppingBag
        listOf("router", "wifi", "network", "路由", "网络").any { text.contains(it) } ->
            Icons.Rounded.Router
        else -> null
    }
    val index = (title.hashCode() + url.hashCode()).absoluteValue % avatarPalettes.size
    return AvatarStyle(avatarPalettes[index], icon)
}

@Composable
fun EntryAvatar(
    title: String,
    url: String = "",
    size: Dp = 48.dp,
    corner: Dp = 16.dp,
    icon: ImageVector? = null,
    customIcon: ImageBitmap? = null
) {
    val style = remember(title, url) { styleFor(title, url) }
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(
                if (customIcon != null) Brush.linearGradient(listOf(Color.White, Color.White))
                else Brush.linearGradient(style.gradient)
            ),
        contentAlignment = Alignment.Center
    ) {
        val resolvedIcon = icon ?: style.icon
        when {
            customIcon != null -> Image(
                bitmap = customIcon,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(size)
            )
            resolvedIcon != null -> Icon(
                imageVector = resolvedIcon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(size * 0.44f)
            )
            else -> Text(
                text = title.trim().take(1).uppercase().ifEmpty { "?" },
                color = Color.White,
                fontSize = (size.value * 0.4f).sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MijianCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    contentPadding: Dp = 18.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val base = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(24.dp))
        .background(MaterialTheme.colorScheme.surface)
        .border(
            BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
            RoundedCornerShape(24.dp)
        )
    val clickable = when {
        onClick != null && onLongClick != null -> base.combinedClickable(
            interactionSource = interaction,
            indication = null,
            onClick = onClick,
            onLongClick = onLongClick
        )
        onClick != null -> base.clickable(
            interactionSource = interaction,
            indication = null,
            onClick = onClick
        )
        else -> base
    }
    Column(
        modifier = modifier.then(clickable).padding(contentPadding),
        content = content
    )
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f)
        )
        action?.invoke()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GroupPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val background by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.surface,
        label = "pill-background"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary
        else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "pill-text"
    )
    val interactionModifier = if (onLongClick != null) {
        Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
    } else {
        Modifier.clickable(onClick = onClick)
    }
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(background)
            .border(
                1.dp,
                if (selected) Color.Transparent else MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
                CircleShape
            )
            .then(interactionModifier)
            .padding(horizontal = 16.dp, vertical = 9.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun GradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                if (enabled) Brush.linearGradient(BrandGradientBlue)
                else Brush.linearGradient(
                    listOf(
                        MaterialTheme.colorScheme.surfaceVariant,
                        MaterialTheme.colorScheme.surfaceVariant
                    )
                )
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (enabled) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.titleMedium,
                color = if (enabled) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun IconCircleButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    background: Color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
    size: Dp = 40.dp
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(background)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(size * 0.5f)
        )
    }
}

@Composable
fun MainBottomBar(
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    val items = listOf(
        "密码库" to Icons.Rounded.GridView,
        "设置" to Icons.Rounded.Settings
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                    RoundedCornerShape(26.dp)
                )
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEachIndexed { index, (label, icon) ->
                val active = index == selectedIndex
                val tint by animateColorAsState(
                    targetValue = if (active) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    label = "bar-tint"
                )
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                            else Color.Transparent
                        )
                        .clickable { onSelect(index) }
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = tint
                    )
                }
            }
        }
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(BrandGradient.map { it.copy(alpha = 0.16f) })),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(38.dp)
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(text = title, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            action()
        }
    }
}

@Composable
fun StatChip(text: String, icon: ImageVector? = null) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.16f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(text = text, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

private const val MIJIAN_LOGO_PATH_DATA =
    "M54,26 C55.5,26 57,26.35 58.35,26.9 L72.5,32.5 C75.2,33.6 77,36.2 77,39.2 " +
        "L77,52.8 C77,66.5 68,76.6 56.45,81.4 C54.9,82.05 53.1,82.05 51.55,81.4 " +
        "C40,76.6 31,66.5 31,52.8 L31,39.2 C31,36.2 32.8,33.6 35.5,32.5 " +
        "L49.65,26.9 C51,26.35 52.5,26 54,26 Z " +
        "M50.35,53.17 A8.4,8.4 0 1,1 55.65,53.17 L55.65,58 L60.7,58 " +
        "A1.9,1.9 0 0,1 60.7,61.8 L55.65,61.8 L55.65,64.4 L58.9,64.4 " +
        "A1.9,1.9 0 0,1 58.9,68.2 L55.65,68.2 L55.65,68.55 " +
        "A2.65,2.65 0 0,1 50.35,68.55 Z " +
        "M53,41.6 A3.6,3.6 0 1,0 53,48.8 A3.6,3.6 0 1,0 53,41.6 Z"

private val MijianLogoForegroundVector: ImageVector by lazy {
    val nodes = addPathNodes(MIJIAN_LOGO_PATH_DATA)
    ImageVector.Builder(
        name = "MijianLogoForeground",
        defaultWidth = 74.dp,
        defaultHeight = 74.dp,
        viewportWidth = 74f,
        viewportHeight = 74f
    ).apply {
        group(translationX = -17f, translationY = -17f) {
            group(translationY = 1.6f) {
                addPath(
                    pathData = nodes,
                    pathFillType = PathFillType.EvenOdd,
                    fill = SolidColor(Color(0x30161A52))
                )
            }
            addPath(
                pathData = nodes,
                pathFillType = PathFillType.EvenOdd,
                fill = Brush.verticalGradient(
                    colors = listOf(Color.White, Color(0xFFEDF1FF)),
                    startY = 26f,
                    endY = 82f
                )
            )
            group(clipPathData = addPathNodes("M54,24H84V86H54Z")) {
                addPath(
                    pathData = nodes,
                    pathFillType = PathFillType.EvenOdd,
                    fill = SolidColor(Color(0x143745B8))
                )
            }
        }
    }.build()
}

/**
 * 密鉴双端统一品牌 Logo（蓝紫渐变底 + 盾牌与钥匙融合负空间标志）。
 * 几何参数与 Android Adaptive Icon 及桌面端图标保持完全一致。
 */
@Composable
fun MijianLogoMark(
    size: Dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.225f))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF3B82F6),
                        Color(0xFF5A5FF0),
                        Color(0xFF7C4DFF)
                    )
                )
            )
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.17f), Color.Transparent),
                        center = Offset(this.size.width * 0.22f, this.size.height * 0.16f),
                        radius = this.size.maxDimension * 0.72f
                    )
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Image(
            imageVector = MijianLogoForegroundVector,
            contentDescription = "密鉴",
            modifier = Modifier.size(size)
        )
    }
}
