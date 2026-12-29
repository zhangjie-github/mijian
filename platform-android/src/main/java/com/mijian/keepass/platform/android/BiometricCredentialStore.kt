package com.mijian.keepass.platform.android

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class StoredUnlockCredential(
    val password: CharArray,
    val keyFileData: ByteArray?
) {
    fun clear() {
        password.fill('\u0000')
        keyFileData?.fill(0)
    }
}

sealed interface BiometricDecryptPrep {
    data class Ready(val cipher: Cipher) : BiometricDecryptPrep
    /** 系统新增/删除生物特征导致 Keystore 密钥永久失效（已自动清理旧凭据）。 */
    data object KeyInvalidated : BiometricDecryptPrep
    data object Unavailable : BiometricDecryptPrep
}

/**
 * 保存受指纹保护的解锁凭据。
 *
 * 主密码与密钥文件使用 Android Keystore 中「每次使用都要求生物认证」的 AES 密钥加密，
 * 调用方必须先通过 BiometricPrompt 的 CryptoObject 完成认证，才能执行加解密。
 */
class BiometricCredentialStore(context: Context) {

    private val prefs = context.getSharedPreferences("biometric_credentials", Context.MODE_PRIVATE)

    fun has(recordId: String): Boolean = prefs.contains(blobKey(recordId))

    fun prepareEncrypt(recordId: String): Cipher {
        val key = getOrCreateKey(recordId)
        return Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, key)
        }
    }

    fun prepareDecrypt(recordId: String): Cipher? =
        (prepareDecryptResult(recordId) as? BiometricDecryptPrep.Ready)?.cipher

    /**
     * 准备生物识别解密用 Cipher，并区分「系统指纹变更导致密钥失效」与一般不可用场景。
     * 密钥永久失效时自动清除旧凭据，避免反复报错。
     */
    fun prepareDecryptResult(recordId: String): BiometricDecryptPrep {
        val payload = readPayload(recordId) ?: return BiometricDecryptPrep.Unavailable
        if (payload.size <= IV_SIZE) {
            remove(recordId)
            return BiometricDecryptPrep.Unavailable
        }
        val key = getExistingKey(recordId) ?: run {
            remove(recordId)
            return BiometricDecryptPrep.KeyInvalidated
        }
        val iv = payload.copyOfRange(0, IV_SIZE)
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            }
            BiometricDecryptPrep.Ready(cipher)
        } catch (_: KeyPermanentlyInvalidatedException) {
            remove(recordId)
            BiometricDecryptPrep.KeyInvalidated
        } catch (_: Exception) {
            remove(recordId)
            BiometricDecryptPrep.Unavailable
        }
    }

    fun save(
        recordId: String,
        password: CharArray,
        keyFileData: ByteArray?,
        cipher: Cipher
    ) {
        val plain = encode(password, keyFileData)
        try {
            val encrypted = cipher.doFinal(plain)
            val payload = cipher.iv + encrypted
            prefs.edit()
                .putString(blobKey(recordId), Base64.encodeToString(payload, Base64.NO_WRAP))
                .remove(promptKey(recordId))
                .apply()
        } finally {
            plain.fill(0)
        }
    }

    fun isPromptDismissed(recordId: String): Boolean =
        prefs.getBoolean(promptKey(recordId), false)

    fun markPromptDismissed(recordId: String) {
        prefs.edit().putBoolean(promptKey(recordId), true).apply()
    }

    fun decrypt(recordId: String, cipher: Cipher): StoredUnlockCredential? {
        val payload = readPayload(recordId) ?: return null
        if (payload.size <= IV_SIZE) return null
        val encrypted = payload.copyOfRange(IV_SIZE, payload.size)
        val plain = cipher.doFinal(encrypted)
        return try {
            decode(plain)
        } finally {
            plain.fill(0)
        }
    }

    fun remove(recordId: String) {
        prefs.edit()
            .remove(blobKey(recordId))
            .remove(promptKey(recordId))
            .apply()
        runCatching {
            val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
            if (keyStore.containsAlias(alias(recordId))) {
                keyStore.deleteEntry(alias(recordId))
            }
        }
    }

    private fun readPayload(recordId: String): ByteArray? {
        val encoded = prefs.getString(blobKey(recordId), null) ?: return null
        return runCatching { Base64.decode(encoded, Base64.NO_WRAP) }.getOrNull()
    }

    private fun getOrCreateKey(recordId: String): SecretKey {
        getExistingKey(recordId)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        val builder = KeyGenParameterSpec.Builder(
            alias(recordId),
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
            @Suppress("DEPRECATION")
            builder.setUserAuthenticationValidityDurationSeconds(-1)
        }

        generator.init(builder.build())
        return generator.generateKey()
    }

    private fun getExistingKey(recordId: String): SecretKey? {
        return runCatching {
            val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
            (keyStore.getEntry(alias(recordId), null) as? KeyStore.SecretKeyEntry)?.secretKey
        }.getOrNull()
    }

    private fun alias(recordId: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(recordId.toByteArray(Charsets.UTF_8))
        val hex = digest.take(12).joinToString("") { "%02x".format(it) }
        return "mijian_biometric_$hex"
    }

    private fun blobKey(recordId: String) = "credential_$recordId"

    private fun promptKey(recordId: String) = "prompt_dismissed_$recordId"

    private fun encode(password: CharArray, keyFileData: ByteArray?): ByteArray {
        val passwordBytes = String(password).toByteArray(Charsets.UTF_8)
        try {
            val output = ByteArrayOutputStream()
            DataOutputStream(output).use { data ->
                data.writeInt(passwordBytes.size)
                data.write(passwordBytes)
                if (keyFileData != null) {
                    data.writeInt(keyFileData.size)
                    data.write(keyFileData)
                } else {
                    data.writeInt(-1)
                }
                data.flush()
            }
            return output.toByteArray()
        } finally {
            passwordBytes.fill(0)
        }
    }

    private fun decode(data: ByteArray): StoredUnlockCredential? {
        return runCatching {
            DataInputStream(ByteArrayInputStream(data)).use { input ->
                val passwordLength = input.readInt()
                if (passwordLength < 0) return null
                val passwordBytes = ByteArray(passwordLength)
                input.readFully(passwordBytes)
                val keyFileLength = input.readInt()
                val keyFile = if (keyFileLength >= 0) {
                    ByteArray(keyFileLength).also { input.readFully(it) }
                } else {
                    null
                }
                val password = String(passwordBytes, Charsets.UTF_8).toCharArray()
                passwordBytes.fill(0)
                StoredUnlockCredential(password, keyFile)
            }
        }.getOrNull()
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
    }
}
