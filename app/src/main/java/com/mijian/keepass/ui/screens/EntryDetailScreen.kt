package com.mijian.keepass.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Launch
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mijian.keepass.AppViewModel
import com.mijian.keepass.Screen
import com.mijian.keepass.core.vault.EntryItem
import com.mijian.keepass.core.vault.FieldDraft
import com.mijian.keepass.core.vault.TotpCode
import com.mijian.keepass.platform.android.ClipboardHelper
import com.mijian.keepass.ui.components.EntryIcon
import com.mijian.keepass.ui.components.IconCircleButton
import com.mijian.keepass.ui.components.MijianCard
import com.mijian.keepass.ui.components.MoveToGroupDialog
import com.mijian.keepass.ui.theme.BrandGradientBlue
import com.mijian.keepass.ui.theme.backgroundBrush
import com.mijian.keepass.util.Formats
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun EntryDetailScreen(viewModel: AppViewModel, entryId: String) {
    val snapshot = viewModel.snapshot
    val liveEntry = snapshot?.entryById(entryId)
    var cachedEntry by remember(entryId) { mutableStateOf(liveEntry) }
    if (liveEntry != null) {
        cachedEntry = liveEntry
    }
    val entry = liveEntry ?: cachedEntry
    if (liveEntry == null) {
        LaunchedEffect(entryId) {
            if (viewModel.screen == Screen.EntryDetail(entryId)) {
                viewModel.goBack()
            }
        }
    }
    if (entry == null || snapshot == null) return

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showDeleteDialog by remember(entry.id) { mutableStateOf(false) }
    var showMoveGroupDialog by remember(entry.id) { mutableStateOf(false) }
    var otp by remember(entry.id) { mutableStateOf<TotpCode?>(null) }
    var extraFields by remember(entry.id, entry.lastModificationTimeMillis) {
        mutableStateOf<List<FieldDraft>>(emptyList())
    }

    LaunchedEffect(entry.id, entry.hasTotp) {
        if (!entry.hasTotp) {
            otp = null
            return@LaunchedEffect
        }
        while (true) {
            otp = viewModel.readTotp(entry.id)
            delay(1_000)
        }
    }

    LaunchedEffect(entry.id, entry.lastModificationTimeMillis) {
        extraFields = viewModel.readExtraFields(entry.id)
            .filter { it.name.isNotBlank() || it.value.isNotBlank() }
    }

    val groupTitle = remember(snapshot, entry.groupId) {
        entry.groupId?.let { snapshot.groupById(it)?.title?.ifBlank { "未分组" } } ?: "未分组"
    }

    val copy: (String, Boolean, String) -> Unit = { text, sensitive, label ->
        if (text.isEmpty()) {
            viewModel.showMessage("没有可复制的内容")
        } else {
            ClipboardHelper.copy(context, text, sensitive, label, viewModel::showMessage)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush())
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconCircleButton(
                icon = Icons.Rounded.ArrowBack,
                contentDescription = "返回",
                onClick = viewModel::goBack
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "条目详情",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.weight(1f))
            IconCircleButton(
                icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                contentDescription = "移至分组",
                onClick = { showMoveGroupDialog = true },
                tint = MaterialTheme.colorScheme.primary,
                background = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
            )
            Spacer(Modifier.width(8.dp))
            IconCircleButton(
                icon = Icons.Rounded.Edit,
                contentDescription = "编辑条目",
                onClick = { viewModel.openEditEntry(entry.id) },
                tint = MaterialTheme.colorScheme.primary,
                background = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
            )
            Spacer(Modifier.width(8.dp))
            IconCircleButton(
                icon = Icons.Rounded.Lock,
                contentDescription = "锁定",
                onClick = { viewModel.lock() },
                tint = MaterialTheme.colorScheme.primary,
                background = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            EntryHero(entry = entry, groupTitle = groupTitle, customIcons = snapshot.customIcons)
            Spacer(Modifier.height(16.dp))

            CredentialCard(
                entry = entry,
                onReadPassword = { viewModel.readPassword(entry.id) },
                onCopy = copy,
                onCopyPassword = {
                    scope.launch {
                        val chars = viewModel.readPassword(entry.id)
                        val password = chars?.let {
                            val text = it.concatToString()
                            it.fill('\u0000')
                            text
                        }.orEmpty()
                        copy(password, true, "密码")
                    }
                },
                onOpenUrl = {
                    val url = normalizeUrl(entry.url)
                    if (url != null) {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }.onFailure {
                            viewModel.showMessage("无法打开该网址")
                        }
                    } else {
                        viewModel.showMessage("该条目没有网址")
                    }
                }
            )

            entry.passkey?.let { pk ->
                Spacer(Modifier.height(14.dp))
                MijianCard(contentPadding = 18.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Key,
                            null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "通行密钥 (Passkey)",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (pk.backupEligible) "可跨端同步" else "仅限本机",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    MetaRow(label = "站点标识", value = pk.relyingParty.ifBlank { "未指定" })
                    Spacer(Modifier.height(6.dp))
                    MetaRow(label = "关联账号", value = pk.username.ifBlank { entry.username.ifBlank { "未指定" } })
                    Spacer(Modifier.height(6.dp))
                    MetaRow(label = "凭据 ID", value = pk.credentialId.take(24) + if (pk.credentialId.length > 24) "…" else "")
                }
            }

            otp?.let { currentOtp ->
                val progress = if (currentOtp.periodSeconds > 0) {
                    (currentOtp.secondsRemaining.toFloat() / currentOtp.periodSeconds).coerceIn(0f, 1f)
                } else {
                    0f
                }
                Spacer(Modifier.height(14.dp))
                OtpCard(
                    token = currentOtp.formattedToken,
                    progress = progress,
                    secondsRemaining = currentOtp.secondsRemaining,
                    issuer = currentOtp.issuer.ifBlank { entry.title },
                    name = currentOtp.accountName,
                    onCopy = {
                        copy(currentOtp.token, true, "验证码")
                    }
                )
            }

            if (entry.notes.isNotBlank()) {
                var notesRevealed by remember(entry.id, viewModel.maskNotes) {
                    mutableStateOf(!viewModel.maskNotes)
                }
                Spacer(Modifier.height(14.dp))
                MijianCard(contentPadding = 18.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "备注",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f)
                        )
                        IconCircleButton(
                            icon = if (notesRevealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (notesRevealed) "隐藏备注" else "显示备注",
                            onClick = { notesRevealed = !notesRevealed },
                            size = 34.dp
                        )
                        Spacer(Modifier.width(6.dp))
                        IconCircleButton(
                            icon = Icons.Rounded.ContentCopy,
                            contentDescription = "复制备注",
                            onClick = { copy(entry.notes, viewModel.maskNotes, "备注") },
                            size = 34.dp
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = if (notesRevealed) entry.notes else "••••••••••••\n备注已隐藏，点击右上角眼睛图标查看",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (extraFields.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                ExtraFieldsCard(fields = extraFields, onCopy = copy)
            }

            Spacer(Modifier.height(14.dp))
            MetadataCard(
                entry = entry,
                groupTitle = groupTitle,
                onChangeGroup = { showMoveGroupDialog = true }
            )

            Spacer(Modifier.height(14.dp))
            DeleteEntryButton(
                enabled = !viewModel.saving,
                onClick = { showDeleteDialog = true }
            )
            Spacer(Modifier.height(30.dp))
        }
    }

    if (showMoveGroupDialog) {
        MoveToGroupDialog(
            title = "移至分组",
            treeNodes = snapshot.orderedTreeGroups(),
            currentGroupId = entry.groupId?.takeUnless { snapshot.isRootGroup(it) },
            onSelectGroup = { targetId ->
                showMoveGroupDialog = false
                viewModel.moveEntries(listOf(entry.id), targetId)
            },
            onCreateGroup = { title -> viewModel.createGroup(null, title) },
            onDismiss = { showMoveGroupDialog = false }
        )
    }

    if (showDeleteDialog) {
        val displayName = entry.title.ifBlank { "未命名条目" }
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("删除这个条目？") },
            text = {
                Text("「$displayName」将从数据库中移除，此操作无法撤销。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        viewModel.deleteEntry(entry)
                    }
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun DeleteEntryButton(enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.08f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 15.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "删除条目",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun EntryHero(
    entry: EntryItem,
    groupTitle: String,
    customIcons: Map<String, ByteArray>
) {
    val tags = entry.tags
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(30.dp))
            .background(Brush.linearGradient(BrandGradientBlue))
    ) {
        Box(
            modifier = Modifier
                .size(170.dp)
                .align(Alignment.TopEnd)
                .background(Color.White.copy(alpha = 0.08f), CircleShape)
        )
        Column(modifier = Modifier.padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                EntryIcon(
                    entry = entry,
                    customIcons = customIcons,
                    size = 64.dp,
                    corner = 20.dp
                )
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.title.ifBlank { "未命名条目" },
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = groupTitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                }
            }
            if (tags.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    tags.take(4).forEach { tag ->
                        Text(
                            text = tag,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.16f))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CredentialCard(
    entry: EntryItem,
    onReadPassword: suspend () -> CharArray?,
    onCopy: (String, Boolean, String) -> Unit,
    onCopyPassword: () -> Unit,
    onOpenUrl: () -> Unit
) {
    var revealedPassword by remember(entry.id, entry.lastModificationTimeMillis) {
        mutableStateOf<String?>(null)
    }
    val scope = rememberCoroutineScope()

    MijianCard(contentPadding = 0.dp) {
        Column {
            DetailRow(
                label = "用户名",
                value = entry.username.ifBlank { "未填写" },
                onCopy = if (entry.username.isNotBlank()) {
                    { onCopy(entry.username, false, "用户名") }
                } else null
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "密码",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = when {
                            revealedPassword == null -> "••••••••••"
                            revealedPassword!!.isEmpty() -> "未填写"
                            else -> revealedPassword!!
                        },
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Medium
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconCircleButton(
                    icon = if (revealedPassword != null) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = if (revealedPassword != null) "隐藏密码" else "显示密码",
                    onClick = {
                        if (revealedPassword != null) {
                            revealedPassword = null
                        } else {
                            scope.launch {
                                val chars = onReadPassword()
                                revealedPassword = chars?.let {
                                    val text = it.concatToString()
                                    it.fill('\u0000')
                                    text
                                }.orEmpty()
                            }
                        }
                    },
                    size = 36.dp
                )
                Spacer(Modifier.width(8.dp))
                IconCircleButton(
                    icon = Icons.Rounded.ContentCopy,
                    contentDescription = "复制密码",
                    onClick = onCopyPassword,
                    tint = MaterialTheme.colorScheme.primary,
                    background = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                    size = 36.dp
                )
            }

            if (entry.url.isNotBlank()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenUrl)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "网址",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(5.dp))
                        Text(
                            text = entry.url,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconCircleButton(
                        icon = Icons.Rounded.OpenInNew,
                        contentDescription = "打开网址",
                        onClick = onOpenUrl,
                        tint = MaterialTheme.colorScheme.primary,
                        background = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                        size = 36.dp
                    )
                    Spacer(Modifier.width(8.dp))
                    IconCircleButton(
                        icon = Icons.Rounded.ContentCopy,
                        contentDescription = "复制网址",
                        onClick = { onCopy(entry.url, false, "网址") },
                        size = 36.dp
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Brush.linearGradient(BrandGradientBlue))
                        .clickable(onClick = onCopyPassword)
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.ContentCopy,
                        null,
                        tint = Color.White,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "复制密码",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White
                    )
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.09f))
                        .clickable(onClick = onOpenUrl)
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Launch,
                        null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "打开网址",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun OtpCard(
    token: String,
    progress: Float,
    secondsRemaining: Int,
    issuer: String,
    name: String,
    onCopy: () -> Unit
) {
    MijianCard(onClick = onCopy, contentPadding = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Timer,
                        null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "一次性验证码（点击复制）",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = token.ifBlank { "------" },
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 2.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = listOf(issuer, name).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.size(54.dp),
                    color = MaterialTheme.colorScheme.tertiary,
                    trackColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.15f),
                    strokeWidth = 5.dp
                )
                Text(
                    text = secondsRemaining.toString(),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun ExtraFieldsCard(
    fields: List<FieldDraft>,
    onCopy: (String, Boolean, String) -> Unit
) {
    MijianCard(contentPadding = 0.dp) {
        Column {
            Text(
                text = "自定义字段",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
            )
            fields.forEachIndexed { index, field ->
                if (index > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                }
                ExtraFieldRow(field = field, onCopy = onCopy)
            }
        }
    }
}

@Composable
private fun ExtraFieldRow(
    field: FieldDraft,
    onCopy: (String, Boolean, String) -> Unit
) {
    var revealed by remember(field) { mutableStateOf(!field.protected) }
    val value = field.value
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = field.name,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (revealed) value else "•".repeat(value.length.coerceIn(6, 14)),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        if (field.protected) {
            IconCircleButton(
                icon = if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                contentDescription = "显示字段",
                onClick = { revealed = !revealed },
                size = 34.dp
            )
            Spacer(Modifier.width(6.dp))
        }
        IconCircleButton(
            icon = Icons.Rounded.ContentCopy,
            contentDescription = "复制字段",
            onClick = { onCopy(value, field.protected, field.name) },
            size = 34.dp
        )
    }
}

@Composable
private fun MetadataCard(
    entry: EntryItem,
    groupTitle: String,
    onChangeGroup: () -> Unit
) {
    MijianCard(contentPadding = 18.dp) {
        Text(text = "详细信息", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(12.dp))
        MetaRow(label = "创建时间", value = Formats.date(entry.creationTimeMillis))
        Spacer(Modifier.height(8.dp))
        MetaRow(label = "最后修改", value = Formats.date(entry.lastModificationTimeMillis))
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "所属分组",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(92.dp)
            )
            Text(
                text = groupTitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "更换",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.09f))
                    .clickable(onClick = onChangeGroup)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun MetaRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(92.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    onCopy: (() -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(5.dp))
            Text(text = value, style = MaterialTheme.typography.bodyLarge)
        }
        if (onCopy != null) {
            IconCircleButton(
                icon = Icons.Rounded.ContentCopy,
                contentDescription = "复制$label",
                onClick = onCopy,
                tint = MaterialTheme.colorScheme.primary,
                background = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                size = 36.dp
            )
        }
    }
}

private fun normalizeUrl(raw: String): String? {
    if (raw.isBlank()) return null
    return if (raw.startsWith("http://") || raw.startsWith("https://")) raw
    else "https://${raw.trim()}"
}
