package com.mijian.keepass.core.passkey

import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64

/**
 * 纯 JVM WebAuthn / FIDO2 通行密钥密码学引擎（ES256 / ECDSA P-256 + SHA-256）。
 *
 * - 私钥格式采用标准 PKCS#8 PEM（与 KeePassXC / KeePass2Android 1.16+ 完全一致）
 * - 支持原生 App（自构造 `clientDataJSON` 并计算 SHA-256）以及特权浏览器（直接使用 `clientDataHash`）
 * - 输出标准 W3C WebAuthn `PublicKeyCredential` 注册与认证 JSON 响应
 */
object PasskeyCrypto {

    const val COSE_ALG_ES256 = -7
    private const val COSE_KTY_EC2 = 2L
    private const val COSE_CRV_P256 = 1L

    private const val FLAG_UP = 0x01
    private const val FLAG_UV = 0x04
    private const val FLAG_BE = 0x08
    private const val FLAG_BS = 0x10
    private const val FLAG_AT = 0x40

    private val random = SecureRandom()

    /**
     * 生成一对新的 P-256 通行密钥并构造 W3C WebAuthn 注册响应 JSON。
     */
    fun createPasskey(params: PasskeyCreateParams): PasskeyCreateResult {
        require(params.rpId.isNotBlank()) { "rpId 不能为空" }
        require(params.challengeBase64Url.isNotBlank()) { "challenge 不能为空" }

        val keyPairGen = KeyPairGenerator.getInstance("EC")
        keyPairGen.initialize(ECGenParameterSpec("secp256r1"), random)
        val keyPair = keyPairGen.generateKeyPair()

        val ecPublic = keyPair.public as ECPublicKey
        val credentialIdBytes = ByteArray(32).also { random.nextBytes(it) }
        val credentialId = base64UrlEncode(credentialIdBytes)

        val cosePublicKey = encodeCoseEc2PublicKey(ecPublic)
        val authData = buildRegistrationAuthData(
            rpId = params.rpId,
            credentialId = credentialIdBytes,
            cosePublicKey = cosePublicKey,
            userVerified = params.userVerified,
            backupEligible = params.backupEligible,
            backupState = params.backupState
        )
        val attestationObject = buildNoneAttestationObject(authData)

        val clientDataJsonBytes = buildClientDataJson(
            type = "webauthn.create",
            challenge = params.challengeBase64Url,
            origin = params.origin,
            androidPackageName = params.androidPackageName
        ).toByteArray(StandardCharsets.UTF_8)

        val spkiDer = ecPublic.encoded
        val registrationJson = buildRegistrationResponseJson(
            credentialId = credentialId,
            clientDataJson = clientDataJsonBytes,
            attestationObject = attestationObject,
            authData = authData,
            publicKeySpki = spkiDer
        )

        val pkcs8Bytes = keyPair.private.encoded
        val privateKeyPem = try {
            encodePkcs8Pem(pkcs8Bytes)
        } finally {
            pkcs8Bytes.fill(0)
        }

        val meta = PasskeyMeta(
            credentialId = credentialId,
            relyingParty = params.rpId.trim(),
            username = params.userName.ifBlank { params.userDisplayName },
            userHandle = params.userIdBase64Url,
            origin = params.origin,
            backupEligible = params.backupEligible,
            backupState = params.backupState
        )

        return PasskeyCreateResult(
            meta = meta,
            privateKeyPem = privateKeyPem,
            registrationResponseJson = registrationJson
        ).also {
            privateKeyPem.fill('\u0000')
        }
    }

    /**
     * 使用 KDBX 中保存的 PKCS#8 PEM 私钥对认证挑战签名，返回 W3C WebAuthn 断言 JSON。
     */
    fun signAssertion(
        record: PasskeyRecord,
        params: PasskeyAssertParams
    ): PasskeyAssertResult {
        require(params.rpId.isNotBlank()) { "rpId 不能为空" }

        val privateKey = decodePkcs8PrivateKey(record.privateKeyPem)
        val authData = buildAssertionAuthData(
            rpId = params.rpId,
            userVerified = params.userVerified,
            backupEligible = record.meta.backupEligible,
            backupState = record.meta.backupState
        )

        val clientDataJsonBytes = buildClientDataJson(
            type = "webauthn.get",
            challenge = params.challengeBase64Url,
            origin = params.origin,
            androidPackageName = params.androidPackageName
        ).toByteArray(StandardCharsets.UTF_8)

        val clientDataHash = params.clientDataHash ?: sha256(clientDataJsonBytes)
        val signedPayload = ByteArray(authData.size + clientDataHash.size).apply {
            System.arraycopy(authData, 0, this, 0, authData.size)
            System.arraycopy(clientDataHash, 0, this, authData.size, clientDataHash.size)
        }

        val sigAlg = when (privateKey.algorithm.uppercase()) {
            "ED25519", "EDDSA" -> "Ed25519"
            "RSA" -> "SHA256withRSA"
            else -> "SHA256withECDSA"
        }
        val signatureBytes = Signature.getInstance(sigAlg).run {
            if (sigAlg == "Ed25519") {
                initSign(privateKey)
            } else {
                initSign(privateKey, random)
            }
            update(signedPayload)
            sign()
        }

        val assertionJson = buildAssertionResponseJson(
            credentialId = record.meta.credentialId,
            clientDataJson = clientDataJsonBytes,
            authData = authData,
            signature = signatureBytes,
            userHandle = record.meta.userHandle
        )

        return PasskeyAssertResult(authenticationResponseJson = assertionJson)
    }

    /**
     * 计算符合 Android 规范的 `android:apk-key-hash:<base64url(sha256(cert))>` Origin。
     */
    fun androidApkKeyHashOrigin(signingCertBytes: ByteArray): String =
        "android:apk-key-hash:${base64UrlEncode(sha256(signingCertBytes))}"

    fun base64UrlEncode(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    fun base64UrlDecode(encoded: String): ByteArray {
        val clean = encoded.trim()
        val padded = when (clean.length % 4) {
            2 -> "$clean=="
            3 -> "$clean="
            else -> clean
        }
        return Base64.getUrlDecoder().decode(padded)
    }

    fun sha256(data: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(data)

    internal fun encodeCoseEc2PublicKey(publicKey: ECPublicKey): ByteArray {
        val x = bigIntToFixedUnsigned32(publicKey.w.affineX)
        val y = bigIntToFixedUnsigned32(publicKey.w.affineY)
        // RFC 8152 / WebAuthn 规范 COSE_Key 键顺序（CTAP2 canonical order）：
        // 1 (kty=EC2), 3 (alg=ES256=-7), -1 (crv=P-256=1), -2 (x), -3 (y)
        return CborEncoder()
            .writeMapHeader(5)
            .writeInt(1).writeInt(COSE_KTY_EC2)
            .writeInt(3).writeInt(COSE_ALG_ES256.toLong())
            .writeInt(-1).writeInt(COSE_CRV_P256)
            .writeInt(-2).writeBytes(x)
            .writeInt(-3).writeBytes(y)
            .toByteArray()
    }

    internal fun buildRegistrationAuthData(
        rpId: String,
        credentialId: ByteArray,
        cosePublicKey: ByteArray,
        userVerified: Boolean,
        backupEligible: Boolean,
        backupState: Boolean
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(sha256(rpId.trim().toByteArray(StandardCharsets.UTF_8)))

        var flags = FLAG_UP or FLAG_AT
        if (userVerified) flags = flags or FLAG_UV
        if (backupEligible) flags = flags or FLAG_BE
        if (backupState) flags = flags or FLAG_BS
        out.write(flags)

        // signCount = 0（同步通行密钥规范要求恒为 0）
        out.write(byteArrayOf(0, 0, 0, 0))
        // AAGUID（16 字节全 0，各平台通用兼容）
        out.write(ByteArray(16))
        // credentialId length (2-byte big-endian unsigned)
        out.write((credentialId.size ushr 8) and 0xFF)
        out.write(credentialId.size and 0xFF)
        out.write(credentialId)
        out.write(cosePublicKey)
        return out.toByteArray()
    }

    internal fun buildAssertionAuthData(
        rpId: String,
        userVerified: Boolean,
        backupEligible: Boolean,
        backupState: Boolean
    ): ByteArray {
        val out = ByteArrayOutputStream(37)
        out.write(sha256(rpId.trim().toByteArray(StandardCharsets.UTF_8)))

        var flags = FLAG_UP
        if (userVerified) flags = flags or FLAG_UV
        if (backupEligible) flags = flags or FLAG_BE
        if (backupState) flags = flags or FLAG_BS
        out.write(flags)

        out.write(byteArrayOf(0, 0, 0, 0))
        return out.toByteArray()
    }

    internal fun buildNoneAttestationObject(authData: ByteArray): ByteArray {
        return CborEncoder()
            .writeMapHeader(3)
            .writeText("fmt").writeText("none")
            .writeText("attStmt").writeMapHeader(0)
            .writeText("authData").writeBytes(authData)
            .toByteArray()
    }

    internal fun buildClientDataJson(
        type: String,
        challenge: String,
        origin: String,
        androidPackageName: String?
    ): String {
        val sb = StringBuilder(160)
        sb.append('{')
        sb.append("\"type\":\"").append(escapeJson(type)).append("\",")
        sb.append("\"challenge\":\"").append(escapeJson(challenge)).append("\",")
        sb.append("\"origin\":\"").append(escapeJson(origin)).append('"')
        if (!androidPackageName.isNullOrBlank() && origin.startsWith("android:apk-key-hash:")) {
            sb.append(",\"androidPackageName\":\"").append(escapeJson(androidPackageName)).append('"')
        }
        sb.append(",\"crossOrigin\":false")
        sb.append('}')
        return sb.toString()
    }

    private fun buildRegistrationResponseJson(
        credentialId: String,
        clientDataJson: ByteArray,
        attestationObject: ByteArray,
        authData: ByteArray,
        publicKeySpki: ByteArray
    ): String {
        val clientDataB64 = base64UrlEncode(clientDataJson)
        val attestationB64 = base64UrlEncode(attestationObject)
        val authDataB64 = base64UrlEncode(authData)
        val publicKeyB64 = base64UrlEncode(publicKeySpki)
        return buildString {
            append('{')
            append("\"id\":\"").append(escapeJson(credentialId)).append("\",")
            append("\"rawId\":\"").append(escapeJson(credentialId)).append("\",")
            append("\"type\":\"public-key\",")
            append("\"authenticatorAttachment\":\"platform\",")
            append("\"response\":{")
            append("\"clientDataJSON\":\"").append(clientDataB64).append("\",")
            append("\"attestationObject\":\"").append(attestationB64).append("\",")
            append("\"authenticatorData\":\"").append(authDataB64).append("\",")
            append("\"publicKey\":\"").append(publicKeyB64).append("\",")
            append("\"publicKeyAlgorithm\":").append(COSE_ALG_ES256).append(',')
            append("\"transports\":[\"internal\",\"hybrid\"]")
            append("},")
            append("\"clientExtensionResults\":{}")
            append('}')
        }
    }

    private fun buildAssertionResponseJson(
        credentialId: String,
        clientDataJson: ByteArray,
        authData: ByteArray,
        signature: ByteArray,
        userHandle: String
    ): String {
        val clientDataB64 = base64UrlEncode(clientDataJson)
        val authDataB64 = base64UrlEncode(authData)
        val sigB64 = base64UrlEncode(signature)
        return buildString {
            append('{')
            append("\"id\":\"").append(escapeJson(credentialId)).append("\",")
            append("\"rawId\":\"").append(escapeJson(credentialId)).append("\",")
            append("\"type\":\"public-key\",")
            append("\"authenticatorAttachment\":\"platform\",")
            append("\"response\":{")
            append("\"clientDataJSON\":\"").append(clientDataB64).append("\",")
            append("\"authenticatorData\":\"").append(authDataB64).append("\",")
            append("\"signature\":\"").append(sigB64).append('"')
            if (userHandle.isNotBlank()) {
                append(",\"userHandle\":\"").append(escapeJson(userHandle)).append('"')
            }
            append("},")
            append("\"clientExtensionResults\":{}")
            append('}')
        }
    }

    internal fun encodePkcs8Pem(pkcs8Der: ByteArray): CharArray {
        val base64 = Base64.getMimeEncoder(64, byteArrayOf('\n'.code.toByte())).encodeToString(pkcs8Der)
        val pem = "-----BEGIN PRIVATE KEY-----\n$base64\n-----END PRIVATE KEY-----"
        return pem.toCharArray()
    }

    internal fun decodePkcs8PrivateKey(pemChars: CharArray): PrivateKey {
        val raw = String(pemChars)
        val stripped = raw
            .replace("-----BEGIN PRIVATE KEY-----", "")
            .replace("-----END PRIVATE KEY-----", "")
            .replace("-----BEGIN EC PRIVATE KEY-----", "")
            .replace("-----END EC PRIVATE KEY-----", "")
            .replace(Regex("\\s+"), "")
        val der = Base64.getDecoder().decode(stripped)
        return try {
            val spec = PKCS8EncodedKeySpec(der)
            runCatching { KeyFactory.getInstance("EC").generatePrivate(spec) }
                .recoverCatching { KeyFactory.getInstance("Ed25519").generatePrivate(spec) }
                .recoverCatching { KeyFactory.getInstance("RSA").generatePrivate(spec) }
                .getOrThrow()
        } finally {
            der.fill(0)
        }
    }

    private fun bigIntToFixedUnsigned32(value: BigInteger): ByteArray {
        val raw = value.toByteArray()
        return when {
            raw.size == 32 -> raw
            raw.size == 33 && raw[0] == 0.toByte() -> raw.copyOfRange(1, 33)
            raw.size < 32 -> ByteArray(32).also { dest ->
                System.arraycopy(raw, 0, dest, 32 - raw.size, raw.size)
            }
            else -> raw.copyOfRange(raw.size - 32, raw.size)
        }
    }

    private fun escapeJson(value: String): String = buildString(value.length) {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
    }
}
