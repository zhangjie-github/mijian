package com.mijian.keepass.passkey

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import androidx.annotation.RequiresApi
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.CreateCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialUnknownException
import androidx.credentials.exceptions.NoCredentialException
import androidx.credentials.provider.AuthenticationAction
import androidx.credentials.provider.BeginCreateCredentialRequest
import androidx.credentials.provider.BeginCreateCredentialResponse
import androidx.credentials.provider.BeginCreatePasswordCredentialRequest
import androidx.credentials.provider.BeginCreatePublicKeyCredentialRequest
import androidx.credentials.provider.BeginGetCredentialRequest
import androidx.credentials.provider.BeginGetCredentialResponse
import androidx.credentials.provider.BeginGetPasswordOption
import androidx.credentials.provider.BeginGetPublicKeyCredentialOption
import androidx.credentials.provider.CreateEntry
import androidx.credentials.provider.CredentialEntry
import androidx.credentials.provider.CredentialProviderService
import androidx.credentials.provider.PasswordCredentialEntry
import androidx.credentials.provider.ProviderClearCredentialStateRequest
import androidx.credentials.provider.PublicKeyCredentialEntry
import com.mijian.keepass.R
import com.mijian.keepass.autofill.AutofillMatcher
import com.mijian.keepass.core.vault.DomainMatcher
import com.mijian.keepass.core.vault.VaultSnapshot
import com.mijian.keepass.platform.android.AndroidVaultSession
import com.mijian.keepass.platform.android.DatabaseStore

/**
 * Android 14+ Credential Manager 凭据提供服务。
 *
 * 同时支持：
 * - **Passkey（通行密钥）**的创建与登录（与 KeePassXC / KP2A 1.16+ `KPEX_PASSKEY_*` 字段完全兼容）
 * - **密码凭据**的创建与登录
 * - 密码库已锁定时通过 `AuthenticationAction` 弹出解锁流程，解锁后直接呈现可用凭据
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
class MijianCredentialProviderService : CredentialProviderService() {

    override fun onBeginCreateCredentialRequest(
        request: BeginCreateCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginCreateCredentialResponse, CreateCredentialException>
    ) {
        val vault = DatabaseStore(this).currentVault()
        if (vault == null) {
            callback.onError(CreateCredentialUnknownException("请先在密鉴中设置密码库"))
            return
        }

        val supported = request is BeginCreatePublicKeyCredentialRequest ||
            request is BeginCreatePasswordCredentialRequest
        if (!supported) {
            callback.onError(CreateCredentialUnknownException("不支持的凭据类型"))
            return
        }

        val intent = Intent(this, PasskeyCreateActivity::class.java).apply {
            action = ACTION_CREATE_CREDENTIAL
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            requestCode(),
            intent,
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val subtitle = if (request is BeginCreatePublicKeyCredentialRequest) {
            "保存通行密钥到「${vault.name}」"
        } else {
            "保存密码到「${vault.name}」"
        }
        val createEntry = CreateEntry.Builder(
            accountName = vault.name,
            pendingIntent = pendingIntent
        )
            .setDescription(subtitle)
            .build()

        callback.onResult(
            BeginCreateCredentialResponse.Builder()
                .setCreateEntries(listOf(createEntry))
                .build()
        )
    }

    override fun onBeginGetCredentialRequest(
        request: BeginGetCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginGetCredentialResponse, GetCredentialException>
    ) {
        val vault = DatabaseStore(this).currentVault()
        if (vault == null) {
            callback.onError(NoCredentialException("尚未设置密码库"))
            return
        }

        val snapshot = AndroidVaultSession.snapshotOrNullBlocking()
        if (snapshot == null) {
            // 密码库尚未解锁：返回 AuthenticationAction，用户点击后解锁并加载匹配的通行密钥/密码
            val unlockIntent = Intent(this, PasskeyGetActivity::class.java).apply {
                action = ACTION_UNLOCK_AND_LIST
            }
            val unlockPi = PendingIntent.getActivity(
                this,
                requestCode(),
                unlockIntent,
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val action = AuthenticationAction(
                title = "解锁密鉴「${vault.name}」",
                pendingIntent = unlockPi
            )
            callback.onResult(
                BeginGetCredentialResponse.Builder()
                    .setAuthenticationActions(listOf(action))
                    .build()
            )
            return
        }

        try {
            val response = buildUnlockedGetResponse(this, request, snapshot)
            if (response.credentialEntries.isEmpty() && response.authenticationActions.isEmpty()) {
                callback.onError(NoCredentialException("密鉴中没有匹配的凭据"))
            } else {
                callback.onResult(response)
            }
        } catch (error: Exception) {
            callback.onError(GetCredentialUnknownException(error.message ?: "读取凭据失败"))
        }
    }

    override fun onClearCredentialStateRequest(
        request: ProviderClearCredentialStateRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<Void?, ClearCredentialException>
    ) {
        callback.onResult(null)
    }

    companion object {
        const val ACTION_CREATE_CREDENTIAL = "com.mijian.keepass.passkey.CREATE"
        const val ACTION_UNLOCK_AND_LIST = "com.mijian.keepass.passkey.UNLOCK_AND_LIST"
        const val ACTION_GET_PASSKEY = "com.mijian.keepass.passkey.GET_PASSKEY"
        const val ACTION_GET_PASSWORD = "com.mijian.keepass.passkey.GET_PASSWORD"
        const val EXTRA_ENTRY_ID = "com.mijian.keepass.passkey.EXTRA_ENTRY_ID"

        fun buildUnlockedGetResponse(
            context: Context,
            request: BeginGetCredentialRequest,
            snapshot: VaultSnapshot
        ): BeginGetCredentialResponse {
            val entries = mutableListOf<CredentialEntry>()
            val callingAppInfo = request.callingAppInfo
            val webOrigin = callingAppInfo?.let { PasskeyOriginHelper.peekWebOrigin(it) }
            val webHost = DomainMatcher.extractHost(webOrigin)
            val packageName = callingAppInfo?.packageName
            val appIcon = Icon.createWithResource(context, R.mipmap.ic_launcher)

            request.beginGetCredentialOptions.forEach { option ->
                when (option) {
                    is BeginGetPublicKeyCredentialOption -> {
                        val parsed = runCatching {
                            PasskeyJsonParser.parseGetRequest(option.requestJson, webOrigin)
                        }.getOrNull() ?: return@forEach
                        val matches = PasskeyJsonParser.findMatchingPasskeys(
                            snapshot = snapshot,
                            rpId = parsed.rpId,
                            allowCredentialIds = parsed.allowCredentialIds
                        )
                        matches.forEach { entry ->
                            val pk = entry.passkey ?: return@forEach
                            val intent = Intent(context, PasskeyGetActivity::class.java).apply {
                                action = ACTION_GET_PASSKEY
                                putExtra(EXTRA_ENTRY_ID, entry.id)
                            }
                            val pi = PendingIntent.getActivity(
                                context,
                                (entry.id.hashCode() and 0x7FFF_FFFF),
                                intent,
                                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                            )
                            val username = pk.username.ifBlank { entry.username.ifBlank { entry.title } }
                            val displayName = entry.title.ifBlank { pk.relyingParty }
                            entries += PublicKeyCredentialEntry.Builder(
                                context = context,
                                username = username,
                                pendingIntent = pi,
                                beginGetPublicKeyCredentialOption = option
                            )
                                .setDisplayName(displayName)
                                .setIcon(appIcon)
                                .build()
                        }
                    }

                    is BeginGetPasswordOption -> {
                        val matched = AutofillMatcher.findMatches(snapshot, packageName, webHost)
                            .filter { entry ->
                                entry.username.isNotBlank() &&
                                    (option.allowedUserIds.isEmpty() || entry.username in option.allowedUserIds)
                            }
                        matched.take(8).forEach { entry ->
                            val intent = Intent(context, PasskeyGetActivity::class.java).apply {
                                action = ACTION_GET_PASSWORD
                                putExtra(EXTRA_ENTRY_ID, entry.id)
                            }
                            val pi = PendingIntent.getActivity(
                                context,
                                ((entry.id.hashCode() xor 0x5A5A) and 0x7FFF_FFFF),
                                intent,
                                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                            )
                            entries += PasswordCredentialEntry.Builder(
                                context = context,
                                username = entry.username,
                                pendingIntent = pi,
                                beginGetPasswordOption = option
                            )
                                .setDisplayName(entry.title.ifBlank { entry.username })
                                .setIcon(appIcon)
                                .build()
                        }
                    }
                }
            }

            return BeginGetCredentialResponse.Builder()
                .setCredentialEntries(entries)
                .build()
        }

        private fun requestCode(): Int =
            (System.nanoTime() and 0x7FFF_FFFFL).toInt()
    }
}
