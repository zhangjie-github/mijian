package com.mijian.keepass.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.mijian.keepass.AppViewModel
import com.mijian.keepass.core.vault.EntryItem
import com.mijian.keepass.core.vault.GroupItem
import com.mijian.keepass.platform.android.AndroidVaultSession
import com.mijian.keepass.platform.android.BiometricCredentialStore
import com.mijian.keepass.platform.android.BiometricUnlockHelper
import com.mijian.keepass.platform.android.ClipboardHelper
import com.mijian.keepass.platform.android.DatabaseRecord
import com.mijian.keepass.ui.components.EmptyState
import com.mijian.keepass.ui.components.EntryAvatar
import com.mijian.keepass.ui.components.EntryIcon
import com.mijian.keepass.ui.components.GradientButton
import com.mijian.keepass.ui.components.GroupPill
import com.mijian.keepass.ui.components.IconCircleButton
import com.mijian.keepass.ui.components.MainBottomBar
import com.mijian.keepass.ui.components.MijianCard
import com.mijian.keepass.ui.theme.backgroundBrush
import kotlinx.coroutines.launch

@Composable
fun VaultScreen(viewModel: AppViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snapshot = viewModel.snapshot ?: return
    val visibleEntries = viewModel.visibleEntries()
    val record = viewModel.unlockedRecord ?: return

    var showGroupManager by remember { mutableStateOf(false) }

    BiometricEnrollPrompt(viewModel, record)

    val selectedGroupTitle = remember(snapshot, viewModel.selectedGroupId) {
        viewModel.selectedGroupId?.let { snapshot.groupById(it)?.title }
    }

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
            if (viewModel.backgroundSyncing) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                )
            }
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
                            text = "已解锁 · ${snapshot.entries.size} 个条目",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (viewModel.hasSyncConfig(record.id)) {
                    IconCircleButton(
                        icon = Icons.Rounded.Cloud,
                        contentDescription = "云同步",
                        onClick = { viewModel.selectTab(1) },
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

            Spacer(Modifier.height(12.dp))
            SearchField(
                value = viewModel.searchQuery,
                onValueChange = { viewModel.searchQuery = it },
                modifier = Modifier.padding(horizontal = 20.dp)
            )
            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LazyRow(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 20.dp, end = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        GroupPill(
                            text = "全部",
                            selected = viewModel.selectedGroupId == null,
                            onClick = { viewModel.selectGroup(null) }
                        )
                    }
                    items(viewModel.topGroups, key = { it.id }) { group ->
                        GroupPill(
                            text = group.title.ifBlank { "未命名分组" },
                            selected = viewModel.selectedGroupId == group.id,
                            onClick = { viewModel.selectGroup(group.id) }
                        )
                    }
                }
                IconCircleButton(
                    icon = Icons.Rounded.CreateNewFolder,
                    contentDescription = "管理分组",
                    onClick = { showGroupManager = true },
                    tint = MaterialTheme.colorScheme.primary,
                    background = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                    size = 34.dp
                )
                Spacer(Modifier.width(20.dp))
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = selectedGroupTitle ?: "全部条目",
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
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(visibleEntries, key = { it.id }) { entry ->
                        EntryRow(
                            entry = entry,
                            customIcons = snapshot.customIcons,
                            onClick = { viewModel.openEntry(entry.id) },
                            onCopyPassword = {
                                scope.launch {
                                    val chars = viewModel.readPassword(entry.id)
                                    val password = chars?.let {
                                        val text = it.concatToString()
                                        it.fill('\u0000')
                                        text
                                    }.orEmpty()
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
                            }
                        )
                    }
                }
            }
        }

        MainBottomBar(selectedIndex = 0, onSelect = viewModel::selectTab)
    }

    if (showGroupManager) {
        GroupManagerDialog(
            groups = viewModel.selectableGroups,
            entryCountFor = { groupId -> snapshot.entriesInGroup(groupId).size },
            busy = viewModel.saving,
            onCreate = { title -> viewModel.createGroup(null, title) },
            onRename = { group, newTitle -> viewModel.renameGroup(group.id, newTitle) },
            onDelete = { group -> viewModel.deleteGroup(group) },
            onDismiss = { showGroupManager = false }
        )
    }
}

@Composable
private fun GroupManagerDialog(
    groups: List<GroupItem>,
    entryCountFor: (String) -> Int,
    busy: Boolean,
    onCreate: (String) -> Unit,
    onRename: (GroupItem, String) -> Unit,
    onDelete: (GroupItem) -> Unit,
    onDismiss: () -> Unit
) {
    var newGroupName by remember { mutableStateOf("") }
    var renamingGroup by remember { mutableStateOf<GroupItem?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deletingGroup by remember { mutableStateOf<GroupItem?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("分组管理") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newGroupName,
                        onValueChange = { newGroupName = it },
                        placeholder = { Text("新建分组名称") },
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        enabled = !busy && newGroupName.isNotBlank(),
                        onClick = {
                            onCreate(newGroupName)
                            newGroupName = ""
                        }
                    ) {
                        Text("创建")
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (groups.isEmpty()) {
                    Text(
                        text = "暂无自定义分组。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                    ) {
                        items(groups, key = { it.id }) { group ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = group.title.ifBlank { "未命名分组" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${entryCountFor(group.id)} 个条目",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    enabled = !busy,
                                    onClick = {
                                        renamingGroup = group
                                        renameText = group.title
                                    },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "重命名分组",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    enabled = !busy,
                                    onClick = { deletingGroup = group },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "删除分组",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("完成") }
        }
    )

    renamingGroup?.let { group ->
        AlertDialog(
            onDismissRequest = { renamingGroup = null },
            title = { Text("重命名分组") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("新名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameText.isNotBlank(),
                    onClick = {
                        onRename(group, renameText)
                        renamingGroup = null
                    }
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { renamingGroup = null }) { Text("取消") }
            }
        )
    }

    deletingGroup?.let { group ->
        val count = entryCountFor(group.id)
        AlertDialog(
            onDismissRequest = { deletingGroup = null },
            title = { Text("删除分组「${group.title}」？") },
            text = {
                Text(
                    if (count > 0) {
                        "该分组下的 $count 个条目及子分组也将一并删除，此操作无法撤销。"
                    } else {
                        "删除后无法撤销。"
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(group)
                        deletingGroup = null
                    }
                ) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deletingGroup = null }) { Text("取消") }
            }
        )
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
                    text = "搜索标题、拼音、账号或网址",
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
    entry: EntryItem,
    customIcons: Map<String, ByteArray>,
    onClick: () -> Unit,
    onCopyPassword: () -> Unit
) {
    val title = entry.title.ifBlank { "未命名条目" }
    val username = entry.username
    MijianCard(onClick = onClick, contentPadding = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EntryIcon(
                entry = entry,
                customIcons = customIcons,
                size = 42.dp,
                corner = 13.dp
            )
            Spacer(Modifier.width(11.dp))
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
                    if (entry.passkey != null) {
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = "Passkey",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    if (entry.hasTotp) {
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
                Spacer(Modifier.height(2.dp))
                Text(
                    text = username.ifBlank { entry.url.ifBlank { "点击查看详情" } },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(6.dp))
            IconCircleButton(
                icon = Icons.Rounded.ContentCopy,
                contentDescription = "复制密码",
                onClick = onCopyPassword,
                tint = MaterialTheme.colorScheme.primary,
                background = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                size = 34.dp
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
                AndroidVaultSession.activeRef?.id == record.id &&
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
                    val credential = AndroidVaultSession.copyActiveCredential(record.id)
                    val activity = context as? FragmentActivity
                    if (credential == null || activity == null) {
                        credential?.clear()
                        store.markPromptDismissed(record.id)
                        return@TextButton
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
                                    store.save(
                                        record.id,
                                        credential.password,
                                        credential.keyFileData,
                                        authenticated
                                    )
                                }.onSuccess {
                                    viewModel.showMessage("指纹解锁已启用")
                                }.onFailure {
                                    store.markPromptDismissed(record.id)
                                    viewModel.showMessage("启用失败：${it.message ?: "无法保存凭据"}")
                                }
                                credential.clear()
                            },
                            onError = { message ->
                                store.markPromptDismissed(record.id)
                                viewModel.showMessage("启用失败：$message")
                                credential.clear()
                            },
                            onCancel = {
                                store.markPromptDismissed(record.id)
                                credential.clear()
                            }
                        )
                    }.onFailure {
                        store.markPromptDismissed(record.id)
                        viewModel.showMessage("启用失败：${it.message ?: "设备不支持指纹"}")
                        credential.clear()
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
