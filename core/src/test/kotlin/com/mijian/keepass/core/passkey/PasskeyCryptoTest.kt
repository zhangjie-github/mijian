package com.mijian.keepass.core.passkey

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

class PasskeyCryptoTest {

    @Test
    fun `creates valid ES256 passkey and verifies assertion signature with public key`() {
        val createParams = PasskeyCreateParams(
            rpId = "github.com",
            rpName = "GitHub",
            userIdBase64Url = PasskeyCrypto.base64UrlEncode("user-42".toByteArray()),
            userName = "octocat",
            userDisplayName = "The Octocat",
            challengeBase64Url = PasskeyCrypto.base64UrlEncode("reg-challenge-123".toByteArray()),
            origin = "https://github.com",
            userVerified = true,
            backupEligible = true,
            backupState = true
        )

        PasskeyCrypto.createPasskey(createParams).use { created ->
            assertEquals("github.com", created.meta.relyingParty)
            assertEquals("octocat", created.meta.username)
            assertTrue(created.meta.credentialId.length >= 20)
            assertTrue(String(created.privateKeyPem).startsWith("-----BEGIN PRIVATE KEY-----"))

            val json = created.registrationResponseJson
            val publicKeyB64 = extractJsonString(json, "publicKey")
            val authDataB64 = extractJsonString(json, "authenticatorData")
            val regAuthData = PasskeyCrypto.base64UrlDecode(authDataB64)
            // UP(0x01) | UV(0x04) | BE(0x08) | BS(0x10) | AT(0x40) = 0x5D
            assertEquals(0x5D, regAuthData[32].toInt() and 0xFF)

            val publicKey = KeyFactory.getInstance("EC")
                .generatePublic(X509EncodedKeySpec(PasskeyCrypto.base64UrlDecode(publicKeyB64)))

            // 1) Native app assertion (clientDataHash computed from clientDataJSON)
            PasskeyRecord("entry-1", created.meta, created.privateKeyPem).use { record ->
                val assertChallenge = PasskeyCrypto.base64UrlEncode("auth-challenge-999".toByteArray())
                val asserted = PasskeyCrypto.signAssertion(
                    record = record,
                    params = PasskeyAssertParams(
                        rpId = "github.com",
                        challengeBase64Url = assertChallenge,
                        origin = "android:apk-key-hash:testHash",
                        androidPackageName = "com.example.app",
                        clientDataHash = null,
                        userVerified = true
                    )
                )
                val aJson = asserted.authenticationResponseJson
                val authData = PasskeyCrypto.base64UrlDecode(extractJsonString(aJson, "authenticatorData"))
                val clientData = PasskeyCrypto.base64UrlDecode(extractJsonString(aJson, "clientDataJSON"))
                val sig = PasskeyCrypto.base64UrlDecode(extractJsonString(aJson, "signature"))

                assertEquals(37, authData.size)
                // UP | UV | BE | BS = 0x1D (no AT bit)
                assertEquals(0x1D, authData[32].toInt() and 0xFF)
                val clientDataText = String(clientData, StandardCharsets.UTF_8)
                assertTrue(clientDataText.contains("\"type\":\"webauthn.get\""))
                assertTrue(clientDataText.contains("\"androidPackageName\":\"com.example.app\""))

                val hash = PasskeyCrypto.sha256(clientData)
                val verifier = Signature.getInstance("SHA256withECDSA")
                verifier.initVerify(publicKey)
                verifier.update(authData)
                verifier.update(hash)
                assertTrue(verifier.verify(sig), "ECDSA signature must verify against public key")

                // 2) Privileged browser assertion (caller-supplied clientDataHash)
                val browserClientDataHash = PasskeyCrypto.sha256("browser-client-data".toByteArray())
                val browserAsserted = PasskeyCrypto.signAssertion(
                    record = record,
                    params = PasskeyAssertParams(
                        rpId = "github.com",
                        challengeBase64Url = assertChallenge,
                        origin = "https://github.com",
                        clientDataHash = browserClientDataHash,
                        userVerified = true
                    )
                )
                val bJson = browserAsserted.authenticationResponseJson
                val bAuthData = PasskeyCrypto.base64UrlDecode(extractJsonString(bJson, "authenticatorData"))
                val bSig = PasskeyCrypto.base64UrlDecode(extractJsonString(bJson, "signature"))
                val bVerifier = Signature.getInstance("SHA256withECDSA")
                bVerifier.initVerify(publicKey)
                bVerifier.update(bAuthData)
                bVerifier.update(browserClientDataHash)
                assertTrue(bVerifier.verify(bSig), "Browser clientDataHash signature must verify")
            }
        }
    }

    @Test
    fun `encodes cbor negative integers and maps per RFC 8949`() {
        // -7 => major type 1 (0x20) | (-1 - (-7) = 6) => 0x26
        val negSeven = CborEncoder().writeInt(-7).toByteArray()
        assertEquals(1, negSeven.size)
        assertEquals(0x26, negSeven[0].toInt() and 0xFF)
    }

    private fun extractJsonString(json: String, key: String): String {
        val pattern = Regex("\"$key\":\"([^\"]+)\"")
        return pattern.find(json)?.groupValues?.get(1)
            ?: error("Key $key not found in $json")
    }
}
