package com.personal.netcontrol.data.storage

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.personal.netcontrol.data.model.RouterModelType
import com.personal.netcontrol.data.model.RouterProfile
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Local encrypted storage backed by Android Keystore (AES-256-GCM).
 * Credentials never leave the user's device.
 */
class SecureStore(context: Context) {

    private val prefs = context.getSharedPreferences("netcontrol_secure_prefs", Context.MODE_PRIVATE)
    private val keyAlias = "netcontrol_master_key_v1"

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private val pqVault = PostQuantumVault(
        prefs = prefs,
        keystoreWrap = ::keystoreEncryptBytes,
        keystoreUnwrap = ::keystoreDecryptBytes
    )

    private fun keystoreEncryptBytes(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plain)
        val combined = ByteArray(iv.size + encrypted.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
        return combined
    }

    private fun keystoreDecryptBytes(combined: ByteArray): ByteArray {
        val iv = combined.copyOfRange(0, 12)
        val ciphertext = combined.copyOfRange(12, combined.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return cipher.doFinal(ciphertext)
    }

    private fun encrypt(plainText: String): String {
        if (plainText.isEmpty()) return ""
        return runCatching {
            pqVault.encrypt(plainText)
        }.getOrElse {
            // Fallback only if PQC init ever fails unexpectedly
            runCatching {
                Base64.encodeToString(keystoreEncryptBytes(plainText.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
            }.getOrDefault("")
        }
    }

    private fun decrypt(encoded: String): String {
        if (encoded.isEmpty()) return ""
        return if (encoded.startsWith(PostQuantumVault.PREFIX_V2)) {
            runCatching { pqVault.decrypt(encoded) }.getOrDefault("")
        } else {
            // Legacy v1 Keystore AES-256-GCM seamless read
            runCatching {
                val combined = Base64.decode(encoded, Base64.NO_WRAP)
                String(keystoreDecryptBytes(combined), Charsets.UTF_8)
            }.getOrDefault("")
        }
    }

    fun loadRouters(): List<RouterProfile> {
        val raw = prefs.getString("routers_json", null)
        if (raw.isNullOrBlank()) {
            val defaults = listOf(
                RouterProfile(
                    id = "default_zyxel",
                    name = "البيت (راوتري)",
                    modelType = RouterModelType.ZYXEL_VMG3625_T50B,
                    host = "192.168.1.1",
                    useHttps = true,
                    username = "admin",
                    password = "",
                    firmwareVersion = "V550ABTL0b2z"
                ),
                RouterProfile(
                    id = "demo_router",
                    name = "وضع التجربة (Demo)",
                    modelType = RouterModelType.DEMO,
                    host = "192.168.1.1",
                    useHttps = true,
                    username = "admin",
                    password = "demo",
                    firmwareVersion = "V550ABTL0b2z"
                )
            )
            saveRouters(defaults)
            return defaults
        }
        var needsMigration = false
        val loaded = runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val model = runCatching {
                        RouterModelType.valueOf(obj.getString("modelType"))
                    }.getOrDefault(RouterModelType.ZYXEL_VMG3625_T50B)
                    val encPass = obj.optString("passwordEnc", "")
                    if (encPass.isNotEmpty() && !encPass.startsWith(PostQuantumVault.PREFIX_V2)) {
                        needsMigration = true
                    }
                    add(
                        RouterProfile(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            modelType = model,
                            host = obj.optString("host", "192.168.1.1"),
                            useHttps = obj.optBoolean("useHttps", true),
                            username = obj.optString("username", "admin"),
                            password = decrypt(encPass),
                            lastConnectedMillis = obj.optLong("lastConnectedMillis", System.currentTimeMillis()),
                            firmwareVersion = obj.optString("firmwareVersion", ""),
                            remoteHost = obj.optString("remoteHost", ""),
                            trustSelfSignedRemote = obj.optBoolean("trustSelfSignedRemote", false),
                            preferRemote = obj.optBoolean("preferRemote", false)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
        if (needsMigration && loaded.isNotEmpty()) {
            // Re-encrypt legacy v1 credentials under hybrid ML-KEM-768 + AES-256-GCM seamlessly
            runCatching { saveRouters(loaded) }
        }
        return loaded
    }

    fun saveRouters(routers: List<RouterProfile>) {
        val arr = JSONArray()
        routers.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("name", r.name)
                    put("modelType", r.modelType.name)
                    put("host", r.host)
                    put("useHttps", r.useHttps)
                    put("username", r.username)
                    put("passwordEnc", encrypt(r.password))
                    put("lastConnectedMillis", r.lastConnectedMillis)
                    put("firmwareVersion", r.firmwareVersion)
                    put("remoteHost", r.remoteHost)
                    put("trustSelfSignedRemote", r.trustSelfSignedRemote)
                    put("preferRemote", r.preferRemote)
                }
            )
        }
        prefs.edit().putString("routers_json", arr.toString()).apply()
    }

    fun exportRoutersJson(routers: List<RouterProfile>): String {
        val arr = JSONArray()
        routers.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("name", r.name)
                    put("modelType", r.modelType.name)
                    put("host", r.host)
                    put("useHttps", r.useHttps)
                    put("username", r.username)
                    // Password intentionally omitted from plain JSON export for safety
                    put("firmwareVersion", r.firmwareVersion)
                    put("remoteHost", r.remoteHost)
                    put("trustSelfSignedRemote", r.trustSelfSignedRemote)
                }
            )
        }
        return arr.toString(2)
    }

    fun importRoutersJson(json: String): List<RouterProfile> {
        val arr = JSONArray(json)
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val model = runCatching {
                    RouterModelType.valueOf(obj.optString("modelType", RouterModelType.ZYXEL_VMG3625_T50B.name))
                }.getOrDefault(RouterModelType.ZYXEL_VMG3625_T50B)
                add(
                    RouterProfile(
                        id = obj.optString("id", "imp_${System.currentTimeMillis()}_$i"),
                        name = obj.optString("name", "راوتر مستورد"),
                        modelType = model,
                        host = obj.optString("host", "192.168.1.1"),
                        useHttps = obj.optBoolean("useHttps", true),
                        username = obj.optString("username", "admin"),
                        password = obj.optString("password", ""),
                        firmwareVersion = obj.optString("firmwareVersion", "")
                    )
                )
            }
        }
    }

    fun loadDeviceAliases(): Map<String, String> {
        val raw = prefs.getString("device_aliases", "{}") ?: "{}"
        return runCatching {
            val obj = JSONObject(raw)
            obj.keys().asSequence().associateWith { obj.getString(it) }
        }.getOrDefault(emptyMap())
    }

    fun saveDeviceAlias(mac: String, alias: String) {
        val current = loadDeviceAliases().toMutableMap()
        if (alias.isBlank()) current.remove(mac.lowercase()) else current[mac.lowercase()] = alias.trim()
        val obj = JSONObject()
        current.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit().putString("device_aliases", obj.toString()).apply()
    }

    fun loadAlertMacs(): Set<String> {
        return prefs.getStringSet("alert_macs", emptySet())?.toSet() ?: emptySet()
    }

    fun toggleAlertMac(mac: String): Set<String> {
        val lower = mac.lowercase()
        val next = loadAlertMacs().toMutableSet()
        if (!next.add(lower)) next.remove(lower)
        prefs.edit().putStringSet("alert_macs", next).apply()
        return next
    }

    fun loadQuotaGb(): Double = prefs.getFloat("quota_gb", 140f).toDouble()
    fun saveQuotaGb(gb: Double) = prefs.edit().putFloat("quota_gb", gb.toFloat()).apply()

    fun isDarkMode(): Boolean = prefs.getBoolean("dark_mode", true)
    fun setDarkMode(enabled: Boolean) = prefs.edit().putBoolean("dark_mode", enabled).apply()

    fun loadThemeMode(): String {
        val saved = prefs.getString("theme_mode", null)
        if (!saved.isNullOrBlank()) return saved
        return if (isDarkMode()) "DARK" else "LIGHT"
    }
    fun saveThemeMode(mode: String) {
        prefs.edit()
            .putString("theme_mode", mode)
            .putBoolean("dark_mode", mode != "LIGHT")
            .apply()
    }

    fun loadGlassBlurPercent(): Int = prefs.getInt("glass_blur_percent", 78).coerceIn(0, 100)
    fun saveGlassBlurPercent(pct: Int) = prefs.edit().putInt("glass_blur_percent", pct.coerceIn(0, 100)).apply()

    fun isHighRefreshEnabled(): Boolean = prefs.getBoolean("high_refresh_enabled", true)
    fun setHighRefreshEnabled(enabled: Boolean) = prefs.edit().putBoolean("high_refresh_enabled", enabled).apply()

    fun isShowFpsOverlay(): Boolean = prefs.getBoolean("show_fps_overlay", false)
    fun setShowFpsOverlay(enabled: Boolean) = prefs.edit().putBoolean("show_fps_overlay", enabled).apply()

    fun loadDarkPalette(): String = prefs.getString("dark_palette", "MIDNIGHT_VIOLET") ?: "MIDNIGHT_VIOLET"
    fun saveDarkPalette(name: String) = prefs.edit().putString("dark_palette", name).apply()

    data class SavedZyxelSession(
        val sessionKey: String,
        val aesKeyB64: String,
        val cookieHeader: String
    )

    fun saveZyxelSession(routerId: String, sessionKey: String, aesKeyB64: String, cookieHeader: String) {
        val obj = JSONObject().apply {
            put("sessionKey", sessionKey)
            put("aesKeyB64", aesKeyB64)
            put("cookieHeader", cookieHeader)
        }
        prefs.edit().putString("session_enc_$routerId", encrypt(obj.toString())).apply()
    }

    fun loadZyxelSession(routerId: String): SavedZyxelSession? {
        val enc = prefs.getString("session_enc_$routerId", null) ?: return null
        val plain = decrypt(enc)
        if (plain.isBlank()) return null
        return runCatching {
            val obj = JSONObject(plain)
            val sk = obj.optString("sessionKey", "")
            val ak = obj.optString("aesKeyB64", "")
            val ck = obj.optString("cookieHeader", "")
            if (sk.isBlank() && ck.isBlank()) null
            else SavedZyxelSession(sk, ak, ck)
        }.getOrNull()
    }

    fun clearZyxelSession(routerId: String) {
        prefs.edit().remove("session_enc_$routerId").apply()
    }
}
