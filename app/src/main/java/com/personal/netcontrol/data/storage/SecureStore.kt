package com.personal.netcontrol.data.storage

import android.content.Context
import android.os.Build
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class RouterImportResult(
    val routers: List<RouterProfile>,
    val needsPasswordCount: Int
)

/**
 * Local encrypted storage backed by Android Keystore (AES-256-GCM) + hybrid ML-KEM-768 vault.
 * Credentials never leave the user's device.
 */
class SecureStore(context: Context) {

    private val prefs = context.getSharedPreferences("netcontrol_secure_prefs", Context.MODE_PRIVATE)
    private val keyAlias = "netcontrol_master_key_v1"

    /** Warning from last loadRouters() call so decrypt failures surface instead of silently wiping passwords. */
    var lastLoadWarning: String? = null
        private set

    private fun currentVaultEpoch(): String = pqVault.keyEpoch()

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val builder = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            builder.setUnlockedDeviceRequired(true)
        }
        generator.init(builder.build())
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

    /** Returns null if encryption failed (never silently converts failure to empty password). */
    private fun encrypt(plainText: String): String? {
        if (plainText.isEmpty()) return ""
        return runCatching {
            pqVault.encrypt(plainText)
        }.getOrElse {
            runCatching {
                Base64.encodeToString(keystoreEncryptBytes(plainText.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
            }.getOrNull()
        }
    }

    /** Returns "" when no password is stored, or null when decryption fails. */
    private fun decrypt(encoded: String): String? {
        if (encoded.isEmpty()) return ""
        return if (encoded.startsWith(PostQuantumVault.PREFIX_V2)) {
            val out = runCatching { pqVault.decrypt(encoded) }.getOrNull()
            if (out.isNullOrEmpty()) null else out
        } else {
            runCatching {
                val combined = Base64.decode(encoded, Base64.NO_WRAP)
                String(keystoreDecryptBytes(combined), Charsets.UTF_8)
            }.getOrNull()?.takeIf { it.isNotEmpty() }
        }
    }

    private fun readExistingPasswordEnc(): Map<String, String> = runCatching {
        val raw = prefs.getString("routers_json", null) ?: return emptyMap()
        val arr = JSONArray(raw)
        buildMap {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val enc = o.optString("passwordEnc", "")
                if (enc.isNotEmpty()) put(o.getString("id"), enc)
            }
        }
    }.getOrDefault(emptyMap())

    fun routerWithPassword(id: String): RouterProfile? =
        loadRouters().firstOrNull { it.id == id }

    fun loadRouters(): List<RouterProfile> {
        lastLoadWarning = null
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
        var decodeFailures = 0
        val epoch = currentVaultEpoch()
        val loaded = runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val model = runCatching {
                        RouterModelType.valueOf(obj.getString("modelType"))
                    }.getOrDefault(RouterModelType.ZYXEL_VMG3625_T50B)
                    val encPass = obj.optString("passwordEnc", "")
                    val storedEpoch = obj.optString("vaultEpoch", "")
                    val epochMismatch = encPass.isNotEmpty() && storedEpoch.isNotEmpty() && storedEpoch != epoch
                    if (epochMismatch) {
                        decodeFailures++
                    } else if (encPass.isNotEmpty() && (!encPass.startsWith(PostQuantumVault.PREFIX_V2) || storedEpoch.isBlank())) {
                        needsMigration = true
                    }
                    val plainPass = if (encPass.isEmpty() || epochMismatch) {
                        if (encPass.isEmpty()) "" else null
                    } else decrypt(encPass)
                    if (plainPass == null && !epochMismatch) decodeFailures++
                    add(
                        RouterProfile(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            modelType = model,
                            host = obj.optString("host", "192.168.1.1"),
                            useHttps = obj.optBoolean("useHttps", true),
                            username = obj.optString("username", "admin"),
                            password = plainPass.orEmpty(),
                            lastConnectedMillis = obj.optLong("lastConnectedMillis", System.currentTimeMillis()),
                            firmwareVersion = obj.optString("firmwareVersion", ""),
                            remoteHost = obj.optString("remoteHost", ""),
                            trustSelfSignedRemote = obj.optBoolean("trustSelfSignedRemote", false),
                            preferRemote = obj.optBoolean("preferRemote", false)
                        )
                    )
                }
            }
        }.getOrElse {
            lastLoadWarning = "ملف إعدادات الراوترات تالف وغير مقروء. لم يتم مسح أي بيانات — يمكنك استيراد نسخة احتياطية."
            return emptyList()
        }
        if (decodeFailures > 0) {
            // Never run migration or overwrite stored ciphertext on decrypt failure
            lastLoadWarning = "الخزنة غير متاحة أو تغيّر مفتاحها: تعذر فك تشفير كلمة مرور $decodeFailures راوتر. كلمات المرور القديمة ما زالت محفوظة كما هي — افتح الراوتر وأعد إدخال كلمة المرور مرة واحدة."
            return loaded
        }
        if (needsMigration && loaded.isNotEmpty()) {
            // Re-encrypt legacy v1 credentials under hybrid ML-KEM-768 + AES-256-GCM seamlessly
            runCatching { saveRouters(loaded) }
        }
        return loaded
    }

    fun saveRouters(routers: List<RouterProfile>) {
        val existing = readExistingPasswordEnc()
        val epoch = currentVaultEpoch()
        val arr = JSONArray()
        routers.forEach { r ->
            val fresh = if (r.password.isEmpty()) null else encrypt(r.password)
            val encPass = fresh ?: existing[r.id] ?: ""
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("name", r.name)
                    put("modelType", r.modelType.name)
                    put("host", r.host)
                    put("useHttps", r.useHttps)
                    put("username", r.username)
                    put("passwordEnc", encPass)
                    if (epoch.isNotEmpty() && fresh != null) {
                        put("vaultEpoch", epoch)
                    } else if (existing.containsKey(r.id)) {
                        // Preserve epoch if keeping prior ciphertext
                        put("vaultEpoch", prefs.getString("routers_json", null)?.let { oldRaw ->
                            runCatching {
                                val oldArr = JSONArray(oldRaw)
                                (0 until oldArr.length()).map { oldArr.getJSONObject(it) }
                                    .firstOrNull { it.optString("id") == r.id }
                                    ?.optString("vaultEpoch", "").orEmpty()
                            }.getOrDefault("")
                        }.orEmpty())
                    }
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
                    put("lastConnectedMillis", r.lastConnectedMillis)
                    put("firmwareVersion", r.firmwareVersion)
                    put("remoteHost", r.remoteHost)
                    put("trustSelfSignedRemote", r.trustSelfSignedRemote)
                    put("preferRemote", r.preferRemote)
                }
            )
        }
        return JSONObject().apply {
            put("version", EXPORT_VERSION)
            put("exportedAtMillis", System.currentTimeMillis())
            put("routers", arr)
        }.toString(2)
    }

    fun importRoutersJson(json: String): RouterImportResult {
        val trimmed = json.trim()
        val arr = if (trimmed.startsWith("{")) {
            val root = JSONObject(trimmed)
            root.optJSONArray("routers") ?: JSONArray()
        } else {
            JSONArray(trimmed)
        }
        var needsPassword = 0
        val list = buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val model = runCatching {
                    RouterModelType.valueOf(obj.optString("modelType", RouterModelType.ZYXEL_VMG3625_T50B.name))
                }.getOrDefault(RouterModelType.ZYXEL_VMG3625_T50B)
                if (obj.has("password") && obj.optString("password", "").isNotEmpty()) needsPassword++
                add(
                    RouterProfile(
                        id = obj.optString("id", "imp_${System.currentTimeMillis()}_$i"),
                        name = obj.optString("name", "راوتر مستورد"),
                        modelType = model,
                        host = obj.optString("host", "192.168.1.1"),
                        useHttps = obj.optBoolean("useHttps", true),
                        username = obj.optString("username", "admin"),
                        password = "",
                        lastConnectedMillis = obj.optLong("lastConnectedMillis", System.currentTimeMillis()),
                        firmwareVersion = obj.optString("firmwareVersion", ""),
                        remoteHost = obj.optString("remoteHost", ""),
                        trustSelfSignedRemote = obj.optBoolean("trustSelfSignedRemote", false),
                        preferRemote = obj.optBoolean("preferRemote", false)
                    )
                )
            }
        }
        return RouterImportResult(list, needsPassword)
    }

    fun saveChannelScanEndpoint(routerId: String, endpoint: String) {
        if (routerId.isBlank()) return
        prefs.edit().putString("ch_scan_ep_$routerId", endpoint).apply()
    }

    fun loadChannelScanEndpoint(routerId: String): String? =
        if (routerId.isBlank()) null else prefs.getString("ch_scan_ep_$routerId", null)?.takeIf { it.isNotBlank() }

    companion object {
        private const val EXPORT_VERSION = 2
        private val _sessionEpoch = MutableStateFlow(0)
        val sessionEpoch: StateFlow<Int> = _sessionEpoch.asStateFlow()

        private fun bumpSessionEpoch() {
            _sessionEpoch.update { it + 1 }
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

    data class TrustedDeviceRecord(
        val key: String,
        val label: String,
        val macs: List<String>,
        val isTrusted: Boolean = false,
        val alert: Boolean = false
    )

    fun loadTrustedDevices(routerId: String): List<TrustedDeviceRecord> {
        if (routerId.isBlank()) return emptyList()
        val raw = prefs.getString("trusted_devices_$routerId", null) ?: return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(raw)
            val list = mutableListOf<TrustedDeviceRecord>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val key = o.optString("key", "").trim()
                if (key.isBlank()) continue
                val macArr = o.optJSONArray("macs")
                val macs = mutableListOf<String>()
                if (macArr != null) {
                    for (m in 0 until macArr.length()) {
                        val mc = macArr.optString(m, "").trim().lowercase()
                        if (mc.isNotBlank()) macs.add(mc)
                    }
                }
                val isAlert = o.optBoolean("alert", false)
                val isTrustedVal = if (o.has("isTrusted")) o.optBoolean("isTrusted", false) else !isAlert
                list.add(
                    TrustedDeviceRecord(
                        key = key,
                        label = o.optString("label", key),
                        macs = macs.distinct().take(20),
                        isTrusted = isTrustedVal,
                        alert = isAlert
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    fun saveTrustedDevices(routerId: String, records: List<TrustedDeviceRecord>) {
        if (routerId.isBlank()) return
        val arr = org.json.JSONArray()
        records.forEach { rec ->
            val macArr = org.json.JSONArray()
            rec.macs.distinct().take(20).forEach { macArr.put(it.lowercase()) }
            arr.put(
                org.json.JSONObject().apply {
                    put("key", rec.key)
                    put("label", rec.label)
                    put("macs", macArr)
                    put("isTrusted", rec.isTrusted)
                    put("alert", rec.alert)
                }
            )
        }
        prefs.edit().putString("trusted_devices_$routerId", arr.toString()).apply()
    }

    fun loadPinnedRouterRsaSha256(key: String): String? {
        if (key.isBlank()) return null
        return prefs.getString("rsa_pin_$key", null)?.takeIf { it.isNotBlank() }
    }

    fun savePinnedRouterRsaSha256(key: String, sha256Hex: String) {
        if (key.isBlank() || sha256Hex.isBlank()) return
        prefs.edit().putString("rsa_pin_$key", sha256Hex.lowercase()).apply()
    }

    fun loadDeviceHistory(routerId: String): List<com.personal.netcontrol.data.model.ConnectedDevice> {
        if (routerId.isBlank()) return emptyList()
        val raw = prefs.getString("dev_history_$routerId", null) ?: return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(raw)
            val list = mutableListOf<com.personal.netcontrol.data.model.ConnectedDevice>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val mac = o.optString("mac", "").trim().lowercase()
                if (mac.isBlank()) continue
                val connName = o.optString("conn", "UNKNOWN")
                val connType = runCatching {
                    com.personal.netcontrol.data.model.DeviceConnectionType.valueOf(connName)
                }.getOrDefault(com.personal.netcontrol.data.model.DeviceConnectionType.UNKNOWN)
                list.add(
                    com.personal.netcontrol.data.model.ConnectedDevice(
                        id = mac,
                        hostName = o.optString("name", "جهاز متصل").ifBlank { "جهاز متصل" },
                        ipAddress = o.optString("ip", ""),
                        macAddress = mac,
                        connectionType = connType,
                        isActive = false,
                        deviceTypeLabel = o.optString("typeLabel", ""),
                        vendorClassId = o.optString("vendor", ""),
                        addressSource = o.optString("addrSrc", ""),
                        isGuestWifi = o.optBoolean("guest", false),
                        lastSeenMillis = o.optLong("lastSeen", 0L)
                    )
                )
            }
            list.sortedByDescending { it.lastSeenMillis }
        }.getOrDefault(emptyList())
    }

    fun mergeDeviceHistory(
        routerId: String,
        onlineDevices: List<com.personal.netcontrol.data.model.ConnectedDevice>
    ): List<com.personal.netcontrol.data.model.ConnectedDevice> {
        if (routerId.isBlank()) return emptyList()
        val now = System.currentTimeMillis()
        val byMac = linkedMapOf<String, com.personal.netcontrol.data.model.ConnectedDevice>()
        loadDeviceHistory(routerId).forEach { byMac[it.macAddress.lowercase()] = it }
        onlineDevices.forEach { d ->
            val key = d.macAddress.lowercase()
            if (key.isBlank()) return@forEach
            val prev = byMac[key]
            byMac[key] = d.copy(
                id = key,
                macAddress = key,
                hostName = if (d.hostName.isNotBlank() && d.hostName != "جهاز متصل") d.hostName else (prev?.hostName ?: d.hostName),
                deviceTypeLabel = d.deviceTypeLabel.ifBlank { prev?.deviceTypeLabel.orEmpty() },
                vendorClassId = d.vendorClassId.ifBlank { prev?.vendorClassId.orEmpty() },
                addressSource = d.addressSource.ifBlank { prev?.addressSource.orEmpty() },
                isActive = false,
                lastSeenMillis = now
            )
        }
        val capped = byMac.values.sortedByDescending { it.lastSeenMillis }.take(150)
        persistDeviceHistory(routerId, capped)
        return capped
    }

    fun forgetDeviceHistory(routerId: String, mac: String): List<com.personal.netcontrol.data.model.ConnectedDevice> {
        if (routerId.isBlank()) return emptyList()
        val lower = mac.trim().lowercase()
        val next = loadDeviceHistory(routerId).filterNot { it.macAddress.lowercase() == lower }
        persistDeviceHistory(routerId, next)
        return next
    }

    fun loadPendingNewDevices(routerId: String): List<com.personal.netcontrol.data.model.ConnectedDevice> {
        if (routerId.isBlank()) return emptyList()
        val raw = prefs.getString("pending_new_devs_$routerId", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val mac = o.optString("mac", "").trim().lowercase()
                    if (mac.isBlank()) continue
                    add(
                        com.personal.netcontrol.data.model.ConnectedDevice(
                            id = mac,
                            hostName = o.optString("name", "جهاز جديد").ifBlank { "جهاز جديد" },
                            ipAddress = o.optString("ip", ""),
                            macAddress = mac,
                            isActive = true
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun savePendingNewDevices(routerId: String, devices: List<com.personal.netcontrol.data.model.ConnectedDevice>) {
        if (routerId.isBlank()) return
        if (devices.isEmpty()) {
            clearPendingNewDevices(routerId)
            return
        }
        val arr = JSONArray()
        devices.distinctBy { it.macAddress.lowercase() }.take(20).forEach { d ->
            arr.put(
                JSONObject().apply {
                    put("mac", d.macAddress.lowercase())
                    put("name", d.hostName)
                    put("ip", d.ipAddress)
                }
            )
        }
        prefs.edit().putString("pending_new_devs_$routerId", arr.toString()).apply()
    }

    fun clearPendingNewDevices(routerId: String) {
        if (routerId.isBlank()) return
        prefs.edit().remove("pending_new_devs_$routerId").apply()
    }

    private fun persistDeviceHistory(
        routerId: String,
        items: List<com.personal.netcontrol.data.model.ConnectedDevice>
    ) {
        val arr = org.json.JSONArray()
        items.forEach { d ->
            arr.put(
                JSONObject().apply {
                    put("mac", d.macAddress.lowercase())
                    put("name", d.hostName)
                    put("ip", d.ipAddress)
                    put("conn", d.connectionType.name)
                    put("typeLabel", d.deviceTypeLabel)
                    put("vendor", d.vendorClassId)
                    put("addrSrc", d.addressSource)
                    put("guest", d.isGuestWifi)
                    put("lastSeen", d.lastSeenMillis)
                }
            )
        }
        prefs.edit().putString("dev_history_$routerId", arr.toString()).apply()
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

    object SessionVaultLogic {
        fun keyFor(storageId: String): String = "session_enc_$storageId"

        fun save(
            storageId: String,
            sessionKey: String,
            aesKeyB64: String,
            cookieHeader: String,
            encryptFn: (String) -> String?,
            putString: (String, String) -> Unit
        ): Boolean {
            if (storageId.isBlank()) return false
            val obj = JSONObject().apply {
                put("sessionKey", sessionKey)
                put("aesKeyB64", aesKeyB64)
                put("cookieHeader", cookieHeader)
            }
            val encrypted = encryptFn(obj.toString()) ?: return false
            putString(keyFor(storageId), encrypted)
            return true
        }

        fun load(
            storageId: String,
            getString: (String) -> String?,
            decryptFn: (String) -> String?
        ): SavedZyxelSession? {
            if (storageId.isBlank()) return null
            val enc = getString(keyFor(storageId)) ?: return null
            val plain = decryptFn(enc)
            if (plain.isNullOrBlank()) return null
            return runCatching {
                val obj = JSONObject(plain)
                val sk = obj.optString("sessionKey", "")
                val ak = obj.optString("aesKeyB64", "")
                val ck = obj.optString("cookieHeader", "")
                if (sk.isBlank() && ck.isBlank()) null
                else SavedZyxelSession(sk, ak, ck)
            }.getOrNull()
        }

        fun clear(storageId: String, removeKey: (String) -> Unit) {
            if (storageId.isBlank()) return
            removeKey(keyFor(storageId))
        }

        fun clearAllForRouter(
            routerId: String,
            allKeys: Set<String>,
            removeKey: (String) -> Unit
        ) {
            if (routerId.isBlank()) return
            val exact = keyFor(routerId)
            val scopedPrefix = "${exact}|"
            allKeys.filter { it == exact || it.startsWith(scopedPrefix) }.forEach(removeKey)
        }
    }

    fun saveZyxelSession(routerId: String, sessionKey: String, aesKeyB64: String, cookieHeader: String) {
        val saved = SessionVaultLogic.save(
            storageId = routerId,
            sessionKey = sessionKey,
            aesKeyB64 = aesKeyB64,
            cookieHeader = cookieHeader,
            encryptFn = ::encrypt,
            putString = { k, v -> prefs.edit().putString(k, v).apply() }
        )
        if (saved) bumpSessionEpoch()
    }

    fun loadZyxelSession(routerId: String): SavedZyxelSession? {
        return SessionVaultLogic.load(
            storageId = routerId,
            getString = { k -> prefs.getString(k, null) },
            decryptFn = ::decrypt
        )
    }

    fun clearZyxelSession(routerId: String) {
        SessionVaultLogic.clear(routerId) { k -> prefs.edit().remove(k).apply() }
        bumpSessionEpoch()
    }

    fun clearSessionsForRouter(routerId: String) {
        if (routerId.isBlank()) return
        val editor = prefs.edit()
        SessionVaultLogic.clearAllForRouter(routerId, prefs.all.keys) { k -> editor.remove(k) }
        editor.remove("wan_traffic_$routerId")
        editor.apply()
        bumpSessionEpoch()
    }

    data class RouterTrafficSnapshot(
        val prevRx: Long,
        val prevTx: Long,
        val updatedAtMs: Long,
        val ifaceName: String = "",
        val uptimeSec: Long? = null
    )

    fun saveRouterTrafficSnapshot(
        routerId: String,
        prevRx: Long,
        prevTx: Long,
        updatedAtMs: Long,
        ifaceName: String = "",
        uptimeSec: Long? = null
    ) {
        if (routerId.isBlank()) return
        val obj = JSONObject().apply {
            put("prevRx", prevRx.coerceAtLeast(0L))
            put("prevTx", prevTx.coerceAtLeast(0L))
            put("updatedAtMs", updatedAtMs)
            put("ifaceName", ifaceName)
            if (uptimeSec != null && uptimeSec >= 0L) put("uptimeSec", uptimeSec)
        }
        prefs.edit().putString("wan_traffic_$routerId", obj.toString()).apply()
    }

    fun loadRouterTrafficSnapshot(routerId: String): RouterTrafficSnapshot? {
        if (routerId.isBlank()) return null
        val raw = prefs.getString("wan_traffic_$routerId", null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val up = if (obj.has("uptimeSec") && !obj.isNull("uptimeSec")) {
                obj.optLong("uptimeSec", -1L).takeIf { it >= 0L }
            } else null
            RouterTrafficSnapshot(
                prevRx = obj.optLong("prevRx", 0L).coerceAtLeast(0L),
                prevTx = obj.optLong("prevTx", 0L).coerceAtLeast(0L),
                updatedAtMs = obj.optLong("updatedAtMs", 0L),
                ifaceName = obj.optString("ifaceName", ""),
                uptimeSec = up
            )
        }.getOrNull()
    }
}
