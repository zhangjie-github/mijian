package com.mijian.keepass.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mijian.keepass.AppViewModel
import com.mijian.keepass.ui.components.IconCircleButton
import com.mijian.keepass.ui.components.MijianCard
import com.mijian.keepass.ui.components.StatChip
import com.mijian.keepass.ui.theme.BrandGradient
import com.mijian.keepass.ui.theme.BrandGradientBlue
import com.mijian.keepass.ui.theme.BrandPurple
import com.mijian.keepass.ui.theme.MintGradient
import com.mijian.keepass.ui.theme.backgroundBrush

/**
 * 首次启动或未设置密码库时的引导设置页（也用于从解锁页/设置页更换唯一密码库）。
 */
@Composable
fun VaultSetupScreen(
    viewModel: AppViewModel,
    canCancel: Boolean,
    onBack: (() -> Unit)?
) {
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importDatabase(uri)
    }

    var showCreateDialog by remember { mutableStateOf(false) }
    val busy = viewModel.importing || viewModel.creatingVault

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush())
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 36.dp)
    ) {
        item {
            SetupTopBar(onBack = if (canCancel) onBack else null)
            Spacer(Modifier.height(22.dp))
        }
        item {
            Text(
                text = if (canCancel) "更换当前密码库" else "欢迎使用密鉴",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (canCancel) "选择新的密码库" else "设置密码库",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(18.dp))
        }
        item {
            SetupHeroCard(
                replacing = canCancel,
                busy = busy,
                busyLabel = when {
                    viewModel.importing -> "正在导入…"
                    viewModel.creatingVault -> "正在创建…"
                    else -> "导入 .kdbx 文件"
                },
                onImport = { importLauncher.launch(arrayOf("*/*")) }
            )
            Spacer(Modifier.height(18.dp))
        }
        item {
            SetupOptionCard(
                icon = Icons.Rounded.FileUpload,
                gradient = BrandGradientBlue,
                title = "导入本地密码库",
                subtitle = "选择手机中的 .kdbx 文件（兼容 KeePass / KeePassXC）",
                enabled = !busy,
                onClick = { importLauncher.launch(arrayOf("*/*")) }
            )
            Spacer(Modifier.height(12.dp))
            SetupOptionCard(
                icon = Icons.Rounded.Cloud,
                gradient = MintGradient,
                title = "从 WebDAV 导入",
                subtitle = "连接坚果云 / Nextcloud / 群晖，下载并关联云同步",
                enabled = !busy,
                onClick = { viewModel.openWebDavScreen(returnCanCancel = canCancel) }
            )
            Spacer(Modifier.height(12.dp))
            SetupOptionCard(
                icon = Icons.Rounded.AddCircleOutline,
                gradient = BrandGradient,
                title = "新建空白密码库",
                subtitle = "设置主密码，创建全新的 KDBX 4（Argon2id）密码库",
                enabled = !busy,
                onClick = { showCreateDialog = true }
            )
            Spacer(Modifier.height(22.dp))
        }
        item {
            SetupSecurityTip(replacing = canCancel)
        }
    }

    if (showCreateDialog) {
        CreateVaultDialog(
            creating = viewModel.creatingVault,
            onDismiss = { showCreateDialog = false },
            onCreate = { name, password ->
                showCreateDialog = false
                viewModel.createNewVault(name, password)
            }
        )
    }
}

@Composable
private fun SetupTopBar(onBack: (() -> Unit)?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            IconCircleButton(
                icon = Icons.Rounded.ArrowBack,
                contentDescription = "返回",
                onClick = onBack
            )
            Spacer(Modifier.width(12.dp))
        } else {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.linearGradient(BrandGradient)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Key,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
        }
        Column {
            Text(
                text = "密鉴",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "KeePass 密码管理器",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SetupHeroCard(
    replacing: Boolean,
    busy: Boolean,
    busyLabel: String,
    onImport: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(30.dp))
            .background(Brush.linearGradient(BrandGradientBlue))
    ) {
        Box(
            modifier = Modifier
                .size(190.dp)
                .offset(x = 250.dp, y = (-70).dp)
                .background(Color.White.copy(alpha = 0.09f), CircleShape)
        )
        Box(
            modifier = Modifier
                .size(120.dp)
                .offset(x = (-36).dp, y = 150.dp)
                .background(Color.White.copy(alpha = 0.07f), CircleShape)
        )
        Column(modifier = Modifier.padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatChip("本地加密", Icons.Rounded.Shield)
                Spacer(Modifier.width(8.dp))
                StatChip("KDBX 4 · Argon2")
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = if (replacing) "更换你的\n专属密码库" else "设置密码库\n开始安全管理",
                style = MaterialTheme.typography.headlineLarge,
                color = Color.White,
                lineHeight = 38.sp
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (replacing) {
                    "导入或新建密码库后，将替换本机当前的密码库副本，原指纹凭据也会自动清除。"
                } else {
                    "请先导入已有密码库或新建一个密码库。配置完成后，每次打开应用将直接进入解锁页。"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.85f)
            )
            Spacer(Modifier.height(22.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .clickable(enabled = !busy, onClick = onImport)
                    .padding(horizontal = 18.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = BrandPurple
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.FileUpload,
                        contentDescription = null,
                        tint = BrandPurple,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = busyLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = BrandPurple
                )
            }
        }
    }
}

@Composable
private fun SetupOptionCard(
    icon: ImageVector,
    gradient: List<Color>,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    MijianCard(
        onClick = if (enabled) onClick else null,
        contentPadding = 16.dp
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.linearGradient(gradient)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
        }
    }
}

@Composable
private fun SetupSecurityTip(replacing: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(BrandGradientBlue.map { it.copy(alpha = 0.16f) })),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(text = "安全提示", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(3.dp))
            Text(
                text = if (replacing) {
                    "请确保原有密码库已通过 WebDAV 同步或自行备份，更换后本机旧副本会被移除。"
                } else {
                    "密码库仅保存在设备本地，解锁后可在「设置」中开启指纹快捷解锁与 WebDAV 云同步。"
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CreateVaultDialog(
    creating: Boolean,
    onDismiss: () -> Unit,
    onCreate: (name: String, password: String) -> Unit
) {
    var name by remember { mutableStateOf("我的密码库") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    val mismatch = confirmPassword.isNotEmpty() && password != confirmPassword
    val canConfirm = !creating && name.isNotBlank() && password.isNotEmpty() && password == confirmPassword

    AlertDialog(
        onDismissRequest = { if (!creating) onDismiss() },
        title = { Text("新建密码库") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "请牢记主密码。密鉴不保存主密码明文，忘记主密码将无法恢复数据。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("密码库名称") },
                    singleLine = true,
                    enabled = !creating,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline
                    )
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("主密码") },
                    singleLine = true,
                    enabled = !creating,
                    visualTransformation = if (showPassword) VisualTransformation.None
                    else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Rounded.VisibilityOff
                                else Icons.Rounded.Visibility,
                                contentDescription = if (showPassword) "隐藏密码" else "显示密码"
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Next
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline
                    )
                )
                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it },
                    label = { Text("确认主密码") },
                    singleLine = true,
                    enabled = !creating,
                    isError = mismatch,
                    visualTransformation = if (showPassword) VisualTransformation.None
                    else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline
                    )
                )
                if (mismatch) {
                    Text(
                        text = "两次输入的主密码不一致",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canConfirm,
                onClick = { onCreate(name.trim(), password) }
            ) {
                Text(if (creating) "创建中…" else "创建并进入")
            }
        },
        dismissButton = {
            TextButton(enabled = !creating, onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
