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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.kunzisoft.keepass.database.element.Entry
import com.mijian.keepass.AppViewModel
import com.mijian.keepass.vault.kdbx.ExtraFields
import com.mijian.keepass.ui.components.CustomFieldDraft
import com.mijian.keepass.ui.components.EntryForm
import com.mijian.keepass.ui.components.GradientButton
import com.mijian.keepass.ui.components.toExtraFields
import com.mijian.keepass.ui.components.IconCircleButton
import com.mijian.keepass.ui.theme.backgroundBrush

/**
 * 编辑已有条目，字段预填当前值，保存后写回 KDBX 并回到详情页。
 */
@Composable
fun EditEntryScreen(viewModel: AppViewModel, entry: Entry) {
    var title by remember(entry) { mutableStateOf(entry.title) }
    var username by remember(entry) { mutableStateOf(entry.username) }
    var password by remember(entry) { mutableStateOf(String(entry.password)) }
    var url by remember(entry) { mutableStateOf(entry.url) }
    var notes by remember(entry) { mutableStateOf(entry.notes) }
    var iconId by remember(entry) { mutableStateOf(entry.icon.standard.id) }
    var iconChanged by remember(entry) { mutableStateOf(false) }
    var extraFields by remember(entry) {
        mutableStateOf(
            ExtraFields.editable(entry).mapIndexed { index, field ->
                CustomFieldDraft(
                    id = index.toLong(),
                    name = field.name,
                    value = field.protectedValue.toString(),
                    protect = field.protectedValue.isProtected
                )
            }
        )
    }

    val candidates = remember(viewModel.groups, entry) {
        val list = viewModel.groups.toMutableList()
        val parent = entry.parent
        if (parent != null && list.none { it.nodeId == parent.nodeId }) {
            list.add(0, parent)
        }
        list
    }
    var targetGroup by remember(entry) {
        mutableStateOf(entry.parent ?: candidates.firstOrNull())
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
                text = "编辑条目",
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
                selectedGroup = targetGroup,
                onSelectGroup = { targetGroup = it },
                previewEntry = if (iconChanged) null else entry
            )
            Spacer(Modifier.height(24.dp))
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
                        entry = entry,
                        group = targetGroup,
                        title = title,
                        username = username,
                        password = password.toCharArray(),
                        url = url,
                        notes = notes,
                        iconId = if (iconChanged) iconId else null,
                        extraFields = extraFields.toExtraFields()
                    )
                }
            )
        }
    }
}
