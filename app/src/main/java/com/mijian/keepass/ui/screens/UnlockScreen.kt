package com.mijian.keepass.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.UploadFile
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.mijian.keepass.AppViewModel
import com.mijian.keepass.platform.android.BiometricCredentialStore
import com.mijian.keepass.platform.android.BiometricUnlockHelper
import com.mijian.keepass.platform.android.DatabaseRecord
import com.mijian.keepass.ui.components.EntryAvatar
import com.mijian.keepass.ui.components.GradientButton
import com.mijian.keepass.ui.components.IconCircleButton
import com.mijian.keepass.ui.theme.BrandGradient
import com.mijian.keepass.ui.theme.backgroundBrush
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun UnlockScreen(
    viewModel: AppViewModel,
    record: DatabaseRecord,
    onBack: () -> Unit
) {
    UnlockContent(
        record = record,
        unlocking = viewModel.unlocking,
        error = viewModel.unlockError,
        onBack = onBack,
        onUnlock = { password, keyFile -> viewModel.unlock(record, password, keyFile) }
    )
}

@Composable
fun UnlockContent(
    record: DatabaseRecord,
    unlocking: Boolean,
    error: String?,
    onBack: (() -> Unit)?,
    onUnlock: (String, ByteArray?) -> Unit,
    closeIcon: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var useKeyFile by remember { mutableStateOf(false) }
    var keyFileBytes by remember { mutableStateOf<ByteArray?>(null) }
    var keyFileName by remember { mutableStateOf<String?>(null) }

    val biometricStore = remember { BiometricCredentialStore(context) }
    val biometricAvailable = remember { BiometricUnlockHelper.isAvailable(context) }
    var hasBiometricCredential by remember(record.id) {
        mutableStateOf(biometricStore.has(record.id))
    }
    var biometricError by remember { mutableStateOf<String?>(null) }
    var biometricAttempt by remember { mutableStateOf(false) }
    val hostActivity = context.findFragmentActivity()

    LaunchedEffect(error) {
        if (error != null && biometricAttempt) {
            biometricAttempt = false
            biometricStore.remove(record.id)
            hasBiometricCredential = false
            biometricError = "指纹凭据已失效，请使用主密码"
        }
    }

    val unlockWithBiometric = {
        if (!unlocking && biometricAvailable && hasBiometricCredential && hostActivity != null) {
            biometricAttempt = true
            biometricError = null
            val cipher = runCatching { biometricStore.prepareDecrypt(record.id) }.getOrNull()
            if (cipher == null) {
                biometricAttempt = false
                biometricStore.remove(record.id)
                hasBiometricCredential = false
                biometricError = "指纹凭据不可用，请使用主密码"
            } else {
                BiometricUnlockHelper.authenticate(
                    activity = hostActivity,
                    cipher = cipher,
                    title = "指纹解锁",
                    subtitle = record.name,
                    onSuccess = { authenticated ->
                        val credential = runCatching {
                            biometricStore.decrypt(record.id, authenticated)
                        }.getOrNull()
                        if (credential == null) {
                            biometricAttempt = false
                            biometricStore.remove(record.id)
                            hasBiometricCredential = false
                            biometricError = "指纹凭据已失效，请使用主密码"
                        } else {
                            val decryptedPassword = String(credential.password)
                            val keyFile = credential.keyFileData
                            credential.clear()
                            onUnlock(decryptedPassword, keyFile)
                        }
                    },
                    onError = { message ->
                        biometricAttempt = false
                        biometricError = message
                    },
                    onCancel = {
                        biometricAttempt = false
                    }
                )
            }
        }
    }

    val keyFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: throw IllegalStateException("无法读取密钥文件")
                    }
                }
                result.onSuccess {
                    keyFileBytes = it
                    keyFileName = uri.lastPathSegment?.substringAfterLast('/') ?: "密钥文件"
                }
            }
        }
    }

    val submit = {
        if (!unlocking && (password.isNotEmpty() || (useKeyFile && keyFileBytes != null))) {
            biometricAttempt = false
            biometricError = null
            onUnlock(password, if (useKeyFile) keyFileBytes else null)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush())
    ) {
        Box(
            modifier = Modifier
                .size(280.dp)
                .align(Alignment.TopEnd)
                .padding(top = 20.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0xFF6A5CFF).copy(alpha = 0.18f), Color.Transparent)
                    ),
                    CircleShape
                )
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) {
                    IconCircleButton(
                        icon = if (closeIcon) Icons.Rounded.Close else Icons.Rounded.ArrowBack,
                        contentDescription = "返回",
                        onClick = onBack
                    )
                }
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "本地加密",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(52.dp))
            EntryAvatar(title = record.name, size = 84.dp, corner = 26.dp)
            Spacer(Modifier.height(22.dp))
            Text(
                text = record.name,
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "输入主密码解锁密码库",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(30.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(20.dp)
            ) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("主密码") },
                    placeholder = { Text("输入数据库主密码") },
                    leadingIcon = {
                        Icon(Icons.Rounded.Key, contentDescription = null)
                    },
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Rounded.VisibilityOff
                                else Icons.Rounded.Visibility,
                                contentDescription = if (showPassword) "隐藏密码" else "显示密码"
                            )
                        }
                    },
                    visualTransformation = if (showPassword) VisualTransformation.None
                    else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    isError = error != null,
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline
                    )
                )

                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = error,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.UploadFile,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "使用密钥文件", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = keyFileName ?: "可选：密钥文件 + 主密码",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = useKeyFile,
                        onCheckedChange = { checked ->
                            useKeyFile = checked
                            if (!checked) {
                                keyFileBytes = null
                                keyFileName = null
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }
                if (useKeyFile) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                            .clickable { keyFileLauncher.launch(arrayOf("*/*")) }
                            .padding(vertical = 11.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.UploadFile,
                            null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = if (keyFileBytes == null) "选择密钥文件" else "重新选择密钥文件",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Spacer(Modifier.height(20.dp))
                GradientButton(
                    text = if (unlocking) "正在解锁…" else "解锁",
                    onClick = { submit() },
                    enabled = !unlocking && (password.isNotEmpty() || (useKeyFile && keyFileBytes != null)),
                    icon = if (unlocking) null else Icons.Rounded.LockOpen
                )
                if (unlocking) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "正在派生密钥，请稍候…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (biometricAvailable && hasBiometricCredential) {
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        HorizontalDivider(
                            modifier = Modifier.weight(1f),
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                        )
                        Text(
                            text = "  或  ",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        HorizontalDivider(
                            modifier = Modifier.weight(1f),
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.09f))
                            .clickable(enabled = !unlocking) { unlockWithBiometric() }
                            .padding(vertical = 13.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Fingerprint,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "使用指纹解锁",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                if (biometricError != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = biometricError.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(12.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "密码仅在设备本地验证",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                )
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}

private fun Context.findFragmentActivity(): FragmentActivity? {
    var current: Context = this
    while (current is android.content.ContextWrapper) {
        if (current is FragmentActivity) return current
        current = current.baseContext
    }
    return current as? FragmentActivity
}
