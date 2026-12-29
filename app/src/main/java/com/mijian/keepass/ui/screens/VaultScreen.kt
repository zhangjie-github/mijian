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
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import com.mijian.keepass.ui.components.DeleteGroupConfirmDialog
import com.mijian.keepass.ui.components.EmptyState
import com.mijian.keepass.ui.components.EntryAvatar
import com.mijian.keepass.ui.components.EntryIcon
import com.mijian.keepass.ui.components.GradientButton
import com.mijian.keepass.ui.components.GroupManagerSheet
import com.mijian.keepass.ui.components.GroupNameInputDialog
import com.mijian.keepass.ui.components.GroupPill
import com.mijian.keepass.ui.components.GroupQuickActionsDialog
import com.mijian.keepass.ui.components.IconCircleButton
import com.mijian.keepass.ui.components.MainBottomBar
import com.mijian.keepass.ui.components.MijianCard
import com.mijian.keepass.ui.components.MoveToGroupDialog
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
    var actionTargetGroup by remember { mutableStateOf<GroupItem?>(null) }
    var creatingChildForGroup by remember { mutableStateOf<GroupItem?>(null) }
    var renamingGroup by remember { mutableStateOf<GroupItem?>(null) }
    var deletingGroup by remember { mutableStateOf<GroupItem?>(null) }

    var selectedEntryIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showBatchMoveDialog by remember { mutableStateOf(false) }
    val selectionMode = selectedEntryIds.isNotEmpty()

    BiometricEnrollPrompt(viewModel, record)

    val orderedGroups = remember(snapshot) { snapshot.orderedTreeGroups() }
    val topGroups = remember(orderedGroups) {
        orderedGroups.filter { it.depth == 0 }.map { it.group }
    }
    val activeTopGroupId = remember(snapshot, viewModel.selectedGroupId) {
        var curId = viewModel.selectedGroupId
        val visited = HashSet<String>()
        while (curId != null && visited.add(curId)) {
            val g = snapshot.groupById(curId) ?: break
            val p = g.parentId
            if (p == null || snapshot.isRootGroup(p)) break
            curId = p
        }
        curId
    }
    val subGroups = remember(snapshot, viewModel.selectedGroupId, activeTopGroupId) {
        val selected = viewModel.selectedGroupId
        when {
            selected == null -> emptyList()
            snapshot.childGroupsOf(selected).isNotEmpty() -> snapshot.childGroupsOf(selected)
            activeTopGroupId != null -> snapshot.childGroupsOf(activeTopGroupId)
            else -> emptyList()
        }
    }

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
                    items(topGroups, key = { it.id }) { group ->
                        GroupPill(
                            text = group.title.ifBlank { "未命名分组" },
                            selected = activeTopGroupId == group.id,
                            onClick = { viewModel.selectGroup(group.id) },
                            onLongClick = { actionTargetGroup = group }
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

            if (subGroups.isNotEmpty()) {
                Spacer(Modifier.height(7.dp))
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    if (activeTopGroupId != null && viewModel.selectedGroupId != activeTopGroupId) {
                        item(key = "__parent__") {
                            val parentLabel = snapshot.groupById(activeTopGroupId)?.title.orEmpty()
                            GroupPill(
                                text = "全部 $parentLabel",
                                selected = false,
                                onClick = { viewModel.selectGroup(activeTopGroupId) }
                            )
                        }
                    }
                    items(subGroups, key = { it.id }) { sub ->
                        GroupPill(
                            text = sub.title.ifBlank { "未命名分组" },
                            selected = viewModel.selectedGroupId == sub.id,
                            onClick = { viewModel.selectGroup(sub.id) },
                            onLongClick = { actionTargetGroup = sub }
                        )
                    }
                }
            }

            if (selectionMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { selectedEntryIds = emptySet() },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "取消多选",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "已选 ${selectedEntryIds.size} 项",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            val allIds = visibleEntries.map { it.id }.toSet()
                            selectedEntryIds = if (selectedEntryIds.size == allIds.size) emptySet() else allIds
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Rounded.SelectAll,
                            contentDescription = "全选",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primary)
                            .clickable(enabled = !viewModel.saving) { showBatchMoveDialog = true }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.DriveFileMove,
                            null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "移至分组",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            } else {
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
                        text = "${visibleEntries.size} 项 · 长按可整理",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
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
                        val isEntrySelected = entry.id in selectedEntryIds
                        EntryRow(
                            entry = entry,
                            customIcons = snapshot.customIcons,
                            selectionMode = selectionMode,
                            selected = isEntrySelected,
                            onClick = {
                                if (selectionMode) {
                                    selectedEntryIds = if (isEntrySelected) {
                                        selectedEntryIds - entry.id
                                    } else {
                                        selectedEntryIds + entry.id
                                    }
                                } else {
                                    viewModel.openEntry(entry.id)
                                }
                            },
                            onLongClick = {
                                selectedEntryIds = selectedEntryIds + entry.id
                            },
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
        GroupManagerSheet(
            treeNodes = orderedGroups,
            selectedGroupId = viewModel.selectedGroupId,
            entryCountFor = { groupId -> snapshot.entriesInGroup(groupId).size },
            busy = viewModel.saving,
            onSelectGroup = viewModel::selectGroup,
            onCreate = { parentId, title -> viewModel.createGroup(parentId, title) },
            onRename = { group, newTitle -> viewModel.renameGroup(group.id, newTitle) },
            onDelete = { group, keepEntries -> viewModel.deleteGroup(group, keepEntries) },
            onDismiss = { showGroupManager = false }
        )
    }

    actionTargetGroup?.let { group ->
        GroupQuickActionsDialog(
            group = group,
            entryCount = snapshot.entriesInGroup(group.id).size,
            onCreateChild = { creatingChildForGroup = group },
            onRename = { renamingGroup = group },
            onDelete = { deletingGroup = group },
            onDismiss = { actionTargetGroup = null }
        )
    }

    creatingChildForGroup?.let { parent ->
        GroupNameInputDialog(
            title = "在「${parent.title.ifBlank { "未命名分组" }}」下新建子分组",
            label = "子分组名称",
            initialValue = "",
            confirmText = "创建",
            onConfirm = { title ->
                viewModel.createGroup(parent.id, title)
                creatingChildForGroup = null
            },
            onDismiss = { creatingChildForGroup = null }
        )
    }

    renamingGroup?.let { group ->
        GroupNameInputDialog(
            title = "重命名分组",
            label = "新名称",
            initialValue = group.title,
            confirmText = "保存",
            onConfirm = { next ->
                viewModel.renameGroup(group.id, next)
                renamingGroup = null
            },
            onDismiss = { renamingGroup = null }
        )
    }

    deletingGroup?.let { group ->
        DeleteGroupConfirmDialog(
            group = group,
            entryCount = snapshot.entriesInGroup(group.id).size,
            hasSubgroups = snapshot.childGroupsOf(group.id).isNotEmpty(),
            onDeleteKeepEntries = {
                viewModel.deleteGroup(group, moveEntriesToParent = true)
                deletingGroup = null
            },
            onDeleteWithEntries = {
                viewModel.deleteGroup(group, moveEntriesToParent = false)
                deletingGroup = null
            },
            onDismiss = { deletingGroup = null }
        )
    }

    if (showBatchMoveDialog && selectedEntryIds.isNotEmpty()) {
        MoveToGroupDialog(
            title = "将 ${selectedEntryIds.size} 个条目移至分组",
            treeNodes = orderedGroups,
            currentGroupId = viewModel.selectedGroupId,
            onSelectGroup = { targetId ->
                val ids = selectedEntryIds.toList()
                showBatchMoveDialog = false
                selectedEntryIds = emptySet()
                viewModel.moveEntries(ids, targetId)
            },
            onCreateGroup = { title -> viewModel.createGroup(null, title) },
            onDismiss = { showBatchMoveDialog = false }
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
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onCopyPassword: () -> Unit
) {
    val title = entry.title.ifBlank { "未命名条目" }
    val username = entry.username
    MijianCard(onClick = onClick, onLongClick = onLongClick, contentPadding = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (selectionMode) {
                Icon(
                    imageVector = if (selected) Icons.Rounded.CheckCircle
                    else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
            }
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
            if (!selectionMode) {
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
