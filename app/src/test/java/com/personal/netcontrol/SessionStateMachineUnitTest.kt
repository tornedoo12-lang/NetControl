package com.personal.netcontrol

import com.personal.netcontrol.data.storage.SecureStore.SessionVaultLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionStateMachineUnitTest {

    private fun fakeEncrypt(plain: String): String = "ENC:" + plain.reversed()
    private fun fakeDecrypt(cipher: String): String? =
        if (cipher.startsWith("ENC:")) cipher.removePrefix("ENC:").reversed() else null

    @Test
    fun saveLoadClearRoundTripMatchesExactKey() {
        val prefs = mutableMapOf<String, String>()
        val key = "router-1|192.168.1.1"

        val saved = SessionVaultLogic.save(
            storageId = key,
            sessionKey = "sk-abc-123",
            aesKeyB64 = "YWVzLWtleQ==",
            cookieHeader = "SID=xyz",
            encryptFn = ::fakeEncrypt,
            putString = { k, v -> prefs[k] = v }
        )
        assertTrue(saved)

        // Wrong key (e.g. legacy profile.id) must NOT match
        assertNull(SessionVaultLogic.load("router-1", prefs::get, ::fakeDecrypt))

        // Exact key must return the exact saved session
        val loaded = SessionVaultLogic.load(key, prefs::get, ::fakeDecrypt)
        assertNotNull(loaded)
        assertEquals("sk-abc-123", loaded!!.sessionKey)
        assertEquals("YWVzLWtleQ==", loaded.aesKeyB64)
        assertEquals("SID=xyz", loaded.cookieHeader)

        // Clear removes only that key and subsequent load returns null
        SessionVaultLogic.clear(key) { prefs.remove(it) }
        assertNull(SessionVaultLogic.load(key, prefs::get, ::fakeDecrypt))
    }

    @Test
    fun clearAllForRouterRemovesLegacyAndScopedKeysOnly() {
        val prefs = mutableMapOf(
            "session_enc_r1" to "ENC:old",
            "session_enc_r1|192.168.1.1" to "ENC:local",
            "session_enc_r1|example.ddns" to "ENC:remote",
            "session_enc_r10|192.168.1.2" to "ENC:other-router"
        )
        SessionVaultLogic.clearAllForRouter("r1", prefs.keys.toSet()) { prefs.remove(it) }
        assertEquals(setOf("session_enc_r10|192.168.1.2"), prefs.keys)
    }

    @Test
    fun corruptCipherOrBlankSessionReturnsNullSafely() {
        val prefs = mutableMapOf("session_enc_r1|host" to "CORRUPT_DATA")
        assertNull(SessionVaultLogic.load("r1|host", prefs::get, ::fakeDecrypt))

        assertFalse(
            SessionVaultLogic.save(
                storageId = "",
                sessionKey = "sk",
                aesKeyB64 = "",
                cookieHeader = "",
                encryptFn = ::fakeEncrypt,
                putString = { k, v -> prefs[k] = v }
            )
        )

        SessionVaultLogic.save(
            storageId = "r2|host",
            sessionKey = "",
            aesKeyB64 = "YWVz",
            cookieHeader = "",
            encryptFn = ::fakeEncrypt,
            putString = { k, v -> prefs[k] = v }
        )
        assertNull(SessionVaultLogic.load("r2|host", prefs::get, ::fakeDecrypt))
    }

    @Test
    fun realAesGcmEncryptDecryptRoundTripWorksWithSessionVault() {
        val keyBytes = ByteArray(32) { (it * 7 + 3).toByte() }
        val secretKey = javax.crypto.spec.SecretKeySpec(keyBytes, "AES")
        val iv = ByteArray(12) { (it + 1).toByte() }
        val enc = { plain: String ->
            val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, secretKey, javax.crypto.spec.GCMParameterSpec(128, iv))
            val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            java.util.Base64.getEncoder().encodeToString(iv + ct)
        }
        val dec = { b64: String ->
            runCatching {
                val raw = java.util.Base64.getDecoder().decode(b64)
                val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(javax.crypto.Cipher.DECRYPT_MODE, secretKey, javax.crypto.spec.GCMParameterSpec(128, raw.copyOfRange(0, 12)))
                String(cipher.doFinal(raw.copyOfRange(12, raw.size)), Charsets.UTF_8)
            }.getOrNull()
        }
        val prefs = mutableMapOf<String, String>()
        val key = "r-aes|192.168.1.1"
        assertTrue(SessionVaultLogic.save(key, "real-sk-999", "YWVzMjU2", "SID=abc", enc) { k, v -> prefs[k] = v })
        val loaded = SessionVaultLogic.load(key, prefs::get, dec)
        assertNotNull(loaded)
        assertEquals("real-sk-999", loaded!!.sessionKey)
        assertEquals("YWVzMjU2", loaded.aesKeyB64)
        assertEquals("SID=abc", loaded.cookieHeader)
        SessionVaultLogic.clear(key) { prefs.remove(it) }
        assertNull(SessionVaultLogic.load(key, prefs::get, dec))
    }
}
