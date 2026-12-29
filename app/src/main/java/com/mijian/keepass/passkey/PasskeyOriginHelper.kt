package com.mijian.keepass.passkey

import android.content.pm.SigningInfo
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.credentials.provider.CallingAppInfo
import com.mijian.keepass.core.passkey.PasskeyCrypto
import com.mijian.keepass.core.vault.DomainMatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.util.concurrent.TimeUnit

enum class OriginTrustLevel {
    VERIFIED_WEB_BROWSER,
    VERIFIED_APP_DAL,
    UNVERIFIED_APP_OFFLINE,
    UNVERIFIED_UNLISTED_BROWSER
}

data class ResolvedPasskeyOrigin(
    val origin: String,
    val callingPackage: String,
    val trustLevel: OriginTrustLevel,
    val statusText: String
)

/**
 * 负责解析调用方 Origin（特权浏览器 Web Origin 或原生 App `android:apk-key-hash:`），
 * 并对原生应用执行 Digital Asset Links (`/.well-known/assetlinks.json`) 校验。
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
object PasskeyOriginHelper {

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    /**
     * 常见主流 Android 浏览器正式版签名指纹白名单（用于 CallingAppInfo.getOrigin 校验）。
     */
    private val PRIVILEGED_BROWSERS_ALLOWLIST = """
        {
          "apps": [
            {
              "type": "android",
              "info": {
                "package_name": "com.android.chrome",
                "signatures": [
                  {"build": "release", "cert_fingerprint_sha256": "F0:FD:6C:5B:41:0F:25:CB:25:C3:B5:33:46:C8:97:2F:AE:30:F8:EE:74:11:DF:91:04:80:AD:6B:2D:60:DB:83"},
                  {"build": "userdebug", "cert_fingerprint_sha256": "19:75:B2:F1:71:77:BC:89:A5:DF:F3:1F:9E:64:A6:CA:E2:81:A5:3D:C1:D1:D5:9B:1D:14:7F:E1:C8:2A:FA:00"}
                ]
              }
            },
            {
              "type": "android",
              "info": {
                "package_name": "com.chrome.beta",
                "signatures": [
                  {"build": "release", "cert_fingerprint_sha256": "DA:63:3D:34:2D:C9:3E:37:5A:F0:68:14:98:C5:90:85:AC:47:85:61:4B:F4:B0:E2:0B:9B:AF:1B:44:7F:D2:41"}
                ]
              }
            },
            {
              "type": "android",
              "info": {
                "package_name": "com.chrome.dev",
                "signatures": [
                  {"build": "release", "cert_fingerprint_sha256": "3D:7A:12:23:01:9A:A3:9D:9E:A0:E3:43:6A:B7:C0:89:6B:FB:4F:B6:79:F4:DE:5F:E7:C2:3F:32:6C:8F:99:4A"}
                ]
              }
            },
            {
              "type": "android",
              "info": {
                "package_name": "com.chrome.canary",
                "signatures": [
                  {"build": "release", "cert_fingerprint_sha256": "20:06:1F:04:5E:73:7C:67:37:5C:17:79:4C:F0:52:69:0E:79:8B:6E:E6:27:8E:57:08:7C:EC:87:9B:76:15:3C"}
                ]
              }
            },
            {
              "type": "android",
              "info": {
                "package_name": "com.microsoft.emmx",
                "signatures": [
                  {"build": "release", "cert_fingerprint_sha256": "BF:22:7F:09:B8:E3:39:F4:F8:24:6D:9D:12:8A:86:A2:27:A3:29:B8:A6:2D:71:D0:F5:41:89:8E:F1:5E:08:43"}
                ]
              }
            },
            {
              "type": "android",
              "info": {
                "package_name": "com.brave.browser",
                "signatures": [
                  {"build": "release", "cert_fingerprint_sha256": "9C:2D:B7:05:13:51:5F:DB:BF:BC:58:5B:3E:DE:3D:71:23:21:0B:95:42:0E:AA:0C:77:B2:FA:18:C2:2C:76:90"}
                ]
              }
            },
            {
              "type": "android",
              "info": {
                "package_name": "org.mozilla.firefox",
                "signatures": [
                  {"build": "release", "cert_fingerprint_sha256": "A7:8B:62:A5:16:5B:44:94:B2:FE:AD:9E:76:A2:80:D2:2D:93:7F:EE:62:51:AE:CE:59:94:46:B2:EA:31:9B:04"}
                ]
              }
            },
            {
              "type": "android",
              "info": {
                "package_name": "org.mozilla.firefox_beta",
                "signatures": [
                  {"build": "release", "cert_fingerprint_sha256": "A7:8B:62:A5:16:5B:44:94:B2:FE:AD:9E:76:A2:80:D2:2D:93:7F:EE:62:51:AE:CE:59:94:46:B2:EA:31:9B:04"}
                ]
              }
            },
            {
              "type": "android",
              "info": {
                "package_name": "com.sec.android.app.sbrowser",
                "signatures": [
                  {"build": "release", "cert_fingerprint_sha256": "34:DF:0E:7A:9F:1C:F1:89:2E:45:C0:56:B4:97:3C:D8:1C:CF:14:8A:40:50:D1:1A:EA:4A:C5:A6:5F:90:0A:42"}
                ]
              }
            },
            {
              "type": "android",
              "info": {
                "package_name": "com.vivaldi.browser",
                "signatures": [
                  {"build": "release", "cert_fingerprint_sha256": "B8:8F:D0:F5:41:4F:1E:9A:2D:65:48:6B:16:0C:E3:43:39:89:66:C3:4D:9C:1B:63:86:9F:46:13:8F:F4:D0:CE"}
                ]
              }
            },
            {
              "type": "android",
              "info": {
                "package_name": "com.duckduckgo.mobile.android",
                "signatures": [
                  {"build": "release", "cert_fingerprint_sha256": "BB:7B:B3:1C:57:3C:46:A1:DA:7F:C5:C5:28:A6:AD:F4:32:10:D4:1B:27:25:F9:C4:1C:29:F4:7E:B2:46:A9:F5"}
                ]
              }
            }
          ]
        }
    """.trimIndent()

    /**
     * 快速提取浏览器 Origin（若有），不执行网络请求，适合 `CredentialProviderService` 中调用。
     */
    fun peekWebOrigin(callingAppInfo: CallingAppInfo): String? {
        if (!callingAppInfo.isOriginPopulated()) return null
        val verified = runCatching { callingAppInfo.getOrigin(PRIVILEGED_BROWSERS_ALLOWLIST) }.getOrNull()
        if (!verified.isNullOrBlank()) return verified
        return runCatching {
            val dynamicAllowlist = buildDynamicAllowlist(callingAppInfo) ?: return null
            callingAppInfo.getOrigin(dynamicAllowlist)
        }.getOrNull()
    }

    /**
     * 完整解析并验证调用方 Origin（可在 IO 线程执行 Digital Asset Links 网络校验）。
     */
    fun resolveAndVerify(callingAppInfo: CallingAppInfo, rpId: String): ResolvedPasskeyOrigin {
        val pkg = callingAppInfo.packageName
        if (callingAppInfo.isOriginPopulated()) {
            val verifiedOrigin = runCatching {
                callingAppInfo.getOrigin(PRIVILEGED_BROWSERS_ALLOWLIST)
            }.getOrNull()
            if (!verifiedOrigin.isNullOrBlank()) {
                val hostMatches = DomainMatcher.matchesWebDomain(verifiedOrigin, rpId)
                return ResolvedPasskeyOrigin(
                    origin = verifiedOrigin,
                    callingPackage = pkg,
                    trustLevel = if (hostMatches) OriginTrustLevel.VERIFIED_WEB_BROWSER
                    else OriginTrustLevel.UNVERIFIED_UNLISTED_BROWSER,
                    statusText = if (hostMatches) "已验证浏览器来源：$verifiedOrigin"
                    else "浏览器来源（$verifiedOrigin）与站点 $rpId 不一致，请谨慎确认"
                )
            }

            val unlistedOrigin = runCatching {
                val allowlist = buildDynamicAllowlist(callingAppInfo) ?: return@runCatching null
                callingAppInfo.getOrigin(allowlist)
            }.getOrNull() ?: "https://$rpId"

            return ResolvedPasskeyOrigin(
                origin = unlistedOrigin,
                callingPackage = pkg,
                trustLevel = OriginTrustLevel.UNVERIFIED_UNLISTED_BROWSER,
                statusText = "浏览器（$pkg）不在内置白名单中，请确认你信任此浏览器"
            )
        }

        val certBytes = extractFirstSigningCert(callingAppInfo.signingInfo)
        val apkOrigin = if (certBytes != null) {
            PasskeyCrypto.androidApkKeyHashOrigin(certBytes)
        } else {
            "android:apk-key-hash:unknown"
        }
        val colonFingerprint = certBytes?.let { formatColonSha256(PasskeyCrypto.sha256(it)) }

        val dalVerified = if (colonFingerprint != null && rpId.isNotBlank()) {
            verifyDigitalAssetLinks(rpId, pkg, colonFingerprint)
        } else {
            false
        }

        return if (dalVerified) {
            ResolvedPasskeyOrigin(
                origin = apkOrigin,
                callingPackage = pkg,
                trustLevel = OriginTrustLevel.VERIFIED_APP_DAL,
                statusText = "已通过 Digital Asset Links 应用签名校验（$pkg）"
            )
        } else {
            ResolvedPasskeyOrigin(
                origin = apkOrigin,
                callingPackage = pkg,
                trustLevel = OriginTrustLevel.UNVERIFIED_APP_OFFLINE,
                statusText = "未能在线验证 $rpId 与应用（$pkg）的 Digital Asset Links 关联，请确认来源可信"
            )
        }
    }

    private fun verifyDigitalAssetLinks(
        rpId: String,
        packageName: String,
        expectedColonFingerprint: String
    ): Boolean {
        return runCatching {
            val url = "https://${rpId.trim()}/.well-known/assetlinks.json"
            val request = Request.Builder().url(url).get().build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return false
                val body = response.body?.string() ?: return false
                val statements = JSONArray(body)
                for (i in 0 until statements.length()) {
                    val stmt = statements.optJSONObject(i) ?: continue
                    val relations = stmt.optJSONArray("relation") ?: continue
                    var allowsLogin = false
                    for (r in 0 until relations.length()) {
                        val rel = relations.optString(r)
                        if (rel == "delegate_permission/common.get_login_creds" ||
                            rel == "delegate_permission/common.handle_all_urls"
                        ) {
                            allowsLogin = true
                            break
                        }
                    }
                    if (!allowsLogin) continue
                    val target = stmt.optJSONObject("target") ?: continue
                    if (target.optString("namespace") != "android_app") continue
                    if (target.optString("package_name") != packageName) continue
                    val fps = target.optJSONArray("sha256_cert_fingerprints") ?: continue
                    for (f in 0 until fps.length()) {
                        if (fps.optString(f).equals(expectedColonFingerprint, ignoreCase = true)) {
                            return true
                        }
                    }
                }
                false
            }
        }.getOrDefault(false)
    }

    private fun buildDynamicAllowlist(callingAppInfo: CallingAppInfo): String? {
        val certBytes = extractFirstSigningCert(callingAppInfo.signingInfo) ?: return null
        val fp = formatColonSha256(PasskeyCrypto.sha256(certBytes))
        return """
            {
              "apps": [
                {
                  "type": "android",
                  "info": {
                    "package_name": "${callingAppInfo.packageName}",
                    "signatures": [
                      {"build": "release", "cert_fingerprint_sha256": "$fp"},
                      {"build": "userdebug", "cert_fingerprint_sha256": "$fp"}
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
    }

    private fun extractFirstSigningCert(signingInfo: SigningInfo): ByteArray? {
        val signatures = if (signingInfo.hasMultipleSigners()) {
            signingInfo.apkContentsSigners
        } else {
            signingInfo.signingCertificateHistory
        }
        return signatures?.firstOrNull()?.toByteArray()
    }

    private fun formatColonSha256(digest: ByteArray): String =
        digest.joinToString(":") { "%02X".format(it) }
}
