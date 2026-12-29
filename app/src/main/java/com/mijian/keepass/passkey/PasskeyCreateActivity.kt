package com.mijian.keepass.passkey

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.credentials.CreatePasswordRequest
import androidx.credentials.CreatePasswordResponse
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.CreateCredentialUnknownException
import androidx.credentials.provider.PendingIntentHandler
import androidx.credentials.provider.ProviderCreateCredentialRequest
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.mijian.keepass.core.passkey.PasskeyCreateParams
import com.mijian.keepass.core.passkey.PasskeyCrypto
import com.mijian.keepass.core.vault.DomainMatcher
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
 * Android 14+ Credential Manager 创建通行密钥（Passkey）与保存密码的确认界面。
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
class PasskeyCreateActivity : FragmentActivity() {

    private var unlocking by mutableStateOf(false)
    private var unlockError by mutableStateOf<String?>(null)
    private var busy by mutableStateOf(false)
    private var actionError by mutableStateOf<String?>(null)
    private var snapshot by mutableStateOf<VaultSnapshot?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyScreenSecurity(AppPreferences(this).blockScreenshots)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            finishWithError(CreateCredentialUnknownException("需要 Android 14 及以上系统"))
            return
        }

        val providerRequest = PendingIntentHandler.retrieveProviderCreateCredentialRequest(intent)
        if (providerRequest == null) {
            finishWithError(CreateCredentialUnknownException("无效的凭据创建请求"))
            return
        }

        val record = DatabaseStore(this).currentVault()
        if (record == null) {
            finishWithError(CreateCredentialUnknownException("请先在密鉴中设置密码库"))
            return
        }

        if (AndroidVaultSession.isUnlocked) {
            lifecycleScope.launch {
                snapshot = runCatching { AndroidVaultSession.snapshot() }.getOrNull()
            }
        }

        setContent {
            MijianTheme {
                val activeSnapshot = snapshot
                if (activeSnapshot == null) {
                    UnlockContent(
                        record = record,
                        unlocking = unlocking,
                        error = unlockError,
                        onBack = { finishCancelled() },
                        closeIcon = true,
                        autoTriggerBiometric = true,
                        onUnlock = { password, keyFile -> unlock(record, password, keyFile) }
                    )
                } else {
                    when (val calling = providerRequest.callingRequest) {
                        is CreatePublicKeyCredentialRequest -> {
                            PasskeyConfirmPane(
                                providerRequest = providerRequest,
                                createRequest = calling,
                                snapshot = activeSnapshot,
                                busy = busy,
                                error = actionError,
                                onConfirm = { targetEntryId, resolvedOrigin, parsed ->
                                    completePasskeyCreation(
                                        record = record,
                                        targetEntryId = targetEntryId,
                                        parsed = parsed,
                                        resolvedOrigin = resolvedOrigin,
                                        clientDataHash = calling.clientDataHash
                                    )
                                },
                                onCancel = { finishCancelled() }
                            )
                        }

                        is CreatePasswordRequest -> {
                            PasswordCreateConfirmPane(
                                callingAppPackage = providerRequest.callingAppInfo.packageName,
                                username = calling.id,
                                busy = busy,
                                error = actionError,
                                onConfirm = {
                                    completePasswordCreation(
                                        record = record,
                                        packageName = providerRequest.callingAppInfo.packageName,
                                        username = calling.id,
                                        password = calling.password
                                    )
                                },
                                onCancel = { finishCancelled() }
                            )
                        }

                        else -> {
                            LaunchedEffect(Unit) {
                                finishWithError(CreateCredentialUnknownException("暂不支持该凭据类型"))
                            }
                        }
                    }
                }
            }
        }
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

    private fun completePasskeyCreation(
        record: DatabaseRecord,
        targetEntryId: String?,
        parsed: ParsedPasskeyCreateRequest,
        resolvedOrigin: ResolvedPasskeyOrigin,
        clientDataHash: ByteArray?
    ) {
        if (busy) return
        if (!parsed.supportsEs256) {
            actionError = "目标服务不支持 ES256 (P-256) 算法，无法创建通行密钥"
            return
        }
        val currentSnapshot = snapshot
        if (currentSnapshot != null && parsed.excludeCredentialIds.isNotEmpty()) {
            val duplicate = currentSnapshot.entries.any { entry ->
                entry.passkey?.credentialId in parsed.excludeCredentialIds
            }
            if (duplicate) {
                actionError = "密码库中已存在此账号的通行密钥"
                return
            }
        }

        busy = true
        actionError = null
        val appContext = applicationContext
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val created = PasskeyCrypto.createPasskey(
                        PasskeyCreateParams(
                            rpId = parsed.rpId,
                            rpName = parsed.rpName,
                            userIdBase64Url = parsed.userIdBase64Url,
                            userName = parsed.userName,
                            userDisplayName = parsed.userDisplayName,
                            challengeBase64Url = parsed.challengeBase64Url,
                            origin = resolvedOrigin.origin,
                            androidPackageName = resolvedOrigin.callingPackage,
                            clientDataHash = clientDataHash,
                            userVerified = true,
                            backupEligible = true,
                            backupState = true
                        )
                    )
                    created.use { passkeyResult ->
                        val entryUrl = if (resolvedOrigin.origin.startsWith("https://")) {
                            resolvedOrigin.origin
                        } else if (parsed.rpId.isNotBlank()) {
                            "https://${parsed.rpId}"
                        } else {
                            "androidapp://${resolvedOrigin.callingPackage}"
                        }
                        AndroidVaultSession.savePasskey(
                            entryId = targetEntryId,
                            title = parsed.rpName.ifBlank { parsed.rpId },
                            url = entryUrl,
                            passkey = passkeyResult.meta,
                            privateKeyPem = passkeyResult.privateKeyPem.copyOf()
                        )
                        DatabaseStore(appContext).touch(record)
                        passkeyResult.registrationResponseJson
                    }
                }
            }
            busy = false
            result.onSuccess { responseJson ->
                triggerQuietBackgroundSync(appContext, record)
                val replyIntent = Intent()
                PendingIntentHandler.setCreateCredentialResponse(
                    replyIntent,
                    CreatePublicKeyCredentialResponse(responseJson)
                )
                setResult(Activity.RESULT_OK, replyIntent)
                finish()
            }.onFailure { err ->
                actionError = "创建失败：${err.message ?: "无法写入密码库"}"
            }
        }
    }

    private fun completePasswordCreation(
        record: DatabaseRecord,
        packageName: String,
        username: String,
        password: String
    ) {
        if (busy) return
        busy = true
        actionError = null
        val appContext = applicationContext
        lifecycleScope.launch {
            val passwordChars = password.toCharArray()
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val label = runCatching {
                        val info = packageManager.getApplicationInfo(packageName, 0)
                        packageManager.getApplicationLabel(info).toString()
                    }.getOrDefault(packageName.substringAfterLast('.'))
                    AndroidVaultSession.createEntry(
                        EntryDraft(
                            groupId = null,
                            title = label,
                            username = username.trim(),
                            password = passwordChars,
                            url = "androidapp://$packageName",
                            notes = "",
                            standardIconId = null,
                            extraFields = null
                        )
                    )
                    DatabaseStore(appContext).touch(record)
                }.also {
                    passwordChars.fill('\u0000')
                }
            }
            busy = false
            result.onSuccess {
                triggerQuietBackgroundSync(appContext, record)
                val replyIntent = Intent()
                PendingIntentHandler.setCreateCredentialResponse(replyIntent, CreatePasswordResponse())
                setResult(Activity.RESULT_OK, replyIntent)
                finish()
            }.onFailure { err ->
                actionError = "保存失败：${err.message ?: "无法写入密码库"}"
            }
        }
    }

    private fun finishCancelled() {
        finishWithError(CreateCredentialCancellationException("用户取消了凭据创建"))
    }

    private fun finishWithError(exception: CreateCredentialException) {
        val replyIntent = Intent()
        PendingIntentHandler.setCreateCredentialException(replyIntent, exception)
        setResult(Activity.RESULT_OK, replyIntent)
        finish()
    }

    private fun triggerQuietBackgroundSync(appContext: Context, record: DatabaseRecord) {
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

    private companion object {
        val backgroundSyncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}

@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
@Composable
private fun PasskeyConfirmPane(
    providerRequest: ProviderCreateCredentialRequest,
    createRequest: CreatePublicKeyCredentialRequest,
    snapshot: VaultSnapshot,
    busy: Boolean,
    error: String?,
    onConfirm: (targetEntryId: String?, resolvedOrigin: ResolvedPasskeyOrigin, parsed: ParsedPasskeyCreateRequest) -> Unit,
    onCancel: () -> Unit
) {
    val peekOrigin = remember { PasskeyOriginHelper.peekWebOrigin(providerRequest.callingAppInfo) }
    val parsed = remember(createRequest.requestJson, peekOrigin) {
        runCatching { PasskeyJsonParser.parseCreateRequest(createRequest.requestJson, peekOrigin) }.getOrNull()
    }
    var resolvedOrigin by remember { mutableStateOf<ResolvedPasskeyOrigin?>(null) }

    LaunchedEffect(parsed?.rpId) {
        if (parsed != null) {
            resolvedOrigin = withContext(Dispatchers.IO) {
                PasskeyOriginHelper.resolveAndVerify(providerRequest.callingAppInfo, parsed.rpId)
            }
        }
    }

    val existingMatch: EntryItem? = remember(snapshot, parsed) {
        if (parsed == null) return@remember null
        snapshot.entries.firstOrNull { entry ->
            entry.passkey == null &&
                (DomainMatcher.matchesWebDomain(entry.url, parsed.rpId) ||
                    entry.title.equals(parsed.rpName, ignoreCase = true)) &&
                (parsed.userName.isBlank() || entry.username.equals(parsed.userName, ignoreCase = true))
        }
    }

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
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconCircleButton(icon = Icons.Rounded.Close, contentDescription = "取消", onClick = onCancel)
            Spacer(Modifier.weight(1f))
            Text(text = "创建通行密钥", style = MaterialTheme.typography.titleMedium)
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
                Icon(Icons.Rounded.Key, null, tint = Color.White, modifier = Modifier.size(26.dp))
                Spacer(Modifier.height(10.dp))
                Text(
                    text = parsed?.rpName?.ifBlank { parsed.rpId } ?: "通行密钥",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = parsed?.userName?.ifBlank { parsed.userDisplayName } ?: "新建通行密钥",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.85f)
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        MijianCard(contentPadding = 18.dp) {
            if (parsed == null) {
                Text(
                    text = "无法解析此通行密钥创建请求。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            } else {
                InfoLine("站点标识 (RP ID)", parsed.rpId)
                Spacer(Modifier.height(10.dp))
                InfoLine("账号", parsed.userName.ifBlank { parsed.userDisplayName })
                Spacer(Modifier.height(10.dp))
                InfoLine("算法", "ES256 (ECDSA P-256) · KeePassXC / KP2A 兼容")
                Spacer(Modifier.height(12.dp))

                val originInfo = resolvedOrigin
                val trusted = originInfo?.trustLevel == OriginTrustLevel.VERIFIED_WEB_BROWSER ||
                    originInfo?.trustLevel == OriginTrustLevel.VERIFIED_APP_DAL
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (trusted) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.1f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                        )
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (trusted) Icons.Rounded.VerifiedUser else Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = if (trusted) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = originInfo?.statusText ?: "正在校验调用方来源…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (error != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = error,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Spacer(Modifier.height(18.dp))
                val readyOrigin = resolvedOrigin
                if (existingMatch != null) {
                    GradientButton(
                        text = if (busy) "正在创建…" else "关联到「${existingMatch.title}」",
                        icon = if (busy) null else Icons.Rounded.Key,
                        enabled = !busy && readyOrigin != null,
                        onClick = { onConfirm(existingMatch.id, readyOrigin!!, parsed) }
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { onConfirm(null, readyOrigin!!, parsed) },
                        enabled = !busy && readyOrigin != null,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text("创建为新条目")
                    }
                } else {
                    GradientButton(
                        text = if (busy) "正在创建…" else "创建并保存到密码库",
                        icon = if (busy) null else Icons.Rounded.Key,
                        enabled = !busy && readyOrigin != null,
                        onClick = { onConfirm(null, readyOrigin!!, parsed) }
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun PasswordCreateConfirmPane(
    callingAppPackage: String,
    username: String,
    busy: Boolean,
    error: String?,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush())
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconCircleButton(icon = Icons.Rounded.Close, contentDescription = "取消", onClick = onCancel)
            Spacer(Modifier.weight(1f))
            Text(text = "保存密码到密鉴", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.size(40.dp))
        }
        Spacer(Modifier.height(20.dp))
        MijianCard(contentPadding = 18.dp) {
            InfoLine("来源应用", callingAppPackage)
            Spacer(Modifier.height(10.dp))
            InfoLine("账号", username)
            if (error != null) {
                Spacer(Modifier.height(10.dp))
                Text(text = error, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(18.dp))
            GradientButton(
                text = if (busy) "正在保存…" else "保存到密码库",
                enabled = !busy,
                onClick = onConfirm
            )
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(3.dp))
        Text(text = value, style = MaterialTheme.typography.bodyMedium)
    }
}
