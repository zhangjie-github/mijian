package com.mijian.keepass.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.mijian.keepass.AppViewModel
import com.mijian.keepass.Screen
import com.mijian.keepass.ui.components.CustomFieldDraft
import com.mijian.keepass.ui.components.EntryForm
import com.mijian.keepass.ui.components.GradientButton
import com.mijian.keepass.ui.components.IconCircleButton
import com.mijian.keepass.ui.components.toFieldDrafts
import com.mijian.keepass.ui.theme.backgroundBrush

/**
 * 编辑已有条目，按需读取密码与自定义字段，保存后写回 KDBX 并回到详情页。
 */
@Composable
fun EditEntryScreen(viewModel: AppViewModel, entryId: String) {
    val snapshot = viewModel.snapshot
    val entry = snapshot?.entryById(entryId)
    if (entry == null) {
        LaunchedEffect(entryId) {
            if (viewModel.screen == Screen.EditEntry(entryId)) {
                viewModel.goBack()
            }
        }
        return
    }

    var title by remember(entry.id) { mutableStateOf(entry.title) }
    var username by remember(entry.id) { mutableStateOf(entry.username) }
    var password by remember(entry.id) { mutableStateOf("") }
    var url by remember(entry.id) { mutableStateOf(entry.url) }
    var notes by remember(entry.id) { mutableStateOf(entry.notes) }
    var iconId by remember(entry.id) { mutableStateOf(entry.standardIconId) }
    var iconChanged by remember(entry.id) { mutableStateOf(false) }
    var extraFields by remember(entry.id) { mutableStateOf<List<CustomFieldDraft>>(emptyList()) }
    var loadedSecrets by remember(entry.id) { mutableStateOf(false) }

    LaunchedEffect(entry.id) {
        val pwdChars = viewModel.readPassword(entry.id)
        password = pwdChars?.let {
            val text = it.concatToString()
            it.fill('\u0000')
            text
        }.orEmpty()
        val editable = viewModel.readExtraFields(entry.id)
        extraFields = editable.mapIndexed { index, field ->
            CustomFieldDraft(
                id = index.toLong(),
                name = field.name,
                value = field.value,
                protect = field.protected
            )
        }
        loadedSecrets = true
    }

    val candidates = remember(snapshot, entry.groupId) {
        val list = snapshot.nonRootGroups().toMutableList()
        val parentId = entry.groupId
        if (parentId != null && list.none { it.id == parentId }) {
            snapshot.groupById(parentId)?.let { list.add(0, it) }
        }
        list
    }
    var targetGroupId by remember(entry.id) {
        mutableStateOf(entry.groupId ?: candidates.firstOrNull()?.id)
    }

    val canSave = title.isNotBlank() && !viewModel.saving && loadedSecrets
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
                text = "编辑条目",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f)
            )
        }

        if (!loadedSecrets) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
            ) {
                Spacer(Modifier.height(16.dp))
                EntryForm(
                    title = title,
                    onTitleChange = { title = it },
                    username = username,
                    onUsernameChange = { username = it },
                    password = password,
                    onPasswordChange = { password = it },
                    url = url,
                    onUrlChange = { url = it },
                    notes = notes,
                    onNotesChange = { notes = it },
                    iconId = iconId,
                    onIconChange = {
                        iconId = it
                        iconChanged = true
                    },
                    extraFields = extraFields,
                    onExtraFieldsChange = { extraFields = it },
                    groups = candidates,
                    selectedGroupId = targetGroupId,
                    onSelectGroup = { targetGroupId = it },
                    previewEntry = if (iconChanged) null else entry,
                    customIcons = snapshot.customIcons
                )
                Spacer(Modifier.height(24.dp))
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            GradientButton(
                text = if (viewModel.saving) "保存中…" else "保存修改",
                enabled = canSave,
                onClick = {
                    focusManager.clearFocus()
                    viewModel.updateEntry(
                        entryId = entry.id,
                        groupId = targetGroupId,
                        title = title,
                        username = username,
                        password = password.toCharArray(),
                        url = url,
                        notes = notes,
                        iconId = if (iconChanged) iconId else null,
                        extraFields = extraFields.toFieldDrafts()
                    )
                }
            )
        }
    }
}
