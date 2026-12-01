package com.mijian.keepass.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mijian.keepass.AppViewModel
import com.mijian.keepass.data.DatabaseRecord
import com.mijian.keepass.ui.components.EntryAvatar
import com.mijian.keepass.ui.components.IconCircleButton
import com.mijian.keepass.ui.components.MijianCard
import com.mijian.keepass.ui.components.SectionHeader
import com.mijian.keepass.ui.components.StatChip
import com.mijian.keepass.ui.theme.BrandGradient
import com.mijian.keepass.ui.theme.BrandGradientBlue
import com.mijian.keepass.ui.theme.BrandPurple
import com.mijian.keepass.ui.theme.MintGradient
import com.mijian.keepass.ui.theme.backgroundBrush
import com.mijian.keepass.util.Formats

@Composable
fun HomeScreen(
    viewModel: AppViewModel,
    onOpenAutofillSettings: () -> Unit
) {
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importDatabase(uri)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush())
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 36.dp)
    ) {
        item {
            HomeTopBar(onSettings = { viewModel.selectTab(2) })
            Spacer(Modifier.height(22.dp))
        }
        item {
            Text(
                text = "你好，欢迎回来",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "我的密码库",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(18.dp))
        }
        item {
            HeroCard(
                databaseCount = viewModel.databases.size,
                importing = viewModel.importing,
                onImport = { importLauncher.launch(arrayOf("*/*")) }
            )
            Spacer(Modifier.height(18.dp))
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                QuickAction(
                    icon = Icons.Rounded.FileUpload,
                    title = "导入",
                    subtitle = "KDBX 文件",
                    gradient = BrandGradientBlue,
                    modifier = Modifier.weight(1f),
                    onClick = { importLauncher.launch(arrayOf("*/*")) }
                )
                QuickAction(
                    icon = Icons.Rounded.AutoAwesome,
                    title = "生成器",
                    subtitle = "强密码",
                    gradient = listOf(Color(0xFFFFB35C), Color(0xFFFF6B9A)),
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.selectTab(1) }
                )
                QuickAction(
                    icon = Icons.Rounded.Fingerprint,
                    title = "自动填充",
                    subtitle = "系统服务",
                    gradient = MintGradient,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenAutofillSettings
                )
            }
            Spacer(Modifier.height(14.dp))
            WebDavOpenCard(onClick = { viewModel.openWebDavScreen() })
            Spacer(Modifier.height(26.dp))
        }
        item {
            SectionHeader(
                title = "最近使用",
                action = {
                    Text(
                        text = "${viewModel.databases.size} 个数据库",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            )
            Spacer(Modifier.height(12.dp))
        }

        if (viewModel.databases.isEmpty()) {
            item {
                EmptyDatabaseCard(
                    importing = viewModel.importing,
                    onImport = { importLauncher.launch(arrayOf("*/*")) }
                )
            }
        } else {
            items(viewModel.databases, key = { it.id }) { record ->
                DatabaseCard(
                    record = record,
                    unlocked = viewModel.unlockedRecord?.id == record.id,
                    hasSync = viewModel.hasSyncConfig(record.id),
                    onClick = { viewModel.openDatabase(record) }
                )
                Spacer(Modifier.height(12.dp))
            }
        }

        item {
            Spacer(Modifier.height(14.dp))
            SecurityTipCard()
        }
    }
}

@Composable
private fun HomeTopBar(onSettings: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Brush.linearGradient(BrandGradient)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Key,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                text = "密鉴",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "KeePass 密码库",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.weight(1f))
        IconCircleButton(
            icon = Icons.Rounded.Settings,
            contentDescription = "设置",
            onClick = onSettings
        )
    }
}

@Composable
private fun HeroCard(
    databaseCount: Int,
    importing: Boolean,
    onImport: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(30.dp))
            .background(Brush.linearGradient(BrandGradientBlue))
    ) {
        Box(
            modifier = Modifier
                .size(190.dp)
                .offset(x = 250.dp, y = (-70).dp)
                .background(Color.White.copy(alpha = 0.09f), CircleShape)
        )
        Box(
            modifier = Modifier
                .size(120.dp)
                .offset(x = (-36).dp, y = 150.dp)
                .background(Color.White.copy(alpha = 0.07f), CircleShape)
        )
        Column(modifier = Modifier.padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatChip("本地加密", Icons.Rounded.Shield)
                Spacer(Modifier.width(8.dp))
                StatChip("Argon2")
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = "所有密码\n一处安心",
                style = MaterialTheme.typography.headlineLarge,
                color = Color.White,
                lineHeight = 38.sp
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "数据库只保存在你的设备上，永不上传第三方服务器。",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.82f)
            )
            Spacer(Modifier.height(22.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White)
                        .clickable(enabled = !importing, onClick = onImport)
                        .padding(horizontal = 18.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (importing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = BrandPurple
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.FileUpload,
                            contentDescription = null,
                            tint = BrandPurple,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (importing) "正在导入…" else "打开数据库",
                        style = MaterialTheme.typography.titleSmall,
                        color = BrandPurple
                    )
                }
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = databaseCount.toString(),
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White
                    )
                    Text(
                        text = "个数据库",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.75f)
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickAction(
    icon: ImageVector,
    title: String,
    subtitle: String,
    gradient: List<Color>,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Brush.linearGradient(gradient)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text(text = title, style = MaterialTheme.typography.titleSmall)
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun WebDavOpenCard(onClick: () -> Unit) {
    MijianCard(onClick = onClick, contentPadding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.linearGradient(MintGradient)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Cloud,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "从 WebDAV 打开",
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "直接连接坚果云 / Nextcloud 上的密码库",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
        }
    }
}

@Composable
private fun DatabaseCard(
    record: DatabaseRecord,
    unlocked: Boolean,
    hasSync: Boolean,
    onClick: () -> Unit
) {
    MijianCard(onClick = onClick, contentPadding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EntryAvatar(title = record.name, size = 52.dp, corner = 17.dp)
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = record.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1
                    )
                    if (unlocked) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "已解锁",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (record.lastOpened > 0) {
                        "上次打开 ${Formats.relativeTime(record.lastOpened)} · ${Formats.fileSize(record.file.length())}"
                    } else {
                        "尚未打开 · ${Formats.fileSize(record.file.length())}"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (hasSync) {
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.CloudDone,
                            null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "已配置 WebDAV 同步",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
        }
    }
}

@Composable
private fun EmptyDatabaseCard(importing: Boolean, onImport: () -> Unit) {
    MijianCard(contentPadding = 22.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = "还没有密码库", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "导入现有的 .kdbx 文件，或从 KeePass / KeePassXC 复制到手机后打开。",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f))
                .clickable(enabled = !importing, onClick = onImport)
                .padding(vertical = 13.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.FileUpload,
                null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "选择 .kdbx 文件",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun SecurityTipCard() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(BrandGradientBlue.map { it.copy(alpha = 0.16f) })),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(text = "安全提示", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(3.dp))
            Text(
                text = "复制密码 30 秒后自动清除剪贴板；锁定后内存中的密钥会被释放。",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
