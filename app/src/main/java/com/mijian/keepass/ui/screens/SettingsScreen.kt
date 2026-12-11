package com.mijian.keepass.ui.screens

import android.content.Context
import android.view.autofill.AutofillManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.mijian.keepass.AppViewModel
import com.mijian.keepass.BuildConfig
import com.mijian.keepass.core.webdav.SyncDirection
import com.mijian.keepass.core.webdav.WebDavConfig
import com.mijian.keepass.platform.android.AndroidVaultSession
import com.mijian.keepass.platform.android.BiometricCredentialStore
import com.mijian.keepass.platform.android.BiometricUnlockHelper
import com.mijian.keepass.ui.components.MainBottomBar
import com.mijian.keepass.ui.components.MijianCard
import com.mijian.keepass.ui.components.SectionHeader
import com.mijian.keepass.ui.theme.backgroundBrush

@Composable
fun SettingsScreen(
    viewModel: AppViewModel,
    onOpenAutofillSettings: () -> Unit
) {
    val context = LocalContext.current
    val record = viewModel.unlockedRecord
    var autofillRefresh by remember { mutableIntStateOf(0) }
    val autofillEnabled = remember(autofillRefresh) { isAutofillEnabled(context) }

    val savedConfig = remember(record?.id) { viewModel.loadSyncConfig() }
    var configured by remember(record?.id) { mutableStateOf(savedConfig != null) }
    var serverUrl by remember(record?.id) { mutableStateOf(savedConfig?.serverUrl ?: "") }
    var remotePath by remember(record?.id) {
        mutableStateOf(savedConfig?.remotePath ?: record?.file?.name.orEmpty())
    }
    var username by remember(record?.id) { mutableStateOf(savedConfig?.username ?: "") }
    var password by remember(record?.id) { mutableStateOf(savedConfig?.password ?: "") }
    var showPassword by remember { mutableStateOf(false) }

    val biometricStore = remember { BiometricCredentialStore(context) }
    val biometricAvailable = remember { BiometricUnlockHelper.isAvailable(context) }
    var biometricEnabled by remember(record?.id) {
        mutableStateOf(record?.let { biometricStore.has(it.id) } == true)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush())
    ) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 20.dp)
        ) {
            item {
                Text(text = "设置", style = MaterialTheme.typography.headlineLarge)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "自动填充、云同步与安全选项",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(22.dp))
            }

            item {
                SectionHeader(title = "自动填充")
                Spacer(Modifier.height(10.dp))
                MijianCard(contentPadding = 18.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Fingerprint,
                            null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = "密鉴 自动填充", style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = if (autofillEnabled) "已启用，可在登录界面选择密鉴"
                                else "未启用，点击前往系统设置开启",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (autofillEnabled) MaterialTheme.colorScheme.tertiary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        SettingsActionButton(
                            text = if (autofillEnabled) "设置" else "开启",
                            icon = Icons.Rounded.Fingerprint,
                            onClick = {
                                autofillRefresh++
                                onOpenAutofillSettings()
                            }
                        )
                    }
                }
                Spacer(Modifier.height(22.dp))
            }

            item {
                SectionHeader(title = "云同步")
                Spacer(Modifier.height(10.dp))
                if (record == null) {
                    MijianCard(contentPadding = 18.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.CloudSync,
                                null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(text = "尚未解锁数据库", style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = "解锁后可为当前数据库配置 WebDAV 同步。",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    MijianCard(contentPadding = 18.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.CloudSync,
                                null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = record.name,
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = if (configured) "已配置" else "未配置",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (configured) MaterialTheme.colorScheme.tertiary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        WebDavField(
                            label = "服务器地址",
                            value = serverUrl,
                            placeholder = "https://dav.jianguoyun.com/dav/",
                            onValueChange = { serverUrl = it },
                            keyboardType = KeyboardType.Uri
                        )
                        Spacer(Modifier.height(10.dp))
                        WebDavField(
                            label = "远程路径",
                            value = remotePath,
                            placeholder = "keepass/demo.kdbx",
                            onValueChange = { remotePath = it },
                            keyboardType = KeyboardType.Uri
                        )
                        Spacer(Modifier.height(10.dp))
                        WebDavField(
                            label = "用户名",
                            value = username,
                            placeholder = "WebDAV 账号",
                            onValueChange = { username = it },
                            keyboardType = KeyboardType.Text
                        )
                        Spacer(Modifier.height(10.dp))
                        WebDavField(
                            label = "密码 / 应用密码",
                            value = password,
                            placeholder = "WebDAV 密码",
                            onValueChange = { password = it },
                            keyboardType = KeyboardType.Password,
                            visualTransformation = if (showPassword) VisualTransformation.None
                            else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(
                                        imageVector = if (showPassword) Icons.Rounded.VisibilityOff
                                        else Icons.Rounded.Visibility,
                                        contentDescription = "显示密码"
                                    )
                                }
                            }
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SettingsActionButton(
                                text = "保存",
                                icon = Icons.Rounded.Security,
                                onClick = {
                                    val config = buildConfig(serverUrl, remotePath, username, password)
                                    if (config == null) {
                                        viewModel.showMessage("请填写 http(s) 服务器地址")
                                    } else {
                                        viewModel.saveSyncConfig(config)
                                        configured = true
                                    }
                                }
                            )
                            SettingsActionButton(
                                text = "测试",
                                icon = Icons.Rounded.Sync,
                                enabled = !viewModel.syncBusy,
                                onClick = {
                                    val config = buildConfig(serverUrl, remotePath, username, password)
                                    if (config == null) {
                                        viewModel.showMessage("请填写 http(s) 服务器地址")
                                    } else {
                                        viewModel.testSyncConfig(config)
                                    }
                                }
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SettingsActionButton(
                                text = "智能同步",
                                icon = Icons.Rounded.CloudSync,
                                enabled = !viewModel.syncBusy,
                                onClick = {
                                    val config = buildConfig(serverUrl, remotePath, username, password)
                                    if (config == null) {
                                        viewModel.showMessage("请填写 http(s) 服务器地址")
                                    } else {
                                        viewModel.saveSyncConfig(config)
                                        viewModel.sync(SyncDirection.AUTO)
                                    }
                                }
                            )
                            SettingsActionButton(
                                text = "上传",
                                icon = Icons.Rounded.CloudUpload,
                                enabled = !viewModel.syncBusy,
                                onClick = {
                                    val config = buildConfig(serverUrl, remotePath, username, password)
                                    if (config == null) {
                                        viewModel.showMessage("请填写 http(s) 服务器地址")
                                    } else {
                                        viewModel.saveSyncConfig(config)
                                        viewModel.sync(SyncDirection.UPLOAD)
                                    }
                                }
                            )
                            SettingsActionButton(
                                text = "下载",
                                icon = Icons.Rounded.CloudDownload,
                                enabled = !viewModel.syncBusy,
                                onClick = {
                                    val config = buildConfig(serverUrl, remotePath, username, password)
                                    if (config == null) {
                                        viewModel.showMessage("请填写 http(s) 服务器地址")
                                    } else {
                                        viewModel.saveSyncConfig(config)
                                        viewModel.sync(SyncDirection.DOWNLOAD)
                                    }
                                }
                            )
                        }
                        viewModel.syncConflict?.let { conflict ->
                            Spacer(Modifier.height(12.dp))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.errorContainer)
                                    .padding(12.dp)
                            ) {
                                Text(
                                    text = conflict.message,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SettingsActionButton(
                                        text = "覆盖云端",
                                        icon = Icons.Rounded.CloudUpload,
                                        enabled = !viewModel.syncBusy,
                                        onClick = { viewModel.sync(SyncDirection.FORCE_UPLOAD) }
                                    )
                                    SettingsActionButton(
                                        text = "使用云端",
                                        icon = Icons.Rounded.CloudDownload,
                                        enabled = !viewModel.syncBusy,
                                        onClick = { viewModel.sync(SyncDirection.DOWNLOAD) }
                                    )
                                }
                            }
                        }
                        if (viewModel.syncBusy) {
                            Spacer(Modifier.height(12.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "正在与云端通信…",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "支持坚果云、Nextcloud、群晖等 WebDAV 服务。同步会覆盖本地或云端文件，请谨慎操作。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(22.dp))
            }

            item {
                SectionHeader(title = "安全")
                Spacer(Modifier.height(10.dp))
                MijianCard(contentPadding = 18.dp) {
                    if (record != null && biometricAvailable) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Fingerprint,
                                null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = "指纹快速解锁", style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = if (biometricEnabled) "已启用 · 解锁与自动填充可用指纹"
                                    else "使用设备指纹代替主密码解锁",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (biometricEnabled) MaterialTheme.colorScheme.tertiary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = biometricEnabled,
                                onCheckedChange = { enabled ->
                                    if (!enabled) {
                                        biometricStore.remove(record.id)
                                        biometricEnabled = false
                                        viewModel.showMessage("指纹快速解锁已关闭")
                                    } else {
                                        val credential = AndroidVaultSession.copyActiveCredential(record.id)
                                        val activity = context as? FragmentActivity
                                        if (credential == null || activity == null) {
                                            credential?.clear()
                                            viewModel.showMessage("请先解锁数据库")
                                        } else {
                                            runCatching {
                                                val cipher = biometricStore.prepareEncrypt(record.id)
                                                BiometricUnlockHelper.authenticate(
                                                    activity = activity,
                                                    cipher = cipher,
                                                    title = "启用指纹快速解锁",
                                                    subtitle = "验证指纹，将解锁凭据加密保存在本机",
                                                    onSuccess = { authenticated ->
                                                        runCatching {
                                                            biometricStore.save(
                                                                record.id,
                                                                credential.password,
                                                                credential.keyFileData,
                                                                authenticated
                                                            )
                                                        }.onSuccess {
                                                            biometricEnabled = true
                                                            viewModel.showMessage("指纹快速解锁已启用")
                                                        }.onFailure {
                                                            viewModel.showMessage(
                                                                "启用失败：${it.message ?: "无法保存凭据"}"
                                                            )
                                                        }
                                                        credential.clear()
                                                    },
                                                    onError = { message ->
                                                        viewModel.showMessage("启用失败：$message")
                                                        credential.clear()
                                                    },
                                                    onCancel = {
                                                        biometricEnabled = false
                                                        credential.clear()
                                                    }
                                                )
                                            }.onFailure {
                                                credential.clear()
                                                viewModel.showMessage(
                                                    "启用失败：${it.message ?: "设备不支持指纹"} "
                                                )
                                            }
                                        }
                                    }
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = MaterialTheme.colorScheme.primary
                                )
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                        Spacer(Modifier.height(14.dp))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Lock,
                            null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = "剪贴板保护", style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = "复制密码后 30 秒自动清空剪贴板",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (record != null) {
                        Spacer(Modifier.height(14.dp))
                        SettingsActionButton(
                            text = "立即锁定数据库",
                            icon = Icons.Rounded.Lock,
                            onClick = { viewModel.lock() }
                        )
                    }
                }
                Spacer(Modifier.height(22.dp))
            }

            item {
                SectionHeader(title = "关于")
                Spacer(Modifier.height(10.dp))
                MijianCard(contentPadding = 18.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = "密鉴", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = "版本 ${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "KDBX 引擎 · GPLv3",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "KDBX 解析与加密核心来自 KeePassDX / KeePass2Android 开源项目；界面采用 Material 3 设计。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        MainBottomBar(selectedIndex = 1, onSelect = viewModel::selectTab)
    }
}

@Composable
private fun WebDavField(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: (@Composable () -> Unit)? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        visualTransformation = visualTransformation,
        trailingIcon = trailingIcon,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            imeAction = ImeAction.Next
        ),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline
        )
    )
}

@Composable
private fun SettingsActionButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (enabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                else MaterialTheme.colorScheme.surfaceVariant
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun buildConfig(
    serverUrl: String,
    remotePath: String,
    username: String,
    password: String
): WebDavConfig? {
    if (serverUrl.isBlank()) return null
    if (!serverUrl.trim().startsWith("http://") && !serverUrl.trim().startsWith("https://")) return null
    return WebDavConfig(
        serverUrl = serverUrl.trim(),
        remotePath = remotePath.trim(),
        username = username.trim(),
        password = password
    )
}

private fun isAutofillEnabled(context: Context): Boolean {
    return try {
        context.getSystemService(AutofillManager::class.java)?.hasEnabledAutofillServices() == true
    } catch (_: Exception) {
        false
    }
}
