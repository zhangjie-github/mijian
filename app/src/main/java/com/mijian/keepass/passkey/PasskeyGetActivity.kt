package com.mijian.keepass.passkey

import android.app.Activity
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.credentials.GetCredentialResponse
import androidx.credentials.GetPasswordOption
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PasswordCredential
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialUnknownException
import androidx.credentials.exceptions.NoCredentialException
import androidx.credentials.provider.BeginGetCredentialRequest
import androidx.credentials.provider.PendingIntentHandler
import androidx.credentials.provider.ProviderGetCredentialRequest
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.mijian.keepass.core.passkey.PasskeyAssertParams
import com.mijian.keepass.core.passkey.PasskeyCrypto
import com.mijian.keepass.core.vault.VaultSnapshot
import com.mijian.keepass.platform.android.AndroidVaultSession
import com.mijian.keepass.platform.android.AppPreferences
import com.mijian.keepass.platform.android.DatabaseRecord
import com.mijian.keepass.platform.android.DatabaseStore
import com.mijian.keepass.platform.android.applyScreenSecurity
import com.mijian.keepass.ui.components.GradientButton
import com.mijian.keepass.ui.components.IconCircleButton
import com.mijian.keepass.ui.components.MijianCard
import com.mijian.keepass.ui.screens.UnlockContent
import com.mijian.keepass.ui.theme.BrandGradientBlue
import com.mijian.keepass.ui.theme.MijianTheme
import com.mijian.keepass.ui.theme.backgroundBrush
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Android 14+ Credential Manager 登录响应界面：
 * 1) 响应 `AuthenticationAction`：解锁密码库并返回 `BeginGetCredentialResponse` 给系统选择器；
 * 2) 响应已选中的 `PublicKeyCredentialEntry` / `PasswordCredentialEntry`：校验来源、签名并返回 `GetCredentialResponse`。
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
class PasskeyGetActivity : FragmentActivity() {

    private var unlocking by mutableStateOf(false)
    private var unlockError by mutableStateOf<String?>(null)
    private var signing by mutableStateOf(false)
    private var signError by mutableStateOf<String?>(null)
    private var snapshot by mutableStateOf<VaultSnapshot?>(null)

    private var beginGetRequest: BeginGetCredentialRequest? = null
    private var providerGetRequest: ProviderGetCredentialRequest? = null
    private var selectedEntryId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyScreenSecurity(AppPreferences(this).blockScreenshots)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            finishGetError(GetCredentialUnknownException("需要 Android 14 及以上系统"))
            return
        }

        beginGetRequest = PendingIntentHandler.retrieveBeginGetCredentialRequest(intent)
        providerGetRequest = PendingIntentHandler.retrieveProviderGetCredentialRequest(intent)
        selectedEntryId = intent.getStringExtra(MijianCredentialProviderService.EXTRA_ENTRY_ID)

        if (beginGetRequest == null && providerGetRequest == null) {
            finishGetError(GetCredentialUnknownException("无效的凭据获取请求"))
            return
        }

        val record = DatabaseStore(this).currentVault()
        if (record == null) {
            finishAppropriateError(NoCredentialException("尚未设置密码库"))
            return
        }

        if (AndroidVaultSession.isUnlocked) {
            lifecycleScope.launch {
                val loaded = runCatching { AndroidVaultSession.snapshot() }.getOrNull()
                if (loaded != null) {
                    if (beginGetRequest != null && providerGetRequest == null) {
                        completeBeginGet(loaded)
                        return@launch
                    }
                    snapshot = loaded
                }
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
                    val getReq = providerGetRequest
                    if (getReq == null) {
                        // 解锁后立即回传 BeginGetCredentialResponse
                        LaunchedEffect(activeSnapshot) { completeBeginGet(activeSnapshot) }
                        Box(
                            modifier = Modifier.fillMaxSize().background(backgroundBrush()),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    } else {
                        val action = intent.action
                        if (action == MijianCredentialProviderService.ACTION_GET_PASSWORD ||
                            getReq.credentialOptions.any { it is GetPasswordOption } &&
                            action != MijianCredentialProviderService.ACTION_GET_PASSKEY
                        ) {
                            LaunchedEffect(activeSnapshot, selectedEntryId) {
                                completePasswordGet(activeSnapshot)
                            }
                            Box(
                                modifier = Modifier.fillMaxSize().background(backgroundBrush()),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        } else {
                            PasskeySignConfirmPane(
                                providerGetRequest = getReq,
                                snapshot = activeSnapshot,
                                entryId = selectedEntryId,
                                signing = signing,
                                error = signError,
                                onConfirm = { targetEntryId, resolvedOrigin, parsed ->
                                    val pkOption = getReq.credentialOptions
                                        .filterIsInstance<GetPublicKeyCredentialOption>()
                                        .firstOrNull()
                                    completePasskeySign(
                                        entryId = targetEntryId,
                                        parsed = parsed,
                                        resolvedOrigin = resolvedOrigin,
                                        clientDataHash = pkOption?.clientDataHash
                                    )
                                },
                                onCancel = { finishCancelled() }
                            )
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
            result.onSuccess { loaded ->
                if (beginGetRequest != null && providerGetRequest == null) {
                    completeBeginGet(loaded)
                } else {
                    snapshot = loaded
                }
            }.onFailure {
                unlockError = "无法解锁：密码或密钥文件不正确"
            }
        }
    }

    private fun completeBeginGet(loadedSnapshot: VaultSnapshot) {
        val req = beginGetRequest ?: return
        val response = MijianCredentialProviderService.buildUnlockedGetResponse(
            context = this,
            request = req,
            snapshot = loadedSnapshot
        )
        val replyIntent = Intent()
        if (response.credentialEntries.isEmpty()) {
            PendingIntentHandler.setGetCredentialException(
                replyIntent,
                NoCredentialException("密鉴中没有匹配此应用的通行密钥或密码")
            )
        } else {
            PendingIntentHandler.setBeginGetCredentialResponse(replyIntent, response)
        }
        setResult(Activity.RESULT_OK, replyIntent)
        finish()
    }

    private fun completePasswordGet(loadedSnapshot: VaultSnapshot) {
        val id = selectedEntryId ?: run {
            finishGetError(NoCredentialException("未指定条目"))
            return
        }
        val entry = loadedSnapshot.entryById(id) ?: run {
            finishGetError(NoCredentialException("条目不存在"))
            return
        }
        lifecycleScope.launch {
            val passwordChars = withContext(Dispatchers.IO) {
                runCatching { AndroidVaultSession.readPassword(entry.id) }.getOrNull()
            }
            val passwordStr = passwordChars?.let {
                val value = String(it)
                it.fill('\u0000')
                value
            }
            if (passwordStr.isNullOrEmpty()) {
                finishGetError(NoCredentialException("该条目没有可用密码"))
                return@launch
            }
            val replyIntent = Intent()
            PendingIntentHandler.setGetCredentialResponse(
                replyIntent,
                GetCredentialResponse(PasswordCredential(entry.username, passwordStr))
            )
            setResult(Activity.RESULT_OK, replyIntent)
            finish()
        }
    }

    private fun completePasskeySign(
        entryId: String,
        parsed: ParsedPasskeyGetRequest,
        resolvedOrigin: ResolvedPasskeyOrigin,
        clientDataHash: ByteArray?
    ) {
        if (signing) return
        signing = true
        signError = null
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val record = AndroidVaultSession.readPasskey(entryId)
                        ?: throw IllegalStateException("未找到该条目的通行密钥私钥")
                    record.use { rec ->
                        PasskeyCrypto.signAssertion(
                            record = rec,
                            params = PasskeyAssertParams(
                                rpId = parsed.rpId,
                                challengeBase64Url = parsed.challengeBase64Url,
                                origin = resolvedOrigin.origin,
                                androidPackageName = resolvedOrigin.callingPackage,
                                clientDataHash = clientDataHash,
                                userVerified = true
                            )
                        )
                    }
                }
            }
            signing = false
            result.onSuccess { asserted ->
                val replyIntent = Intent()
                PendingIntentHandler.setGetCredentialResponse(
                    replyIntent,
                    GetCredentialResponse(PublicKeyCredential(asserted.authenticationResponseJson))
                )
                setResult(Activity.RESULT_OK, replyIntent)
                finish()
            }.onFailure { err ->
                signError = "签名失败：${err.message ?: "无法使用通行密钥"}"
            }
        }
    }

    private fun finishCancelled() {
        finishAppropriateError(GetCredentialCancellationException("用户取消了登录"))
    }

    private fun finishAppropriateError(exception: GetCredentialException) {
        finishGetError(exception)
    }

    private fun finishGetError(exception: GetCredentialException) {
        val replyIntent = Intent()
        PendingIntentHandler.setGetCredentialException(replyIntent, exception)
        setResult(Activity.RESULT_OK, replyIntent)
        finish()
    }
}

@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
@Composable
private fun PasskeySignConfirmPane(
    providerGetRequest: ProviderGetCredentialRequest,
    snapshot: VaultSnapshot,
    entryId: String?,
    signing: Boolean,
    error: String?,
    onConfirm: (entryId: String, resolvedOrigin: ResolvedPasskeyOrigin, parsed: ParsedPasskeyGetRequest) -> Unit,
    onCancel: () -> Unit
) {
    val pkOption = remember(providerGetRequest) {
        providerGetRequest.credentialOptions
            .filterIsInstance<GetPublicKeyCredentialOption>()
            .firstOrNull()
    }
    val peekOrigin = remember { PasskeyOriginHelper.peekWebOrigin(providerGetRequest.callingAppInfo) }
    val parsed = remember(pkOption?.requestJson, peekOrigin) {
        pkOption?.let {
            runCatching { PasskeyJsonParser.parseGetRequest(it.requestJson, peekOrigin) }.getOrNull()
        }
    }
    val targetEntry = remember(snapshot, entryId, parsed) {
        entryId?.let { snapshot.entryById(it) }
            ?: parsed?.let {
                PasskeyJsonParser.findMatchingPasskeys(snapshot, it.rpId, it.allowCredentialIds).firstOrNull()
            }
    }
    var resolvedOrigin by remember { mutableStateOf<ResolvedPasskeyOrigin?>(null) }

    LaunchedEffect(parsed?.rpId) {
        if (parsed != null) {
            resolvedOrigin = withContext(Dispatchers.IO) {
                PasskeyOriginHelper.resolveAndVerify(providerGetRequest.callingAppInfo, parsed.rpId)
            }
        }
    }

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
            Text(text = "使用通行密钥登录", style = MaterialTheme.typography.titleMedium)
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
                    text = targetEntry?.title?.ifBlank { parsed?.rpId ?: "通行密钥" } ?: "通行密钥",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = targetEntry?.passkey?.username?.ifBlank { targetEntry.username } ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.85f)
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        MijianCard(contentPadding = 18.dp) {
            if (parsed == null || targetEntry == null) {
                Text(
                    text = "未找到匹配的通行密钥。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            } else {
                Text(
                    text = "站点：${parsed.rpId}",
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "账号：${targetEntry.passkey?.username?.ifBlank { targetEntry.username }.orEmpty()}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
                GradientButton(
                    text = if (signing) "正在签名验证…" else "确认使用通行密钥登录",
                    icon = if (signing) null else Icons.Rounded.Key,
                    enabled = !signing && readyOrigin != null,
                    onClick = { onConfirm(targetEntry.id, readyOrigin!!, parsed) }
                )
            }
        }
    }
}
