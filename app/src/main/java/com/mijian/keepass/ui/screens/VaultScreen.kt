package com.mijian.keepass.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.mijian.keepass.AppViewModel
import com.mijian.keepass.data.BiometricCredentialStore
import com.mijian.keepass.data.DatabaseRecord
import com.mijian.keepass.data.VaultRepository
import com.mijian.keepass.ui.components.EmptyState
import com.mijian.keepass.ui.components.EntryAvatar
import com.mijian.keepass.ui.components.EntryIcon
import com.mijian.keepass.ui.components.GradientButton
import com.mijian.keepass.ui.components.GroupPill
import com.mijian.keepass.ui.components.IconCircleButton
import com.mijian.keepass.ui.components.MainBottomBar
import com.mijian.keepass.ui.components.MijianCard
import com.mijian.keepass.ui.theme.backgroundBrush
import com.mijian.keepass.util.BiometricUnlockHelper
import com.mijian.keepass.util.ClipboardHelper
import java.text.Collator
import java.util.Locale

@Composable
fun VaultScreen(viewModel: AppViewModel) {
    val context = LocalContext.current
    val visibleEntries = viewModel.visibleEntries()
    val record = viewModel.unlockedRecord ?: return

    BiometricEnrollPrompt(viewModel, record)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush())
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EntryAvatar(title = record.name, size = 46.dp, corner = 15.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = record.name,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.tertiary)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "已解锁 · ${viewModel.entries.size} 个条目",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (viewModel.hasSyncConfig(record.id)) {
                    IconCircleButton(
                        icon = Icons.Rounded.Cloud,
                        contentDescription = "云同步",
                        onClick = { viewModel.selectTab(2) },
                        tint = MaterialTheme.colorScheme.tertiary,
                        background = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.1f)
                    )
                    Spacer(Modifier.width(8.dp))
                }
                IconCircleButton(
                    icon = Icons.Rounded.Add,
                    contentDescription = "新建条目",
                    onClick = { viewModel.openAddEntry() },
                    tint = MaterialTheme.colorScheme.primary,
                    background = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                )
                Spacer(Modifier.width(8.dp))
                IconCircleButton(
                    icon = Icons.Rounded.Lock,
                    contentDescription = "锁定数据库",
                    onClick = { viewModel.lock() },
                    tint = MaterialTheme.colorScheme.primary,
                    background = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                )
            }

            Spacer(Modifier.height(16.dp))
            SearchField(
                value = viewModel.searchQuery,
                onValueChange = { viewModel.searchQuery = it },
                modifier = Modifier.padding(horizontal = 20.dp)
            )
            Spacer(Modifier.height(14.dp))

            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    GroupPill(
                        text = "全部",
                        selected = viewModel.selectedGroup == null,
                        onClick = { viewModel.selectGroup(null) }
                    )
                }
                items(viewModel.groups) { group ->
                    GroupPill(
                        text = group.title,
                        selected = viewModel.selectedGroup == group,
                        onClick = { viewModel.selectGroup(group) }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = viewModel.selectedGroup?.title ?: "全部条目",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "${visibleEntries.size} 项",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (visibleEntries.isEmpty()) {
                EmptyState(
                    icon = Icons.Rounded.SearchOff,
                    title = if (viewModel.searchQuery.isBlank()) "这里还没有条目" else "没有找到匹配项",
                    message = if (viewModel.searchQuery.isBlank()) {
                        "该分组下没有可显示的密码条目。"
                    } else {
                        "试试其他关键词，或切换到「全部」分组。"
                    },
                    action = if (viewModel.searchQuery.isBlank()) {
                        {
                            Box(modifier = Modifier.width(210.dp)) {
                                GradientButton(
                                    text = "新建条目",
                                    icon = Icons.Rounded.Add,
                                    onClick = { viewModel.openAddEntry() }
                                )
                            }
                        }
                    } else {
                        null
                    }
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(visibleEntries) { _, entry ->
                        EntryRow(
                            entry = entry,
                            hasOtp = entry.getOtpElement() != null,
                            onClick = { viewModel.openEntry(entry) },
                            onCopyPassword = {
                                val password = String(entry.password)
                                if (password.isEmpty()) {
                                    viewModel.showMessage("该条目没有密码")
                                } else {
                                    ClipboardHelper.copy(
                                        context = context,
                                        text = password,
                                        sensitive = true,
                                        label = entry.title,
                                        onCopied = viewModel::showMessage
                                    )
                                }
                            }
                        )
                    }
                }
            }
        }

        MainBottomBar(selectedIndex = 0, onSelect = viewModel::selectTab)
    }
}

@Composable
private fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                RoundedCornerShape(18.dp)
            )
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 15.dp, horizontal = 10.dp)
        ) {
            if (value.isEmpty()) {
                Text(
                    text = "搜索标题、账号或网址",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (value.isNotEmpty()) {
            IconButton(onClick = { onValueChange("") }, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Clear,
                    contentDescription = "清空搜索",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun EntryRow(
    entry: com.kunzisoft.keepass.database.element.Entry,
    hasOtp: Boolean,
    onClick: () -> Unit,
    onCopyPassword: () -> Unit
) {
    val title = entry.title.ifBlank { "未命名条目" }
    val username = entry.username
    MijianCard(onClick = onClick, contentPadding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EntryIcon(entry = entry, size = 48.dp, corner = 15.dp)
            Spacer(Modifier.width(13.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (hasOtp) {
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = "TOTP",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = username.ifBlank { entry.url.ifBlank { "点击查看详情" } },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            IconCircleButton(
                icon = Icons.Rounded.ContentCopy,
                contentDescription = "复制密码",
                onClick = onCopyPassword,
                tint = MaterialTheme.colorScheme.primary,
                background = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                size = 38.dp
            )
        }
    }
}

/**
 * 主密码解锁成功后，提示为该数据库启用指纹解锁。
 * 每个数据库只提示一次，之后可在「设置 → 安全」中随时开启或关闭。
 */
@Composable
private fun BiometricEnrollPrompt(viewModel: AppViewModel, record: DatabaseRecord) {
    val context = LocalContext.current
    val store = remember { BiometricCredentialStore(context) }
    val available = remember { BiometricUnlockHelper.isAvailable(context) }
    var visible by remember(record.id) {
        mutableStateOf(
            available &&
                VaultRepository.session?.record?.id == record.id &&
                !store.has(record.id) &&
                !store.isPromptDismissed(record.id)
        )
    }
    if (!visible) return

    val dismiss = {
        visible = false
        store.markPromptDismissed(record.id)
    }

    AlertDialog(
        onDismissRequest = dismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Fingerprint,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text("启用指纹解锁？") },
        text = {
            Text("下次打开「${record.name}」时可以只用指纹解锁。解锁凭据会使用设备密钥加密保存在本机。")
        },
        confirmButton = {
            TextButton(
                onClick = {
                    visible = false
                    val session = VaultRepository.session
                    val activity = context as? FragmentActivity
                    if (session == null || session.record.id != record.id || activity == null) {
                        store.markPromptDismissed(record.id)
                        return@TextButton
                    }
                    val credentialPassword = session.credential.password?.copyOf() ?: charArrayOf()
                    val keyFile = session.credential.keyFileData?.copyOf()
                    val clear = {
                        credentialPassword.fill('\u0000')
                        keyFile?.fill(0)
                    }
                    runCatching {
                        val cipher = store.prepareEncrypt(record.id)
                        BiometricUnlockHelper.authenticate(
                            activity = activity,
                            cipher = cipher,
                            title = "启用指纹解锁",
                            subtitle = "验证指纹，将解锁凭据加密保存在本机",
                            onSuccess = { authenticated ->
                                runCatching {
                                    store.save(record.id, credentialPassword, keyFile, authenticated)
                                }.onSuccess {
                                    viewModel.showMessage("指纹解锁已启用")
                                }.onFailure {
                                    store.markPromptDismissed(record.id)
                                    viewModel.showMessage("启用失败：${it.message ?: "无法保存凭据"}")
                                }
                                clear()
                            },
                            onError = { message ->
                                store.markPromptDismissed(record.id)
                                viewModel.showMessage("启用失败：$message")
                                clear()
                            },
                            onCancel = {
                                store.markPromptDismissed(record.id)
                                clear()
                            }
                        )
                    }.onFailure {
                        store.markPromptDismissed(record.id)
                        viewModel.showMessage("启用失败：${it.message ?: "设备不支持指纹"}")
                        clear()
                    }
                }
            ) {
                Text("启用")
            }
        },
        dismissButton = {
            TextButton(onClick = dismiss) {
                Text("暂不")
            }
        }
    )
}
