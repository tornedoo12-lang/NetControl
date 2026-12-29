package com.personal.netcontrol.data.storage

import android.content.SharedPreferences
import android.util.Base64
import org.bouncycastle.crypto.generators.MLKEMKeyPairGenerator
import org.bouncycastle.crypto.kems.MLKEMExtractor
import org.bouncycastle.crypto.kems.MLKEMGenerator
import org.bouncycastle.crypto.params.MLKEMKeyGenerationParameters
import org.bouncycastle.crypto.params.MLKEMParameters
import org.bouncycastle.crypto.params.MLKEMPrivateKeyParameters
import org.bouncycastle.crypto.params.MLKEMPublicKeyParameters
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Hybrid Post-Quantum Vault (NIST FIPS 203 ML-KEM-768 + HKDF-SHA256 + AES-256-GCM).
 *
 * Uses Bouncy Castle's lightweight ML-KEM-768 API directly (avoiding conflicts with
 * Android's built-in stripped BC JCA provider). Each encrypted value combines:
 *  1) A fresh ML-KEM-768 encapsulation (1088-byte ciphertext, 256-bit shared secret)
 *  2) HKDF-SHA256 key derivation bound to the ciphertext
 *  3) AES-256-GCM (Grover-resistant 256-bit symmetric authenticated encryption)
 *  4) Caller-supplied Android Keystore AES-256-GCM outer hardware binding
 */
class PostQuantumVault(
    private val prefs: SharedPreferences,
    private val keystoreWrap: (ByteArray) -> ByteArray,
    private val keystoreUnwrap: (ByteArray) -> ByteArray
) {
    private val params = MLKEMParameters.ml_kem_768
    private val random = SecureRandom()

    @Volatile
    private var cachedKeyPair: Pair<MLKEMPublicKeyParameters, MLKEMPrivateKeyParameters>? = null

    /**
     * Fingerprint of the active ML-KEM public key — changes only if a fresh keypair is generated.
     */
    fun keyEpoch(): String = (prefs.getString(PREF_PUB_KEY, "") ?: "").takeLast(16)

    private fun getOrCreateKeyPair(): Pair<MLKEMPublicKeyParameters, MLKEMPrivateKeyParameters> {
        cachedKeyPair?.let { return it }
        synchronized(this) {
            cachedKeyPair?.let { return it }
            val pubEnc = prefs.getString(PREF_PUB_KEY, null)
            val privEnc = prefs.getString(PREF_PRIV_KEY_ENC, null)
            if (!pubEnc.isNullOrBlank() && !privEnc.isNullOrBlank()) {
                val loaded = runCatching {
                    val pubBytes = Base64.decode(pubEnc, Base64.NO_WRAP)
                    val privWrapped = Base64.decode(privEnc, Base64.NO_WRAP)
                    val privBytes = keystoreUnwrap(privWrapped)
                    try {
                        val pub = MLKEMPublicKeyParameters(params, pubBytes)
                        val priv = MLKEMPrivateKeyParameters(params, privBytes)
                        pub to priv
                    } finally {
                        privBytes.fill(0)
                    }
                }.getOrNull()
                if (loaded != null) {
                    cachedKeyPair = loaded
                    return loaded
                }
                // A stored keypair exists but cannot be unwrapped — never overwrite it silently!
                throw IllegalStateException("vault_key_unavailable")
            }

            // Generate a fresh ML-KEM-768 (FIPS 203, NIST Level 3) key pair
            val gen = MLKEMKeyPairGenerator().apply {
                init(MLKEMKeyGenerationParameters(random, params))
            }
            val kp = gen.generateKeyPair()
            val pub = kp.public as MLKEMPublicKeyParameters
            val priv = kp.private as MLKEMPrivateKeyParameters
            val privRaw = priv.encoded
            val privWrapped = try {
                keystoreWrap(privRaw)
            } finally {
                privRaw.fill(0)
            }
            prefs.edit()
                .putString(PREF_PUB_KEY, Base64.encodeToString(pub.encoded, Base64.NO_WRAP))
                .putString(PREF_PRIV_KEY_ENC, Base64.encodeToString(privWrapped, Base64.NO_WRAP))
                .apply()
            val pair = pub to priv
            cachedKeyPair = pair
            return pair
        }
    }

    /**
     * Encrypts UTF-8 plaintext into a hybrid post-quantum envelope prefixed with "pqc2:".
     */
    fun encrypt(plainText: String): String {
        if (plainText.isEmpty()) return ""
        val (pub, _) = getOrCreateKeyPair()
        val kemGen = MLKEMGenerator(random)
        val encap = kemGen.generateEncapsulated(pub)
        val kemCt = encap.encapsulation
        val pqSecret = encap.secret
        val derivedKey = hkdfSha256(
            ikm = pqSecret,
            salt = kemCt.copyOfRange(0, minOf(32, kemCt.size)),
            info = HKDF_INFO
        )
        return try {
            val iv = ByteArray(GCM_IV_LEN).also { random.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(derivedKey, "AES"), GCMParameterSpec(128, iv))
            cipher.updateAAD(kemCt)
            val ct = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))

            // Inner payload: [kemCtLen (2B)] [kemCt] [iv (12B)] [aesGcmCt]
            val inner = ByteBuffer.allocate(2 + kemCt.size + iv.size + ct.size)
                .putShort(kemCt.size.toShort())
                .put(kemCt)
                .put(iv)
                .put(ct)
                .array()

            val outerWrapped = keystoreWrap(inner)
            PREFIX_V2 + Base64.encodeToString(outerWrapped, Base64.NO_WRAP)
        } finally {
            pqSecret.fill(0)
            derivedKey.fill(0)
        }
    }

    /**
     * Decrypts a "pqc2:" hybrid post-quantum envelope back to UTF-8 plaintext.
     */
    fun decrypt(encoded: String): String {
        if (!encoded.startsWith(PREFIX_V2)) return ""
        val (_, priv) = getOrCreateKeyPair()
        val outerWrapped = Base64.decode(encoded.removePrefix(PREFIX_V2), Base64.NO_WRAP)
        val inner = keystoreUnwrap(outerWrapped)
        val buf = ByteBuffer.wrap(inner)
        val kemLen = buf.short.toInt() and 0xFFFF
        if (kemLen <= 0 || kemLen > buf.remaining() - GCM_IV_LEN) return ""
        val kemCt = ByteArray(kemLen).also { buf.get(it) }
        val iv = ByteArray(GCM_IV_LEN).also { buf.get(it) }
        val ct = ByteArray(buf.remaining()).also { buf.get(it) }

        val pqSecret = MLKEMExtractor(priv).extractSecret(kemCt)
        val derivedKey = hkdfSha256(
            ikm = pqSecret,
            salt = kemCt.copyOfRange(0, minOf(32, kemCt.size)),
            info = HKDF_INFO
        )
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(derivedKey, "AES"), GCMParameterSpec(128, iv))
            cipher.updateAAD(kemCt)
            String(cipher.doFinal(ct), Charsets.UTF_8)
        } finally {
            pqSecret.fill(0)
            derivedKey.fill(0)
            inner.fill(0)
        }
    }

    private fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(salt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)
        return try {
            mac.init(SecretKeySpec(prk, "HmacSHA256"))
            mac.update(info)
            mac.update(0x01.toByte())
            mac.doFinal() // 32 bytes (256-bit key)
        } finally {
            prk.fill(0)
        }
    }

    companion object {
        const val PREFIX_V2 = "pqc2:"
        const val ALGORITHM_LABEL = "ML-KEM-768 + AES-256-GCM"
        private const val PREF_PUB_KEY = "pqc_mlkem768_pub_b64"
        private const val PREF_PRIV_KEY_ENC = "pqc_mlkem768_priv_enc_b64"
        private const val GCM_IV_LEN = 12
        private val HKDF_INFO = "NetControl-PQC-MLKEM768-AES256GCM-v2".toByteArray(Charsets.UTF_8)
    }
}
