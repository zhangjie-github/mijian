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
import com.kunzisoft.keepass.database.element.Group
import com.kunzisoft.keepass.database.element.icon.IconImageStandard
import com.mijian.keepass.AppViewModel
import com.mijian.keepass.ui.components.CustomFieldDraft
import com.mijian.keepass.ui.components.EntryForm
import com.mijian.keepass.ui.components.GradientButton
import com.mijian.keepass.ui.components.toExtraFields
import com.mijian.keepass.ui.components.IconCircleButton
import com.mijian.keepass.ui.theme.backgroundBrush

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
    var iconId by remember { mutableStateOf(IconImageStandard.KEY_ID) }
    var extraFields by remember { mutableStateOf<List<CustomFieldDraft>>(emptyList()) }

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
                onIconChange = { iconId = it },
                extraFields = extraFields,
                onExtraFieldsChange = { extraFields = it },
                groups = candidates,
                selectedGroup = targetGroup,
                onSelectGroup = { targetGroup = it }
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
                        notes = notes,
                        iconId = iconId,
                        extraFields = extraFields.toExtraFields()
                    )
                }
            )
        }
    }
}
