package com.mijian.keepass.ui.screens

import android.content.Context
import android.os.Build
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
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.ScreenshotMonitor
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TextButton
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
import com.mijian.keepass.core.webdav.WebDavProvider
import com.mijian.keepass.platform.android.AndroidVaultSession
import com.mijian.keepass.platform.android.BiometricAvailability
import com.mijian.keepass.platform.android.BiometricCredentialStore
import com.mijian.keepass.platform.android.BiometricUnlockHelper
import com.mijian.keepass.ui.components.MainBottomBar
import com.mijian.keepass.ui.components.MijianCard
import com.mijian.keepass.ui.components.MijianLogoMark
import com.mijian.keepass.ui.components.SectionHeader
import com.mijian.keepass.ui.components.WebDavProviderSelector
import com.mijian.keepass.ui.theme.backgroundBrush
import com.mijian.keepass.util.Formats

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
    var provider by remember(record?.id) {
        mutableStateOf(WebDavProvider.fromServerUrl(savedConfig?.serverUrl))
    }
    var customServerUrl by remember(record?.id) {
        mutableStateOf(WebDavProvider.initialCustomUrl(savedConfig?.serverUrl))
    }
    val effectiveServerUrl = provider.resolveServerUrl(customServerUrl)
    var remotePath by remember(record?.id) {
        mutableStateOf(savedConfig?.remotePath ?: record?.file?.name.orEmpty())
    }
    var username by remember(record?.id) { mutableStateOf(savedConfig?.username ?: "") }
    var password by remember(record?.id) { mutableStateOf(savedConfig?.password ?: "") }
    var showPassword by remember { mutableStateOf(false) }

    val biometricStore = remember { BiometricCredentialStore(context) }
    val biometricAvailability = remember { BiometricUnlockHelper.checkAvailability(context) }
    val biometricAvailable = biometricAvailability == BiometricAvailability.STRONG_AVAILABLE
    var biometricEnabled by remember(record?.id) {
        mutableStateOf(record?.let { biometricStore.has(it.id) } == true)
    }
    var showRemoveVaultDialog by remember { mutableStateOf(false) }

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
                    text = "密码库、自动填充、云同步与安全选项",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(22.dp))
            }

            if (record != null) {
                item {
                    SectionHeader(title = "当前密码库")
                    Spacer(Modifier.height(10.dp))
                    MijianCard(contentPadding = 18.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Key,
                                null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = record.name, style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = "${Formats.fileSize(record.file.length())} · 上次打开 ${Formats.relativeTime(record.lastOpened)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SettingsActionButton(
                                text = "更换密码库",
                                icon = Icons.Rounded.SwapHoriz,
                                onClick = { viewModel.openVaultSetup(canCancel = true) }
                            )
                            SettingsActionButton(
                                text = "移除密码库",
                                icon = Icons.Rounded.DeleteOutline,
                                danger = true,
                                onClick = { showRemoveVaultDialog = true }
                            )
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                }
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
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        Spacer(Modifier.height(14.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                        Spacer(Modifier.height(14.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Key,
                                null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = "通行密钥 (Passkey) 提供程序", style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = "可在系统「密码、通行密钥和自动填充」中勾选密鉴，与 KeePassXC / KP2A 1.16+ 互通",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            SettingsActionButton(
                                text = "前往",
                                icon = Icons.Rounded.Key,
                                onClick = {
                                    autofillRefresh++
                                    onOpenAutofillSettings()
                                }
                            )
                        }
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
                        WebDavProviderSelector(
                            selected = provider,
                            onSelect = { provider = it },
                            enabled = !viewModel.syncBusy
                        )
                        if (provider == WebDavProvider.CUSTOM) {
                            Spacer(Modifier.height(10.dp))
                            WebDavField(
                                label = "服务器地址",
                                value = customServerUrl,
                                placeholder = "https://example.com/dav/",
                                onValueChange = { customServerUrl = it },
                                keyboardType = KeyboardType.Uri
                            )
                            if (isDisallowedCleartextUrl(customServerUrl)) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "安全提示：已默认禁用明文 HTTP 连接，请使用 https:// 保障传输安全。",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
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
                            placeholder = if (provider == WebDavProvider.JIANGUOYUN) "坚果云注册邮箱" else "WebDAV 账号",
                            onValueChange = { username = it },
                            keyboardType = KeyboardType.Text
                        )
                        Spacer(Modifier.height(10.dp))
                        WebDavField(
                            label = "密码 / 应用密码",
                            value = password,
                            placeholder = if (provider == WebDavProvider.JIANGUOYUN) "坚果云应用密码" else "WebDAV 密码",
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
                                    val config = buildConfig(effectiveServerUrl, remotePath, username, password)
                                    if (config == null) {
                                        viewModel.showMessage(invalidServerMessage(effectiveServerUrl))
                                    } else {
                                        viewModel.saveSyncConfig(config)
                                        configured = true
                                    }
                                }
                            )
                            SettingsActionButton(
                                text = "测试",
                                icon = Icons.Rounded.Sync,
                                enabled = !viewModel.syncBusy && !viewModel.backgroundSyncing,
                                onClick = {
                                    val config = buildConfig(effectiveServerUrl, remotePath, username, password)
                                    if (config == null) {
                                        viewModel.showMessage(invalidServerMessage(effectiveServerUrl))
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
                                enabled = !viewModel.syncBusy && !viewModel.backgroundSyncing,
                                onClick = {
                                    val config = buildConfig(effectiveServerUrl, remotePath, username, password)
                                    if (config == null) {
                                        viewModel.showMessage(invalidServerMessage(effectiveServerUrl))
                                    } else {
                                        viewModel.saveSyncConfig(config)
                                        configured = true
                                        viewModel.sync(SyncDirection.AUTO)
                                    }
                                }
                            )
                            SettingsActionButton(
                                text = "上传",
                                icon = Icons.Rounded.CloudUpload,
                                enabled = !viewModel.syncBusy && !viewModel.backgroundSyncing,
                                onClick = {
                                    val config = buildConfig(effectiveServerUrl, remotePath, username, password)
                                    if (config == null) {
                                        viewModel.showMessage(invalidServerMessage(effectiveServerUrl))
                                    } else {
                                        viewModel.saveSyncConfig(config)
                                        configured = true
                                        viewModel.sync(SyncDirection.UPLOAD)
                                    }
                                }
                            )
                            SettingsActionButton(
                                text = "下载",
                                icon = Icons.Rounded.CloudDownload,
                                enabled = !viewModel.syncBusy && !viewModel.backgroundSyncing,
                                onClick = {
                                    val config = buildConfig(effectiveServerUrl, remotePath, username, password)
                                    if (config == null) {
                                        viewModel.showMessage(invalidServerMessage(effectiveServerUrl))
                                    } else {
                                        viewModel.saveSyncConfig(config)
                                        configured = true
                                        viewModel.sync(SyncDirection.DOWNLOAD)
                                    }
                                }
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.CloudSync,
                                null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = "后台自动同步", style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "本地优先保存，修改后在后台静默同步云端",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = viewModel.autoBackgroundSync,
                                onCheckedChange = viewModel::updateAutoBackgroundSync,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = MaterialTheme.colorScheme.primary
                                )
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Wifi,
                                null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = "仅在 Wi-Fi 下自动同步", style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "移动网络下跳过自动同步（手动同步不受限）",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = viewModel.wifiOnlySync,
                                enabled = viewModel.autoBackgroundSync,
                                onCheckedChange = viewModel::updateWifiOnlySync,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = MaterialTheme.colorScheme.primary
                                )
                            )
                        }
                        if (viewModel.backgroundSyncStatus != null || viewModel.lastSyncTimeMillis > 0L) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = viewModel.backgroundSyncStatus
                                    ?: "上次同步：${Formats.relativeTime(viewModel.lastSyncTimeMillis)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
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
                        if (viewModel.syncBusy || viewModel.backgroundSyncing) {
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
                    } else if (record != null && biometricAvailability != BiometricAvailability.UNAVAILABLE) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Fingerprint,
                                null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = "指纹快速解锁", style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = when (biometricAvailability) {
                                        BiometricAvailability.WEAK_ONLY ->
                                            "当前设备仅支持弱生物识别，已禁用以保障密钥安全"
                                        BiometricAvailability.NOT_ENROLLED ->
                                            "系统尚未录入指纹，请先在系统设置中添加指纹"
                                        else -> "当前设备暂不支持强生物识别"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                        Spacer(Modifier.height(14.dp))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.ScreenshotMonitor,
                            null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = "防截屏与多任务遮罩", style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = if (viewModel.blockScreenshots) "已开启 · 禁止截屏、录屏及最近任务预览"
                                else "已关闭 · 允许截屏与多任务预览",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (viewModel.blockScreenshots) MaterialTheme.colorScheme.tertiary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = viewModel.blockScreenshots,
                            onCheckedChange = viewModel::updateBlockScreenshots,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.VisibilityOff,
                            null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = "默认隐藏备注内容", style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = if (viewModel.maskNotes) "已开启 · 防止备注中的恢复码、密保被窥屏"
                                else "查看条目详情时直接显示备注",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (viewModel.maskNotes) MaterialTheme.colorScheme.tertiary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = viewModel.maskNotes,
                            onCheckedChange = viewModel::updateMaskNotes,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                    Spacer(Modifier.height(14.dp))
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
                        MijianLogoMark(size = 42.dp)
                        Spacer(Modifier.width(12.dp))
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

    if (showRemoveVaultDialog && record != null) {
        AlertDialog(
            onDismissRequest = { showRemoveVaultDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("移除当前密码库？") },
            text = {
                Text("将移除本机保存的「${record.name}」副本、指纹解锁凭据与同步配置，并返回首次设置页。如尚未同步或备份，请先备份后再移除。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRemoveVaultDialog = false
                        viewModel.removeVault()
                    }
                ) {
                    Text("移除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveVaultDialog = false }) {
                    Text("取消")
                }
            }
        )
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
    enabled: Boolean = true,
    danger: Boolean = false
) {
    val activeColor = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (enabled) activeColor.copy(alpha = 0.1f)
                else MaterialTheme.colorScheme.surfaceVariant
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) activeColor
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) activeColor
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun isDisallowedCleartextUrl(serverUrl: String): Boolean {
    val trimmed = serverUrl.trim().lowercase()
    if (!trimmed.startsWith("http://")) return false
    val host = trimmed.removePrefix("http://").substringBefore('/').substringBefore(':')
    return host != "localhost" && host != "127.0.0.1"
}

private fun invalidServerMessage(serverUrl: String): String =
    if (isDisallowedCleartextUrl(serverUrl)) {
        "出于安全考虑，已默认禁止明文 HTTP 传输，请改用 https:// 地址"
    } else {
        "请填写 https:// 开头的服务器地址"
    }

private fun buildConfig(
    serverUrl: String,
    remotePath: String,
    username: String,
    password: String
): WebDavConfig? {
    val trimmed = serverUrl.trim()
    if (trimmed.isBlank()) return null
    if (!trimmed.startsWith("http://", ignoreCase = true) &&
        !trimmed.startsWith("https://", ignoreCase = true)
    ) return null
    if (isDisallowedCleartextUrl(trimmed)) return null
    return WebDavConfig(
        serverUrl = trimmed,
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
