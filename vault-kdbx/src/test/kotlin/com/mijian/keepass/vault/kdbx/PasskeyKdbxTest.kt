package com.mijian.keepass.vault.kdbx

import com.mijian.keepass.core.passkey.PasskeyAssertParams
import com.mijian.keepass.core.passkey.PasskeyCreateParams
import com.mijian.keepass.core.passkey.PasskeyCrypto
import com.mijian.keepass.core.passkey.PasskeyFields
import com.mijian.keepass.core.vault.DatabaseRef
import com.mijian.keepass.core.vault.UnlockCredential
import com.mijian.keepass.core.vault.VaultRepositoryImpl
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

class PasskeyKdbxTest {

    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `saves passkey into kdbx4 database and signs assertion after reopen`() = runBlocking {
        val dbFile = tempDir.resolve("passkey-vault.kdbx").toFile()
        val engine1 = KdbxVaultEngine(tempDir.resolve("cache-1").toFile())
        engine1.createDatabase(dbFile, "PasskeyVault", UnlockCredential("master123".toCharArray()))

        val repo1 = VaultRepositoryImpl(engine1)
        val ref = DatabaseRef(dbFile.name, "PasskeyVault", dbFile.absolutePath)
        repo1.unlock(ref, UnlockCredential("master123".toCharArray()))

        val created = PasskeyCrypto.createPasskey(
            PasskeyCreateParams(
                rpId = "example.com",
                rpName = "Example",
                userIdBase64Url = PasskeyCrypto.base64UrlEncode("uid-1".toByteArray()),
                userName = "alice@example.com",
                userDisplayName = "Alice",
                challengeBase64Url = PasskeyCrypto.base64UrlEncode("c1".toByteArray()),
                origin = "https://example.com"
            )
        )
        val publicKeyB64 = Regex("\"publicKey\":\"([^\"]+)\"")
            .find(created.registrationResponseJson)!!.groupValues[1]

        val savedItem = created.use { result ->
            repo1.savePasskey(
                entryId = null,
                title = "Example",
                url = "https://example.com",
                passkey = result.meta,
                privateKeyPem = result.privateKeyPem.copyOf()
            )
        }
        assertNotNull(savedItem.passkey)
        assertEquals("example.com", savedItem.passkey!!.relyingParty)
        assertEquals("alice@example.com", savedItem.passkey!!.username)

        // Verify raw KDBX field protection flags match KeePassXC / KP2A 1.16+
        val rawEntry = (repo1.currentSession() as KdbxVaultSession)
            .database.rootGroup!!.getChildEntries().single()
        val byName = rawEntry.getExtraFields().associateBy { it.name }
        assertTrue(byName[PasskeyFields.PRIVATE_KEY_PEM]!!.protectedValue.isProtected)
        assertTrue(byName[PasskeyFields.CREDENTIAL_ID]!!.protectedValue.isProtected)
        assertTrue(byName[PasskeyFields.USER_HANDLE]!!.protectedValue.isProtected)
        assertEquals("1", byName[PasskeyFields.FLAG_BE]!!.protectedValue.toString())
        assertEquals("1", byName[PasskeyFields.FLAG_BS]!!.protectedValue.toString())

        repo1.lock()

        // Reopen with fresh engine & verify end-to-end assertion signing
        val repo2 = VaultRepositoryImpl(KdbxVaultEngine(tempDir.resolve("cache-2").toFile()))
        repo2.unlock(ref, UnlockCredential("master123".toCharArray()))
        val reopenedEntry = repo2.snapshot().entries.single()
        assertEquals(savedItem.passkey!!.credentialId, reopenedEntry.passkey?.credentialId)

        val record = repo2.readPasskey(reopenedEntry.id)
        assertNotNull(record)
        record!!.use { rec ->
            val asserted = PasskeyCrypto.signAssertion(
                record = rec,
                params = PasskeyAssertParams(
                    rpId = "example.com",
                    challengeBase64Url = PasskeyCrypto.base64UrlEncode("login-challenge".toByteArray()),
                    origin = "https://example.com"
                )
            )
            val authData = PasskeyCrypto.base64UrlDecode(
                Regex("\"authenticatorData\":\"([^\"]+)\"").find(asserted.authenticationResponseJson)!!.groupValues[1]
            )
            val clientData = PasskeyCrypto.base64UrlDecode(
                Regex("\"clientDataJSON\":\"([^\"]+)\"").find(asserted.authenticationResponseJson)!!.groupValues[1]
            )
            val sig = PasskeyCrypto.base64UrlDecode(
                Regex("\"signature\":\"([^\"]+)\"").find(asserted.authenticationResponseJson)!!.groupValues[1]
            )
            val publicKey = KeyFactory.getInstance("EC")
                .generatePublic(X509EncodedKeySpec(PasskeyCrypto.base64UrlDecode(publicKeyB64)))
            val verifier = Signature.getInstance("SHA256withECDSA")
            verifier.initVerify(publicKey)
            verifier.update(authData)
            verifier.update(PasskeyCrypto.sha256(clientData))
            assertTrue(verifier.verify(sig), "Reopened KDBX passkey must sign verifiable ECDSA assertions")
        }
        repo2.lock()
    }
}
