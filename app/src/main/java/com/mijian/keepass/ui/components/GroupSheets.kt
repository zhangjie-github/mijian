package com.mijian.keepass.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mijian.keepass.core.vault.GroupItem
import com.mijian.keepass.core.vault.GroupTreeNode

/**
 * 底部抽屉式分组管理器：支持树形层级浏览、选择上级新建分组/子分组、一键跳转、重命名与安全删组。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupManagerSheet(
    treeNodes: List<GroupTreeNode>,
    selectedGroupId: String?,
    entryCountFor: (String) -> Int,
    busy: Boolean,
    onSelectGroup: (String?) -> Unit,
    onCreate: (parentId: String?, title: String) -> Unit,
    onRename: (GroupItem, String) -> Unit,
    onDelete: (GroupItem, moveEntriesToParent: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var newGroupName by remember { mutableStateOf("") }
    var newParentId by remember { mutableStateOf<String?>(null) }
    var parentMenuOpen by remember { mutableStateOf(false) }

    var creatingChildOf by remember { mutableStateOf<GroupItem?>(null) }
    var childName by remember { mutableStateOf("") }
    var renamingGroup by remember { mutableStateOf<GroupItem?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deletingGroup by remember { mutableStateOf<GroupItem?>(null) }

    val parentTitle = newParentId?.let { id ->
        treeNodes.firstOrNull { it.group.id == id }?.group?.title?.ifBlank { "未命名分组" }
    } ?: "根分组"

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.FolderOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "分组管理", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "点击分组直接查看，支持多级子分组与安全删组",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onDismiss) { Text("完成") }
            }

            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newGroupName,
                    onValueChange = { newGroupName = it },
                    placeholder = { Text("输入新分组名称") },
                    singleLine = true,
                    enabled = !busy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline
                    )
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (!busy && newGroupName.isNotBlank()) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .clickable(enabled = !busy && newGroupName.isNotBlank()) {
                            onCreate(newParentId, newGroupName.trim())
                            newGroupName = ""
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "新建",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (!busy && newGroupName.isNotBlank()) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "新建到：",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Box {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                            .clickable(enabled = !busy) { parentMenuOpen = true }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Folder,
                            null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = parentTitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    DropdownMenu(
                        expanded = parentMenuOpen,
                        onDismissRequest = { parentMenuOpen = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("根分组（一级分组）") },
                            onClick = {
                                newParentId = null
                                parentMenuOpen = false
                            }
                        )
                        treeNodes.forEach { node ->
                            val indent = "　".repeat(node.depth.coerceAtMost(3))
                            DropdownMenuItem(
                                text = { Text("$indent${node.group.title.ifBlank { "未命名分组" }}") },
                                onClick = {
                                    newParentId = node.group.id
                                    parentMenuOpen = false
                                }
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

            if (treeNodes.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "暂无自定义分组，可在上方直接新建。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                ) {
                    items(treeNodes, key = { it.group.id }) { node ->
                        val group = node.group
                        val isSelected = selectedGroupId == group.id
                        val indentDp = (node.depth.coerceAtMost(3) * 18).dp
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                                    else androidx.compose.ui.graphics.Color.Transparent
                                )
                                .clickable {
                                    onSelectGroup(group.id)
                                    onDismiss()
                                }
                                .padding(start = 6.dp + indentDp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (node.depth > 0) Icons.Rounded.SubdirectoryArrowRight
                                else Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = group.title.ifBlank { "未命名分组" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface,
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
                                    creatingChildOf = group
                                    childName = ""
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CreateNewFolder,
                                    contentDescription = "新建子分组",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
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
                                    contentDescription = "重命名",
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
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                    }
                }
            }
        }
    }

    creatingChildOf?.let { parent ->
        GroupNameInputDialog(
            title = "在「${parent.title.ifBlank { "未命名分组" }}」下新建子分组",
            label = "子分组名称",
            initialValue = childName,
            confirmText = "创建",
            onConfirm = { title ->
                onCreate(parent.id, title)
                creatingChildOf = null
            },
            onDismiss = { creatingChildOf = null }
        )
    }

    renamingGroup?.let { group ->
        GroupNameInputDialog(
            title = "重命名分组",
            label = "新名称",
            initialValue = renameText,
            confirmText = "保存",
            onConfirm = { next ->
                onRename(group, next)
                renamingGroup = null
            },
            onDismiss = { renamingGroup = null }
        )
    }

    deletingGroup?.let { group ->
        DeleteGroupConfirmDialog(
            group = group,
            entryCount = entryCountFor(group.id),
            hasSubgroups = treeNodes.firstOrNull { it.group.id == group.id }?.hasChildren == true,
            onDeleteKeepEntries = {
                onDelete(group, true)
                deletingGroup = null
            },
            onDeleteWithEntries = {
                onDelete(group, false)
                deletingGroup = null
            },
            onDismiss = { deletingGroup = null }
        )
    }
}

/**
 * 长按分组胶囊时弹出的快捷操作对话框（免去打开完整管理器再寻找分组的步骤）。
 */
@Composable
fun GroupQuickActionsDialog(
    group: GroupItem,
    entryCount: Int,
    onCreateChild: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = group.title.ifBlank { "未命名分组" },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "共 $entryCount 个条目",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                QuickActionRow(
                    icon = Icons.Rounded.CreateNewFolder,
                    text = "在此新建子分组",
                    onClick = {
                        onDismiss()
                        onCreateChild()
                    }
                )
                QuickActionRow(
                    icon = Icons.Rounded.Edit,
                    text = "重命名分组",
                    onClick = {
                        onDismiss()
                        onRename()
                    }
                )
                QuickActionRow(
                    icon = Icons.Rounded.DeleteOutline,
                    text = "删除分组",
                    danger = true,
                    onClick = {
                        onDismiss()
                        onDelete()
                    }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun QuickActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    val tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(text = text, style = MaterialTheme.typography.bodyMedium, color = tint)
    }
}

@Composable
fun GroupNameInputDialog(
    title: String,
    label: String,
    initialValue: String,
    confirmText: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember(initialValue) { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(label) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                enabled = text.isNotBlank(),
                onClick = { onConfirm(text.trim()) }
            ) { Text(confirmText) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

/**
 * 安全删除分组弹窗：当分组包含条目或子分组时，默认引导「仅删除分组并把条目移至上级」，
 * 避免误删密码，同时保留「连同条目一起删除」选项。
 */
@Composable
fun DeleteGroupConfirmDialog(
    group: GroupItem,
    entryCount: Int,
    hasSubgroups: Boolean,
    onDeleteKeepEntries: () -> Unit,
    onDeleteWithEntries: () -> Unit,
    onDismiss: () -> Unit
) {
    val displayName = group.title.ifBlank { "未命名分组" }
    val hasContent = entryCount > 0 || hasSubgroups
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = { Text("删除分组「$displayName」？") },
        text = {
            if (hasContent) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "该分组下包含 $entryCount 个条目${if (hasSubgroups) "及子分组" else ""}，请选择处理方式："
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f))
                            .clickable(onClick = onDeleteKeepEntries)
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.DriveFileMove,
                            null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "仅删除分组（推荐）",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "条目与子分组保留并自动移至上级分组",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.08f))
                            .clickable(onClick = onDeleteWithEntries)
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "连同条目一并删除",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                            Text(
                                text = "永久移除该分组及其中所有条目，不可撤销",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                Text("确定删除空分组「$displayName」？此操作无法撤销。")
            }
        },
        confirmButton = {
            if (!hasContent) {
                TextButton(onClick = onDeleteWithEntries) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

/**
 * 树形目标分组选择器：用于单条目一键换分组或批量移动多条条目。
 */
@Composable
fun MoveToGroupDialog(
    title: String,
    treeNodes: List<GroupTreeNode>,
    currentGroupId: String?,
    onSelectGroup: (targetGroupId: String?) -> Unit,
    onCreateGroup: ((title: String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    var creatingInline by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.DriveFileMove,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text(title) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                ) {
                    item(key = "__root__") {
                        MoveTargetRow(
                            label = "根分组（未分组）",
                            depth = 0,
                            selected = currentGroupId == null,
                            onClick = { onSelectGroup(null) }
                        )
                    }
                    items(treeNodes, key = { it.group.id }) { node ->
                        MoveTargetRow(
                            label = node.group.title.ifBlank { "未命名分组" },
                            depth = node.depth + 1,
                            selected = currentGroupId == node.group.id,
                            onClick = { onSelectGroup(node.group.id) }
                        )
                    }
                }
                if (onCreateGroup != null) {
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                    Spacer(Modifier.height(8.dp))
                    if (!creatingInline) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { creatingInline = true }
                                .padding(vertical = 8.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.Add,
                                null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "新建分组",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = newName,
                                onValueChange = { newName = it },
                                placeholder = { Text("分组名称") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(6.dp))
                            TextButton(
                                enabled = newName.isNotBlank(),
                                onClick = {
                                    onCreateGroup(newName.trim())
                                    newName = ""
                                    creatingInline = false
                                }
                            ) { Text("创建") }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun MoveTargetRow(
    label: String,
    depth: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.09f)
                else androidx.compose.ui.graphics.Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(start = (8 + depth.coerceAtMost(3) * 16).dp, end = 10.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (depth > 1) Icons.Rounded.SubdirectoryArrowRight else Icons.Rounded.Folder,
            contentDescription = null,
            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(17.dp)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Icon(
                Icons.Rounded.Check,
                null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}
