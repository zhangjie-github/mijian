package com.mijian.keepass.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.mijian.keepass.core.vault.EntryItem
import com.mijian.keepass.core.vault.FieldDraft
import com.mijian.keepass.core.vault.GroupItem
import com.mijian.keepass.core.vault.KeepassIcons

data class CustomFieldDraft(
    val id: Long,
    val name: String,
    val value: String,
    val protect: Boolean
)

fun List<CustomFieldDraft>.toFieldDrafts(): List<FieldDraft> =
    filterNot { it.name.isBlank() && it.value.isBlank() }
        .map { FieldDraft(name = it.name.trim(), value = it.value, protected = it.protect) }

/**
 * 条目编辑表单，新建与编辑共用。
 * 密码字段内置生成面板入口，可自定义长度与字符集。
 */
@Composable
fun EntryForm(
    title: String,
    onTitleChange: (String) -> Unit,
    username: String,
    onUsernameChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    url: String,
    onUrlChange: (String) -> Unit,
    notes: String,
    onNotesChange: (String) -> Unit,
    iconId: Int,
    onIconChange: (Int) -> Unit,
    extraFields: List<CustomFieldDraft>,
    onExtraFieldsChange: (List<CustomFieldDraft>) -> Unit,
    groups: List<GroupItem>,
    selectedGroupId: String?,
    onSelectGroup: (String?) -> Unit,
    previewEntry: EntryItem? = null,
    customIcons: Map<String, ByteArray> = emptyMap(),
    modifier: Modifier = Modifier
) {
    var showPassword by remember { mutableStateOf(false) }
    var showGenerator by remember { mutableStateOf(false) }
    var showIconPicker by remember { mutableStateOf(false) }

    val selectedGroupTitle = remember(groups, selectedGroupId) {
        groups.firstOrNull { it.id == selectedGroupId }?.title
    }

    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { showIconPicker = true }
            ) {
                if (previewEntry != null) {
                    EntryIcon(
                        entry = previewEntry,
                        customIcons = customIcons,
                        size = 56.dp,
                        corner = 18.dp
                    )
                } else {
                    EntryAvatar(
                        title = title,
                        url = url,
                        size = 56.dp,
                        corner = 18.dp,
                        icon = keepassStandardIcon(iconId)
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Palette,
                        contentDescription = "更换图标",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title.ifBlank { "未命名条目" },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = username.ifBlank { selectedGroupTitle ?: "未选择分组" },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        MijianCard {
            EntryFormField(
                label = "标题",
                value = title,
                placeholder = "例如 淘宝 / 公司邮箱",
                onValueChange = onTitleChange,
                keyboardType = KeyboardType.Text
            )
            Spacer(Modifier.height(12.dp))
            EntryFormField(
                label = "用户名 / 邮箱",
                value = username,
                placeholder = "登录账号",
                onValueChange = onUsernameChange,
                keyboardType = KeyboardType.Text
            )
            Spacer(Modifier.height(12.dp))
            EntryFormField(
                label = "密码",
                value = password,
                placeholder = "登录密码",
                onValueChange = onPasswordChange,
                keyboardType = KeyboardType.Password,
                visualTransformation = if (showPassword) VisualTransformation.None
                else PasswordVisualTransformation(),
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { showGenerator = true },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = "生成密码",
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = { showPassword = !showPassword },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = if (showPassword) Icons.Rounded.VisibilityOff
                                else Icons.Rounded.Visibility,
                                contentDescription = "显示密码",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            )
            Spacer(Modifier.height(12.dp))
            EntryFormField(
                label = "网址",
                value = url,
                placeholder = "https://example.com",
                onValueChange = onUrlChange,
                keyboardType = KeyboardType.Uri
            )
            Spacer(Modifier.height(12.dp))
            EntryFormField(
                label = "备注",
                value = notes,
                placeholder = "可留空",
                onValueChange = onNotesChange,
                keyboardType = KeyboardType.Text,
                singleLine = false,
                minLines = 3
            )
        }

        Spacer(Modifier.height(22.dp))

        SectionHeader(title = "自定义字段")
        Spacer(Modifier.height(10.dp))
        if (extraFields.isEmpty()) {
            Text(
                text = "可选，用于保存 PIN、安全问题、API Key 等额外信息。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
        } else {
            extraFields.forEachIndexed { index, field ->
                if (index > 0) Spacer(Modifier.height(8.dp))
                CustomFieldEditor(
                    field = field,
                    onChange = { updated ->
                        onExtraFieldsChange(extraFields.map { if (it.id == updated.id) updated else it })
                    },
                    onDelete = {
                        onExtraFieldsChange(extraFields.filterNot { it.id == field.id })
                    }
                )
            }
            Spacer(Modifier.height(6.dp))
        }
        TextButton(
            onClick = {
                onExtraFieldsChange(
                    extraFields + CustomFieldDraft(
                        id = System.nanoTime(),
                        name = "",
                        value = "",
                        protect = false
                    )
                )
            }
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text("添加字段")
        }

        Spacer(Modifier.height(22.dp))

        SectionHeader(title = "保存到分组")
        Spacer(Modifier.height(10.dp))

        if (groups.isEmpty()) {
            Text(
                text = "数据库暂无可用分组，条目将保存到根分组。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            LazyRow(
                contentPadding = PaddingValues(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(groups, key = { it.id }) { item ->
                    GroupPill(
                        text = item.title.ifBlank { "未命名分组" },
                        selected = selectedGroupId == item.id,
                        onClick = { onSelectGroup(item.id) }
                    )
                }
            }
        }
    }

    if (showGenerator) {
        PasswordGeneratorSheet(
            onDismissRequest = { showGenerator = false },
            onUsePassword = { generated ->
                onPasswordChange(generated)
                showPassword = true
                showGenerator = false
            }
        )
    }

    if (showIconPicker) {
        IconPickerDialog(
            selectedId = iconId,
            onSelect = {
                onIconChange(it)
                showIconPicker = false
            },
            onDismiss = { showIconPicker = false }
        )
    }
}

/**
 * KeePass 标准图标选择器（0..68），与图标显示使用同一套映射。
 */
@Composable
private fun IconPickerDialog(
    selectedId: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
                Text(
                    text = "选择图标",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "KeePass 标准图标",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(330.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(KeepassIcons.STANDARD_COUNT) { id ->
                        IconChoice(
                            id = id,
                            selected = id == selectedId,
                            onClick = { onSelect(id) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("取消")
                    }
                }
            }
        }
    }
}

@Composable
private fun IconChoice(id: Int, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(shape)
            .then(
                if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape)
                else Modifier
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        EntryAvatar(
            title = "",
            size = 42.dp,
            corner = 12.dp,
            icon = keepassStandardIcon(id)
        )
    }
}

@Composable
private fun CustomFieldEditor(
    field: CustomFieldDraft,
    onChange: (CustomFieldDraft) -> Unit,
    onDelete: () -> Unit
) {
    var revealed by remember(field.id) { mutableStateOf(!field.protect) }
    LaunchedEffect(field.protect) {
        if (field.protect) revealed = false
    }

    val valueTrailingIcon: (@Composable () -> Unit)? = if (field.protect) {
        {
            IconButton(
                onClick = { revealed = !revealed },
                modifier = Modifier.size(38.dp)
            ) {
                Icon(
                    imageVector = if (revealed) Icons.Rounded.VisibilityOff
                    else Icons.Rounded.Visibility,
                    contentDescription = if (revealed) "隐藏字段值" else "显示字段值",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    } else {
        null
    }

    MijianCard(contentPadding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EntryFormField(
                label = "字段名",
                value = field.name,
                placeholder = "例如 PIN",
                onValueChange = { onChange(field.copy(name = it)) },
                keyboardType = KeyboardType.Text,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(4.dp))
            IconButton(
                onClick = { onChange(field.copy(protect = !field.protect)) },
                modifier = Modifier.size(38.dp)
            ) {
                Icon(
                    imageVector = if (field.protect) Icons.Rounded.Lock
                    else Icons.Rounded.LockOpen,
                    contentDescription = if (field.protect) "取消字段保护" else "保护字段值",
                    tint = if (field.protect) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(38.dp)) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "删除字段",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        EntryFormField(
            label = "值",
            value = field.value,
            placeholder = "字段内容",
            onValueChange = { onChange(field.copy(value = it)) },
            keyboardType = KeyboardType.Text,
            visualTransformation = if (field.protect && !revealed) {
                PasswordVisualTransformation()
            } else {
                VisualTransformation.None
            },
            trailingIcon = valueTrailingIcon
        )
    }
}

@Composable
private fun EntryFormField(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType,
    singleLine: Boolean = true,
    minLines: Int = 1,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        singleLine = singleLine,
        minLines = minLines,
        shape = RoundedCornerShape(14.dp),
        visualTransformation = visualTransformation,
        trailingIcon = trailingIcon,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            imeAction = if (singleLine) ImeAction.Next else ImeAction.Default
        ),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline
        )
    )
}
