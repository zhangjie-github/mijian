package com.mijian.keepass.autofill

import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.mijian.keepass.core.vault.EntryDraft
import com.mijian.keepass.core.vault.EntryItem
import com.mijian.keepass.core.vault.VaultSnapshot
import com.mijian.keepass.core.webdav.SyncDirection
import com.mijian.keepass.core.webdav.SyncOutcome
import com.mijian.keepass.core.webdav.WebDavClient
import com.mijian.keepass.core.webdav.WebDavSyncService
import com.mijian.keepass.platform.android.AndroidVaultSession
import com.mijian.keepass.platform.android.AppPreferences
import com.mijian.keepass.platform.android.DatabaseRecord
import com.mijian.keepass.platform.android.DatabaseStore
import com.mijian.keepass.platform.android.NetworkStatus
import com.mijian.keepass.platform.android.SyncConfigStore
import com.mijian.keepass.platform.android.applyScreenSecurity
import com.mijian.keepass.ui.components.EmptyState
import com.mijian.keepass.ui.components.GradientButton
import com.mijian.keepass.ui.components.IconCircleButton
import com.mijian.keepass.ui.components.MijianCard
import com.mijian.keepass.ui.screens.UnlockContent
import com.mijian.keepass.ui.theme.BrandGradientBlue
import com.mijian.keepass.ui.theme.MijianTheme
import com.mijian.keepass.ui.theme.backgroundBrush
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 接收系统自动填充的 `onSaveRequest`，解锁（若未解锁）并确认后保存或更新条目到密码库。
 */
class AutofillSaveActivity : FragmentActivity() {

    private var initialUsername: String = ""
    private var initialPassword: String = ""
    private var packageNameArg: String? = null
    private var webDomainArg: String? = null

    private var unlocking by mutableStateOf(false)
    private var unlockError by mutableStateOf<String?>(null)
    private var saving by mutableStateOf(false)
    private var snapshot by mutableStateOf<VaultSnapshot?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyScreenSecurity(AppPreferences(this).blockScreenshots)
        enableEdgeToEdge()

        initialUsername = intent.getStringExtra(EXTRA_USERNAME).orEmpty()
        initialPassword = intent.getStringExtra(EXTRA_PASSWORD).orEmpty()
        packageNameArg = intent.getStringExtra(EXTRA_PACKAGE)
        webDomainArg = intent.getStringExtra(EXTRA_DOMAIN)

        if (initialPassword.isEmpty()) {
            finish()
            return
        }

        if (AndroidVaultSession.isUnlocked) {
            lifecycleScope.launch {
                snapshot = runCatching { AndroidVaultSession.snapshot() }.getOrNull()
            }
        }

        val defaultTitle = resolveDefaultTitle()
        val defaultUrl = when {
            !webDomainArg.isNullOrBlank() -> "https://${webDomainArg!!.trim()}"
            !packageNameArg.isNullOrBlank() -> "androidapp://${packageNameArg!!.trim()}"
            else -> ""
        }

        setContent {
            MijianTheme {
                val activeSnapshot = snapshot
                val record = remember { DatabaseStore(this).currentVault() }
                when {
                    record == null -> {
                        NoVaultPane(onClose = { finish() })
                    }
                    activeSnapshot == null -> {
                        UnlockContent(
                            record = record,
                            unlocking = unlocking,
                            error = unlockError,
                            onBack = { finish() },
                            closeIcon = true,
                            autoTriggerBiometric = true,
                            onUnlock = { password, keyFile -> unlock(record, password, keyFile) }
                        )
                    }
                    else -> {
                        val existingMatch = remember(activeSnapshot, packageNameArg, webDomainArg, initialUsername) {
                            AutofillMatcher.findMatches(activeSnapshot, packageNameArg, webDomainArg)
                                .firstOrNull { entry ->
                                    initialUsername.isNotBlank() &&
                                        entry.username.equals(initialUsername, ignoreCase = true)
                                }
                        }
                        SaveFormPane(
                            defaultTitle = defaultTitle,
                            defaultUsername = initialUsername,
                            defaultPassword = initialPassword,
                            defaultUrl = defaultUrl,
                            existingMatch = existingMatch,
                            saving = saving,
                            onSaveNew = { title, user, pwd, url ->
                                persistEntry(record, null, title, user, pwd, url)
                            },
                            onUpdateExisting = { existing, title, user, pwd, url ->
                                persistEntry(record, existing, title, user, pwd, url)
                            },
                            onClose = { finish() }
                        )
                    }
                }
            }
        }
    }

    private fun resolveDefaultTitle(): String {
        if (!webDomainArg.isNullOrBlank()) {
            return webDomainArg!!.removePrefix("www.").substringBefore('.')
                .replaceFirstChar { it.uppercase() }
                .ifBlank { webDomainArg!! }
        }
        val pkg = packageNameArg?.takeIf { it.isNotBlank() } ?: return "新账号"
        return runCatching {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(pkg.substringAfterLast('.'))
    }

    private fun unlock(record: DatabaseRecord, password: String, keyFileData: ByteArray?) {
        if (unlocking) return
        unlocking = true
        unlockError = null
        lifecycleScope.launch {
            val passwordChars = password.toCharArray()
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    AndroidVaultSession.unlock(record, passwordChars, keyFileData)
                }.also {
                    passwordChars.fill('\u0000')
                }
            }
            unlocking = false
            result.onSuccess { snapshot = it }
                .onFailure { unlockError = "无法解锁：密码或密钥文件不正确" }
        }
    }

    private fun persistEntry(
        record: DatabaseRecord,
        existing: EntryItem?,
        title: String,
        username: String,
        password: String,
        url: String
    ) {
        if (saving) return
        val trimmedTitle = title.trim()
        if (trimmedTitle.isEmpty()) {
            Toast.makeText(this, "请填写条目标题", Toast.LENGTH_SHORT).show()
            return
        }
        saving = true
        val appContext = applicationContext
        lifecycleScope.launch {
            val passwordChars = password.toCharArray()
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val draft = EntryDraft(
                        groupId = existing?.groupId,
                        title = trimmedTitle,
                        username = username.trim(),
                        password = passwordChars,
                        url = url.trim(),
                        notes = existing?.notes.orEmpty(),
                        standardIconId = existing?.standardIconId,
                        extraFields = null
                    )
                    if (existing != null) {
                        AndroidVaultSession.updateEntry(existing.id, draft)
                    } else {
                        AndroidVaultSession.createEntry(draft)
                    }
                    DatabaseStore(appContext).touch(record)
                }.also {
                    passwordChars.fill('\u0000')
                }
            }
            saving = false
            result.onSuccess {
                triggerQuietBackgroundSync(appContext, record)
                Toast.makeText(
                    this@AutofillSaveActivity,
                    if (existing != null) "已更新「$trimmedTitle」" else "已保存「$trimmedTitle」到密鉴",
                    Toast.LENGTH_SHORT
                ).show()
                finish()
            }.onFailure {
                Toast.makeText(
                    this@AutofillSaveActivity,
                    "保存失败：${it.message ?: "无法写入密码库"}",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun triggerQuietBackgroundSync(appContext: android.content.Context, record: DatabaseRecord) {
        val prefs = AppPreferences(appContext)
        if (!prefs.autoBackgroundSync) return
        if (prefs.wifiOnlySync && !NetworkStatus.isWifiConnected(appContext)) return
        if (!NetworkStatus.isOnline(appContext)) return
        val syncStore = SyncConfigStore(appContext)
        val config = syncStore.load(record.id) ?: return
        val dbStore = DatabaseStore(appContext)
        backgroundSyncScope.launch {
            runCatching {
                val syncService = WebDavSyncService(WebDavClient())
                val outcome = syncService.sync(
                    config = config,
                    localFile = record.file,
                    direction = SyncDirection.UPLOAD,
                    baseline = syncStore.loadBaseline(record.id),
                    conflictDirectory = dbStore.conflictsDir
                )
                if (outcome is SyncOutcome.Uploaded) {
                    syncStore.saveBaseline(record.id, outcome.baseline)
                    prefs.recordSyncTime(record.id)
                }
            }
        }
    }

    companion object {
        const val EXTRA_USERNAME = "com.mijian.keepass.extra.SAVE_USERNAME"
        const val EXTRA_PASSWORD = "com.mijian.keepass.extra.SAVE_PASSWORD"
        const val EXTRA_PACKAGE = "com.mijian.keepass.extra.SAVE_PACKAGE"
        const val EXTRA_DOMAIN = "com.mijian.keepass.extra.SAVE_DOMAIN"

        private val backgroundSyncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}

@Composable
private fun SaveFormPane(
    defaultTitle: String,
    defaultUsername: String,
    defaultPassword: String,
    defaultUrl: String,
    existingMatch: EntryItem?,
    saving: Boolean,
    onSaveNew: (String, String, String, String) -> Unit,
    onUpdateExisting: (EntryItem, String, String, String, String) -> Unit,
    onClose: () -> Unit
) {
    var title by remember { mutableStateOf(existingMatch?.title?.ifBlank { defaultTitle } ?: defaultTitle) }
    var username by remember { mutableStateOf(defaultUsername) }
    var password by remember { mutableStateOf(defaultPassword) }
    var url by remember { mutableStateOf(existingMatch?.url?.ifBlank { defaultUrl } ?: defaultUrl) }
    var showPassword by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush())
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconCircleButton(
                icon = Icons.Rounded.Close,
                contentDescription = "关闭",
                onClick = onClose
            )
            Spacer(Modifier.weight(1f))
            Text(text = "保存到密鉴", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.size(40.dp))
        }

        Spacer(Modifier.height(18.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(BrandGradientBlue))
                .padding(20.dp)
        ) {
            Column {
                Text(
                    text = if (existingMatch != null) "更新或保存登录凭据" else "保存新的登录凭据",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    text = if (existingMatch != null) {
                        "检测到已有条目「${existingMatch.title}」，可直接更新密码或另存为新条目。"
                    } else {
                        "确认以下信息后将安全加密写入本机密码库。"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.82f)
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        MijianCard(contentPadding = 18.dp) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("标题") },
                singleLine = true,
                enabled = !saving,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline
                )
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("用户名") },
                singleLine = true,
                enabled = !saving,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline
                )
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("密码") },
                singleLine = true,
                enabled = !saving,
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
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline
                )
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("网址 / 应用标识") },
                singleLine = true,
                enabled = !saving,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline
                )
            )

            Spacer(Modifier.height(18.dp))
            if (existingMatch != null) {
                GradientButton(
                    text = if (saving) "正在保存…" else "更新现有条目",
                    icon = if (saving) null else Icons.Rounded.Save,
                    enabled = !saving,
                    onClick = { onUpdateExisting(existingMatch, title, username, password, url) }
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { onSaveNew(title, username, password, url) },
                    enabled = !saving,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("另存为新条目")
                }
            } else {
                GradientButton(
                    text = if (saving) "正在保存…" else "保存到密码库",
                    icon = if (saving) null else Icons.Rounded.Save,
                    enabled = !saving,
                    onClick = { onSaveNew(title, username, password, url) }
                )
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun NoVaultPane(onClose: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush())
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(20.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconCircleButton(
                icon = Icons.Rounded.Close,
                contentDescription = "关闭",
                onClick = onClose
            )
        }
        Spacer(Modifier.weight(1f))
        EmptyState(
            icon = Icons.Rounded.Key,
            title = "尚未设置密码库",
            message = "请先打开密鉴设置你的密码库，再使用自动填充保存账号。"
        )
        Spacer(Modifier.weight(1f))
    }
}
