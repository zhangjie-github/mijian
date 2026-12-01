package com.mijian.keepass.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kunzisoft.keepass.database.element.Group
import com.mijian.keepass.AppViewModel
import com.mijian.keepass.ui.components.EntryAvatar
import com.mijian.keepass.ui.components.GradientButton
import com.mijian.keepass.ui.components.GroupPill
import com.mijian.keepass.ui.components.IconCircleButton
import com.mijian.keepass.ui.components.MijianCard
import com.mijian.keepass.ui.components.SectionHeader
import com.mijian.keepass.ui.theme.backgroundBrush
import com.mijian.keepass.util.PasswordGenerator
import com.mijian.keepass.util.PasswordOptions

/**
 * 新建条目表单。保存成功后由 ViewModel 切回密码库并刷新列表。
 */
@Composable
fun AddEntryScreen(viewModel: AppViewModel, group: Group?) {
    var title by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    val candidates = remember(viewModel.groups, group) {
        val list = viewModel.groups.toMutableList()
        if (group != null && list.none { it.nodeId == group.nodeId }) {
            list.add(0, group)
        }
        list
    }
    var targetGroup by remember(group) {
        mutableStateOf(group ?: candidates.firstOrNull())
    }

    val canSave = title.isNotBlank() && !viewModel.saving
    val focusManager = LocalFocusManager.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush())
            .imePadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                .padding(start = 20.dp, end = 20.dp, top = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconCircleButton(
                icon = Icons.Rounded.ArrowBack,
                contentDescription = "返回",
                onClick = viewModel::goBack,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = "新建条目",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f)
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            Spacer(Modifier.height(16.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                EntryAvatar(
                    title = title,
                    url = url,
                    size = 56.dp,
                    corner = 18.dp
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title.ifBlank { "新的条目" },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = username.ifBlank { targetGroup?.title ?: "未选择分组" },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            MijianCard {
                EntryField(
                    label = "标题",
                    value = title,
                    placeholder = "例如 淘宝 / 公司邮箱",
                    onValueChange = { title = it },
                    keyboardType = KeyboardType.Text
                )
                Spacer(Modifier.height(12.dp))
                EntryField(
                    label = "用户名 / 邮箱",
                    value = username,
                    placeholder = "登录账号",
                    onValueChange = { username = it },
                    keyboardType = KeyboardType.Text
                )
                Spacer(Modifier.height(12.dp))
                EntryField(
                    label = "密码",
                    value = password,
                    placeholder = "登录密码",
                    onValueChange = { password = it },
                    keyboardType = KeyboardType.Password,
                    visualTransformation = if (showPassword) VisualTransformation.None
                    else PasswordVisualTransformation(),
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    password = PasswordGenerator.generate(PasswordOptions())
                                    showPassword = true
                                },
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = "生成随机密码",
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
                EntryField(
                    label = "网址",
                    value = url,
                    placeholder = "https://example.com",
                    onValueChange = { url = it },
                    keyboardType = KeyboardType.Uri
                )
                Spacer(Modifier.height(12.dp))
                EntryField(
                    label = "备注",
                    value = notes,
                    placeholder = "可留空",
                    onValueChange = { notes = it },
                    keyboardType = KeyboardType.Text,
                    singleLine = false,
                    minLines = 3
                )
            }

            Spacer(Modifier.height(22.dp))

            SectionHeader(title = "保存到分组")
            Spacer(Modifier.height(10.dp))

            if (candidates.isEmpty()) {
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
                    items(candidates) { item ->
                        GroupPill(
                            text = item.title.ifBlank { "未命名分组" },
                            selected = targetGroup?.nodeId == item.nodeId,
                            onClick = { targetGroup = item }
                        )
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            GradientButton(
                text = if (viewModel.saving) "保存中…" else "保存条目",
                enabled = canSave,
                onClick = {
                    // 收起软键盘，避免保存后切回列表时键盘仍然悬挂
                    focusManager.clearFocus()
                    viewModel.addEntry(
                        group = targetGroup,
                        title = title,
                        username = username,
                        password = password.toCharArray(),
                        url = url,
                        notes = notes
                    )
                }
            )
        }
    }
}

@Composable
private fun EntryField(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType,
    singleLine: Boolean = true,
    minLines: Int = 1,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: (@Composable () -> Unit)? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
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
