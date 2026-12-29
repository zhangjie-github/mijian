package com.mijian.keepass.passkey

import com.mijian.keepass.core.passkey.PasskeyCrypto
import com.mijian.keepass.core.vault.DomainMatcher
import com.mijian.keepass.core.vault.EntryItem
import com.mijian.keepass.core.vault.VaultSnapshot
import org.json.JSONObject

data class ParsedPasskeyCreateRequest(
    val rpId: String,
    val rpName: String,
    val userIdBase64Url: String,
    val userName: String,
    val userDisplayName: String,
    val challengeBase64Url: String,
    val supportsEs256: Boolean,
    val excludeCredentialIds: Set<String>
)

data class ParsedPasskeyGetRequest(
    val rpId: String,
    val challengeBase64Url: String,
    val allowCredentialIds: Set<String>
)

object PasskeyJsonParser {

    fun parseCreateRequest(requestJson: String, fallbackOrigin: String? = null): ParsedPasskeyCreateRequest {
        val root = JSONObject(requestJson)
        val rp = root.optJSONObject("rp") ?: JSONObject()
        val rpId = rp.optString("id").trim()
            .ifBlank { DomainMatcher.extractHost(fallbackOrigin).orEmpty() }
        val rpName = rp.optString("name").trim().ifBlank { rpId }

        val user = root.optJSONObject("user") ?: JSONObject()
        val userId = user.optString("id").trim()
        val userName = user.optString("name").trim()
        val userDisplayName = user.optString("displayName").trim().ifBlank { userName }

        val challenge = root.optString("challenge").trim()

        val pubKeyCredParams = root.optJSONArray("pubKeyCredParams")
        var supportsEs256 = true
        if (pubKeyCredParams != null && pubKeyCredParams.length() > 0) {
            supportsEs256 = false
            for (i in 0 until pubKeyCredParams.length()) {
                val item = pubKeyCredParams.optJSONObject(i) ?: continue
                if (item.optInt("alg", 0) == PasskeyCrypto.COSE_ALG_ES256) {
                    supportsEs256 = true
                    break
                }
            }
        }

        val excludeIds = HashSet<String>()
        val excludeArray = root.optJSONArray("excludeCredentials")
        if (excludeArray != null) {
            for (i in 0 until excludeArray.length()) {
                val id = excludeArray.optJSONObject(i)?.optString("id")?.trim()
                if (!id.isNullOrEmpty()) excludeIds += id
            }
        }

        return ParsedPasskeyCreateRequest(
            rpId = rpId,
            rpName = rpName,
            userIdBase64Url = userId,
            userName = userName,
            userDisplayName = userDisplayName,
            challengeBase64Url = challenge,
            supportsEs256 = supportsEs256,
            excludeCredentialIds = excludeIds
        )
    }

    fun parseGetRequest(requestJson: String, fallbackOrigin: String? = null): ParsedPasskeyGetRequest {
        val root = JSONObject(requestJson)
        val rpId = root.optString("rpId").trim()
            .ifBlank { DomainMatcher.extractHost(fallbackOrigin).orEmpty() }
        val challenge = root.optString("challenge").trim()

        val allowIds = HashSet<String>()
        val allowArray = root.optJSONArray("allowCredentials")
        if (allowArray != null) {
            for (i in 0 until allowArray.length()) {
                val id = allowArray.optJSONObject(i)?.optString("id")?.trim()
                if (!id.isNullOrEmpty()) allowIds += id
            }
        }

        return ParsedPasskeyGetRequest(
            rpId = rpId,
            challengeBase64Url = challenge,
            allowCredentialIds = allowIds
        )
    }

    fun findMatchingPasskeys(
        snapshot: VaultSnapshot,
        rpId: String,
        allowCredentialIds: Set<String>
    ): List<EntryItem> {
        val normalizedRp = rpId.trim()
        if (normalizedRp.isEmpty()) return emptyList()
        return snapshot.entries.filter { entry ->
            val pk = entry.passkey ?: return@filter false
            val rpMatches = pk.relyingParty.equals(normalizedRp, ignoreCase = true)
            if (!rpMatches) return@filter false
            allowCredentialIds.isEmpty() || pk.credentialId in allowCredentialIds
        }
    }
}
