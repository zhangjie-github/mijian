package com.mijian.keepass.core.passkey

/**
 * 与 KeePassXC / KeePass2Android 1.16+ 互通的 KDBX 通行密钥自定义字段名常量。
 */
object PasskeyFields {
    const val CREDENTIAL_ID = "KPEX_PASSKEY_CREDENTIAL_ID"
    const val PRIVATE_KEY_PEM = "KPEX_PASSKEY_PRIVATE_KEY_PEM"
    const val RELYING_PARTY = "KPEX_PASSKEY_RELYING_PARTY"
    const val USERNAME = "KPEX_PASSKEY_USERNAME"
    const val USER_HANDLE = "KPEX_PASSKEY_USER_HANDLE"
    const val ORIGIN = "KPEX_PASSKEY_ORIGIN"
    const val FLAG_BE = "KPEX_PASSKEY_FLAG_BE"
    const val FLAG_BS = "KPEX_PASSKEY_FLAG_BS"
}

/**
 * 快照安全的通行密钥元数据（不含私钥），随 [com.mijian.keepass.core.vault.EntryItem] 暴露给 UI 与凭据服务。
 */
data class PasskeyMeta(
    val credentialId: String,
    val relyingParty: String,
    val username: String,
    val userHandle: String,
    val origin: String = "",
    val backupEligible: Boolean = true,
    val backupState: Boolean = true
)

/**
 * 按需读取的完整通行密钥凭据（含 PKCS#8 PEM 私钥），使用完毕后必须调用 [close] 擦除内存。
 */
class PasskeyRecord(
    val entryId: String,
    val meta: PasskeyMeta,
    privateKeyPem: CharArray
) : AutoCloseable {

    private var pemChars: CharArray = privateKeyPem.copyOf()

    val privateKeyPem: CharArray
        get() = pemChars

    override fun close() {
        pemChars.fill('\u0000')
        pemChars = CharArray(0)
    }
}

data class PasskeyCreateParams(
    val rpId: String,
    val rpName: String,
    val userIdBase64Url: String,
    val userName: String,
    val userDisplayName: String,
    val challengeBase64Url: String,
    val origin: String,
    val androidPackageName: String? = null,
    val clientDataHash: ByteArray? = null,
    val userVerified: Boolean = true,
    val backupEligible: Boolean = true,
    val backupState: Boolean = true
)

class PasskeyCreateResult(
    val meta: PasskeyMeta,
    privateKeyPem: CharArray,
    val registrationResponseJson: String
) : AutoCloseable {

    private var pemChars: CharArray = privateKeyPem.copyOf()

    val privateKeyPem: CharArray
        get() = pemChars

    override fun close() {
        pemChars.fill('\u0000')
        pemChars = CharArray(0)
    }
}

data class PasskeyAssertParams(
    val rpId: String,
    val challengeBase64Url: String,
    val origin: String,
    val androidPackageName: String? = null,
    val clientDataHash: ByteArray? = null,
    val userVerified: Boolean = true
)

data class PasskeyAssertResult(
    val authenticationResponseJson: String
)
