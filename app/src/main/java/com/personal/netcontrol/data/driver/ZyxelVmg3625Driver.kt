package com.personal.netcontrol.data.driver

import android.util.Base64
import com.personal.netcontrol.data.model.*
import com.personal.netcontrol.data.storage.SecureStore
import com.personal.netcontrol.tools.NetworkTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyFactory
import java.security.SecureRandom
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Production OPAL WebGUI driver tuned specifically to live Zyxel VMG3625-T50B (WE Egypt, V550ABTL0b2z) logs.
 * - Full RSA + AES-256-CBC session encryption/decryption
 * - Encrypted session persistence (prevents HTTP 401 Duplicated login)
 * - Exact V550 schemas:
 *   * status.DslChannelInfo[] -> picks active entry (Status == "Up" or DownstreamCurrRate > 0)
 *   * status.WiFiInfo[] -> fallback wifiPassword lookup matching SSID & band
 *   * status.WanLanInfo[] -> active WAN IP / DNS / status lookup
 *   * lanhosts -> Object[0].lanhosts[] with X_ZYXEL_ConnectionType & Layer1Interface
 *   * wlan -> MainSSID=true, wlEnable, wlHide, band, PskDisplay, MaxAssociatedDevices, X_ZYXEL_Wireless_Mode
 *   * wan -> active VDSL/PTM interface, pppUsername, ipDnsStatic
 *   * macfilter -> MAC.Filter_Enable, MAC.Restrict, whitelist
 * - Complete secret redaction in diagnostic logs
 */
class ZyxelVmg3625Driver(
    private val profile: RouterProfile,
    private val store: SecureStore? = null,
    private val approvedRsaPinSha256: String? = null
) : RouterDriver {

    data class RsaPinPrompt(
        val storageKey: String,
        val host: String,
        val scheme: String,
        val sha256Hex: String,
        val groupedFingerprint: String,
        val isKeyChange: Boolean
    )

    @Volatile
    var pendingRsaPinConfirmation: RsaPinPrompt? = null
        private set

    override val capabilities: DriverCapabilities
        get() = DriverCapabilities(
            supportsFullApi = true,
            supportsChannelScan = true,
            supportsWifiWrite = true,
            isExperimental = profile.modelType.isExperimental
        )

    companion object {
        internal fun formatRsaFingerprintGrouped(sha256Hex: String): String =
            sha256Hex.uppercase().chunked(4).joinToString(" ")

        /**
         * Returns candidate bandwidth choices ONLY when the router JSON actually exposes a `bandwidth` key.
         * On 5GHz, 80MHz is only offered when `X_ZYXEL_AC80_Channels` is non-empty (or already active on the router).
         */
        internal fun resolveSupportedBandwidths(wlanObj: JSONObject, want5G: Boolean): List<String> {
            if (!wlanObj.has("bandwidth")) return emptyList()
            val current = wlanObj.optString("bandwidth", "").trim()
            val hasAc80 = wlanObj.optString("X_ZYXEL_AC80_Channels", "").trim().isNotEmpty()
            val base = if (want5G) {
                if (hasAc80 || current.equals("80MHz", ignoreCase = true)) {
                    listOf("20MHz", "40MHz", "80MHz")
                } else {
                    listOf("20MHz", "40MHz")
                }
            } else {
                listOf("20MHz", "40MHz")
            }
            return buildList {
                if (current.isNotBlank()) add(current)
                base.forEach { if (it !in this) add(it) }
            }
        }

        /**
         * Returns candidate SecurityMode choices ONLY when the router JSON actually exposes a `SecurityMode` key.
         * If the router provides an explicit supported list key, uses it verbatim; otherwise includes current +
         * experimental Zyxel V550 candidates (verified via readback on apply).
         */
        internal fun resolveSupportedSecurityModes(wlanObj: JSONObject): List<String> {
            if (!wlanObj.has("SecurityMode")) return emptyList()
            val current = wlanObj.optString("SecurityMode", "").trim()
            val explicitRaw = listOf("SecurityModeSupported", "PossibleSecurityModes", "SecModesSupported")
                .firstNotNullOfOrNull { k -> wlanObj.optString(k, "").trim().takeIf { it.isNotBlank() } }
            val candidates = if (explicitRaw != null) {
                explicitRaw.split(",", ";", "|").map { it.trim() }.filter { it.isNotBlank() }
            } else {
                listOf("WPA2-PSK", "WPA2WPA3-PSK", "WPA3-SAE")
            }
            return buildList {
                if (current.isNotBlank()) add(current)
                candidates.forEach { if (it !in this) add(it) }
            }
        }

        /**
         * Builds the minimal changed-only payload for `PUT /cgi-bin/Wireless?oid=wlan`,
         * including `bandwidth` and `SecurityMode` whenever they actually changed.
         */
        internal fun buildWifiChangedOnlyPayload(
            targetIndex: Int,
            config: WifiBandConfig,
            matched: JSONObject?,
            zyxelMode: String,
            existingMode: String,
            isAutoChannel: Boolean,
            explicitChannel: Int?,
            passChanged: Boolean,
            bandwidthChanged: Boolean,
            securityModeChanged: Boolean
        ): JSONObject {
            val oldSsid = matched?.optString("SSID", "").orEmpty()
            val oldEnabled = matched?.optBoolean("wlEnable", true) ?: true
            val oldHide = matched?.optBoolean("wlHide", false) ?: false
            val oldMax = matched?.optInt("MaxAssociatedDevices", 32) ?: 32
            val oldWps = matched?.optBoolean("WPSEnable", false) ?: false
            val oldAuto = matched?.optBoolean("AutoChannelEnable", false) ?: false
            val oldChannel = matched?.optInt("channel", -1) ?: -1

            return JSONObject().apply {
                put("Index", targetIndex)
                if (bandwidthChanged && !securityModeChanged) {
                    put("bandwidth", config.bandwidth.trim())
                    return@apply
                }
                if (securityModeChanged && !bandwidthChanged) {
                    put("SecurityMode", config.securityMode.trim())
                    return@apply
                }
                if (config.ssid.isNotBlank() && config.ssid != oldSsid) put("SSID", config.ssid)
                if (passChanged) {
                    if (matched?.has("PskDisplay") == true || matched == null) put("PskDisplay", config.password)
                    if (matched?.has("psk_value") == true) put("psk_value", config.password)
                }
                if (config.enabled != oldEnabled) put("wlEnable", config.enabled)
                if (config.isHidden != oldHide) put("wlHide", config.isHidden)
                if (config.maxClients != oldMax) put("MaxAssociatedDevices", config.maxClients.coerceIn(1, 32))
                if (config.wpsEnabled != oldWps) put("WPSEnable", config.wpsEnabled)
                if (zyxelMode != existingMode) put("X_ZYXEL_Wireless_Mode", zyxelMode)
                if (bandwidthChanged) put("bandwidth", config.bandwidth.trim())
                if (securityModeChanged) put("SecurityMode", config.securityMode.trim())
                if (isAutoChannel != oldAuto) put("AutoChannelEnable", isAutoChannel)
                if (!isAutoChannel && explicitChannel != null && explicitChannel > 0 && explicitChannel != oldChannel) {
                    put("channel", explicitChannel)
                }
            }
        }

        /**
         * Logs non-sensitive keys and values of a Wi-Fi payload, redacting credentials and SSID.
         */
        internal fun formatNonSensitivePayloadLog(payload: JSONObject): String {
            val redacted = setOf("PskDisplay", "psk_value", "PreSharedKey", "AutoGenPSKValue", "SSID")
            return payload.keys().asSequence().map { k ->
                if (k in redacted) "$k=<redacted>" else "$k=${payload.opt(k)}"
            }.joinToString(", ")
        }

        /**
         * Verifies post-save `wlan` JSON against requested `WifiBandConfig`.
         * Missing `bandwidth` or `SecurityMode` keys when requested are explicit verification failures.
         */
        internal fun verifyWifiFields(config: WifiBandConfig, after: JSONObject): List<String> {
            val diffs = mutableListOf<String>()
            if (config.ssid.isNotBlank() && after.optString("SSID", "") != config.ssid) {
                diffs.add("اسم الشبكة (SSID)")
            }
            val afterPass = listOf("PskDisplay", "psk_value", "PreSharedKey", "AutoGenPSKValue")
                .firstNotNullOfOrNull { after.optString(it, "").trim().takeIf { v -> v.isNotBlank() } }.orEmpty()
            if (config.password.isNotBlank() && afterPass.isNotBlank() && afterPass != config.password) {
                diffs.add("كلمة مرور الواي فاي")
            }
            if (after.has("wlEnable") && after.optBoolean("wlEnable", config.enabled) != config.enabled) {
                diffs.add("تشغيل الراديو")
            }
            if (after.has("wlHide") && after.optBoolean("wlHide", config.isHidden) != config.isHidden) {
                diffs.add("إخفاء الشبكة")
            }
            if (after.has("WPSEnable") && after.optBoolean("WPSEnable", config.wpsEnabled) != config.wpsEnabled) {
                diffs.add("WPS")
            }
            if (after.has("MaxAssociatedDevices") && after.optInt("MaxAssociatedDevices", config.maxClients) != config.maxClients) {
                diffs.add("أقصى عدد أجهزة")
            }
            val reqClean = config.channel.trim()
            val reqAuto = reqClean.isBlank() || reqClean.startsWith("Auto", ignoreCase = true)
            val reqNum = if (reqAuto) null else Regex("\\d+").find(reqClean)?.value
            val gotAuto = after.optBoolean("AutoChannelEnable", false)
            val gotNum = Regex("\\d+").find(after.optString("channel", ""))?.value
            val channelOk = if (reqAuto) gotAuto else (reqNum == null || gotNum == reqNum)
            if (!channelOk) diffs.add("القناة")

            if (config.bandwidth.isNotBlank()) {
                if (!after.has("bandwidth")) {
                    diffs.add("عرض القناة (حقل bandwidth غائب من رد ما بعد الحفظ)")
                } else {
                    val gotBw = after.optString("bandwidth", "").trim()
                    if (!gotBw.equals(config.bandwidth.trim(), ignoreCase = true)) {
                        diffs.add("عرض القناة (${config.bandwidth} ≠ $gotBw)")
                    }
                }
            }
            if (config.securityMode.isNotBlank()) {
                if (!after.has("SecurityMode")) {
                    diffs.add("وضع التشفير (حقل SecurityMode غائب من رد ما بعد الحفظ)")
                } else {
                    val gotSec = after.optString("SecurityMode", "").trim()
                    if (!gotSec.equals(config.securityMode.trim(), ignoreCase = true)) {
                        diffs.add("وضع التشفير (${config.securityMode} ≠ $gotSec)")
                    }
                }
            }
            return diffs
        }

        internal fun formatScanAgeLabel(rawScanTime: String, nowMs: Long = System.currentTimeMillis()): String {
            val cleaned = rawScanTime.trim()
            if (cleaned.isBlank()) return ""
            val patterns = listOf("yyyy-MM-dd HH:mm:ss", "yyyy/MM/dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss")
            for (p in patterns) {
                val parsedMs = runCatching {
                    java.text.SimpleDateFormat(p, java.util.Locale.US).parse(cleaned)?.time
                }.getOrNull()
                if (parsedMs != null && parsedMs <= nowMs) {
                    val diffSec = ((nowMs - parsedMs) / 1000L).coerceAtLeast(0L)
                    return when {
                        diffSec < 60L -> "منذ ${diffSec} ثانية"
                        diffSec < 3600L -> "منذ ${diffSec / 60L} دقيقة"
                        diffSec < 86400L -> "منذ ${diffSec / 3600L} ساعة"
                        else -> "منذ ${diffSec / 86400L} يوم"
                    }
                }
            }
            return cleaned
        }

        internal fun parseChTblMetrics(
            arr: JSONArray,
            is5GHz: Boolean,
            allowedChannels: List<Int>,
            sourceTag: String
        ): ChannelScanReport? {
            val objects = mutableListOf<JSONObject>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val sub = obj.optJSONArray("chTbl")
                if (sub != null && sub.length() > 0) {
                    for (j in 0 until sub.length()) {
                        sub.optJSONObject(j)?.let { objects.add(it) }
                    }
                } else {
                    objects.add(obj)
                }
            }
            if (objects.isEmpty()) return null
            val metricScoreMap = linkedMapOf<Int, ChannelScore>()
            for (obj in objects) {
                val ch = listOf("nu", "Channel", "channel", "ch", "Chan", "ChannelNumber")
                    .firstNotNullOfOrNull { k ->
                        if (obj.has(k)) obj.optString(k).trim().toIntOrNull() else null
                    } ?: continue
                val inBand = if (is5GHz) ch in 36..165 else ch in 1..13
                if (!inBand) continue
                val util = listOf("va", "Utilization", "utilization", "ChLoad", "Busy", "busy", "BusyPercent", "ChannelUtilization", "util")
                    .firstNotNullOfOrNull { k ->
                        if (obj.has(k)) obj.optString(k).trim().toDoubleOrNull() else null
                    } ?: continue
                val computedScore = (100.0 - util.coerceIn(0.0, 95.0)).toInt().coerceIn(5, 100)
                metricScoreMap[ch] = ChannelScore(ch, computedScore, 0, util)
            }
            if (metricScoreMap.size < 3) return null
            val filled = allowedChannels.map { ch ->
                metricScoreMap[ch] ?: ChannelScore(ch, 50, 0, 50.0)
            }
            val best = filled.maxByOrNull { it.score }?.channel ?: allowedChannels.first()
            return ChannelScanReport(
                band = if (is5GHz) "5GHz" else "2.4GHz",
                bestChannel = best,
                totalNetworksScanned = 0,
                scores = filled.map { it.copy(isRecommended = it.channel == best) },
                sourceLabel = "الراوتر",
                sourceDetail = "تحليل القنوات الداخلي من الراوتر ($sourceTag)"
            )
        }
    }

    private fun formatRsaFingerprintGrouped(sha256Hex: String): String =
        Companion.formatRsaFingerprintGrouped(sha256Hex)

    private val effectiveHost: String = profile.activeHost()
    private val sessionStorageKey: String = "${profile.id}|$effectiveHost"
    private val isRemoteTarget: Boolean = profile.isUsingRemote()
    @Volatile
    private var savedCookieHeader: String = store?.loadZyxelSession(sessionStorageKey)?.cookieHeader.orEmpty()
    private val client = LocalNetworkClient.buildLanClient(
        targetHost = effectiveHost,
        initialCookieHeader = savedCookieHeader,
        allowSelfSigned = isRemoteTarget && profile.trustSelfSignedRemote,
        allowCleartext = !isRemoteTarget,
        onCookieHeaderUpdate = { header ->
            savedCookieHeader = header
            val sk = sessionKey
            val ak = aesKey
            if (!sk.isNullOrBlank() && ak != null) {
                store?.saveZyxelSession(sessionStorageKey, sk, Base64.encodeToString(ak, Base64.NO_WRAP), header)
            }
        }
    )
    @Volatile
    private var effectiveScheme: String = if (profile.useHttps) "https" else "http"
    private val scheme: String get() = effectiveScheme
    private val baseUrl: String get() = "$effectiveScheme://$effectiveHost"
    @Volatile
    var usedHttpFallback: Boolean = false
        private set
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    @Volatile
    private var aesKey: ByteArray? = null
    @Volatile
    private var useAesEncryption: Boolean = false
    @Volatile
    private var sessionKey: String? = null
    @Volatile
    private var cachedModel: String = "VMG3625-T50B"
    @Volatile
    private var cachedFirmware: String = profile.firmwareVersion.ifBlank { "V550ABTL0b2z" }
    @Volatile
    private var cachedWlanRaw: JSONArray? = null
    @Volatile
    private var cachedWanObj: JSONObject? = null

    private data class CacheEntry(val data: JSONObject, val timestampMs: Long)
    private val oidCache = java.util.concurrent.ConcurrentHashMap<String, CacheEntry>()

    private fun ttlForOid(oid: String): Long = when (oid) {
        "status", "lanhosts", "Traffic_Status" -> 3_000L
        "wlan", "macfilter", "sys_log" -> 12_000L
        "dns", "nat", "qos", "lan", "wan",
        "ddns", "dyndns", "static_dhcp", "paren_ctl",
        "time", "mgmt_srv", "logset" -> 20_000L
        else -> 4_000L
    }

    private fun invalidateOid(vararg oids: String) {
        oids.forEach { oidCache.remove(it) }
    }

    // Single serialized session owner: prevents concurrent requests from crashing Zyxel's embedded HTTP server
    private val requestMutex = Mutex()
    private val reloginMutex = Mutex()
    @Volatile
    private var lastReloginAttemptMs: Long = 0L
    @Volatile
    private var chScanUnauthorized: Boolean = false

    private val logs = java.util.Collections.synchronizedList(mutableListOf<String>())
    override val diagnosticLog: List<String> get() = synchronized(logs) { logs.toList() }

    private fun log(msg: String) {
        val safe = redactSecrets(msg)
        synchronized(logs) {
            if (logs.size > 100) logs.removeAt(0)
            logs.add(safe)
        }
    }

    private fun urlWithSession(path: String): String {
        val sk = sessionKey ?: return "$baseUrl$path"
        val sep = if (path.contains("?")) "&" else "?"
        return "$baseUrl$path${sep}sessionkey=$sk"
    }

    private fun encryptAes(plainJson: String, keyBytes: ByteArray, rsaKeyPem: String? = null): JSONObject {
        val fullIv = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val cbcIv = fullIv.copyOfRange(0, 16)

        val aesCipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        aesCipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(cbcIv))
        val encryptedContent = aesCipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))

        val encKey = if (!rsaKeyPem.isNullOrBlank()) {
            val cleanPem = rsaKeyPem
                .replace("-----BEGIN PUBLIC KEY-----", "")
                .replace("-----END PUBLIC KEY-----", "")
                .replace("\\s".toRegex(), "")
            val pubBytes = Base64.decode(cleanPem, Base64.DEFAULT)
            val publicKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(pubBytes))
            val rsaCipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
            rsaCipher.init(Cipher.ENCRYPT_MODE, publicKey)
            val aesKeyB64 = Base64.encodeToString(keyBytes, Base64.NO_WRAP)
            Base64.encodeToString(rsaCipher.doFinal(aesKeyB64.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        } else ""

        return JSONObject().apply {
            put("content", Base64.encodeToString(encryptedContent, Base64.NO_WRAP))
            put("key", encKey)
            put("iv", Base64.encodeToString(fullIv, Base64.NO_WRAP))
        }
    }

    private fun decryptIfNeeded(rawBody: String): JSONObject {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return JSONObject()
        val envelope = runCatching { JSONObject(trimmed) }.getOrElse {
            log("Non-JSON: ${trimmed.take(150)}")
            return JSONObject()
        }
        val key = aesKey
        if (key != null && envelope.has("content") && envelope.has("iv")) {
            val contentB64 = envelope.optString("content", "")
            val ivB64 = envelope.optString("iv", "")
            if (contentB64.isNotBlank() && ivB64.isNotBlank()) {
                return runCatching {
                    val ivFull = Base64.decode(ivB64, Base64.DEFAULT)
                    val cbcIv = ivFull.copyOfRange(0, 16)
                    val cipherBytes = Base64.decode(contentB64, Base64.DEFAULT)
                    val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
                    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(cbcIv))
                    val decrypted = String(cipher.doFinal(cipherBytes), Charsets.UTF_8).trim()
                    if (decrypted.startsWith("[")) {
                        JSONObject().apply { put("Object", JSONArray(decrypted)) }
                    } else {
                        JSONObject(decrypted)
                    }
                }.getOrElse { e ->
                    log("AES DECRYPT FAILED: ${e.message}")
                    envelope
                }
            }
        }
        return envelope
    }

    private val UNSAFE_DISCOVERY_REGEX get() = LocalNetworkClient.UNSAFE_DISCOVERY_REGEX

    private fun redactSecrets(text: String): String {
        val withoutUrlKeys = text.replace(
            Regex("(sessionkey|csrftoken|csrf|token|auth|pass|pwd)=[^&\\s\"']+", RegexOption.IGNORE_CASE),
            "$1=***"
        )
        val withoutJsonSecrets = withoutUrlKeys.replace(
            Regex(
                "\"(sessionkey|SessionKey|CSRFToken|csrf_token|Cookie|token|wifiPassword|PreSharedKey|X_ZYXEL_Passphrase|Password|Input_Passwd|KeyPassphrase|PSK|psk_value|PskDisplay|AutoGenPSKValue|RadiusSecret|pppPassword|pppUsername|wpaPskKey|WPAPSK|passphrase|secret|SerialNumber|bssid|BSSID)\"\\s*:\\s*\"[^\"]*\"",
                RegexOption.IGNORE_CASE
            ),
            "\"$1\":\"***\""
        )
        return withoutJsonSecrets.replace(
            Regex("\"(ssid|SSID)\"\\s*:\\s*\"([^\"]{0,2})[^\"]*\"", RegexOption.IGNORE_CASE),
            "\"$1\":\"$2***\""
        )
    }

    private fun maybeUpdateSessionKey(obj: JSONObject) {
        val newSk = obj.optString("sessionkey", obj.optString("SessionKey", "")).trim()
        if (newSk.isNotBlank() && newSk != sessionKey) {
            val hadPrevious = !sessionKey.isNullOrBlank()
            sessionKey = newSk
            val ak = aesKey
            if (ak != null) {
                store?.saveZyxelSession(
                    sessionStorageKey,
                    newSk,
                    Base64.encodeToString(ak, Base64.NO_WRAP),
                    savedCookieHeader
                )
            }
            if (hadPrevious) log("sessionkey rotated")
        }
    }

    private fun summarizeOid(oid: String, data: JSONObject) {
        val first = extractArray(data).optJSONObject(0) ?: return
        when (oid) {
            "status" -> {
                val dslArr = first.optJSONArray("DslChannelInfo")
                if (dslArr != null) {
                    for (i in 0 until dslArr.length()) {
                        val d = dslArr.optJSONObject(i) ?: continue
                        if (d.optString("Status").equals("Up", true) || d.optDouble("DownstreamCurrRate", 0.0) > 0) {
                            log("DSL[$i] UP: down=${d.opt("DownstreamCurrRate")} up=${d.opt("UpstreamCurrRate")} mod=${d.optString("LinkEncapsulationUsed")}")
                        }
                    }
                }
                val wanArr = first.optJSONArray("WanLanInfo")
                if (wanArr != null) {
                    for (i in 0 until wanArr.length()) {
                        val w = wanArr.optJSONObject(i) ?: continue
                        if (w.optString("pppConnectionStatus").equals("Connected", true) || w.optBoolean("X_ZYXEL_DefaultGatewayIface", false)) {
                            val keys = mutableListOf<String>()
                            w.keys().forEach { keys.add(it) }
                            log("WAN_INFO[$i]: name=${w.optString("Name")} ppp=${w.optString("pppConnectionStatus")} keys=${keys.joinToString(",")}")
                        }
                    }
                }
            }
            "lanhosts" -> {
                val lh = first.optJSONArray("lanhosts")
                var activeCount = 0
                if (lh != null) {
                    for (i in 0 until lh.length()) {
                        if (lh.optJSONObject(i)?.optBoolean("Active", false) == true) activeCount++
                    }
                }
                log("lanhosts total=${lh?.length() ?: 0} active=$activeCount")
            }
            "Traffic_Status" -> {
                val keys = mutableListOf<String>()
                first.keys().forEach { keys.add(it) }
                log("OID[Traffic_Status] keys=$keys")
            }
        }
    }

    private suspend fun rawRequest(
        method: String,
        path: String,
        payload: JSONObject? = null,
        useSession: Boolean = true,
        encryptPayload: Boolean = true,
        verboseLog: Boolean = true,
        readTimeoutSec: Long? = null
    ): DriverResult<JSONObject> = withContext(Dispatchers.IO) {
        if (LocalNetworkClient.isUnsafeRouterPath(path)) {
            log("Blocked unsafe path in rawRequest: [$path]")
            return@withContext DriverResult.Error("تم حجب مسار غير آمن قبل إرساله للراوتر.")
        }
        requestMutex.withLock {
            val upperMethod = method.uppercase()
            val maxAttempts = if (upperMethod == "GET") 2 else 1
            var lastError: Throwable? = null
            val callClient = if (readTimeoutSec != null && readTimeoutSec > 0L) {
                client.newBuilder()
                    .readTimeout(readTimeoutSec, java.util.concurrent.TimeUnit.SECONDS)
                    .callTimeout(readTimeoutSec + 10L, java.util.concurrent.TimeUnit.SECONDS)
                    .build()
            } else {
                client
            }

            for (attempt in 1..maxAttempts) {
                var retryHttpCode: Int? = null
                try {
                    val targetUrl = if (useSession) urlWithSession(path) else "$baseUrl$path"
                    val builder = Request.Builder()
                        .url(targetUrl)
                        .header("Accept", "application/json, text/plain, */*")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .header("Referer", "$baseUrl/")
                        .header("Origin", baseUrl)

                    if (useSession && upperMethod in setOf("POST", "PUT", "DELETE")) {
                        sessionKey?.takeIf { it.isNotBlank() }?.let { sk ->
                            builder.header("CSRFToken", sk)
                        }
                    }

                    val bodyObj = if (payload != null) {
                        val key = aesKey
                        if (encryptPayload && useAesEncryption && key != null) {
                            encryptAes(payload.toString(), key)
                        } else payload
                    } else null

                    when (upperMethod) {
                        "GET" -> builder.get()
                        "POST" -> builder.post((bodyObj?.toString() ?: "{}").toRequestBody(jsonMedia))
                        "PUT" -> builder.put((bodyObj?.toString() ?: "{}").toRequestBody(jsonMedia))
                        "DELETE" -> builder.delete()
                        else -> builder.get()
                    }

                    callClient.newCall(builder.build()).execute().use { resp ->
                        val raw = resp.body?.string().orEmpty()
                        val decrypted = decryptIfNeeded(raw)
                        if (resp.isSuccessful) {
                            maybeUpdateSessionKey(decrypted)
                        }
                        val wasEncrypted = raw.contains("\"content\"") && raw.contains("\"iv\"")
                        if (verboseLog) {
                            log("$upperMethod $path -> HTTP ${resp.code} (enc=$wasEncrypted) ${redactSecrets(decrypted.toString()).take(220)}")
                        }
                        if (!resp.isSuccessful) {
                            val isRetryableGateway = upperMethod == "GET" && resp.code in setOf(502, 503, 504)
                            if (isRetryableGateway && attempt < maxAttempts) {
                                retryHttpCode = resp.code
                                return@use
                            }
                            val readable = redactSecrets(
                                if (decrypted.length() > 0) decrypted.toString() else raw
                            ).take(220)
                            val msg = when (resp.code) {
                                401 -> "HTTP 401 على $path — انتهت الجلسة"
                                403 -> "HTTP 403 على $path — صلاحيتك على الراوتر لا تسمح بهذا القسم"
                                404 -> "HTTP 404 على $path — هذا القسم غير موجود في فيرموير الراوتر"
                                504 -> "HTTP 504 على $path — الراوتر لم يرد في الوقت المحدد"
                                else -> "HTTP ${resp.code} على $path"
                            }
                            return@withLock DriverResult.Error(msg, readable, httpCode = resp.code)
                        }
                        val obj0 = extractArray(decrypted).optJSONObject(0)
                        val zcfgResult = listOf(
                            decrypted.optString("result", ""),
                            decrypted.optString("ret", ""),
                            decrypted.optString("Ret", ""),
                            obj0?.optString("Ret", "").orEmpty(),
                            obj0?.optString("ret", "").orEmpty(),
                            obj0?.optString("result", "").orEmpty()
                        ).firstOrNull { it.isNotBlank() }.orEmpty().trim()
                        if (upperMethod in setOf("POST", "PUT", "DELETE") &&
                            zcfgResult.startsWith("ZCFG_", ignoreCase = true) &&
                            !zcfgResult.equals("ZCFG_SUCCESS", ignoreCase = true)
                        ) {
                            val replyMsg = decrypted.optString("ReplyMsg", obj0?.optString("ReplyMsg", "").orEmpty()).trim()
                            val detail = if (replyMsg.isNotBlank()) "$zcfgResult ($replyMsg)" else zcfgResult
                            val readable = redactSecrets(decrypted.toString()).take(220)
                            return@withLock DriverResult.Error("رفض الراوتر التعديل: $detail", readable)
                        }
                        return@withLock DriverResult.Success(decrypted)
                    }
                    if (retryHttpCode != null) {
                        log("$upperMethod $path -> HTTP $retryHttpCode, retrying once after 600ms (same session, no relogin)...")
                        kotlinx.coroutines.delay(600L)
                        continue
                    }
                } catch (e: LocalNetworkClient.BlockedRouterPathException) {
                    val blockedMsg = e.message.orEmpty().ifBlank { "تم حجب مسار غير آمن قبل إرساله للراوتر." }
                    log("$upperMethod $path BLOCKED: $blockedMsg")
                    return@withLock DriverResult.Error(blockedMsg, blockedMsg)
                } catch (e: Throwable) {
                    lastError = e
                    val isTransientTimeout = e is java.net.SocketTimeoutException || e is java.io.InterruptedIOException
                    if (attempt < maxAttempts && isTransientTimeout) {
                        log("$upperMethod $path timeout — retrying once...")
                        kotlinx.coroutines.delay(350)
                        continue
                    }
                    break
                }
            }
            val errDetail = lastError?.message.orEmpty().ifBlank { lastError?.javaClass?.simpleName.orEmpty() }
            log("$method $path FAILED: $errDetail")
            val isSingleOid = path.contains("oid=")
            val userMsg = if (isSingleOid) {
                "فشل طلب القسم ($path): $errDetail"
            } else {
                "تعذر الاتصال بـ $effectiveHost"
            }
            DriverResult.Error(userMsg, errDetail)
        }
    }

    private suspend fun fetchCgiRawText(path: String): String? = withContext(Dispatchers.IO) {
        requestMutex.withLock {
            runCatching {
                val targetUrl = urlWithSession(path)
                val req = Request.Builder()
                    .url(targetUrl)
                    .header("Accept", "application/json, text/plain, */*")
                    .header("X-Requested-With", "XMLHttpRequest")
                    .header("Referer", "$baseUrl/")
                    .header("Origin", baseUrl)
                    .get()
                    .build()

                client.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty().trim()
                    if (!resp.isSuccessful) {
                        log("CGI $path -> HTTP ${resp.code}")
                        return@withLock null
                    }
                    val wasEncrypted = raw.contains("\"content\"") && raw.contains("\"iv\"")
                    if (raw.startsWith("{") || raw.startsWith("[")) {
                        val obj = if (raw.startsWith("[")) {
                            JSONObject().put("Object", JSONArray(raw))
                        } else {
                            decryptIfNeeded(raw)
                        }
                        maybeUpdateSessionKey(obj)
                        log("CGI $path -> HTTP ${resp.code} (enc=$wasEncrypted)")
                        val arr = extractArray(obj)
                        if (arr.length() > 0) {
                            val first = arr.optJSONObject(0)
                            if (first != null && first.has("result")) {
                                return@withLock first.optString("result", "")
                            }
                            return@withLock arr.toString()
                        }
                        return@withLock obj.optString("result", obj.toString())
                    }
                    log("CGI $path -> HTTP ${resp.code} (plain len=${raw.length})")
                    raw
                }
            }.getOrElse { e ->
                log("CGI $path FAILED: ${e.message}")
                null
            }
        }
    }

    private suspend fun reloginOnce(staleSessionKey: String?): Boolean = reloginMutex.withLock {
        val currentSk = sessionKey
        // Another caller already renewed the session while we waited
        if (!currentSk.isNullOrBlank() && currentSk != staleSessionKey) {
            return@withLock true
        }
        val now = System.currentTimeMillis()
        // Prevent login storms if the router genuinely rejects credentials or refuses sessions
        if (now - lastReloginAttemptMs < 8_000L) {
            log("relogin skipped (cooldown)")
            return@withLock false
        }
        lastReloginAttemptMs = now
        log("DAL 401 -> attempting single automatic re-login")
        oidCache.clear()
        store?.clearZyxelSession(sessionStorageKey)
        val loginRes = performFreshLogin()
        if (loginRes is DriverResult.Success) {
            log("relogin OK")
            true
        } else {
            log("relogin failed: ${(loginRes as? DriverResult.Error)?.message}")
            false
        }
    }

    private suspend fun fetchOid(oid: String, force: Boolean = false, allowRelogin: Boolean = true): JSONObject? {
        val now = System.currentTimeMillis()
        if (!force) {
            oidCache[oid]?.let {
                if (now - it.timestampMs < ttlForOid(oid)) return it.data
            }
        }
        val skBefore = sessionKey
        val r = rawRequest("GET", "/cgi-bin/DAL?oid=$oid", verboseLog = false)
        if (r is DriverResult.Success) {
            val resCode = r.data.optString("result", "ZCFG_SUCCESS")
            if (resCode == "ZCFG_SUCCESS") {
                oidCache[oid] = CacheEntry(r.data, now)
                summarizeOid(oid, r.data)
                return r.data
            } else {
                log("OID[$oid] result=$resCode msg=${r.data.optString("ReplyMsg")}")
            }
        } else if (r is DriverResult.Error) {
            log("OID[$oid] FAIL: ${r.message}")
            if (r.httpCode == 401 && allowRelogin && profile.password.isNotBlank()) {
                if (reloginOnce(skBefore)) {
                    return fetchOid(oid, force = true, allowRelogin = false)
                }
            }
        }
        return null
    }

    override suspend fun connectAndLogin(): DriverResult<RouterOverview> = withContext(Dispatchers.IO) {
        logs.clear()
        oidCache.clear()
        chScanUnauthorized = false
        log("Target: $baseUrl (mode=${if (isRemoteTarget) "REMOTE" else "LOCAL"})")

        if (profile.password.isBlank()) {
            return@withContext DriverResult.Error("يرجى إدخال كلمة مرور الدخول للراوتر أولاً.")
        }

        // Fast path: reuse an existing encrypted session to prevent HTTP 401 "Duplicated login"
        val persisted = store?.loadZyxelSession(sessionStorageKey)
        if (persisted != null && persisted.sessionKey.isNotBlank() && persisted.aesKeyB64.isNotBlank()) {
            val checkOutcome = runCatching {
                aesKey = Base64.decode(persisted.aesKeyB64, Base64.NO_WRAP)
                sessionKey = persisted.sessionKey
                useAesEncryption = true
                rawRequest("GET", "/cgi-bin/DAL?oid=status", verboseLog = false, readTimeoutSec = 45L)
            }.getOrElse { e ->
                log("Session restore error: ${e.message}")
                DriverResult.Error("تعذر الاتصال بـ ${profile.host}", e.message.orEmpty())
            }

            when (checkOutcome) {
                is DriverResult.Success -> {
                    if (checkOutcome.data.optString("result", "") == "ZCFG_SUCCESS") {
                        oidCache["status"] = CacheEntry(checkOutcome.data, System.currentTimeMillis())
                        summarizeOid("status", checkOutcome.data)
                        log("Reused existing active session!")
                        return@withContext getOverview()
                    } else {
                        log("Saved session rejected by router, logging in fresh")
                        store.clearZyxelSession(sessionStorageKey)
                    }
                }
                is DriverResult.Error -> {
                    when (checkOutcome.httpCode) {
                        401 -> {
                            log("Saved session expired (HTTP 401), logging in fresh")
                            store.clearZyxelSession(sessionStorageKey)
                        }
                        403 -> {
                            log("Saved session check returned HTTP 403 (permission/access) — keeping session")
                            return@withContext DriverResult.Error(
                                "صلاحيتك على الراوتر لا تسمح بقراءة الحالة (HTTP 403).",
                                checkOutcome.detail,
                                httpCode = 403
                            )
                        }
                        504 -> {
                            log("Saved session check timed out (HTTP 504) — keeping session, no relogin")
                            return@withContext DriverResult.Error(
                                "الراوتر لم يرد في الوقت المحدد (HTTP 504). أعد المحاولة بعد لحظة.",
                                checkOutcome.detail,
                                httpCode = 504
                            )
                        }
                        else -> {
                            // Network/timeout or other -> KEEP saved session and show tailored Arabic hint!
                            val errMsg = if (isRemoteTarget) {
                                "تعذر الوصول إلى العنوان الخارجي ($effectiveHost). تأكد من تفعيل HTTPS WAN والبورت الصحيح وعدم وجود CGNAT."
                            } else {
                                "تعذر الوصول إلى الراوتر ($effectiveHost). تأكد أنك متصل بشبكة الواي فاي وليس بيانات الهاتف (4G/5G)."
                            }
                            return@withContext DriverResult.Error(errMsg, checkOutcome.detail, httpCode = checkOutcome.httpCode)
                        }
                    }
                }
            }
        }

        when (val loginRes = performFreshLogin()) {
            is DriverResult.Error -> loginRes
            is DriverResult.Success -> getOverview()
        }
    }

    private suspend fun performFreshLogin(): DriverResult<Unit> = withContext(Dispatchers.IO) {
        sessionKey = null
        aesKey = null
        useAesEncryption = false

        val basic = rawRequest("GET", "/getBasicInformation", useSession = false, encryptPayload = false)
        if (basic is DriverResult.Success) {
            cachedModel = basic.data.optString("ModelName", cachedModel).ifBlank { cachedModel }
            cachedFirmware = basic.data.optString("SoftwareVersion", cachedFirmware).ifBlank { cachedFirmware }
        }

        var rsaRes = rawRequest("GET", "/getRSAPublickKey", useSession = false, encryptPayload = false, verboseLog = false)
        var rsaKey = when (rsaRes) {
            is DriverResult.Success -> rsaRes.data.optString("RSAPublicKey", "")
            is DriverResult.Error -> ""
        }

        // Local-only HTTP fallback when HTTPS hangs/fails on both basic info and RSA key fetch.
        // Strictly gated on HTTP returning a valid RSA public key so credentials are NEVER sent raw.
        if (basic is DriverResult.Error && rsaRes is DriverResult.Error) {
            if (!isRemoteTarget && effectiveScheme == "https") {
                val httpsErr = rsaRes.message.ifBlank { basic.message }
                log("Scheme: https failed ($httpsErr) → probing http (local only)")
                effectiveScheme = "http"
                val httpRsa = rawRequest("GET", "/getRSAPublickKey", useSession = false, encryptPayload = false, verboseLog = false)
                val httpKey = if (httpRsa is DriverResult.Success) httpRsa.data.optString("RSAPublicKey", "") else ""
                if (httpKey.contains("BEGIN PUBLIC KEY")) {
                    usedHttpFallback = true
                    rsaRes = httpRsa
                    rsaKey = httpKey
                    log("Scheme: https failed ($httpsErr) → http OK (local only, RSA verified)")
                } else {
                    effectiveScheme = "https"
                    log("Scheme: https failed ($httpsErr) → http RSA probe failed, aborting")
                    return@withContext DriverResult.Error(
                        "الراوتر مش بيرد — تعذر الوصول لصفحة الإدارة عبر HTTPS أو HTTP بمفتاح تشفير RSA. تحقق من تشغيل الراوتر واتصالك بالشبكة.",
                        detail = httpsErr
                    )
                }
            } else {
                val errMsg = (rsaRes as? DriverResult.Error)?.message.orEmpty().ifBlank { basic.message }
                log("Router unreachable: both getBasicInformation and getRSAPublickKey failed ($errMsg)")
                return@withContext DriverResult.Error(
                    "الراوتر مش بيرد — تعذر جلب المعلومات الأساسية ومفتاح التشفير. تحقق من تشغيل الراوتر واتصالك بالشبكة.",
                    detail = errMsg
                )
            }
        }

        val innerPayload = JSONObject().apply {
            put("Input_Account", profile.username.ifBlank { "admin" })
            put("Input_Passwd", Base64.encodeToString(profile.password.toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
            put("currLang", "en")
            put("RememberPassword", 0)
            put("SHA512_password", false)
        }

        var pendingHttpsPinSha256: String? = null
        val loginBody: JSONObject = if (rsaKey.contains("BEGIN PUBLIC KEY")) {
            val rsaSha256 = java.security.MessageDigest.getInstance("SHA-256")
                .digest(rsaKey.trim().toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            val pinned = store?.loadPinnedRouterRsaSha256(sessionStorageKey).orEmpty()
            if (effectiveScheme == "https") {
                val approvedMatches = !approvedRsaPinSha256.isNullOrBlank() &&
                    approvedRsaPinSha256.equals(rsaSha256, ignoreCase = true)
                if (pinned.isNotBlank() && pinned != rsaSha256) {
                    if (!approvedMatches) {
                        pendingRsaPinConfirmation = RsaPinPrompt(
                            storageKey = sessionStorageKey,
                            host = effectiveHost,
                            scheme = effectiveScheme.uppercase(),
                            sha256Hex = rsaSha256,
                            groupedFingerprint = formatRsaFingerprintGrouped(rsaSha256),
                            isKeyChange = true
                        )
                        log("Auth paused: HTTPS RSA key changed — awaiting explicit user re-pin confirmation")
                        return@withContext DriverResult.Error(
                            "تحذير أمني: بصمة مفتاح الراوتر تغيرت عن المحفوظة سابقاً. يرجى التحقق وإعادة التأكيد صراحة قبل تسجيل الدخول."
                        )
                    }
                    // Defer overwrite until POST /UserLogin succeeds.
                    pendingHttpsPinSha256 = rsaSha256
                } else if (pinned.isBlank()) {
                    if (!approvedMatches) {
                        pendingRsaPinConfirmation = RsaPinPrompt(
                            storageKey = sessionStorageKey,
                            host = effectiveHost,
                            scheme = effectiveScheme.uppercase(),
                            sha256Hex = rsaSha256,
                            groupedFingerprint = formatRsaFingerprintGrouped(rsaSha256),
                            isKeyChange = false
                        )
                        log("Auth paused: awaiting explicit user confirmation of first-use RSA key")
                        return@withContext DriverResult.Error(
                            "يرجى تأكيد بصمة مفتاح الراوتر للمرة الأولى قبل إرسال كلمة المرور."
                        )
                    }
                    // Defer saving until POST /UserLogin succeeds so failed logins never pin a key.
                    pendingHttpsPinSha256 = rsaSha256
                }
            } else {
                if (pinned.isBlank()) {
                    log("Auth refused: no pinned HTTPS RSA fingerprint for HTTP login")
                    return@withContext DriverResult.Error(
                        "لم يتم إرسال كلمة المرور عبر HTTP لأنه لا توجد بصمة مفتاح RSA محفوظة من دخول HTTPS سابق."
                    )
                }
                if (pinned != rsaSha256) {
                    log("Auth refused: HTTP RSA fingerprint mismatch against pinned HTTPS key")
                    return@withContext DriverResult.Error(
                        "تحذير أمني: بصمة مفتاح التشفير على HTTP تختلف عن المحفوظة من HTTPS — تم إيقاف تسجيل الدخول لحماية كلمة المرور."
                    )
                }
            }
            val generatedAesKey = ByteArray(32).also { SecureRandom().nextBytes(it) }
            aesKey = generatedAesKey
            useAesEncryption = true
            runCatching {
                log("Auth: RSA+AES-256-CBC (scheme=$effectiveScheme)")
                encryptAes(innerPayload.toString(), generatedAesKey, rsaKey)
            }.getOrElse {
                aesKey = null
                useAesEncryption = false
                return@withContext DriverResult.Error(
                    "تعذر تشفير بيانات الدخول بالمفتاح العام للراوتر. لن نرسل كلمة المرور بدون تشفير."
                )
            }
        } else {
            if (isRemoteTarget || effectiveScheme != "https") {
                log("Auth refused: no RSA key on ${if (isRemoteTarget) "remote" else "http"} target")
                return@withContext DriverResult.Error(
                    "الراوتر مش بيرد أو لم يرجع مفتاح تشفير RSA، ولن نرسل كلمة المرور بدون تشفير " +
                        (if (isRemoteTarget) "من خارج الشبكة" else "عبر HTTP غير المشفّر") +
                        ". فعّل HTTPS على الراوتر وحاول مجدداً."
                )
            }
            log("Auth: Plain JSON (local HTTPS, RSA key unavailable)")
            innerPayload
        }

        val loginResult = rawRequest("POST", "/UserLogin", loginBody, useSession = false, encryptPayload = false)
        when (loginResult) {
            is DriverResult.Error -> {
                val detail = loginResult.detail
                val msg = when {
                    detail.contains("Duplicated login", true) ->
                        "توجد جلسة دخول ما زالت مفتوحة على الراوتر (Duplicated login) — قد تكون جلستك السابقة من التطبيق أو من المتصفح. انتظر 1–3 دقائق ثم أعد المحاولة."
                    detail.contains("Invalid Username or Password", true) || detail.contains("Username or Password", true) ->
                        "اسم المستخدم أو كلمة المرور غير صحيحة على ($effectiveHost)."
                    detail.contains("Locked", true) ->
                        "الحساب مقفول مؤقتاً بسبب محاولات دخول متكررة ($detail). انتظر قليلاً ثم أعد المحاولة."
                    detail.isNotBlank() && detail != "{}" ->
                        "رفض الراوتر تسجيل الدخول (${loginResult.message}): $detail"
                    else ->
                        "فشل تسجيل الدخول على ($effectiveHost): ${loginResult.message}"
                }
                DriverResult.Error(msg, detail)
            }
            is DriverResult.Success -> {
                val obj = loginResult.data
                val resultCode = obj.optString("result", "")
                val sk = obj.optString("sessionkey", obj.optString("SessionKey", ""))
                if (sk.isNotBlank()) sessionKey = sk
                if (resultCode.isNotBlank() && resultCode != "ZCFG_SUCCESS") {
                    return@withContext DriverResult.Error("رفض الراوتر تسجيل الدخول ($resultCode).")
                }
                if (effectiveScheme == "https" && !pendingHttpsPinSha256.isNullOrBlank()) {
                    store?.savePinnedRouterRsaSha256(sessionStorageKey, pendingHttpsPinSha256)
                }
                val ak = aesKey
                if (!sk.isNullOrBlank() && ak != null) {
                    store?.saveZyxelSession(
                        sessionStorageKey,
                        sk,
                        Base64.encodeToString(ak, Base64.NO_WRAP),
                        savedCookieHeader
                    )
                }
                log("Login OK ($cachedModel / $cachedFirmware)")
                DriverResult.Success(Unit)
            }
        }
    }

    private fun extractArray(root: JSONObject?): JSONArray {
        if (root == null) return JSONArray()
        root.optJSONArray("Object")?.let { return it }
        root.optJSONObject("Object")?.let { return JSONArray().put(it) }
        return JSONArray().put(root)
    }

    private fun pickActiveDslChannel(statusData: JSONObject?): JSONObject {
        val rootObj = extractArray(statusData).optJSONObject(0) ?: return JSONObject()
        val arr = rootObj.optJSONArray("DslChannelInfo") ?: return JSONObject()
        val items = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
        return items.firstOrNull {
            it.optString("Status").equals("Up", true) && it.optDouble("DownstreamCurrRate", 0.0) > 0
        } ?: items.firstOrNull {
            it.optDouble("DownstreamCurrRate", 0.0) > 0
        } ?: items.firstOrNull {
            it.optString("Status").equals("Up", true)
        } ?: items.firstOrNull() ?: JSONObject()
    }

    private fun pickActiveWanLanInfo(statusData: JSONObject?): JSONObject {
        val rootObj = extractArray(statusData).optJSONObject(0) ?: return JSONObject()
        val arr = rootObj.optJSONArray("WanLanInfo") ?: return JSONObject()
        val items = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
        return items.firstOrNull {
            it.optBoolean("X_ZYXEL_DefaultGatewayIface", false) && it.optString("Status").equals("Up", true)
        } ?: items.firstOrNull {
            it.optString("pppConnectionStatus").equals("Connected", true)
        } ?: items.firstOrNull {
            it.optString("Status").equals("Up", true) && it.optString("Name").contains("VDSL", true)
        } ?: items.firstOrNull {
            it.optString("Status").equals("Up", true)
        } ?: items.firstOrNull() ?: JSONObject()
    }

    private fun normalizeMbps(raw: Double, unitRaw: String = ""): Double = when (unitRaw.trim().lowercase()) {
        "kbps", "kbit/s", "kb/s", "k" -> raw / 1000.0
        "bps", "bit/s", "b/s" -> raw / 1_000_000.0
        "mbps", "mbit/s", "mb/s", "m" -> raw
        // TR-181 DslChannelInfo rates on Zyxel V550 are defined in Kbps (confirmed: 40957 = 40.96 Mbps)
        else -> raw / 1000.0
    }
    private fun normalizeDb(raw: Double): Double = if (raw > 80.0) raw / 10.0 else raw

    private fun readDouble(obj: JSONObject, vararg keys: String): Double {
        for (k in keys) {
            if (obj.has(k)) {
                val v = obj.opt(k)
                when (v) {
                    is Number -> return v.toDouble()
                    is String -> Regex("-?[0-9]+(\\.[0-9]+)?").find(v)?.value?.toDoubleOrNull()?.let { return it }
                }
            }
        }
        return 0.0
    }

    private fun readString(obj: JSONObject, vararg keys: String): String {
        for (k in keys) {
            val v = obj.optString(k, "").trim()
            if (v.isNotBlank() && v != "null") return v
        }
        return ""
    }

    override suspend fun getOverview(): DriverResult<RouterOverview> {
        val statusData = fetchOid("status")
        val devs = (getConnectedDevices() as? DriverResult.Success)?.data.orEmpty()
        val rootObj = extractArray(statusData).optJSONObject(0) ?: JSONObject()
        val devInfo = rootObj.optJSONObject("DeviceInfo") ?: JSONObject()
        val dslObj = pickActiveDslChannel(statusData)
        val wanInfo = pickActiveWanLanInfo(statusData)
        val wlanArr = rootObj.optJSONArray("WiFiInfo")

        val guestSsid = wlanArr?.let { arr ->
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
                .firstOrNull { !it.optBoolean("X_ZYXEL_MainSSID", true) }
                ?.optString("SSID", "").orEmpty()
        }.orEmpty()

        val rxKbps = readDouble(dslObj, "DownstreamCurrRate", "CurrentDownstreamRate").toInt()
        val txKbps = readDouble(dslObj, "UpstreamCurrRate", "CurrentUpstreamRate").toInt()
        val uptimeSec = readDouble(devInfo, "UpTime").toLong()

        return DriverResult.Success(
            RouterOverview(
                modelName = readString(devInfo, "ModelName").ifBlank { cachedModel },
                firmwareVersion = readString(devInfo, "SoftwareVersion").ifBlank { cachedFirmware },
                host = profile.host,
                isConnected = true,
                uptimeText = formatUptime(uptimeSec),
                connectedCount = devs.size,
                connectionQuality = if (dslObj.optString("Status").equals("Up", true) || rxKbps > 0) "ممتاز" else "متصل",
                lanMac = readString(wanInfo, "MACAddress"),
                wanStatus = readString(wanInfo, "pppConnectionStatus", "Status").ifBlank { "متصل" },
                wanRxKbps = rxKbps,
                wanTxKbps = txKbps,
                guestSsid = guestSsid
            )
        )
    }

    private data class WlanStationMeta(
        val rssiDbm: Int? = null,
        val snrDb: Int? = null,
        val phyRateMbps: Int? = null,
        val bandHint: String = "",
        val ssidHint: String = ""
    )

    private fun parseWlanTableStations(rawText: String?): Map<String, WlanStationMeta> {
        if (rawText.isNullOrBlank()) return emptyMap()
        val out = mutableMapOf<String, WlanStationMeta>()
        val macRegex = Regex("^([0-9a-fA-F]{2}[:-]){5}[0-9a-fA-F]{2}$")

        fun readIntAny(o: JSONObject, vararg keys: String): Int? {
            for (k in keys) {
                if (!o.has(k)) continue
                val raw = o.opt(k)?.toString()?.trim().orEmpty()
                val num = Regex("-?\\d+").find(raw)?.value?.toIntOrNull()
                if (num != null) return num
            }
            return null
        }

        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> {
                    val mac = listOf("MACAddress", "MacAddr", "mac", "MAC", "PhysAddress", "StationMAC", "sta_mac")
                        .firstNotNullOfOrNull { k -> node.optString(k, "").trim().takeIf { macRegex.matches(it) } }
                    if (mac != null) {
                        val rssi = readIntAny(node, "RSSI", "rssi", "X_ZYXEL_RSSI", "SignalStrengthDbm")?.takeIf { it in -110..-1 }
                        val snr = readIntAny(node, "SNR", "snr", "X_ZYXEL_SNR")?.takeIf { it in 0..90 }
                        val rateRaw = readIntAny(node, "LastDataDownlinkRate", "TxRate", "PhyRate", "X_ZYXEL_PhyRate", "rate", "speed")
                        val rateMbps = rateRaw?.let { if (it > 10_000) it / 1000 else it }?.takeIf { it in 1..10_000 }
                        val band = node.optString("Band", node.optString("band", node.optString("OperatingFrequencyBand", "")))
                        val ssid = node.optString("SSID", node.optString("ssid", ""))
                        if (rssi != null || snr != null || rateMbps != null || band.isNotBlank() || ssid.isNotBlank()) {
                            out[mac.lowercase().replace('-', ':')] = WlanStationMeta(rssi, snr, rateMbps, band, ssid)
                        }
                    } else {
                        node.keys().forEach { k -> walk(node.opt(k)) }
                    }
                }
                is JSONArray -> for (i in 0 until node.length()) walk(node.opt(i))
            }
        }

        runCatching {
            val trimmed = rawText.trim()
            if (trimmed.startsWith("{")) walk(JSONObject(trimmed))
            else if (trimmed.startsWith("[")) walk(JSONArray(trimmed))
        }
        return out
    }

    private fun inferDeviceTypeLabel(hostName: String, vendor: String, connType: DeviceConnectionType): String {
        val hay = "$hostName $vendor".lowercase()
        return when {
            hay.contains("iphone") || hay.contains("ipad") -> "Apple"
            hay.contains("macbook") || hay.contains("imac") || hay.contains("apple") -> "Apple / Mac"
            hay.contains("android") || hay.contains("samsung") || hay.contains("galaxy") || hay.contains("sm-") -> "هاتف أندرويد"
            hay.contains("xiaomi") || hay.contains("redmi") || hay.contains("poco") -> "Xiaomi"
            hay.contains("huawei") || hay.contains("honor") -> "Huawei / Honor"
            hay.contains("oppo") || hay.contains("realme") || hay.contains("vivo") || hay.contains("oneplus") -> "هاتف ذكي"
            hay.contains("tv") || hay.contains("bravia") || hay.contains("webos") || hay.contains("tizen") || hay.contains("roku") || hay.contains("chromecast") || hay.contains("firetv") -> "تلفاز ذكي"
            hay.contains("playstation") || hay.contains("ps4") || hay.contains("ps5") || hay.contains("xbox") || hay.contains("nintendo") -> "منصة ألعاب"
            hay.contains("laptop") || hay.contains("desktop") || hay.contains("win") || hay.contains("msft") || hay.contains("ubuntu") || hay.contains("linux") || hay.contains("pc") -> "كمبيوتر / لابتوب"
            hay.contains("printer") || hay.contains("epson") || hay.contains("canon") || hay.contains("hp") || hay.contains("brother") -> "طابعة"
            hay.contains("cam") || hay.contains("hikvision") || hay.contains("dahua") || hay.contains("ezviz") || hay.contains("tuya") || hay.contains("esp") -> "جهاز ذكي / كاميرا"
            hay.contains("cisco") || hay.contains("wap") || hay.contains("repeater") || hay.contains("extender") || hay.contains("tp-link") || hay.contains("mikrotik") -> "مقوي / شبكة"
            connType == DeviceConnectionType.LAN -> "جهاز سلكي"
            else -> ""
        }
    }

    private fun inferDeviceIdentity(
        hostName: String,
        vendor: String,
        mac: String
    ): Pair<String, Int> {
        val hasName = hostName.isNotBlank() && !hostName.equals("Unknown", true) && hostName != "*"
        if (hasName) return "hostname" to 90
        if (vendor.isNotBlank()) return "dhcp_vendor" to 75
        if (OuiLookup.isRandomizedMac(mac)) return "randomized_mac" to 20
        if (OuiLookup.lookupVendor(mac) != null) return "oui" to 55
        return if (OuiLookup.normalizeMac(mac).isNotEmpty()) "mac" to 30 else "unknown" to 10
    }

    override suspend fun getConnectedDevices(): DriverResult<List<ConnectedDevice>> {
        val data = fetchOid("lanhosts")
            ?: return DriverResult.Error("تعذر قراءة قائمة الأجهزة من الراوتر.")

        // Best-effort live radio metrics from V550 WLANTable_handle (real RSSI/SNR/PHY rate)
        val wlanStations = parseWlanTableStations(fetchCgiRawText("/cgi-bin/WLANTable_handle"))
        if (wlanStations.isNotEmpty()) {
            log("WLANTable_handle enriched ${wlanStations.size} Wi-Fi station(s)")
        }

        val rootObj = extractArray(data).optJSONObject(0) ?: data
        val list = rootObj.optJSONArray("lanhosts") ?: JSONArray()
        val now = System.currentTimeMillis()
        val all = mutableListOf<ConnectedDevice>()

        for (i in 0 until list.length()) {
            val item = list.optJSONObject(i) ?: continue
            val mac = item.optString("PhysAddress", "").trim().lowercase()
            val ip = item.optString("IPAddress", "").trim()
            if (mac.isBlank() || ip.isBlank() || ip == "0.0.0.0" || ip == profile.host) continue

            val active = if (item.has("Active")) item.optBoolean("Active", true) else true
            val layer1 = item.optString("Layer1Interface", "")
            val stMeta = wlanStations[mac]
            val connStr = (item.optString("X_ZYXEL_ConnectionType") + " " + layer1 + " " + stMeta?.bandHint.orEmpty()).lowercase()
            val connType = when {
                connStr.contains("5g") || connStr.contains("ssid.5") || connStr.contains("ssid.6") || connStr.contains("ssid.7") || connStr.contains("radio.2") -> DeviceConnectionType.WIFI_5
                connStr.contains("wi-fi") || connStr.contains("wifi") || connStr.contains("wlan") || connStr.contains("ssid.") -> DeviceConnectionType.WIFI_24
                connStr.contains("ethernet") || connStr.contains("lan") -> DeviceConnectionType.LAN
                else -> DeviceConnectionType.UNKNOWN
            }

            val rawName = item.optString("HostName", "").trim()
            val vendor = item.optString("VendorClassID", "").trim()
            val displayName = when {
                rawName.isNotBlank() && !rawName.equals("Unknown", true) && rawName != "*" -> rawName
                vendor.isNotBlank() -> vendor
                else -> "جهاز متصل"
            }

            val isGuest = connStr.contains("guest") ||
                Regex("ssid\\.(2|3|4|6|7|8)\\b").containsMatchIn(layer1.lowercase()) ||
                (stMeta?.ssidHint?.contains("guest", ignoreCase = true) == true)

            val signalBars = if (item.has("X_ZYXEL_SignalStrength")) {
                item.optInt("X_ZYXEL_SignalStrength", -1).takeIf { it in 0..5 }
            } else null

            val rssiDbm = (if (item.has("X_ZYXEL_RSSI")) item.optInt("X_ZYXEL_RSSI", 0) else 0)
                .takeIf { it in -110..-1 } ?: stMeta?.rssiDbm

            val snrDb = (if (item.has("X_ZYXEL_SNR")) item.optInt("X_ZYXEL_SNR", 0) else 0)
                .takeIf { it in 1..90 } ?: stMeta?.snrDb

            val phyRateRaw = if (item.has("X_ZYXEL_PhyRate")) item.optInt("X_ZYXEL_PhyRate", 0) else 0
            val phyRateMbps = phyRateRaw.takeIf { it > 0 }?.let { if (it > 10_000) it / 1000 else it }
                ?: stMeta?.phyRateMbps

            val bytesRx = item.optLong("X_ZYXEL_BytesReceived", 0L).coerceAtLeast(0L)
            val bytesTx = item.optLong("X_ZYXEL_BytesSent", 0L).coerceAtLeast(0L)
            val leaseSec = if (item.has("LeaseTimeRemaining")) {
                item.optInt("LeaseTimeRemaining", -1).takeIf { it >= 0 }
            } else null
            val addrSrc = item.optString("AddressSource", "").trim()

            val (idSource, idConfidence) = inferDeviceIdentity(rawName, vendor, mac)
            val resolvedTypeLabel = inferDeviceTypeLabel(rawName, vendor, connType)
                .ifBlank { OuiLookup.lookupVendor(mac).orEmpty() }
            all.add(
                ConnectedDevice(
                    id = mac,
                    hostName = displayName,
                    ipAddress = ip,
                    macAddress = mac,
                    connectionType = connType,
                    isActive = active,
                    isBlocked = false,
                    signalDbm = rssiDbm,
                    deviceTypeLabel = resolvedTypeLabel,
                    vendorClassId = vendor,
                    signalBars = signalBars,
                    snrDb = snrDb,
                    phyRateMbps = phyRateMbps,
                    bytesRx = bytesRx,
                    bytesTx = bytesTx,
                    leaseRemainingSec = leaseSec,
                    addressSource = addrSrc,
                    isGuestWifi = isGuest,
                    lastSeenMillis = if (active) now else 0L,
                    identitySource = idSource,
                    confidence = idConfidence
                )
            )
        }

        // Prefer currently active devices; if router reports all inactive briefly, show DHCP lease hosts labeled clearly
        val activeOnly = all.filter { it.isActive }
        val result = (if (activeOnly.isNotEmpty()) activeOnly else all).distinctBy { it.macAddress }
        return DriverResult.Success(result)
    }

    override suspend fun getBlockedMacs(): DriverResult<List<String>> {
        val data = fetchOid("macfilter") ?: return DriverResult.Error("تعذرت قراءة قائمة الأجهزة المحظورة — أعد المحاولة.")
        val macs = mutableListOf<String>()
        val macRegex = Regex("^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$")
        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> node.keys().forEach { k ->
                    val v = node.opt(k)
                    if (v is String && macRegex.matches(v.trim())) macs.add(v.trim().lowercase())
                    else if (v is JSONObject || v is JSONArray) walk(v)
                }
                is JSONArray -> for (i in 0 until node.length()) walk(node.opt(i))
            }
        }
        walk(data)
        return DriverResult.Success(macs.distinct())
    }

    override suspend fun blockMac(mac: String): DriverResult<Unit> {
        val payload = JSONObject().apply {
            put("MACAddress", mac.uppercase())
            put("Enable", true)
            put("Action", "Deny")
        }
        invalidateOid("macfilter")
        return when (val r = rawRequest("POST", "/cgi-bin/DAL?oid=macfilter", payload)) {
            is DriverResult.Success -> DriverResult.Success(Unit)
            is DriverResult.Error -> r
        }
    }

    override suspend fun unblockMac(mac: String): DriverResult<Unit> {
        invalidateOid("macfilter")
        return when (val r = rawRequest("DELETE", "/cgi-bin/DAL?oid=macfilter&MACAddress=${mac.uppercase()}")) {
            is DriverResult.Success -> DriverResult.Success(Unit)
            is DriverResult.Error -> r
        }
    }

    override suspend fun getWifiConfig(band: String): DriverResult<WifiBandConfig> {
        val data = fetchOid("wlan") ?: return DriverResult.Error("تعذر قراءة إعدادات الواي فاي.")
        val arr = extractArray(data)
        cachedWlanRaw = arr
        val want5G = band.startsWith("5")

        val objs = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
        val chosen = objs.firstOrNull { o ->
            val b = o.optString("band", "").lowercase()
            o.optBoolean("MainSSID", false) && (if (want5G) b.contains("5") else b.contains("2.4"))
        } ?: objs.getOrNull(if (want5G) 4 else 0) ?: objs.firstOrNull()
            ?: return DriverResult.Error("لم يتم العثور على إعدادات الواي فاي للنطاق $band")

        val ssid = chosen.optString("SSID", "")
        var password = readString(chosen, "PskDisplay", "psk_value", "PreSharedKey", "AutoGenPSKValue")

        // Fallback: read exact wifiPassword directly from status.WiFiInfo matching band & SSID
        if (password.isBlank()) {
            val statusRoot = extractArray(fetchOid("status")).optJSONObject(0)
            val wifiInfoArr = statusRoot?.optJSONArray("WiFiInfo")
            if (wifiInfoArr != null) {
                for (i in 0 until wifiInfoArr.length()) {
                    val wi = wifiInfoArr.optJSONObject(i) ?: continue
                    val wiBand = wi.optString("OperatingFrequencyBand", "").lowercase()
                    val isMain = wi.optBoolean("X_ZYXEL_MainSSID", false)
                    val matchBand = if (want5G) wiBand.contains("5") else wiBand.contains("2.4")
                    if ((isMain && matchBand) || (wi.optString("SSID") == ssid && matchBand)) {
                        val p = wi.optString("wifiPassword", "").trim()
                        if (p.isNotBlank()) {
                            password = p
                            break
                        }
                    }
                }
            }
        }

        val modeRaw = chosen.optString("X_ZYXEL_Wireless_Mode", if (want5G) "11anac" else "11bgn")
        val modeLabel = when (modeRaw.lowercase()) {
            "11bgn" -> "802.11b/g/n"
            "11b" -> "802.11b"
            "11anac" -> "802.11a/n/ac"
            else -> modeRaw
        }
        val chAuto = chosen.optBoolean("AutoChannelEnable", false)
        val chVal = chosen.optString("channel", "Auto")
        val possible = chosen.optString("PossibleChannels", "")
            .split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .distinct()
            .sorted()

        val rawBandwidth = chosen.optString("bandwidth", "").trim()
        val rawSecurityMode = chosen.optString("SecurityMode", "").trim()
        val supportedBws = resolveSupportedBandwidths(chosen, want5G)
        val supportedSecs = resolveSupportedSecurityModes(chosen)

        return DriverResult.Success(
            WifiBandConfig(
                band = if (want5G) "5GHz" else "2.4GHz",
                enabled = chosen.optBoolean("wlEnable", true),
                ssid = ssid,
                password = password,
                isHidden = chosen.optBoolean("wlHide", false),
                wpsEnabled = chosen.optBoolean("WPSEnable", false),
                maxClients = chosen.optInt("MaxAssociatedDevices", 32).coerceIn(1, 64),
                channel = if (chAuto) "Auto ($chVal)" else chVal,
                standard = modeLabel,
                txPowerPercent = readDouble(chosen, "TransmitPower", "X_ZYXEL_TxPower", "TxPower").toInt().takeIf { it in 10..100 } ?: 100,
                possibleChannels = possible,
                securityMode = rawSecurityMode,
                bandwidth = rawBandwidth,
                supportedSecurityModes = supportedSecs,
                supportedBandwidths = supportedBws
            )
        )
    }

    private suspend fun verifyWifiApplied(config: WifiBandConfig, want5G: Boolean): String? {
        val fresh = fetchOid("wlan", force = true)?.let { extractArray(it) }
            ?: return "تعذرت إعادة قراءة إعدادات الواي فاي من الراوتر للتأكد من التطبيق."
        cachedWlanRaw = fresh
        val objs = (0 until fresh.length()).mapNotNull { fresh.optJSONObject(it) }
        val after = objs.firstOrNull { o ->
            val b = o.optString("band", "").lowercase()
            o.optBoolean("MainSSID", false) && (if (want5G) b.contains("5") else b.contains("2.4"))
        } ?: objs.getOrNull(if (want5G) 4 else 0)
            ?: return "لم يتم العثور على إعدادات ${config.band} في الراوتر بعد الحفظ."

        val diffs = verifyWifiFields(config, after)
        if (diffs.isEmpty()) return null
        return "الراوتر رجّع قيم مختلفة عن المطلوب: ${diffs.joinToString("، ")}. افتح صفحة الراوتر أو أرسل سجل التشخيص."
    }

    override suspend fun updateWifiConfig(config: WifiBandConfig): DriverResult<Unit> {
        val want5G = config.band.startsWith("5")
        // Always read a fresh wlan snapshot so edits made in Router WebUI are never overwritten
        invalidateOid("wlan")
        val freshArr = fetchOid("wlan", force = true)?.let { extractArray(it) }
            ?: return DriverResult.Error("تعذرت قراءة إعدادات الواي فاي الحالية من الراوتر — لم يتم التعديل.")
        cachedWlanRaw = freshArr
        val objs = (0 until freshArr.length()).mapNotNull { freshArr.optJSONObject(it) }
        val matched = objs.firstOrNull { o ->
            val b = o.optString("band", "").lowercase()
            o.optBoolean("MainSSID", false) && (if (want5G) b.contains("5") else b.contains("2.4"))
        } ?: objs.getOrNull(if (want5G) 4 else 0)

        val targetIndex = matched?.optInt("Index", if (want5G) 5 else 1) ?: if (want5G) 5 else 1
        val existingMode = matched?.optString("X_ZYXEL_Wireless_Mode", "").orEmpty()
        val zyxelMode = when (config.standard) {
            "802.11b" -> "11b"
            "802.11b/g/n" -> "11bgn"
            "802.11a/n/ac" -> "11anac"
            else -> config.standard.ifBlank { existingMode.ifBlank { if (want5G) "11anac" else "11bgn" } }
        }

        val chClean = config.channel.trim()
        val isAutoChannel = chClean.isBlank() || chClean.startsWith("Auto", ignoreCase = true)
        val explicitChannel = if (isAutoChannel) null else Regex("\\d+").find(chClean)?.value?.toIntOrNull()

        val oldAuto = matched?.optBoolean("AutoChannelEnable", false) ?: false
        val oldChannel = matched?.optInt("channel", -1) ?: -1
        val oldSsid = matched?.optString("SSID", "").orEmpty()
        val oldPass = matched?.let { readString(it, "PskDisplay", "psk_value", "PreSharedKey", "AutoGenPSKValue") }.orEmpty()
        val oldEnabled = matched?.optBoolean("wlEnable", true) ?: true
        val oldHide = matched?.optBoolean("wlHide", false) ?: false
        val oldMax = matched?.optInt("MaxAssociatedDevices", 32) ?: 32
        val oldWps = matched?.optBoolean("WPSEnable", false) ?: false
        val oldBandwidth = matched?.optString("bandwidth", "").orEmpty().trim()
        val oldSecurityMode = matched?.optString("SecurityMode", "").orEmpty().trim()
        val bandwidthChanged = config.bandwidth.isNotBlank() &&
            matched?.has("bandwidth") == true &&
            !config.bandwidth.trim().equals(oldBandwidth, ignoreCase = true)
        val securityModeChanged = config.securityMode.isNotBlank() &&
            matched?.has("SecurityMode") == true &&
            !config.securityMode.trim().equals(oldSecurityMode, ignoreCase = true)

        if (bandwidthChanged && securityModeChanged) {
            return DriverResult.Error("لا يمكن تغيير عرض القناة (Bandwidth) ووضع التشفير (SecurityMode/WPA3) معًا في حفظ واحد. غيّر قيمة واحدة فقط ثم احفظ وتحقق منها أولًا.")
        }
        val ssidChanged = config.ssid.isNotBlank() && config.ssid != oldSsid
        val passChangedEarly = config.password.isNotBlank() && config.password != oldPass
        val channelChanged = matched != null && (oldAuto != isAutoChannel || (explicitChannel != null && explicitChannel != oldChannel))
        if ((bandwidthChanged || securityModeChanged) && (ssidChanged || passChangedEarly || channelChanged)) {
            return DriverResult.Error("التغييرات التجريبية (Bandwidth / SecurityMode) يجب تطبيقها منفردة دون دمجها مع تغيير اسم الشبكة أو كلمة المرور أو القناة.")
        }

        val isChannelOnly = matched != null &&
            config.ssid == oldSsid &&
            (config.password.isBlank() || config.password == oldPass) &&
            config.enabled == oldEnabled &&
            config.isHidden == oldHide &&
            config.maxClients == oldMax &&
            config.wpsEnabled == oldWps &&
            !bandwidthChanged &&
            !securityModeChanged &&
            (oldAuto != isAutoChannel || (explicitChannel != null && explicitChannel != oldChannel))

        suspend fun verifyOrError(): DriverResult<Unit> {
            val mismatch = verifyWifiApplied(config, want5G)
            return if (mismatch == null) DriverResult.Success(Unit) else DriverResult.Error(mismatch)
        }

        // Build cloned payload preserving required V550 keys (SecurityMode, encryp, bandwidth, extcha, etc.)
        val readOnlyKeys = setOf(
            "PossibleChannels", "X_ZYXEL_UpperChannels", "X_ZYXEL_LowerChannels",
            "X_ZYXEL_AC80_Channels", "ModesSupported", "BSSID", "AutoGenPSKValue",
            "ReplyMsg", "ReplyMsgMultiLang"
        )
        val cloned = JSONObject()
        if (matched != null) {
            val keys = matched.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                if (k !in readOnlyKeys) cloned.put(k, matched.get(k))
            }
        }
        cloned.put("Index", targetIndex)
        cloned.put("band", matched?.optString("band")?.ifBlank { if (want5G) "5GHz" else "2.4GHz" } ?: if (want5G) "5GHz" else "2.4GHz")
        cloned.put("wlEnable", config.enabled)
        cloned.put("SSID", config.ssid)
        val passChanged = config.password.isNotBlank() && config.password != oldPass
        if (passChanged) {
            if (matched?.has("PskDisplay") == true || matched == null) cloned.put("PskDisplay", config.password)
            if (matched?.has("psk_value") == true) cloned.put("psk_value", config.password)
        }
        cloned.put("wlHide", config.isHidden)
        if (config.wpsEnabled != oldWps) cloned.put("WPSEnable", config.wpsEnabled)
        cloned.put("MaxAssociatedDevices", config.maxClients.coerceIn(1, 32))
        cloned.put("X_ZYXEL_Wireless_Mode", zyxelMode)
        if (bandwidthChanged) {
            cloned.put("bandwidth", config.bandwidth.trim())
        }
        if (securityModeChanged) {
            cloned.put("SecurityMode", config.securityMode.trim())
        }
        cloned.put("AutoChannelEnable", isAutoChannel)
        if (!isAutoChannel && explicitChannel != null && explicitChannel > 0) {
            cloned.put("channel", explicitChannel)
            // Keep bandwidth/extcha valid for chosen 2.4GHz/5GHz channel (e.g. ch 13 on 2.4GHz)
            if (!want5G) {
                val upperList = matched?.optString("X_ZYXEL_UpperChannels", "")
                    .orEmpty().split(",").mapNotNull { it.trim().toIntOrNull() }
                val lowerList = matched?.optString("X_ZYXEL_LowerChannels", "")
                    .orEmpty().split(",").mapNotNull { it.trim().toIntOrNull() }
                val bw = cloned.optString("bandwidth", "20MHz")
                if (bw.contains("40")) {
                    val currentExt = cloned.optString("extcha", "").lowercase()
                    val canAbove = lowerList.isEmpty() || explicitChannel in lowerList
                    val canBelow = upperList.isEmpty() || explicitChannel in upperList
                    if (currentExt.contains("above") && !canAbove && canBelow) {
                        cloned.put("extcha", "below")
                    } else if (currentExt.contains("below") && !canBelow && canAbove) {
                        cloned.put("extcha", "above")
                    } else if (!canAbove && !canBelow) {
                        cloned.put("bandwidth", "20MHz")
                    }
                }
            }
        }

        invalidateOid("wlan")
        invalidateOid("status")
        cachedWlanRaw = null

        // Strategy 0 (Official V550 WebUI flow from app.js): PUT /cgi-bin/Wireless?oid=wlan + GET /cgi-bin/Wireless?action=WlCheck
        suspend fun applyWirelessWlCheck() {
            val checkClient = client.newBuilder()
                .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
                .callTimeout(70, java.util.concurrent.TimeUnit.SECONDS)
                .build()
            runCatching {
                val req = Request.Builder()
                    .url(urlWithSession("/cgi-bin/Wireless?action=WlCheck"))
                    .header("Accept", "application/json, text/plain, */*")
                    .header("X-Requested-With", "XMLHttpRequest")
                    .header("Referer", "$baseUrl/")
                    .header("Origin", baseUrl)
                    .get()
                    .build()
                checkClient.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty().trim()
                    if (raw.startsWith("{") && raw.contains("\"content\"") && raw.contains("\"iv\"")) {
                        val dec = decryptIfNeeded(raw)
                        maybeUpdateSessionKey(dec)
                        log("WiFi WlCheck HTTP ${resp.code}: ${redactSecrets(dec.toString()).take(140)}")
                    } else {
                        log("WiFi WlCheck HTTP ${resp.code}: ${redactSecrets(raw).take(140)}")
                    }
                }
            }.onFailure { log("WiFi WlCheck warn: ${it.message}") }
        }

        if (isChannelOnly) {
            val minWl = JSONObject().apply {
                put("Index", targetIndex)
                put("AutoChannelEnable", isAutoChannel)
                if (!isAutoChannel && explicitChannel != null && explicitChannel > 0) {
                    put("channel", explicitChannel)
                }
            }
            log("WiFi S0a Wireless min: idx=$targetIndex auto=$isAutoChannel ch=${explicitChannel ?: "auto"}")
            val s0a = rawRequest("PUT", "/cgi-bin/Wireless?oid=wlan", minWl)
            if (s0a is DriverResult.Success) {
                applyWirelessWlCheck()
                return verifyOrError()
            }
        }
        val changedOnly = buildWifiChangedOnlyPayload(
            targetIndex = targetIndex,
            config = config,
            matched = matched,
            zyxelMode = zyxelMode,
            existingMode = existingMode,
            isAutoChannel = isAutoChannel,
            explicitChannel = explicitChannel,
            passChanged = passChanged,
            bandwidthChanged = bandwidthChanged,
            securityModeChanged = securityModeChanged
        )
        if (changedOnly.length() <= 1) {
            return DriverResult.Error("لم يتغيّر أي حقل فعلي لإرساله إلى الراوتر — تم إلغاء الطلب لتجنب إرسال PUT فارغ (Index فقط).")
        }
        log("WiFi S0b changed-keys: ${formatNonSensitivePayloadLog(changedOnly)}")
        val s0b = rawRequest("PUT", "/cgi-bin/Wireless?oid=wlan", changedOnly)
        if (s0b is DriverResult.Success) {
            applyWirelessWlCheck()
            return verifyOrError()
        }
        if (!passChanged && matched != null && matched.has("PskDisplay") && oldPass.isNotBlank()) {
            val wlFullPsk = JSONObject(cloned.toString()).apply { put("PskDisplay", oldPass) }
            log("WiFi S0c Wireless full+psk: idx=$targetIndex auto=$isAutoChannel ch=${explicitChannel ?: "auto"}")
            val s0c = rawRequest("PUT", "/cgi-bin/Wireless?oid=wlan", wlFullPsk)
            if (s0c is DriverResult.Success) {
                applyWirelessWlCheck()
                return verifyOrError()
            }
        }

        // Strategy 1 (Fallback): Clean minimal channel-only payload on DAL?oid=wlan
        if (isChannelOnly) {
            val minimal = JSONObject().apply {
                put("Index", targetIndex)
                put("AutoChannelEnable", isAutoChannel)
                if (!isAutoChannel && explicitChannel != null && explicitChannel > 0) {
                    put("channel", explicitChannel)
                }
            }
            log("WiFi S1 min: idx=$targetIndex auto=$isAutoChannel ch=${explicitChannel ?: "auto"}")
            val s1 = rawRequest("PUT", "/cgi-bin/DAL?oid=wlan", minimal)
            if (s1 is DriverResult.Success) {
                applyWirelessWlCheck()
                return verifyOrError()
            }
        }

        // Dump sanitized matched object (no SSID, BSSID, passwords, or RADIUS secrets) for exact debugging
        if (matched != null) {
            val redactedKeys = setOf("SSID", "PskDisplay", "psk_value", "PreSharedKey", "AutoGenPSKValue", "BSSID", "RadiusSecret", "PossibleChannels", "X_ZYXEL_UpperChannels", "X_ZYXEL_LowerChannels", "X_ZYXEL_AC80_Channels", "ModesSupported")
            val summary = buildString {
                val it = matched.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    if (k in redactedKeys) continue
                    val v = matched.opt(k)
                    val typeTag = when (v) {
                        is Boolean -> "b"
                        is Number -> "n"
                        else -> "s"
                    }
                    if (length > 0) append(", ")
                    append("$k=$v($typeTag)")
                }
            }
            log("wlan[$targetIndex] raw: {$summary}")
        }

        // Strategy 2: Core-only wlan payload (drop enterprise/RADIUS/read-only/untouched password fields)
        val coreDropKeys = setOf(
            "RadiusServerIPAddr", "RadiusServerPort", "RadiusSecret",
            "X_ZYXEL_Preauth", "X_ZYXEL_ReauthInterval",
            "upRate", "downRate", "MainSSID", "X_ZYXEL_Attribute",
            "oneSsidEnable", "X_ZYXEL_Multicast_Fwd", "IsolationEnable",
            "X_ZYXEL_BssIdIsolation", "AutoGenPSK", "RekeyingInterval"
        )
        val corePayload = JSONObject(cloned.toString()).apply {
            coreDropKeys.forEach { remove(it) }
            if (!passChanged) {
                remove("PskDisplay")
                remove("psk_value")
            }
        }
        log("WiFi S2 core: keys=${corePayload.keys().asSequence().toList().joinToString(",")}")
        val s2 = rawRequest("PUT", "/cgi-bin/DAL?oid=wlan", corePayload)
        if (s2 is DriverResult.Success) return verifyOrError()

        // Strategy 2b: Core-only with Index in query string
        val s2b = rawRequest("PUT", "/cgi-bin/DAL?oid=wlan&Index=$targetIndex", corePayload)
        if (s2b is DriverResult.Success) return verifyOrError()

        // Strategy 2c: Full clone with channel as Int, without PskDisplay (unless changed) and without extcha
        val noExtPayload = JSONObject(cloned.toString()).apply {
            if (!passChanged) {
                remove("PskDisplay")
                remove("psk_value")
            }
            remove("extcha")
            remove("oneSsidEnable")
        }
        log("WiFi S2c clone-no-ext: idx=$targetIndex auto=$isAutoChannel ch=${explicitChannel ?: "auto"}")
        val s2c = rawRequest("PUT", "/cgi-bin/DAL?oid=wlan", noExtPayload)
        if (s2c is DriverResult.Success) return verifyOrError()

        // Strategy 2d: Full clone with channel as String
        if (!isAutoChannel && explicitChannel != null && explicitChannel > 0) {
            val strChPayload = JSONObject(cloned.toString()).apply {
                if (!passChanged) {
                    remove("PskDisplay")
                    remove("psk_value")
                }
                put("channel", explicitChannel.toString())
            }
            log("WiFi S2d strCh: idx=$targetIndex chStr=$explicitChannel")
            val s2d = rawRequest("PUT", "/cgi-bin/DAL?oid=wlan", strChPayload)
            if (s2d is DriverResult.Success) return verifyOrError()
        }

        // Strategy 2f: Full clone WITH untouched PskDisplay (exact GET object, never logged)
        if (!passChanged && matched != null && matched.has("PskDisplay") && oldPass.isNotBlank()) {
            val fullWithPsk = JSONObject(cloned.toString()).apply {
                put("PskDisplay", oldPass)
            }
            log("WiFi S2f full+psk: idx=$targetIndex auto=$isAutoChannel ch=${explicitChannel ?: "auto"}")
            val s2f = rawRequest("PUT", "/cgi-bin/DAL?oid=wlan", fullWithPsk)
            if (s2f is DriverResult.Success) return verifyOrError()
        }

        // Strategy 2g: Radio-only fields (no SSID/Security/PskDisplay)
        val radioOnly = JSONObject().apply {
            put("Index", targetIndex)
            put("band", matched?.optString("band")?.ifBlank { if (want5G) "5GHz" else "2.4GHz" } ?: if (want5G) "5GHz" else "2.4GHz")
            put("AutoChannelEnable", isAutoChannel)
            if (!isAutoChannel && explicitChannel != null && explicitChannel > 0) {
                put("channel", explicitChannel)
            }
            put("bandwidth", cloned.optString("bandwidth", if (want5G) "80MHz" else "20MHz"))
            put("X_ZYXEL_Wireless_Mode", zyxelMode)
            put("extcha", cloned.opt("extcha") ?: 0)
        }
        log("WiFi S2g radio-only: keys=${radioOnly.keys().asSequence().toList().joinToString(",")}")
        val s2g = rawRequest("PUT", "/cgi-bin/DAL?oid=wlan", radioOnly)
        if (s2g is DriverResult.Success) return verifyOrError()

        // Strategy 3: Probe alternative Wi-Fi OIDs (including bare wifi_others & singleSKU variants)
        val bandStr = if (want5G) "5GHz" else "2.4GHz"
        val bandIdx = if (want5G) 1 else 0
        val othersQueries = listOf(
            "wifi_others",
            "wifi_others&band=$bandStr",
            "wifi_others&band=$bandIdx",
            "wifi_others&Index=$targetIndex",
            "wifi_others&wlIdx=$targetIndex",
            "wifi_others&singleSKU=1",
            "wifi_others&singleSKU=0",
            "wifi_others&wifiBand=${if (want5G) "5G" else "2.4G"}",
            "wifi_easy",
            "wifi_advance",
            "wlan_basic",
            "wifi_band_steering",
            "wifi_channel",
            "easymesh"
        )
        for (q in othersQueries) {
            val r = rawRequest("GET", "/cgi-bin/DAL?oid=$q", verboseLog = false)
            if (r is DriverResult.Success && r.data.optString("result") == "ZCFG_SUCCESS") {
                val arr = extractArray(r.data)
                val list = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
                if (list.isNotEmpty()) {
                    val firstKeys = list.firstOrNull()?.keys()?.asSequence()?.toList()?.joinToString(",").orEmpty()
                    log("Probe OK oid=$q count=${list.size} keys=[$firstKeys]")
                    val targetOid = q.substringBefore("&")
                    val matchObj = list.firstOrNull { o ->
                        o.optInt("Index", -1) == targetIndex ||
                            o.optString("band", "").lowercase().contains(if (want5G) "5" else "2.4")
                    } ?: list.firstOrNull()
                    if (matchObj != null && (matchObj.has("channel") || matchObj.has("AutoChannelEnable") || matchObj.has("Channel"))) {
                        val p = JSONObject(matchObj.toString()).apply {
                            readOnlyKeys.forEach { remove(it) }
                            if (has("AutoChannelEnable")) put("AutoChannelEnable", isAutoChannel)
                            if (!isAutoChannel && explicitChannel != null && explicitChannel > 0) {
                                if (has("Channel")) put("Channel", explicitChannel) else put("channel", explicitChannel)
                            }
                        }
                        log("WiFi S3 PUT oid=$targetOid idx=${p.optInt("Index", targetIndex)} auto=$isAutoChannel ch=${explicitChannel ?: "auto"}")
                        val s3 = rawRequest("PUT", "/cgi-bin/DAL?oid=$targetOid", p)
                        if (s3 is DriverResult.Success) return verifyOrError()
                    }
                } else {
                    log("Probe OK oid=$q count=0")
                }
            } else if (r is DriverResult.Success) {
                val resCode = r.data.optString("result")
                if (resCode != "ZCFG_INVALID_ARGUMENTS" || q.startsWith("wifi_others")) {
                    log("Probe oid=$q -> result=$resCode msg=${r.data.optString("ReplyMsg")}")
                }
            }
        }

        // Strategy 4 (read-only diagnostics): inspect router's own web UI HTML/JS to reveal exact channel OID & keys
        discoverWlanApiFromWebUi()

        val lastErr = (s2 as? DriverResult.Error)?.message ?: "رفض الراوتر تحديث إعدادات الواي فاي"
        return DriverResult.Error("$lastErr — تم تسجيل تفاصيل فحص الراوتر في السجل، أو يمكنك تغيير القناة من صفحة الراوتر الذكية.")
    }

    private suspend fun discoverWlanApiFromWebUi() = withContext(Dispatchers.IO) {
        val candidatePages = listOf(
            "/",
            "/pages/network/wireless/others.html",
            "/pages/network/wireless/general.html",
            "/pages/network/wireless/wifi_others.html",
            "/pages/network/wireless/channel.html",
            "/js/zHttp.js"
        )
        val foundScripts = linkedSetOf<String>()
        for (p in candidatePages) {
            val html = fetchPlainWebText(p) ?: continue
            if (p != "/" && (html.contains("oid=", true) || html.contains("AutoChannelEnable", true) || html.contains("wifi_others", true))) {
                val hits = Regex(".{0,30}(?:DAL\\?oid=[a-zA-Z0-9_]+|AutoChannelEnable|wifi_others|wlan_others|singleSKU|wlChannel).{0,35}")
                    .findAll(html).map { it.value.replace(Regex("\\s+"), " ").trim() }.distinct().take(6).toList()
                if (hits.isNotEmpty()) log("WebUI[$p]: ${hits.joinToString(" | ").take(360)}")
            }
            if (p == "/") {
                Regex("""src\s*=\s*["']([^"']+\.js[^"']*)["']""", RegexOption.IGNORE_CASE)
                    .findAll(html)
                    .map { it.groupValues[1] }
                    .forEach { s ->
                        val normalized = if (s.startsWith("/")) s else "/$s"
                        if (!normalized.contains("jquery", true) && !normalized.contains("bootstrap", true) &&
                            !normalized.contains("crypto", true) && !normalized.contains("jsencrypt", true) &&
                            !normalized.contains("vendor", true) && !normalized.contains("polyfill", true)
                        ) {
                            foundScripts.add(normalized)
                        }
                    }
                log("WebUI[/] scripts=${foundScripts.take(12).joinToString(",")}")
            }
        }
        val interestingScripts = foundScripts.filter {
            it.contains("app", true) || it.contains("main", true) || it.contains("wifi", true) ||
                it.contains("wlan", true) || it.contains("wireless", true) || it.contains("zyxel", true) ||
                it.contains("index", true) || it.contains("chunk", true)
        }.ifEmpty { foundScripts.toList() }.take(6)

        for (jsPath in interestingScripts) {
            val js = fetchPlainWebText(jsPath) ?: continue
            val hits = Regex(""".{0,24}(?:AutoChannelEnable|DAL\?oid=(?:wlan|wifi)[a-zA-Z0-9_]*|wifi_others|wlan_others|wlChannel|extcha|singleSKU).{0,32}""")
                .findAll(js)
                .map { redactSecrets(it.value.replace(Regex("\\s+"), " ").trim()) }
                .distinct()
                .take(8)
                .toList()
            if (hits.isNotEmpty()) {
                log("JS[$jsPath]: ${hits.joinToString(" || ").take(420)}")
            }
        }
    }

    private suspend fun fetchPlainWebText(path: String, maxChars: Int = 4_000_000): String? = withContext(Dispatchers.IO) {
        val normPath = path.replace("/./", "/").let { if (it.startsWith("/")) it else "/$it" }
        val fetchClient = client.newBuilder()
            .readTimeout(25, java.util.concurrent.TimeUnit.SECONDS)
            .callTimeout(35, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        runCatching {
            val req = Request.Builder()
                .url("$baseUrl$normPath")
                .header("Referer", "$baseUrl/")
                .get()
                .build()
            fetchClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val ct = resp.header("Content-Type").orEmpty().lowercase()
                if (ct.contains("image") || ct.contains("font") || ct.contains("octet")) return@withContext null
                val body = resp.body ?: return@withContext null
                val sb = StringBuilder(minOf(maxChars, 262_144))
                val buf = CharArray(8192)
                body.charStream().use { reader ->
                    while (sb.length < maxChars) {
                        val toRead = minOf(buf.size, maxChars - sb.length)
                        val n = reader.read(buf, 0, toRead)
                        if (n <= 0) break
                        sb.append(buf, 0, n)
                    }
                }
                sb.toString()
            }
        }.getOrNull()
    }

    override suspend fun scanWifiChannels(band: String): DriverResult<ChannelScanReport> = withContext(Dispatchers.IO) {
        val want5G = band.startsWith("5")
        val bandStr = if (want5G) "5GHz" else "2.4GHz"
        val bandShort = if (want5G) "5G" else "2.4G"
        val bandIdx = if (want5G) 1 else 0

        if (cachedWlanRaw == null) {
            fetchOid("wlan")?.let { cachedWlanRaw = extractArray(it) }
        }
        val objs = cachedWlanRaw?.let { arr -> (0 until arr.length()).mapNotNull { arr.optJSONObject(it) } }.orEmpty()
        val matched = objs.firstOrNull { o ->
            val b = o.optString("band", "").lowercase()
            o.optBoolean("MainSSID", false) && (if (want5G) b.contains("5") else b.contains("2.4"))
        } ?: objs.getOrNull(if (want5G) 4 else 0)

        val targetIndex = matched?.optInt("Index", if (want5G) 5 else 1) ?: if (want5G) 5 else 1
        val ownSsid = matched?.optString("SSID", "").orEmpty()
        val ownBssid = matched?.optString("BSSID", "").orEmpty()
        val defaultChannels = if (want5G) listOf(36, 40, 44, 48, 149, 153, 157, 161) else (1..13).toList()
        val allowedChannels = matched?.optString("PossibleChannels", "")
            ?.split(",")
            ?.mapNotNull { it.trim().toIntOrNull() }
            ?.distinct()
            ?.sorted()
            ?.ifEmpty { defaultChannels }
            ?: defaultChannels

        val currentChannelNum = matched?.optInt("channel", -1) ?: -1
        val isCurrentDfs = want5G && currentChannelNum in 52..144
        if (isCurrentDfs) {
            log("RouterScan: current 5GHz ch=$currentChannelNum is DFS (52-144) — official Zyxel manual notes Channel Status scan is blocked on DFS channels")
        }

        // Short-circuit if this account/firmware already refused WlChScan with HTTP 401
        if (chScanUnauthorized) {
            return@withContext DriverResult.Error(
                "فحص القنوات من داخل الراوتر غير متاح لهذا الحساب أو الفيرموير (HTTP 401). يمكنك استخدام فحص الموبايل بدلاً منه."
            )
        }

        // Official VMG3625-T50B V550 Channel Status API (extracted verbatim from router app.js)
        suspend fun fetchWirelessJson(path: String, timeoutSec: Long = 30): String? = withContext(Dispatchers.IO) {
            if (chScanUnauthorized) return@withContext null
            requestMutex.withLock {
                if (chScanUnauthorized) return@withLock null
                val scanClient = client.newBuilder()
                    .readTimeout(timeoutSec, java.util.concurrent.TimeUnit.SECONDS)
                    .callTimeout(timeoutSec + 10L, java.util.concurrent.TimeUnit.SECONDS)
                    .followRedirects(false)
                    .build()
                runCatching {
                    val req = Request.Builder()
                        .url(urlWithSession(path))
                        .header("Accept", "application/json, text/plain, */*")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .header("Referer", "$baseUrl/")
                        .header("Origin", baseUrl)
                        .get()
                        .build()
                    scanClient.newCall(req).execute().use { resp ->
                        if (resp.code == 401) {
                            chScanUnauthorized = true
                            log("WlChScan [$path] HTTP 401 — treating as permission restriction (DAL session kept)")
                            return@use null
                        }
                        if (!resp.isSuccessful) {
                            log("WlChScan [$path] HTTP ${resp.code}")
                            return@use null
                        }
                        val raw = resp.body?.string().orEmpty().trim()
                        if (raw.startsWith("{") && raw.contains("\"content\"") && raw.contains("\"iv\"")) {
                            val dec = decryptIfNeeded(raw)
                            maybeUpdateSessionKey(dec)
                            dec.toString()
                        } else {
                            raw
                        }
                    }
                }.onFailure { log("WlChScan [$path] err: ${it.message}") }.getOrNull()
            }
        }

        fun extractScanArray(rawText: String): JSONArray? {
            val trimmed = rawText.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("<html", true) || trimmed.startsWith("<!doc", true)) return null
            return runCatching {
                when {
                    trimmed.startsWith("[") -> JSONArray(trimmed)
                    trimmed.startsWith("{") -> {
                        val obj = JSONObject(trimmed)
                        val arr = extractArray(obj)
                        if (arr.length() > 0) arr else JSONArray().put(obj)
                    }
                    else -> null
                }
            }.getOrNull()
        }

        // 1) Read last scan time (1-based radioIdx preferred on V550: 1=2.4GHz, 2=5GHz, with 0 as fallback)
        val radioCandidates = if (want5G) listOf(2, 1, 0) else listOf(1, 0, 2)
        var resolvedRadioIdx = radioCandidates.first()
        var scanTimeStr = ""
        val scanBudgetMs = 45_000L
        val budgetStart = System.currentTimeMillis()
        log("WlChScan init: band=$bandStr wlanCount=${objs.size} matchedIndex=$targetIndex bandIdx=$bandIdx candidates=$radioCandidates")
        for (rc in radioCandidates) {
            if (System.currentTimeMillis() - budgetStart >= scanBudgetMs - 10_000L) break
            val scanTimeRaw = fetchWirelessJson("/cgi-bin/Wireless?action=WlGetScanTime&radioIdx=$rc", timeoutSec = 5)
            if (chScanUnauthorized) {
                return@withContext DriverResult.Error(
                    "فحص القنوات من داخل الراوتر غير متاح لهذا الحساب أو الفيرموير (HTTP 401). يمكنك استخدام فحص الموبايل بدلاً منه."
                )
            }
            if (!scanTimeRaw.isNullOrBlank()) {
                log("WlGetScanTime radio=$rc: ${redactSecrets(scanTimeRaw.replace(Regex("\\s+"), " ")).take(180)}")
                if (!scanTimeRaw.contains("ZCFG_INVALID_ARGUMENTS", true)) {
                    resolvedRadioIdx = rc
                    scanTimeStr = runCatching {
                        val jo = JSONObject(scanTimeRaw.trim())
                        val o = jo.optJSONArray("Object")?.optJSONObject(0) ?: jo
                        readString(o, "chScanTime", "ChScanTime", "time", "LastScanTime", "scanTime")
                    }.getOrNull().orEmpty()
                    break
                }
            }
        }

        // 2) Single trigger (using 1-based radioIdx order) + polled dump within remaining 45s total budget
        val remainingBudgetMs = (scanBudgetMs - (System.currentTimeMillis() - budgetStart)).coerceAtLeast(5_000L)
        val scanResult = kotlinx.coroutines.withTimeoutOrNull(remainingBudgetMs) {
            var activePath = "/cgi-bin/Wireless?action=WlChScan&radioIdx=$resolvedRadioIdx"
            var triggerBody: String? = null
            val tryOrder = (listOf(resolvedRadioIdx) + radioCandidates).distinct()
            for (rc in tryOrder) {
                val candPath = "/cgi-bin/Wireless?action=WlChScan&radioIdx=$rc"
                val resp = fetchWirelessJson(candPath, timeoutSec = 20)
                if (chScanUnauthorized) return@withTimeoutOrNull null
                log("WlChScan trigger [$candPath]: ${redactSecrets(resp.orEmpty().replace(Regex("\\s+"), " ")).take(200)}")
                if (resp != null && !resp.contains("ZCFG_INVALID_ARGUMENTS", true)) {
                    resolvedRadioIdx = rc
                    activePath = candPath
                    triggerBody = resp
                    break
                }
            }
            if (triggerBody == null) {
                val idxPath = "/cgi-bin/Wireless?action=WlChScan&index=$targetIndex"
                activePath = idxPath
                triggerBody = fetchWirelessJson(idxPath, timeoutSec = 15).also {
                    log("WlChScan trigger retry [$idxPath]: ${redactSecrets(it.orEmpty().replace(Regex("\\s+"), " ")).take(160)}")
                }
            }
            if (chScanUnauthorized) return@withTimeoutOrNull null

            extractScanArray(triggerBody.orEmpty())?.let { arr ->
                parseRouterChannelScan(
                    arr = arr,
                    is5GHz = want5G,
                    allowedChannels = allowedChannels,
                    ownSsid = ownSsid,
                    ownBssid = ownBssid,
                    sourceTag = if (scanTimeStr.isNotBlank()) "WlChScan (r=$resolvedRadioIdx) • $scanTimeStr" else "WlChScan (r=$resolvedRadioIdx)"
                )
            } ?: run {
                val dumpPath = "$activePath&dump=1"
                var parsed: ChannelScanReport? = null
                for (attempt in 1..3) {
                    if (attempt > 1) kotlinx.coroutines.delay(3_000L)
                    val dumpRaw = fetchWirelessJson(dumpPath, timeoutSec = 15)
                    if (chScanUnauthorized) return@run null
                    log("WlChScan dump#$attempt [$dumpPath] len=${dumpRaw?.length ?: 0}: ${redactSecrets(dumpRaw.orEmpty().replace(Regex("\\s+"), " ")).take(240)}")
                    parsed = dumpRaw?.let { raw ->
                        extractScanArray(raw)?.let { arr ->
                            parseRouterChannelScan(
                                arr = arr,
                                is5GHz = want5G,
                                allowedChannels = allowedChannels,
                                ownSsid = ownSsid,
                                ownBssid = ownBssid,
                                sourceTag = if (scanTimeStr.isNotBlank()) "Channel Status • $scanTimeStr" else "Channel Status"
                            )
                        }
                    }
                    if (parsed != null) break
                }
                parsed
            }
        }
        if (chScanUnauthorized) {
            return@withContext DriverResult.Error(
                "فحص القنوات من داخل الراوتر غير متاح لهذا الحساب أو الفيرموير (HTTP 401). يمكنك استخدام فحص الموبايل بدلاً منه."
            )
        }
        if (scanResult != null) {
            log("WlChScan OK: best=${scanResult.bestChannel} total=${scanResult.totalNetworksScanned}")
            return@withContext DriverResult.Success(scanResult)
        }
        val spentSec = ((System.currentTimeMillis() - budgetStart) / 1000).coerceAtLeast(1)
        log("RouterScan: WlChScan budget exceeded or unreadable after ${spentSec}s")
        if (isCurrentDfs) {
            return@withContext DriverResult.Error(
                "القناة الحالية على 5GHz ($currentChannelNum) هي قناة رادار (DFS). حسب دليل Zyxel، فحص القنوات من الراوتر يكون محجوباً عليها. غيّر القناة إلى قناة غير DFS مثل (36 أو 40 أو 44 أو 48 أو 149-161) أو استخدم فحص الموبايل بدلاً منه."
            )
        }
        if (spentSec >= 40) {
            return@withContext DriverResult.Error(
                "توقف فحص القنوات بعد انتهاء المهلة (${spentSec} ث) — قد لا يزال الراديو يكمل الفحص. انتظر لحظات قبل إعادة المحاولة أو التحديث."
            )
        }

        // Cached working OID endpoint for this router (avoids probing 42 OIDs every time)
        val knownEndpoint = store?.loadChannelScanEndpoint(profile.id)
        if (!knownEndpoint.isNullOrBlank()) {
            val r = rawRequest("GET", "/cgi-bin/DAL?oid=$knownEndpoint", verboseLog = false)
            if (r is DriverResult.Success && r.data.optString("result") == "ZCFG_SUCCESS") {
                val arr = extractArray(r.data)
                if (arr.length() > 0) {
                    parseRouterChannelScan(
                        arr = arr,
                        is5GHz = want5G,
                        allowedChannels = allowedChannels,
                        ownSsid = ownSsid,
                        ownBssid = ownBssid,
                        sourceTag = knownEndpoint
                    )?.let { return@withContext DriverResult.Success(it) }
                }
            } else {
                store?.saveChannelScanEndpoint(profile.id, "")
                log("RouterScan: cached endpoint '$knownEndpoint' no longer works")
            }
        }

        val candidateOids = listOf(
            "channel_status&band=$bandStr",
            "channel_status",
            "wifi_channel_status&band=$bandStr",
            "wifi_channel_status",
            "wifi_ch_status&band=$bandStr",
            "wifi_ch_status",
            "ch_status&band=$bandStr",
            "ch_status",
            "wlan_ch_status",
            "wlan_channel_status",
            "chan_status",
            "ChannelStatus",
            "channel_monitor",
            "wifi_channel_monitor",
            "wifi_apscan",
            "apscan",
            "wifi_channel_scan&band=$bandStr",
            "wifi_channel_scan",
            "channel_scan&band=$bandStr",
            "channel_scan",
            "site_survey&band=$bandStr",
            "site_survey&Index=$targetIndex",
            "site_survey",
            "wifi_survey&band=$bandStr",
            "wifi_survey",
            "wifi_site_survey&band=$bandStr",
            "wifi_site_survey",
            "wifi_neighbor&band=$bandStr",
            "wifi_neighbor",
            "neighbor_ap&band=$bandStr",
            "neighbor_ap",
            "wlan_scan&band=$bandStr",
            "wlan_scan",
            "wifi_scan&band=$bandStr",
            "wifi_scan",
            "channel_analysis&band=$bandStr",
            "channel_analysis",
            "wlan_survey",
            "ap_survey",
            "wifi_auto_channel",
            "wifi_diag"
        )

        for (q in candidateOids) {
            val r = rawRequest("GET", "/cgi-bin/DAL?oid=$q", verboseLog = false)
            if (r is DriverResult.Success) {
                val resCode = r.data.optString("result", "")
                if (resCode == "ZCFG_SUCCESS") {
                    val arr = extractArray(r.data)
                    if (arr.length() > 0) {
                        val firstKeys = arr.optJSONObject(0)?.keys()?.asSequence()?.toList()?.joinToString(",").orEmpty()
                        log("RouterScan OID[$q] OK count=${arr.length()} keys=[$firstKeys]")
                        parseRouterChannelScan(
                            arr = arr,
                            is5GHz = want5G,
                            allowedChannels = allowedChannels,
                            ownSsid = ownSsid,
                            ownBssid = ownBssid,
                            sourceTag = q.substringBefore("&")
                        )?.let { parsed ->
                            store?.saveChannelScanEndpoint(profile.id, q)
                            return@withContext DriverResult.Success(parsed)
                        }
                    }
                } else if (resCode.isNotBlank() && resCode != "ZCFG_INVALID_ARGUMENTS" && resCode != "ZCFG_OBJECT_NOT_FOUND") {
                    log("RouterScan OID[$q] -> $resCode (${r.data.optString("ReplyMsg")})")
                }
            }
        }

        // Run JS auto-discovery FIRST so Zyxel V550 Vue SPA finds its exact Channel Status endpoint cleanly
        val discovered = discoverChannelStatusEndpointsFromWebUi()
        for (ep in discovered) {
            if (ep.startsWith("oid:")) {
                val oid = ep.removePrefix("oid:")
                val r = rawRequest("GET", "/cgi-bin/DAL?oid=$oid", verboseLog = false)
                if (r is DriverResult.Success && r.data.optString("result") == "ZCFG_SUCCESS") {
                    val arr = extractArray(r.data)
                    log("RouterScan AutoOID[$oid] OK count=${arr.length()}")
                    if (arr.length() > 0) {
                        parseRouterChannelScan(
                            arr = arr,
                            is5GHz = want5G,
                            allowedChannels = allowedChannels,
                            ownSsid = ownSsid,
                            ownBssid = ownBssid,
                            sourceTag = oid
                        )?.let { return@withContext DriverResult.Success(it) }
                    }
                }
            } else if (ep.startsWith("/cgi-bin/")) {
                val tryUrls = if (ep.contains("?")) listOf(ep) else linkedSetOf(
                    ep,
                    "$ep?band=$resolvedRadioIdx",
                    "$ep?band=$bandIdx",
                    "$ep?band=$bandShort"
                ).toList()
                for (u in tryUrls) {
                    tryFetchAndParseRouterScanCgi(u, want5G, allowedChannels, ownSsid, ownBssid)?.let {
                        return@withContext DriverResult.Success(it)
                    }
                }
            }
        }

        // Known Zyxel V550 CGI handlers fallback (matches /cgi-bin/xDSLStatistics_handle naming convention)
        val candidateCgis = linkedSetOf(
            "/cgi-bin/channel_status_handle?band=$bandShort",
            "/cgi-bin/channel_status_handle?band=$resolvedRadioIdx",
            "/cgi-bin/channel_status_handle?band=$bandIdx",
            "/cgi-bin/channel_status_handle",
            "/cgi-bin/ChannelStatus?band=$bandShort",
            "/cgi-bin/ChannelStatus",
            "/cgi-bin/getChannelStatus?band=$resolvedRadioIdx",
            "/cgi-bin/getChannelStatus?band=$bandIdx",
            "/cgi-bin/wifi_scan_handle?band=$resolvedRadioIdx",
            "/cgi-bin/wifi_scan_handle?band=$bandIdx",
            "/cgi-bin/WiFi_Scan?band=$bandShort",
            "/cgi-bin/wifi_scan?band=$bandShort",
            "/cgi-bin/SiteSurvey?band=$resolvedRadioIdx",
            "/cgi-bin/SiteSurvey?band=$bandIdx",
            "/cgi-bin/site_survey?band=$resolvedRadioIdx",
            "/cgi-bin/site_survey?band=$bandIdx",
            "/cgi-bin/SiteSurvey",
            "/cgi-bin/channel_scan?band=$resolvedRadioIdx",
            "/cgi-bin/channel_scan?band=$bandIdx",
            "/cgi-bin/wlan_scan?band=$resolvedRadioIdx",
            "/cgi-bin/wlan_scan?band=$bandIdx"
        )
        for (cgi in candidateCgis) {
            tryFetchAndParseRouterScanCgi(cgi, want5G, allowedChannels, ownSsid, ownBssid)?.let {
                return@withContext DriverResult.Success(it)
            }
        }

        log("RouterScan: no readable router scan endpoint on $cachedModel ($cachedFirmware)")
        DriverResult.Error("لم يوفّر الراوتر واجهة فحص قنوات داخلية — تم التحويل للفحص المحسّن من الموبايل.")
    }

    private suspend fun tryFetchAndParseRouterScanCgi(
        cgi: String,
        want5G: Boolean,
        allowedChannels: List<Int>,
        ownSsid: String,
        ownBssid: String
    ): ChannelScanReport? = withContext(Dispatchers.IO) {
        if (UNSAFE_DISCOVERY_REGEX.containsMatchIn(cgi)) {
            log("RouterScan: blocked unsafe discovery path [$cgi]")
            return@withContext null
        }
        val scanClient = client.newBuilder()
            .readTimeout(24, java.util.concurrent.TimeUnit.SECONDS)
            .callTimeout(34, java.util.concurrent.TimeUnit.SECONDS)
            .followRedirects(false)
            .build()
        val rawText = runCatching {
            val req = Request.Builder()
                .url(urlWithSession(cgi))
                .header("Accept", "application/json, text/plain, */*")
                .header("X-Requested-With", "XMLHttpRequest")
                .header("Referer", "$baseUrl/")
                .header("Origin", baseUrl)
                .get()
                .build()
            scanClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val raw = resp.body?.string().orEmpty().trim()
                if (raw.startsWith("{") && raw.contains("\"content\"") && raw.contains("\"iv\"")) {
                    val dec = decryptIfNeeded(raw)
                    maybeUpdateSessionKey(dec)
                    dec.toString()
                } else {
                    raw
                }
            }
        }.getOrNull() ?: return@withContext null

        val trimmed = rawText.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("<html", true) || trimmed.startsWith("<!doc", true)) return@withContext null
        val parsedArr = runCatching {
            when {
                trimmed.startsWith("[") -> JSONArray(trimmed)
                trimmed.startsWith("{") -> {
                    val obj = JSONObject(trimmed)
                    val arr = extractArray(obj)
                    if (arr.length() > 0) arr else JSONArray().put(obj)
                }
                else -> null
            }
        }.getOrNull()
        if (parsedArr != null && parsedArr.length() > 0) {
            val firstObj = parsedArr.optJSONObject(0)
            val keys = firstObj?.keys()?.asSequence()?.toList()?.joinToString(",").orEmpty()
            val sample = redactSecrets(trimmed.replace(Regex("\\s+"), " ")).take(180)
            if (cgi.endsWith("channel_status_handle") || cgi.endsWith("ChannelStatus") || cgi.endsWith("SiteSurvey") || parsedArr.length() > 1) {
                log("RouterScan CGI[$cgi] n=${parsedArr.length()} k=[$keys] s=$sample")
            } else {
                log("RouterScan CGI[$cgi] n=${parsedArr.length()} k=[$keys]")
            }
            return@withContext parseRouterChannelScan(
                arr = parsedArr,
                is5GHz = want5G,
                allowedChannels = allowedChannels,
                ownSsid = ownSsid,
                ownBssid = ownBssid,
                sourceTag = cgi.substringAfterLast("/").substringBefore("?")
            )
        }
        if (trimmed.length in 10..4000) {
            log("RouterScan CGI[$cgi] plain len=${trimmed.length} s=${redactSecrets(trimmed.replace(Regex("\\s+"), " ")).take(140)}")
        }
        null
    }

    private suspend fun discoverChannelStatusEndpointsFromWebUi(): List<String> = withContext(Dispatchers.IO) {
        val discovered = linkedSetOf<String>()
        val allCgis = linkedSetOf<String>()
        val allWifiOids = linkedSetOf<String>()
        val scripts = linkedSetOf<String>()
        val dalOidRegex = Regex("""(?:DAL\?oid=([a-zA-Z0-9_]+)|oid\s*[:=]\s*["']([a-zA-Z0-9_]{3,40})["'])""")
        val cgiRegex = Regex("""(/cgi-bin/[a-zA-Z0-9_/?&=.-]+)""")
        val rdmRegex = Regex("""RDM_OID_[A-Z0-9_]{3,48}""")
        val kwRegex = Regex("""chan|survey|apscan|ap_scan|wifi_scan|wlan_scan|ch_status|monitor|channelstatus|chstat|neighbor|spectrum|sitesurvey|scan_result|apcount|acs|autochan""", RegexOption.IGNORE_CASE)
        val wifiKwRegex = Regex("""wifi|wlan|chan|survey|scan|ap|radio|wireless|xdsl""", RegexOption.IGNORE_CASE)

        val rootText = fetchPlainWebText("/", maxChars = 100_000)
        if (rootText != null) {
            Regex("""src\s*=\s*["']?([^"'\s>]+\.js[^"'\s>]*)["']?""", RegexOption.IGNORE_CASE)
                .findAll(rootText)
                .map { it.groupValues[1].replace("/./", "/").removePrefix("./") }
                .forEach { s ->
                    val norm = if (s.startsWith("/")) s else "/$s"
                    val low = norm.lowercase()
                    if (!low.contains("popper") && !low.contains("aes.js") && !low.contains("jquery") &&
                        !low.contains("bootstrap") && !low.contains("crypto") && !low.contains("jsencrypt") &&
                        !low.contains("polyfill") && !low.contains("vendor")
                    ) {
                        scripts.add(norm)
                    }
                }
        }
        if (scripts.isEmpty()) {
            scripts.addAll(listOf("/static/js/manifest.js", "/static/js/zyxel.js", "/static/js/app.js"))
        }
        log("RouterScan WebUI scripts=${scripts.take(12).joinToString(",")}")

        val seenScripts = mutableSetOf<String>()
        val queue = ArrayDeque(scripts.take(10))
        val nonDalCgis = linkedSetOf<String>()
        val allHandleMatches = linkedSetOf<String>()
        val interestingSnippets = linkedSetOf<String>()

        while (queue.isNotEmpty() && seenScripts.size < 14) {
            val js = queue.removeFirst()
            if (!seenScripts.add(js)) continue
            val body = fetchPlainWebText(js, maxChars = 4_000_000) ?: continue
            if (body.length == rootText?.length) continue // skip SPA index.html fallback
            val truncFlag = if (body.length >= 4_000_000) " (TRUNC)" else ""
            log("RouterScan JS[$js] OK len=${body.length}$truncFlag")

            for (m in cgiRegex.findAll(body)) {
                val cgi = m.groupValues[1].trimEnd('"', '\'', ',', ')', ']')
                if (cgi.length in 9..90) {
                    allCgis.add(cgi)
                    if (!cgi.startsWith("/cgi-bin/DAL")) {
                        nonDalCgis.add(cgi)
                    }
                }
                if (kwRegex.containsMatchIn(cgi) && !cgi.contains("DAL")) discovered.add(cgi)
                if (cgi.contains("Wireless", true) || cgi.contains("WiFi", true) || cgi.contains("WLAN", true) || cgi.contains("Scan", true)) {
                    discovered.add(cgi)
                }
            }
            for (m in dalOidRegex.findAll(body)) {
                val oid = m.groupValues[1].ifBlank { m.groupValues[2] }
                if (oid.isNotBlank() && wifiKwRegex.containsMatchIn(oid)) allWifiOids.add(oid)
                if (oid.isNotBlank() && kwRegex.containsMatchIn(oid)) discovered.add("oid:$oid")
            }
            for (m in rdmRegex.findAll(body)) {
                val rdm = m.value
                if (kwRegex.containsMatchIn(rdm)) interestingSnippets.add("RDM:$rdm")
            }

            // Capture ALL *_handle / Wireless?action= / EXT_PRI names related to Wi-Fi/Channel
            Regex("""[a-zA-Z0-9_]*[Hh]andle\b""").findAll(body).forEach { m ->
                val t = m.value
                if (t.length in 8..40 && !t.startsWith("_") && (t.contains("chan", true) || t.contains("wl", true) || t.contains("wi", true) || t.contains("ap", true) || t.contains("scan", true) || t.contains("stat", true) || t.contains("ch", true) || t.contains("site", true))) {
                    allHandleMatches.add(t)
                }
            }

            // Skip i18n dictionary at top of app.js (~0..100KB) so we hit ACTUAL Vue component code!
            if (js.contains("app.js", true) && body.length > 150_000) {
                val codeStart = 120_000
                // Find EVERY occurrence of ChannelStatus / channel_status / Wireless? / wifi_others in real code
                val codeProbes = listOf(
                    "ChannelStatus" to 4,
                    "channel_status" to 3,
                    "Wireless?" to 4,
                    "WlCheck" to 2,
                    "wifi_others" to 2,
                    "EXT_PRI" to 6
                )
                for ((term, maxHits) in codeProbes) {
                    var pos = codeStart
                    var hits = 0
                    while (hits < maxHits && interestingSnippets.size < 22) {
                        val idx = body.indexOf(term, startIndex = pos, ignoreCase = false)
                        if (idx < 0) break
                        pos = idx + term.length
                        // Filter EXT_PRI to only Wi-Fi/Channel/WLAN/Monitor entries
                        val s = (idx - 70).coerceAtLeast(0)
                        val e = (idx + term.length + 140).coerceAtMost(body.length)
                        val snip = redactSecrets(body.substring(s, e).replace(Regex("\\s+"), " "))
                        if (term == "EXT_PRI" && !Regex("chan|wifi|wlan|wire|survey|scan|ap|radio", RegexOption.IGNORE_CASE).containsMatchIn(snip)) {
                            continue
                        }
                        interestingSnippets.add("$term@$idx=> $snip")
                        hits++
                    }
                }
            }
        }

        if (nonDalCgis.isNotEmpty()) {
            log("RouterScan NON_DAL_CGI(${nonDalCgis.size}): ${nonDalCgis.joinToString(",")}")
        }
        if (allHandleMatches.isNotEmpty()) {
            log("RouterScan HANDLES(${allHandleMatches.size}): ${allHandleMatches.take(25).joinToString(",")}")
        }
        if (allWifiOids.isNotEmpty()) {
            log("RouterScan WIFI_OID(${allWifiOids.size}): ${allWifiOids.take(30).joinToString(",")}")
        }
        for (sn in interestingSnippets.take(20)) {
            log("RouterScan CODE $sn")
        }
        if (discovered.isNotEmpty()) {
            log("RouterScan AutoDiscover: ${discovered.take(15).joinToString(",")}")
        } else {
            log("RouterScan AutoDiscover: no direct channel/survey endpoint matched")
        }
        discovered.toList().take(12)
    }

    private fun parseRouterChannelScan(
        arr: JSONArray,
        is5GHz: Boolean,
        allowedChannels: List<Int>,
        ownSsid: String,
        ownBssid: String,
        sourceTag: String
    ): ChannelScanReport? {
        Companion.parseChTblMetrics(arr, is5GHz, allowedChannels, sourceTag)?.let { return it }
        val objects = mutableListOf<JSONObject>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            // Flatten common nested survey/neighbor/channel arrays inside Object[0]
            var expanded = false
            for (nestedKey in listOf(
                "NeighborAP", "neighbor", "neighbors", "APList", "apList", "ScanResult", "results",
                "Channels", "channels", "SiteSurvey", "survey", "ChannelStatus", "channelStatus",
                "apCountList", "data", "list", "chScanData", "WiFiChScanGetData", "channelList",
                "chList", "chTbl", "result", "Object", "table", "rows", "items"
            )) {
                val sub = obj.optJSONArray(nestedKey)
                if (sub != null && sub.length() > 0) {
                    for (j in 0 until sub.length()) {
                        sub.optJSONObject(j)?.let { objects.add(it) }
                    }
                    expanded = true
                }
            }
            if (!expanded) objects.add(obj)
        }
        if (objects.isEmpty()) return null

        // Format A: Per-channel utilization / busy / noise / score metrics reported directly by the router
        val metricScoreMap = linkedMapOf<Int, ChannelScore>()
        for (obj in objects) {
            val ch = readIntOrNull(obj, "nu", "Channel", "channel", "ch", "Chan", "ChannelNumber") ?: continue
            val inBand = if (is5GHz) ch in 36..165 else ch in 1..13
            if (!inBand) continue
            val util = readDoubleOrNull(obj, "va", "Utilization", "utilization", "ChLoad", "Busy", "busy", "BusyPercent", "ChannelUtilization", "util")
            val scoreDirect = readDoubleOrNull(obj, "Score", "score", "Quality", "quality", "ChannelQuality", "chScore", "rank")
            val noise = readDoubleOrNull(obj, "Noise", "noise", "NoiseFloor")
            val count = readIntOrNull(obj, "APCount", "apCount", "ap_count", "Count", "count", "NumAP", "BssCount", "ap", "apNum", "APNum", "cnt", "num") ?: 0
            if (util != null || scoreDirect != null || noise != null) {
                val computedScore = when {
                    scoreDirect != null -> scoreDirect.roundToInt().coerceIn(5, 100)
                    util != null -> (100.0 - util.coerceIn(0.0, 95.0)).roundToInt().coerceIn(5, 100)
                    noise != null -> ((noise.coerceIn(-100.0, -50.0) + 100.0) * 2.0).let { (100.0 - it) }.roundToInt().coerceIn(5, 100)
                    else -> continue
                }
                val load = util ?: (100.0 - computedScore)
                metricScoreMap[ch] = ChannelScore(ch, computedScore, count, load)
            }
        }
        if (metricScoreMap.size >= 3) {
            val filled = allowedChannels.map { ch ->
                metricScoreMap[ch] ?: ChannelScore(ch, 50, 0, 50.0)
            }
            val best = filled.maxByOrNull { it.score }?.channel ?: allowedChannels.first()
            return ChannelScanReport(
                band = if (is5GHz) "5GHz" else "2.4GHz",
                bestChannel = best,
                totalNetworksScanned = filled.sumOf { it.nearbyCount },
                scores = filled.map { it.copy(isRecommended = it.channel == best) },
                sourceLabel = "الراوتر",
                sourceDetail = "تحليل القنوات الداخلي من الراوتر ($sourceTag)"
            )
        }

        // Format B: Neighbor AP / Site Survey list — score using the shared bandwidth-aware RF engine
        val aps = mutableListOf<NetworkTools.ScannedAp>()
        for (obj in objects) {
            val chRaw = readIntOrNull(obj, "nu", "Channel", "channel", "ch", "Chan", "PrimaryChannel") ?: continue
            val rssiRaw = readDoubleOrNull(obj, "RSSI", "rssi", "Signal", "signal", "Level", "level", "SignalStrength", "Power") ?: continue
            // Convert 0..100 signal% into approximate dBm if router reports percentage
            val rssiDbm = if (rssiRaw in 1.0..100.0) (-100.0 + rssiRaw * 0.65).roundToInt() else rssiRaw.roundToInt()
            val bwRaw = obj.optString("Bandwidth", obj.optString("bandwidth", obj.optString("BW", obj.optString("ChannelWidth", "20"))))
            val bwMhz = Regex("\\d+").find(bwRaw)?.value?.toIntOrNull() ?: 20
            aps.add(
                NetworkTools.ScannedAp(
                    channel = chRaw,
                    rssiDbm = rssiDbm,
                    bandwidthMhz = bwMhz,
                    ssid = readString(obj, "SSID", "ssid", "Name"),
                    bssid = readString(obj, "BSSID", "bssid", "MACAddress", "Mac", "MAC")
                )
            )
        }
        if (aps.isNotEmpty()) {
            return NetworkTools.scoreChannelsFromAps(
                is5GHz = is5GHz,
                allowedChannels = allowedChannels,
                aps = aps,
                ownSsid = ownSsid,
                ownBssid = ownBssid,
                sourceLabel = "الراوتر",
                sourceDetail = "مسح الشبكات المجاورة من داخل الراوتر ($sourceTag)"
            )
        }

        // Format C: Zyxel Channel Status AP-count-only table (matches Zyxel's "Channel Scan Result" chart!)
        val apCounts = linkedMapOf<Int, Int>()
        for (obj in objects) {
            val ch = readIntOrNull(obj, "nu", "Channel", "channel", "ch", "Chan", "ChannelNumber")
            val cnt = readIntOrNull(obj, "APCount", "apCount", "ap_count", "Count", "count", "NumAP", "BssCount", "APs", "num", "ap", "apNum", "APNum", "cnt", "value", "val", "total", "bss")
            if (ch != null && cnt != null && (if (is5GHz) ch in 36..165 else ch in 1..13)) {
                apCounts[ch] = cnt.coerceAtLeast(0)
            } else {
                // Also support flat map objects like {"1": 1, "2": 0, ...} or {"ch1": 1, "ch2": 0, ...}
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val m = Regex("^(?:ch(?:annel)?_?)?(\\d{1,3})$", RegexOption.IGNORE_CASE).matchEntire(k.trim()) ?: continue
                    val chNum = m.groupValues[1].toIntOrNull() ?: continue
                    val inBand = if (is5GHz) chNum in 36..165 else chNum in 1..13
                    if (!inBand) continue
                    val v = obj.opt(k)
                    val parsedCnt = when (v) {
                        is Number -> v.toInt()
                        is String -> v.trim().toIntOrNull()
                        else -> null
                    } ?: continue
                    if (parsedCnt in 0..200) apCounts[chNum] = parsedCnt
                }
            }
        }
        if (apCounts.size >= 3) {
            val rawScores = allowedChannels.map { ch ->
                var load = 0.0
                for ((otherCh, cnt) in apCounts) {
                    if (cnt <= 0) continue
                    val diff = kotlin.math.abs(ch - otherCh)
                    val overlap = if (is5GHz) {
                        if (diff == 0) 1.0 else 0.0
                    } else {
                        when (diff) {
                            0 -> 1.0
                            1 -> 0.78
                            2 -> 0.55
                            3 -> 0.30
                            4 -> 0.12
                            else -> 0.0
                        }
                    }
                    load += cnt * overlap
                }
                val bonus = if (!is5GHz && ch in setOf(1, 6, 11)) -0.15 else if (is5GHz && ch in setOf(36, 40, 44, 48)) -0.08 else 0.0
                val eff = (load + bonus).coerceAtLeast(0.0)
                val scoreInt = (100.0 / (1.0 + load * 0.42)).roundToInt().coerceIn(5, 100)
                Triple(ch, ChannelScore(ch, scoreInt, apCounts[ch] ?: 0, load), eff)
            }
            val best = rawScores.minByOrNull { it.third }?.first ?: allowedChannels.first()
            return ChannelScanReport(
                band = if (is5GHz) "5GHz" else "2.4GHz",
                bestChannel = best,
                totalNetworksScanned = apCounts.values.sum(),
                scores = rawScores.map { (_, cs, _) -> cs.copy(isRecommended = cs.channel == best) },
                sourceLabel = "الراوتر",
                sourceDetail = "مطابق لنتيجة Channel Status داخل الراوتر ($sourceTag)"
            )
        }
        return null
    }

    private fun readIntOrNull(obj: JSONObject, vararg keys: String): Int? {
        for (k in keys) {
            if (!obj.has(k) || obj.isNull(k)) continue
            val v = obj.opt(k)
            val parsed = when (v) {
                is Number -> v.toInt()
                is String -> Regex("-?\\d+").find(v.trim())?.value?.toIntOrNull()
                else -> null
            }
            if (parsed != null) return parsed
        }
        return null
    }

    private fun readDoubleOrNull(obj: JSONObject, vararg keys: String): Double? {
        for (k in keys) {
            if (!obj.has(k) || obj.isNull(k)) continue
            val v = obj.opt(k)
            val parsed = when (v) {
                is Number -> v.toDouble()
                is String -> Regex("-?\\d+(?:\\.\\d+)?").find(v.trim())?.value?.toDoubleOrNull()
                else -> null
            }
            if (parsed != null) return parsed
        }
        return null
    }

    private data class ParsedXdslStats(
        val status: String = "",
        val modulation: String = "",
        val annexMode: String = "",
        val uptimeText: String = "",
        val downMbps: Double = 0.0,
        val upMbps: Double = 0.0,
        val maxDownMbps: Double = 0.0,
        val maxUpMbps: Double = 0.0,
        val snrDownDb: Double = 0.0,
        val snrUpDb: Double = 0.0,
        val attnDownDb: Double = 0.0,
        val attnUpDb: Double = 0.0,
        val crcDown: Int = 0,
        val crcUp: Int = 0,
        val fecDown: Int = 0,
        val fecUp: Int = 0,
        val hecDown: Int = 0,
        val hecUp: Int = 0,
        val outputPowerDownDbm: Double = 0.0,
        val outputPowerUpDbm: Double = 0.0,
        val capacityPercentDown: Int = 0,
        val capacityPercentUp: Int = 0,
        val channelType: String = ""
    )

    private fun parsePairNumbers(line: String): Pair<Double, Double>? {
        val afterColon = line.substringAfter(":", line)
        val nums = Regex("-?[0-9]+(?:\\.[0-9]+)?")
            .findAll(afterColon)
            .mapNotNull { it.value.toDoubleOrNull() }
            .toList()
        return if (nums.size >= 2) nums[0] to nums[1] else null
    }

    private fun parseRateToMbps(raw: Double, line: String): Double {
        val lower = line.lowercase()
        return when {
            lower.contains("mbps") -> raw
            lower.contains("kbps") || raw > 1000.0 -> raw / 1000.0
            else -> raw
        }
    }

    private fun formatDslUptimeClean(raw: String): String {
        val s = raw.trim()
        if (s.isBlank() || s == "0") return ""
        // Format like "1 day, 8:41, 5 secs" or "8:41, 5 secs"
        Regex("(?:(\\d+)\\s*days?,?\\s*)?(\\d{1,2}):(\\d{2})(?:[,\\s]+(\\d+)\\s*secs?)?", RegexOption.IGNORE_CASE)
            .find(s)?.let { m ->
                val d = m.groupValues[1].toIntOrNull() ?: 0
                val h = m.groupValues[2].toIntOrNull() ?: 0
                val min = m.groupValues[3].toIntOrNull() ?: 0
                val sec = m.groupValues[4].toIntOrNull() ?: 0
                return buildList {
                    if (d > 0) add("${d}ي")
                    if (h > 0 || d > 0) add("${h}س")
                    add("${min}د")
                    if (sec > 0 && d == 0) add("${sec}ث")
                }.joinToString(" ")
            }
        // Format like "19 min, 10 secs" or "2 hours, 19 min, 10 secs"
        val days = Regex("(\\d+)\\s*day", RegexOption.IGNORE_CASE).find(s)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val hrs = Regex("(\\d+)\\s*h(?:our|r)", RegexOption.IGNORE_CASE).find(s)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val mins = Regex("(\\d+)\\s*min", RegexOption.IGNORE_CASE).find(s)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val secs = Regex("(\\d+)\\s*sec", RegexOption.IGNORE_CASE).find(s)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        if (days > 0 || hrs > 0 || mins > 0 || secs > 0) {
            return buildList {
                if (days > 0) add("${days}ي")
                if (hrs > 0 || days > 0) add("${hrs}س")
                if (mins > 0 || hrs > 0) add("${mins}د")
                if (secs > 0 && days == 0) add("${secs}ث")
            }.joinToString(" ")
        }
        return s
    }

    private fun parseXdslStatsText(rawText: String): ParsedXdslStats {
        val text = rawText.replace("\\n", "\n").replace("\\r", "\r").replace("\\t", "\t")
        val lines = text.lines().map { it.trim() }.filter { it.isNotBlank() }

        // Detect header order ("Upstream ... Downstream" vs "Downstream ... Upstream")
        var upFirst = false
        for (l in lines) {
            val ll = l.lowercase()
            val iu = ll.indexOf("upstream")
            val id = ll.indexOf("downstream")
            if (iu >= 0 && id >= 0 && !ll.contains(":")) {
                upFirst = iu < id
                break
            }
        }
        fun ordered(p: Pair<Double, Double>): Pair<Double, Double> = if (upFirst) p.second to p.first else p

        var section = "" // "down" or "up"
        var status = ""
        var mod = ""
        var annex = ""
        var profileName = ""
        var uptime = ""
        var downMbps = 0.0
        var upMbps = 0.0
        var nearFast = 0.0
        var nearIntlv = 0.0
        var farFast = 0.0
        var farIntlv = 0.0
        var maxDown = 0.0
        var maxUp = 0.0
        var snrDown = 0.0
        var snrUp = 0.0
        var attnDown = 0.0
        var attnUp = 0.0
        var crcDown = 0
        var crcUp = 0
        var fecDown = 0
        var fecUp = 0
        var hecDown = 0
        var hecUp = 0
        var pwrDown = 0.0
        var pwrUp = 0.0
        var capDown = 0
        var capUp = 0
        var explicitChannel = ""

        for (line in lines) {
            val ll = line.lowercase()
            if (ll == "downstream:" || ll == "downstream") { section = "down"; continue }
            if (ll == "upstream:" || ll == "upstream") { section = "up"; continue }

            val afterColon = line.substringAfter(":", line).trim()
            val singleNum = Regex("-?[0-9]+(?:\\.[0-9]+)?")
                .find(afterColon)?.value?.toDoubleOrNull()

            // Status / Mode / Annex / Profile / Uptime
            if (status.isBlank() && (ll.startsWith("line state") || ll.contains("training status") || ll.startsWith("vdsl status") || ll.startsWith("status:") || ll.startsWith("xdsl status"))) {
                status = afterColon
            }
            if (mod.isBlank() && (ll.startsWith("mode:") || ll.startsWith("modulation:") || ll.contains("standard:") || ll.contains("link encapsulation"))) {
                mod = afterColon
            }
            if (annex.isBlank() && ll.startsWith("annex mode")) {
                annex = afterColon
            }
            if (profileName.isBlank() && (ll.startsWith("vdsl2 profile") || ll.startsWith("profile:"))) {
                profileName = afterColon
            }
            if (uptime.isBlank() && (ll.startsWith("dsl uptime") || ll.contains("link uptime") || ll.contains("showtime"))) {
                uptime = formatDslUptimeClean(afterColon)
            }

            // EcoNet exact channel bit rates -> determines Data Path accurately!
            if (ll.contains("channel bit rate") && singleNum != null) {
                when {
                    ll.contains("near-end fast") -> { nearFast = singleNum; if (downMbps == 0.0 && singleNum > 0) downMbps = parseRateToMbps(singleNum, line) }
                    ll.contains("near-end interleaved") -> { nearIntlv = singleNum; if (downMbps == 0.0 && singleNum > 0) downMbps = parseRateToMbps(singleNum, line) }
                    ll.contains("far-end fast") -> { farFast = singleNum; if (upMbps == 0.0 && singleNum > 0) upMbps = parseRateToMbps(singleNum, line) }
                    ll.contains("far-end interleaved") -> { farIntlv = singleNum; if (upMbps == 0.0 && singleNum > 0) upMbps = parseRateToMbps(singleNum, line) }
                }
                continue
            }

            if (explicitChannel.isBlank() && ll.startsWith("data path")) {
                explicitChannel = afterColon
            }

            // Relative capacity occupation (inside Downstream: / Upstream: sections)
            if (ll.contains("relative capacity occupation") && singleNum != null) {
                if (section == "up" || ll.contains("upstream")) capUp = singleNum.toInt().coerceIn(0, 100)
                else capDown = singleNum.toInt().coerceIn(0, 100)
                continue
            }

            // Output power (dBm)
            if (ll.contains("output power") && singleNum != null) {
                when {
                    ll.contains("downstream") -> pwrDown = singleNum
                    ll.contains("upstream") -> pwrUp = singleNum
                    section == "up" -> pwrUp = singleNum
                    section == "down" -> pwrDown = singleNum
                }
                continue
            }

            // EcoNet error counters (sum fast + interleaved for exact totals)
            if (ll.contains("fec error") && singleNum != null) {
                if (ll.contains("near-end")) fecDown += singleNum.toInt()
                else if (ll.contains("far-end")) fecUp += singleNum.toInt()
                continue
            }
            if (ll.contains("crc error") && singleNum != null) {
                if (ll.contains("near-end")) crcDown += singleNum.toInt()
                else if (ll.contains("far-end")) crcUp += singleNum.toInt()
                continue
            }
            if (ll.contains("hec error") && singleNum != null) {
                if (ll.contains("near-end")) hecDown += singleNum.toInt()
                else if (ll.contains("far-end")) hecUp += singleNum.toInt()
                continue
            }

            // Generic / Broadcom Rates (current)
            if (ll.contains("rate") && !ll.contains("max") && !ll.contains("attainable") && !ll.contains("bit")) {
                when {
                    ll.contains("downstream") && !ll.contains("upstream") && singleNum != null ->
                        if (downMbps == 0.0) downMbps = parseRateToMbps(singleNum, line)
                    ll.contains("upstream") && !ll.contains("downstream") && singleNum != null ->
                        if (upMbps == 0.0) upMbps = parseRateToMbps(singleNum, line)
                    else -> parsePairNumbers(line)?.let { p ->
                        val (d, u) = ordered(p)
                        if (downMbps == 0.0) downMbps = parseRateToMbps(d, line)
                        if (upMbps == 0.0) upMbps = parseRateToMbps(u, line)
                    }
                }
            }

            // Attainable / Max Data Rate (if exposed by firmware)
            if (ll.contains("attainable") || (ll.contains("max") && ll.contains("rate"))) {
                when {
                    ll.contains("downstream") && !ll.contains("upstream") && singleNum != null ->
                        if (maxDown == 0.0) maxDown = parseRateToMbps(singleNum, line)
                    ll.contains("upstream") && !ll.contains("downstream") && singleNum != null ->
                        if (maxUp == 0.0) maxUp = parseRateToMbps(singleNum, line)
                    else -> parsePairNumbers(line)?.let { p ->
                        val (d, u) = ordered(p)
                        if (maxDown == 0.0) maxDown = parseRateToMbps(d, line)
                        if (maxUp == 0.0) maxUp = parseRateToMbps(u, line)
                    }
                }
            }

            // SNR Margin / Noise Margin
            if (ll.contains("snr") || ll.contains("noise margin")) {
                val isTenth = ll.contains("0.1")
                fun fixDb(v: Double) = if (isTenth) v / 10.0 else normalizeDb(v)
                when {
                    ll.contains("downstream") && !ll.contains("upstream") && singleNum != null ->
                        if (snrDown == 0.0) snrDown = fixDb(singleNum)
                    ll.contains("upstream") && !ll.contains("downstream") && singleNum != null ->
                        if (snrUp == 0.0) snrUp = fixDb(singleNum)
                    else -> parsePairNumbers(line)?.let { p ->
                        val (d, u) = ordered(p)
                        if (snrDown == 0.0) snrDown = fixDb(d)
                        if (snrUp == 0.0) snrUp = fixDb(u)
                    }
                }
            }

            // Line Attenuation / Attenuation
            if (ll.contains("attenuation") && !ll.contains("signal attenuation")) {
                val isTenth = ll.contains("0.1")
                fun fixDb(v: Double) = if (isTenth) v / 10.0 else normalizeDb(v)
                when {
                    ll.contains("downstream") && !ll.contains("upstream") && singleNum != null ->
                        if (attnDown == 0.0) attnDown = fixDb(singleNum)
                    ll.contains("upstream") && !ll.contains("downstream") && singleNum != null ->
                        if (attnUp == 0.0) attnUp = fixDb(singleNum)
                    else -> parsePairNumbers(line)?.let { p ->
                        val (d, u) = ordered(p)
                        if (attnDown == 0.0) attnDown = fixDb(d)
                        if (attnUp == 0.0) attnUp = fixDb(u)
                    }
                }
            }

            // Generic CRC/FEC fallbacks
            if (ll.contains("crc") && !ll.contains("total")) {
                when {
                    (ll.contains("near") || ll.contains("downstream")) && !ll.contains("far") && !ll.contains("upstream") && singleNum != null ->
                        if (crcDown == 0) crcDown = singleNum.toInt()
                    (ll.contains("far") || ll.contains("upstream")) && !ll.contains("near") && !ll.contains("downstream") && singleNum != null ->
                        if (crcUp == 0) crcUp = singleNum.toInt()
                    else -> parsePairNumbers(line)?.let { p ->
                        val (d, u) = ordered(p)
                        if (crcDown == 0) crcDown = d.toInt()
                        if (crcUp == 0) crcUp = u.toInt()
                    }
                }
            }
            if (ll.contains("fec") && !ll.contains("total") && !ll.contains("nfec") && !ll.contains("rfec")) {
                when {
                    (ll.contains("near") || ll.contains("downstream")) && !ll.contains("far") && !ll.contains("upstream") && singleNum != null ->
                        if (fecDown == 0) fecDown = singleNum.toInt()
                    (ll.contains("far") || ll.contains("upstream")) && !ll.contains("near") && !ll.contains("downstream") && singleNum != null ->
                        if (fecUp == 0) fecUp = singleNum.toInt()
                    else -> parsePairNumbers(line)?.let { p ->
                        val (d, u) = ordered(p)
                        if (fecDown == 0) fecDown = d.toInt()
                        if (fecUp == 0) fecUp = u.toInt()
                    }
                }
            }
        }

        val computedChannel = explicitChannel.ifBlank {
            when {
                nearFast > 0 && nearIntlv == 0.0 && farFast > 0 && farIntlv == 0.0 -> "Fast/Fast"
                nearIntlv > 0 && farIntlv > 0 -> "Interleaved/Interleaved"
                nearFast > 0 && farIntlv > 0 -> "Fast/Interleaved"
                nearIntlv > 0 && farFast > 0 -> "Interleaved/Fast"
                nearFast > 0 -> "Fast"
                nearIntlv > 0 -> "Interleaved"
                else -> ""
            }
        }
        val finalMod = listOf(mod, profileName).filter { it.isNotBlank() }.joinToString(" • ")

        return ParsedXdslStats(
            status = status,
            modulation = finalMod,
            annexMode = annex,
            uptimeText = uptime,
            downMbps = downMbps,
            upMbps = upMbps,
            maxDownMbps = maxDown,
            maxUpMbps = maxUp,
            snrDownDb = snrDown,
            snrUpDb = snrUp,
            attnDownDb = attnDown,
            attnUpDb = attnUp,
            crcDown = crcDown,
            crcUp = crcUp,
            fecDown = fecDown,
            fecUp = fecUp,
            hecDown = hecDown,
            hecUp = hecUp,
            outputPowerDownDbm = pwrDown,
            outputPowerUpDbm = pwrUp,
            capacityPercentDown = capDown,
            capacityPercentUp = capUp,
            channelType = computedChannel
        )
    }

    override suspend fun getDslLineInfo(): DriverResult<DslLineInfo> {
        val statusData = fetchOid("status")
            ?: return DriverResult.Error("تعذر قراءة بيانات خط VDSL من الراوتر.")

        val dslObj = pickActiveDslChannel(statusData)
        val rootObj = extractArray(statusData).optJSONObject(0) ?: JSONObject()
        val devInfo = rootObj.optJSONObject("DeviceInfo") ?: JSONObject()

        val rateUnit = readString(dslObj, "RateUnit", "X_ZYXEL_RateUnit", "DownstreamCurrRateUnit", "CurrentRateUnit")
        var downMbps = normalizeMbps(readDouble(dslObj, "DownstreamCurrRate", "CurrentDownstreamRate"), rateUnit)
        var upMbps = normalizeMbps(readDouble(dslObj, "UpstreamCurrRate", "CurrentUpstreamRate"), rateUnit)
        var maxDown = normalizeMbps(readDouble(dslObj, "DownstreamMaxRate", "MaxDownstreamRate", "ATNDR_Down"), rateUnit)
        var maxUp = normalizeMbps(readDouble(dslObj, "UpstreamMaxRate", "MaxUpstreamRate", "ATNDR_Up"), rateUnit)
        val rateUnitNote = if (rateUnit.isBlank()) "الوحدة: Kbps (معيار TR-181)" else "وحدة السرعة من الراوتر: $rateUnit"
        var snrDown = normalizeDb(readDouble(dslObj, "DownstreamNoiseMargin", "SNRDown", "SNRMarginDown"))
        var snrUp = normalizeDb(readDouble(dslObj, "UpstreamNoiseMargin", "SNRUp", "SNRMarginUp"))
        var attnDown = normalizeDb(readDouble(dslObj, "DownstreamAttenuation", "AttenuationDown", "LineAttnDown"))
        var attnUp = normalizeDb(readDouble(dslObj, "UpstreamAttenuation", "AttenuationUp", "LineAttnUp"))
        var crcDown = readDouble(dslObj, "DownstreamCRC", "CRCDown", "CRCErrors").toInt()
        var crcUp = readDouble(dslObj, "UpstreamCRC", "CRCUp").toInt()
        var fecDown = readDouble(dslObj, "DownstreamFEC", "FECDown", "FECErrors").toInt()
        var fecUp = readDouble(dslObj, "UpstreamFEC", "FECUp").toInt()
        var hecDown = 0
        var hecUp = 0
        var pwrDown = 0.0
        var pwrUp = 0.0
        var capDown = 0
        var capUp = 0
        var annexMode = ""
        var mod = readString(dslObj, "LinkEncapsulationUsed", "StandardUsed", "Name").ifBlank { "ITU G.993.2 (VDSL2)" }
        var dslStatus = readString(dslObj, "Status").ifBlank { if (downMbps > 0) "Up" else "متصل" }
        var channelLabel = if (dslObj.has("ActualInterleavingDelay")) {
            val delay = readDouble(dslObj, "ActualInterleavingDelay").toInt()
            if (delay == 0) "Fast/Fast" else "Interleaved (${delay}ms)"
        } else ""
        var dslUptimeStr = ""

        // Primary V550 xDSL Statistics endpoint (confirmed on VMG3625-T50B / VMG8623-T50B)
        for (lineIdx in listOf(0, 1)) {
            val rawStats = fetchCgiRawText("/cgi-bin/xDSLStatistics_handle?line=$lineIdx")
            if (!rawStats.isNullOrBlank()) {
                val parsed = parseXdslStatsText(rawStats)
                if (parsed.snrDownDb > 0 || parsed.snrUpDb > 0 || parsed.maxDownMbps > 0 || parsed.attnDownDb > 0) {
                    if (downMbps == 0.0 && parsed.downMbps > 0) downMbps = parsed.downMbps
                    if (upMbps == 0.0 && parsed.upMbps > 0) upMbps = parsed.upMbps
                    if (parsed.maxDownMbps > 0) maxDown = parsed.maxDownMbps
                    if (parsed.maxUpMbps > 0) maxUp = parsed.maxUpMbps
                    if (parsed.snrDownDb > 0) snrDown = parsed.snrDownDb
                    if (parsed.snrUpDb > 0) snrUp = parsed.snrUpDb
                    if (parsed.attnDownDb > 0) attnDown = parsed.attnDownDb
                    if (parsed.attnUpDb > 0) attnUp = parsed.attnUpDb
                    crcDown = parsed.crcDown
                    crcUp = parsed.crcUp
                    fecDown = parsed.fecDown
                    fecUp = parsed.fecUp
                    hecDown = parsed.hecDown
                    hecUp = parsed.hecUp
                    pwrDown = parsed.outputPowerDownDbm
                    pwrUp = parsed.outputPowerUpDbm
                    capDown = parsed.capacityPercentDown
                    capUp = parsed.capacityPercentUp
                    annexMode = parsed.annexMode
                    if (parsed.modulation.isNotBlank()) mod = parsed.modulation
                    if (parsed.status.isNotBlank()) dslStatus = parsed.status
                    if (parsed.uptimeText.isNotBlank()) dslUptimeStr = parsed.uptimeText
                    if (parsed.channelType.isNotBlank()) channelLabel = parsed.channelType
                    log("xDSL line=$lineIdx OK: snr=$snrDown/$snrUp attn=$attnDown/$attnUp pwr=$pwrDown/$pwrUp cap=$capDown/$capUp path=$channelLabel crc=$crcDown/$crcUp fec=$fecDown/$fecUp hec=$hecDown/$hecUp")
                    break
                } else {
                    log("xDSL line=$lineIdx unparsed: ${redactSecrets(rawStats.replace("\n", " | ")).take(420)}")
                }
            }
        }

        // Zyxel GPON ONT fallback (PMG5617GA / PMG5622GA / PX5301 / PX3301)
        val gponStats = rootObj.optJSONObject("GponStatsInfo")
        val gponInfo = rootObj.optJSONObject("GponInfo")
        val rxRaw = gponStats?.optString("RxPowerSignal").orEmpty().ifBlank { gponInfo?.optString("rxPower").orEmpty() }
        val txRaw = gponStats?.optString("TxPowerSignal").orEmpty().ifBlank { gponInfo?.optString("txPower").orEmpty() }
        val rxNum = rxRaw.replace(Regex("[^0-9.-]"), "").toDoubleOrNull() ?: 0.0
        val txNum = txRaw.replace(Regex("[^0-9.-]"), "").toDoubleOrNull() ?: 0.0
        val sfpModel = gponStats?.optString("SFP_Model").orEmpty().ifBlank { gponInfo?.optString("ModelName").orEmpty() }
        if (downMbps == 0.0 && snrDown == 0.0 && (rxNum != 0.0 || txNum != 0.0 || sfpModel.isNotBlank())) {
            mod = if (sfpModel.isNotBlank()) "GPON Fiber ($sfpModel)" else "GPON Optical Fiber"
            dslStatus = if (rxNum != 0.0 && rxNum > -32.0) "Up (GPON)" else "GPON"
            pwrDown = rxNum
            pwrUp = txNum
            annexMode = "GPON"
            channelLabel = "Optical"
            log("Zyxel GPON OK: rx=$rxNum dBm tx=$txNum dBm sfp=$sfpModel")
        }

        val uptimeSec = readDouble(dslObj, "DSLUpTime").toLong().takeIf { it > 0L } ?: readDouble(devInfo, "UpTime").toLong()
        val finalUptime = dslUptimeStr.ifBlank { formatUptime(uptimeSec) }

        val quality = when {
            snrDown >= 15 -> 100
            snrDown >= 11 -> 85
            snrDown >= 8 -> 65
            snrDown > 0 -> 45
            downMbps >= 20 -> 90
            downMbps > 0 -> 75
            else -> 0
        }
        val label = when {
            quality >= 90 -> "ممتاز"
            quality >= 75 -> "جيد جداً"
            quality >= 55 -> "متوسط"
            quality > 0 -> "ضعيف"
            else -> "قيد التحديث"
        }

        return DriverResult.Success(
            DslLineInfo(
                status = dslStatus,
                modulation = mod,
                uptime = finalUptime,
                qualityPercent = quality,
                qualityLabel = label,
                downRateMbps = downMbps,
                upRateMbps = upMbps,
                maxDownMbps = maxDown,
                maxUpMbps = maxUp,
                snrDownDb = snrDown,
                snrUpDb = snrUp,
                attnDownDb = attnDown,
                attnUpDb = attnUp,
                crcDown = crcDown,
                crcUp = crcUp,
                fecDown = fecDown,
                fecUp = fecUp,
                channelType = channelLabel,
                hecDown = hecDown,
                hecUp = hecUp,
                outputPowerDownDbm = pwrDown,
                outputPowerUpDbm = pwrUp,
                capacityPercentDown = capDown,
                capacityPercentUp = capUp,
                annexMode = annexMode,
                rateUnitNote = rateUnitNote
            )
        )
    }

    private fun pickActiveWanObject(wanData: JSONObject): JSONObject {
        val arr = extractArray(wanData)
        val objs = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
        return objs.firstOrNull {
            it.optString("Name", "").equals("VDSL", true) && it.optBoolean("Enable", false)
        } ?: objs.firstOrNull {
            it.optString("Type", "").equals("PTM", true) && it.optBoolean("Enable", false)
        } ?: objs.firstOrNull {
            it.optString("Name", "").contains("VDSL", true)
        } ?: objs.firstOrNull() ?: JSONObject()
    }

    private fun extractFirstIpOrDns(obj: JSONObject, vararg keys: String): String {
        for (k in keys) {
            if (!obj.has(k)) continue
            when (val v = obj.opt(k)) {
                is String -> {
                    val s = v.trim()
                    if (s.isNotBlank() && s != "null" && s != "0.0.0.0") return s
                }
                is JSONArray -> {
                    val found = mutableListOf<String>()
                    for (i in 0 until v.length()) {
                        when (val el = v.opt(i)) {
                            is String -> if (el.isNotBlank() && el != "0.0.0.0") found.add(el.trim())
                            is JSONObject -> {
                                val ip = readString(el, "IPAddress", "DNSServer", "Address", "value")
                                if (ip.isNotBlank() && ip != "0.0.0.0") found.add(ip)
                            }
                        }
                    }
                    if (found.isNotEmpty()) return found.joinToString(",")
                }
                is JSONObject -> {
                    val ip = readString(v, "IPAddress", "DNSServer", "Address", "value")
                    if (ip.isNotBlank() && ip != "0.0.0.0") return ip
                }
            }
        }
        return ""
    }

    override suspend fun getDnsConfig(): DriverResult<DnsConfig> {
        val data = fetchOid("wan") ?: return DriverResult.Error("تعذر قراءة إعدادات DNS.")
        val wan = pickActiveWanObject(data)
        cachedWanObj = wan
        val raw = extractFirstIpOrDns(wan, "ipDnsStatic", "DNSServer", "X_ZYXEL_DNSServer", "DNSServers")
            .ifBlank {
                val wanInfo = pickActiveWanLanInfo(fetchOid("status"))
                extractFirstIpOrDns(wanInfo, "dnsv4Server", "DNSServer", "X_ZYXEL_DNSServer", "IPv4DNSServers")
            }
        val parts = raw.split(",", " ").map { it.trim() }.filter { it.isNotBlank() && it != "0.0.0.0" }
        return DriverResult.Success(
            DnsConfig(
                primary = parts.getOrNull(0) ?: "تلقائي (ISP)",
                secondary = parts.getOrNull(1) ?: "-"
            )
        )
    }

    override suspend fun updateDnsConfig(config: DnsConfig): DriverResult<Unit> {
        val payload = JSONObject().apply {
            cachedWanObj?.optString("Name")?.takeIf { it.isNotBlank() }?.let { put("Name", it) }
            cachedWanObj?.optInt("index")?.takeIf { it > 0 }?.let { put("index", it) }
            val dnsStr = listOf(config.primary.trim(), config.secondary.trim()).filter { it.isNotBlank() && it != "-" }.joinToString(",")
            put("DNSServer", dnsStr)
            put("ipDnsStatic", true)
            put("ipDnsStaticVal", dnsStr)
        }
        invalidateOid("wan")
        invalidateOid("status")
        return when (val r = rawRequest("PUT", "/cgi-bin/DAL?oid=wan", payload)) {
            is DriverResult.Success -> DriverResult.Success(Unit)
            is DriverResult.Error -> r
        }
    }

    override suspend fun getPppoeConfig(): DriverResult<PppoeConfig> {
        val data = fetchOid("wan") ?: return DriverResult.Error("تعذر قراءة إعدادات PPPoE.")
        val wan = pickActiveWanObject(data)
        cachedWanObj = wan
        val wanInfo = pickActiveWanLanInfo(fetchOid("status"))
        var extIp = extractFirstIpOrDns(wanInfo, "IPv4Address", "ExternalIPAddress", "IPAddress", "X_ZYXEL_IPv4Address")
        if (extIp.isBlank()) {
            val ts = fetchOid("Traffic_Status")
            if (ts != null) {
                val tsObj = extractArray(ts).optJSONObject(0)
                val pppArr = tsObj?.optJSONArray("pppIface") ?: tsObj?.optJSONArray("ipIface")
                if (pppArr != null) {
                    for (i in 0 until pppArr.length()) {
                        val p = pppArr.optJSONObject(i) ?: continue
                        val candidate = extractFirstIpOrDns(p, "IPv4Address", "ExternalIPAddress", "IPAddress", "LocalIPAddress")
                        if (candidate.isNotBlank()) {
                            extIp = candidate
                            break
                        }
                    }
                }
            }
        }
        return DriverResult.Success(
            PppoeConfig(
                username = readString(wan, "pppUsername", "Username"),
                password = "",
                serviceName = readString(wan, "Name").ifBlank { "VDSL" },
                vlanId = readString(wan, "VLANID").ifBlank { "-" },
                status = readString(wanInfo, "pppConnectionStatus", "Status").ifBlank { if (wan.optBoolean("Enable", true)) "متصل" else "مغلق" },
                externalIp = extIp
            )
        )
    }

    override suspend fun getWanTrafficCounters(): DriverResult<TrafficUsageLogic.TrafficCounters?> {
        val ts = fetchOid("Traffic_Status") ?: return DriverResult.Error("تعذر قراءة عدادات استهلاك خط الراوتر (Traffic_Status غير متاح)")
        val preferredName = cachedWanObj?.optString("Name")?.takeIf { it.isNotBlank() }
        val base = TrafficUsageLogic.parseTrafficCounters(ts, preferredName)
            ?: return DriverResult.Error("تعذر تحليل عدادات استهلاك خط الراوتر (WAN)")
        val uptimeSec = fetchOid("status")?.let { statusData ->
            val rootObj = extractArray(statusData).optJSONObject(0) ?: statusData
            val devInfo = rootObj.optJSONObject("DeviceInfo") ?: rootObj
            readDouble(devInfo, "UpTime").toLong().takeIf { it > 0L }
        }
        return DriverResult.Success(base.copy(uptimeSec = uptimeSec))
    }

    override suspend fun updatePppoeConfig(config: PppoeConfig): DriverResult<Unit> {
        val payload = JSONObject().apply {
            cachedWanObj?.optString("Name")?.takeIf { it.isNotBlank() }?.let { put("Name", it) }
            cachedWanObj?.optInt("index")?.takeIf { it > 0 }?.let { put("index", it) }
            put("pppUsername", config.username.trim())
            if (config.password.isNotBlank()) put("pppPassword", config.password)
        }
        invalidateOid("wan")
        return when (val r = rawRequest("PUT", "/cgi-bin/DAL?oid=wan", payload)) {
            is DriverResult.Success -> DriverResult.Success(Unit)
            is DriverResult.Error -> r
        }
    }

    // ==================== EXTENDED FULL ROUTER FEATURES ====================

    override suspend fun getGuestWifiConfigs(): DriverResult<List<GuestWifiConfig>> {
        val data = fetchOid("wlan") ?: return DriverResult.Error("تعذر قراءة شبكات الضيوف.")
        val arr = extractArray(data)
        val statusRoot = extractArray(fetchOid("status")).optJSONObject(0)
        val wifiInfoArr = statusRoot?.optJSONArray("WiFiInfo")

        val out = mutableListOf<GuestWifiConfig>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optBoolean("MainSSID", true)) continue
            val ssid = o.optString("SSID", "")
            val band = o.optString("band", "2.4GHz")
            var pass = readString(o, "PskDisplay", "psk_value", "PreSharedKey", "AutoGenPSKValue")
            if (pass.isBlank() && wifiInfoArr != null) {
                for (j in 0 until wifiInfoArr.length()) {
                    val wi = wifiInfoArr.optJSONObject(j) ?: continue
                    if (wi.optString("SSID") == ssid) {
                        pass = wi.optString("wifiPassword", "").trim()
                        if (pass.isNotBlank()) break
                    }
                }
            }
            out.add(
                GuestWifiConfig(
                    index = o.optInt("Index", i + 1),
                    band = band,
                    enabled = o.optBoolean("wlEnable", false),
                    ssid = ssid,
                    password = pass,
                    isHidden = o.optBoolean("wlHide", false),
                    isolation = o.optBoolean("IsolationEnable", true),
                    maxClients = o.optInt("MaxAssociatedDevices", 8).coerceIn(1, 32)
                )
            )
        }
        return DriverResult.Success(out)
    }

    override suspend fun updateGuestWifiConfig(config: GuestWifiConfig): DriverResult<Unit> {
        val payload = JSONObject().apply {
            put("Index", config.index)
            put("band", config.band)
            put("wlEnable", config.enabled)
            put("SSID", config.ssid)
            if (config.password.isNotBlank()) {
                put("psk_value", config.password)
                put("PskDisplay", config.password)
            }
            put("wlHide", config.isHidden)
            put("IsolationEnable", config.isolation)
            put("MaxAssociatedDevices", config.maxClients.coerceIn(1, 32))
        }
        invalidateOid("wlan")
        invalidateOid("status")
        return when (val r = rawRequest("PUT", "/cgi-bin/DAL?oid=wlan", payload)) {
            is DriverResult.Success -> DriverResult.Success(Unit)
            is DriverResult.Error -> r
        }
    }

    override suspend fun getDdnsConfig(): DriverResult<DdnsConfig> {
        val data = fetchOid("ddns") ?: fetchOid("dyndns")
            ?: return DriverResult.Error("تعذر قراءة إعدادات DDNS (ddns / dyndns غير متاح)")
        val first = extractArray(data).optJSONObject(0) ?: JSONObject()
        val enabled = first.optBoolean("Enable", first.optBoolean("enable", false))
        val provider = readString(first, "ServiceProvider", "DynamicDNSProvider", "Provider", "Type").ifBlank { "No-IP" }
        val host = readString(first, "HostName", "Hostname", "DomainName", "Host")
        val user = readString(first, "UserName", "Username", "Account")
        val statusText = readString(first, "Status", "LastUpdateResult", "UpdateStatus")
            .ifBlank { if (enabled) "مفعّل" else "غير مفعّل" }
        return DriverResult.Success(
            DdnsConfig(
                enabled = enabled,
                provider = provider,
                hostname = host,
                username = user,
                password = "",
                status = statusText,
                wildcard = first.optBoolean("Wildcard", false),
                updateUrl = readString(first, "UpdateURL", "CustomURL")
            )
        )
    }

    override suspend fun updateDdnsConfig(config: DdnsConfig): DriverResult<Unit> {
        val payload = JSONObject().apply {
            put("Enable", config.enabled)
            put("ServiceProvider", config.provider)
            put("HostName", config.hostname.trim())
            put("UserName", config.username.trim())
            if (config.password.isNotBlank()) put("Password", config.password)
            put("Wildcard", config.wildcard)
            if (config.updateUrl.isNotBlank()) put("UpdateURL", config.updateUrl.trim())
        }
        invalidateOid("ddns")
        invalidateOid("dyndns")
        val putRes = rawRequest("PUT", "/cgi-bin/DAL?oid=ddns", payload)
        if (putRes is DriverResult.Success) return DriverResult.Success(Unit)
        return when (val r2 = rawRequest("POST", "/cgi-bin/DAL?oid=ddns", payload)) {
            is DriverResult.Success -> DriverResult.Success(Unit)
            is DriverResult.Error -> when (val r3 = rawRequest("PUT", "/cgi-bin/DAL?oid=dyndns", payload)) {
                is DriverResult.Success -> DriverResult.Success(Unit)
                is DriverResult.Error -> r3
            }
        }
    }

    override suspend fun getPortForwardRules(): DriverResult<List<PortForwardRule>> {
        val data = fetchOid("nat") ?: return DriverResult.Error("تعذرت قراءة قواعد فتح المنافذ من الراوتر — أعد المحاولة.")
        val arr = extractArray(data)
        val out = mutableListOf<PortForwardRule>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = readString(o, "Description", "Name", "RuleName").ifBlank { "Rule ${i + 1}" }
            val intIp = readString(o, "InternalClient", "LANIP", "IPAddress")
            if (intIp.isBlank() && o.optInt("ExternalPort", 0) == 0) continue
            out.add(
                PortForwardRule(
                    index = o.optInt("Index", i + 1),
                    name = name,
                    protocol = readString(o, "Protocol").ifBlank { "TCP" },
                    externalPortStart = readString(o, "ExternalPort", "ExternalPortStart").ifBlank { "0" },
                    externalPortEnd = readString(o, "ExternalPortEndRange", "ExternalPortEnd").ifBlank { readString(o, "ExternalPort") },
                    internalIp = intIp,
                    internalPortStart = readString(o, "InternalPort", "InternalPortStart").ifBlank { readString(o, "ExternalPort") },
                    internalPortEnd = readString(o, "InternalPortEndRange", "InternalPortEnd").ifBlank { readString(o, "InternalPort") },
                    enabled = o.optBoolean("Enable", true)
                )
            )
        }
        return DriverResult.Success(out)
    }

    override suspend fun addPortForwardRule(rule: PortForwardRule): DriverResult<Unit> {
        val payload = JSONObject().apply {
            put("Enable", rule.enabled)
            put("Description", rule.name.trim())
            put("Protocol", rule.protocol)
            put("ExternalPort", rule.externalPortStart.toIntOrNull() ?: 80)
            put("ExternalPortEndRange", rule.externalPortEnd.toIntOrNull() ?: rule.externalPortStart.toIntOrNull() ?: 80)
            put("InternalPort", rule.internalPortStart.toIntOrNull() ?: rule.externalPortStart.toIntOrNull() ?: 80)
            put("InternalPortEndRange", rule.internalPortEnd.toIntOrNull() ?: rule.internalPortStart.toIntOrNull() ?: 80)
            put("InternalClient", rule.internalIp.trim())
            put("Interface", "IP.Interface.2")
        }
        invalidateOid("nat")
        return when (val r = rawRequest("POST", "/cgi-bin/DAL?oid=nat", payload)) {
            is DriverResult.Success -> DriverResult.Success(Unit)
            is DriverResult.Error -> r
        }
    }

    override suspend fun deletePortForwardRule(index: Int): DriverResult<Unit> {
        invalidateOid("nat")
        return when (val r = rawRequest("DELETE", "/cgi-bin/DAL?oid=nat&Index=$index")) {
            is DriverResult.Success -> DriverResult.Success(Unit)
            is DriverResult.Error -> r
        }
    }

    override suspend fun getLanDhcpConfig(): DriverResult<LanDhcpConfig> {
        val data = fetchOid("lan") ?: return DriverResult.Error("تعذرت قراءة إعدادات LAN/DHCP من الراوتر.")
        val o = extractArray(data).optJSONObject(0) ?: return DriverResult.Error("استجابة LAN/DHCP فارغة.")
        val leaseSec = readDouble(o, "DHCP_LeaseTime", "LeaseTime").toInt()
        val leaseMins = if (leaseSec > 0) (leaseSec / 60).coerceAtLeast(1) else 1440
        return DriverResult.Success(
            LanDhcpConfig(
                routerIp = readString(o, "IPAddress", "LanIP").ifBlank { profile.host },
                subnetMask = readString(o, "SubnetMask").ifBlank { "255.255.255.0" },
                dhcpEnabled = o.optBoolean("EnableDHCP", o.optBoolean("DHCPServerEnable", true)),
                poolStart = readString(o, "DHCP_MinAddress", "MinAddress").ifBlank { "192.168.1.100" },
                poolEnd = readString(o, "DHCP_MaxAddress", "MaxAddress").ifBlank { "192.168.1.190" },
                leaseTimeMinutes = leaseMins
            )
        )
    }

    override suspend fun updateLanDhcpConfig(config: LanDhcpConfig): DriverResult<Unit> {
        val payload = JSONObject().apply {
            put("IPAddress", config.routerIp.trim())
            put("SubnetMask", config.subnetMask.trim())
            put("EnableDHCP", config.dhcpEnabled)
            put("DHCP_MinAddress", config.poolStart.trim())
            put("DHCP_MaxAddress", config.poolEnd.trim())
            put("DHCP_LeaseTime", config.leaseTimeMinutes * 60)
        }
        invalidateOid("lan")
        return when (val r = rawRequest("PUT", "/cgi-bin/DAL?oid=lan", payload)) {
            is DriverResult.Success -> DriverResult.Success(Unit)
            is DriverResult.Error -> r
        }
    }

    override suspend fun getStaticDhcpLeases(): DriverResult<List<StaticDhcpLease>> {
        val data = fetchOid("static_dhcp") ?: return DriverResult.Error("تعذرت قراءة عناوين IP الثابتة من الراوتر.")
        val arr = extractArray(data)
        val out = mutableListOf<StaticDhcpLease>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val mac = readString(o, "MACAddr", "Chaddr", "MACAddress")
            val ip = readString(o, "IPAddr", "Yiaddr", "IPAddress")
            if (mac.isBlank() || ip.isBlank()) continue
            out.add(
                StaticDhcpLease(
                    index = o.optInt("Index", i + 1),
                    macAddress = mac.lowercase(),
                    ipAddress = ip,
                    hostName = readString(o, "HostName", "Name"),
                    enabled = o.optBoolean("Enable", true)
                )
            )
        }
        return DriverResult.Success(out)
    }

    override suspend fun addStaticDhcpLease(lease: StaticDhcpLease): DriverResult<Unit> {
        val payload = JSONObject().apply {
            put("Enable", lease.enabled)
            put("MACAddr", lease.macAddress.uppercase().trim())
            put("IPAddr", lease.ipAddress.trim())
            put("HostName", lease.hostName.trim())
        }
        invalidateOid("static_dhcp")
        return when (val r = rawRequest("POST", "/cgi-bin/DAL?oid=static_dhcp", payload)) {
            is DriverResult.Success -> DriverResult.Success(Unit)
            is DriverResult.Error -> r
        }
    }

    override suspend fun deleteStaticDhcpLease(index: Int): DriverResult<Unit> {
        invalidateOid("static_dhcp")
        return when (val r = rawRequest("DELETE", "/cgi-bin/DAL?oid=static_dhcp&Index=$index")) {
            is DriverResult.Success -> DriverResult.Success(Unit)
            is DriverResult.Error -> r
        }
    }

    override suspend fun getFirewallConfig(): DriverResult<FirewallConfig> {
        val statusRoot = extractArray(fetchOid("status")).optJSONObject(0)
            ?: return DriverResult.Error("تعذرت قراءة حالة الجدار الناري من الراوتر — أعد المحاولة.")
        val fwStatus = statusRoot.optJSONObject("FirewallInfo")
            ?: return DriverResult.Error("الراوتر لم يرسل بيانات الجدار الناري (FirewallInfo).")
        if (!fwStatus.has("Enable")) {
            return DriverResult.Error("حالة تشغيل الجدار الناري غير متوفرة من الراوتر.")
        }
        val qosData = fetchOid("qos")
        val qosObj = extractArray(qosData).optJSONObject(0) ?: JSONObject()
        return DriverResult.Success(
            FirewallConfig(
                enabled = fwStatus.optBoolean("Enable", false),
                level = readString(fwStatus, "Config", "AdvancedLevel").ifBlank { "Medium" },
                dosProtection = fwStatus.optBoolean("X_ZYXEL_Dos_Enable", false),
                denyPingWan = fwStatus.optBoolean("X_ZYXEL_DenyPing", false),
                ipv6Firewall = fwStatus.optBoolean("IPv6_Enable", false),
                qosEnabled = qosObj.optBoolean("Enable", false)
            )
        )
    }

    override suspend fun updateFirewallConfig(config: FirewallConfig): DriverResult<Unit> {
        val payload = JSONObject().apply {
            put("Enable", config.enabled)
            put("Config", config.level)
            put("X_ZYXEL_Dos_Enable", config.dosProtection)
            put("X_ZYXEL_DenyPing", config.denyPingWan)
            put("IPv6_Enable", config.ipv6Firewall)
        }
        invalidateOid("firewall")
        invalidateOid("status")
        val r = rawRequest("PUT", "/cgi-bin/DAL?oid=firewall", payload)
        rawRequest("PUT", "/cgi-bin/DAL?oid=qos", JSONObject().apply { put("Enable", config.qosEnabled) })
        invalidateOid("qos")
        return when (r) {
            is DriverResult.Success -> DriverResult.Success(Unit)
            is DriverResult.Error -> r
        }
    }

    override suspend fun getParentalRules(): DriverResult<List<ParentalRule>> {
        val data = fetchOid("paren_ctl") ?: return DriverResult.Error("تعذرت قراءة قواعد الرقابة الأبوية من الراوتر.")
        val arr = extractArray(data)
        val out = mutableListOf<ParentalRule>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            // Object[0] on V550 holds global toggle (PrentalCtlEnable / MaxLenPrentalCtlPrf)
            if (o.has("PrentalCtlEnable") && !o.has("pcpName") && !o.has("Name")) continue
            val name = readString(o, "pcpName", "PcpName", "Name", "Description")
            if (name.isBlank()) continue
            val rangeRaw = readString(o, "TimeRangeList").split(",").firstOrNull().orEmpty().trim()
            val startT = if (rangeRaw.contains("-")) rangeRaw.substringBefore("-").trim() else readString(o, "TimeStart").ifBlank { "22:00" }
            val endT = if (rangeRaw.contains("-")) rangeRaw.substringAfter("-").trim() else readString(o, "TimeStop").ifBlank { "07:00" }
            out.add(
                ParentalRule(
                    index = o.optInt("Index", i),
                    name = name,
                    macAddress = readString(o, "MACAddressList", "TargetMAC", "MACAddress"),
                    days = readString(o, "Days").ifBlank { "كل الأيام" },
                    startTime = startT,
                    endTime = endT,
                    enabled = o.optBoolean("pcpEnable", o.optBoolean("Enable", true))
                )
            )
        }
        return DriverResult.Success(out)
    }

    override suspend fun addParentalRule(rule: ParentalRule): DriverResult<Unit> {
        val daysArray = JSONArray().apply {
            listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEach { put(it) }
        }
        val normalizedMac = rule.macAddress.uppercase().trim().replace("-", ":")
        val payload = JSONObject().apply {
            put("pcpEnable", rule.enabled)
            put("pcpName", rule.name.trim())
            put("MACAddressList", normalizedMac)
            put("Days", daysArray)
            put("TimeRangeList", "${rule.startTime.trim()}-${rule.endTime.trim()}")
        }
        invalidateOid("paren_ctl")
        return when (val r = rawRequest("POST", "/cgi-bin/DAL?oid=paren_ctl", payload)) {
            is DriverResult.Success -> DriverResult.Success(Unit)
            is DriverResult.Error -> r
        }
    }

    override suspend fun deleteParentalRule(index: Int): DriverResult<Unit> {
        invalidateOid("paren_ctl")
        return when (val r = rawRequest("DELETE", "/cgi-bin/DAL?oid=paren_ctl&Index=$index")) {
            is DriverResult.Success -> DriverResult.Success(Unit)
            is DriverResult.Error -> r
        }
    }

    override suspend fun getLocalDnsEntries(): DriverResult<List<LocalDnsEntry>> {
        val data = fetchOid("dns") ?: return DriverResult.Error("تعذرت قراءة سجلات DNS المحلية من الراوتر.")
        val arr = extractArray(data)
        val out = mutableListOf<LocalDnsEntry>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val host = readString(o, "HostName", "DomainName")
            val ip = readString(o, "IPAddress", "IPv4Address")
            if (host.isBlank() || ip.isBlank()) continue
            out.add(LocalDnsEntry(o.optInt("Index", i + 1), host, ip))
        }
        return DriverResult.Success(out)
    }

    override suspend fun addLocalDnsEntry(entry: LocalDnsEntry): DriverResult<Unit> {
        val payload = JSONObject().apply {
            put("HostName", entry.hostName.trim())
            put("IPAddress", entry.ipAddress.trim())
        }
        invalidateOid("dns")
        return when (val r = rawRequest("POST", "/cgi-bin/DAL?oid=dns", payload)) {
            is DriverResult.Success -> DriverResult.Success(Unit)
            is DriverResult.Error -> r
        }
    }

    override suspend fun deleteLocalDnsEntry(index: Int): DriverResult<Unit> {
        invalidateOid("dns")
        return when (val r = rawRequest("DELETE", "/cgi-bin/DAL?oid=dns&Index=$index")) {
            is DriverResult.Success -> DriverResult.Success(Unit)
            is DriverResult.Error -> r
        }
    }

    override suspend fun getSystemTimeConfig(): DriverResult<SystemTimeConfig> {
        val data = fetchOid("time")
            ?: return DriverResult.Error("تعذر قراءة إعدادات الوقت والتاريخ (time غير متاح)")
        val o = extractArray(data).optJSONObject(0) ?: JSONObject()
        return DriverResult.Success(
            SystemTimeConfig(
                ntpServer1 = readString(o, "NTPServer1").ifBlank { "pool.ntp.org" },
                ntpServer2 = readString(o, "NTPServer2").ifBlank { "time.google.com" },
                timezone = readString(o, "LocalTimeZoneName", "LocalTimeZone").ifBlank { "UTC+02:00 (Cairo)" },
                currentTime = readString(o, "CurrentLocalTime", "CurrentTime").ifBlank { "-" }
            )
        )
    }

    override suspend fun updateSystemTimeConfig(config: SystemTimeConfig): DriverResult<Unit> {
        val payload = JSONObject().apply {
            put("NTPServer1", config.ntpServer1.trim())
            put("NTPServer2", config.ntpServer2.trim())
            put("LocalTimeZoneName", config.timezone)
        }
        invalidateOid("time")
        return when (val r = rawRequest("PUT", "/cgi-bin/DAL?oid=time", payload)) {
            is DriverResult.Success -> DriverResult.Success(Unit)
            is DriverResult.Error -> r
        }
    }

    override suspend fun getManagementServices(): DriverResult<ManagementServiceStatus> {
        val data = fetchOid("mgmt_srv") ?: return DriverResult.Success(ManagementServiceStatus())
        val arr = extractArray(data)
        var httpLan = true; var httpsLan = true; var httpsWan = false; var sshLan = false; var telnetLan = false; var pingWan = false
        var httpsPort = 443
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = readString(o, "Name").uppercase()
            val mode = readString(o, "Mode").uppercase()
            when {
                name == "HTTP" -> httpLan = mode.contains("LAN")
                name == "HTTPS" -> {
                    httpsLan = mode.contains("LAN")
                    httpsWan = mode.contains("WAN")
                    val p = readDouble(o, "Port").toInt()
                    if (p in 1..65535) httpsPort = p
                }
                name == "SSH" -> sshLan = mode.contains("LAN")
                name == "TELNET" -> telnetLan = mode.contains("LAN")
                name == "PING" -> pingWan = mode.contains("WAN")
            }
        }
        return DriverResult.Success(ManagementServiceStatus(httpLan, httpsLan, httpsWan, sshLan, telnetLan, pingWan, httpsPort))
    }

    override suspend fun updateHttpsRemoteAccess(enabled: Boolean, port: Int): DriverResult<Unit> {
        val data = fetchOid("mgmt_srv", force = true)
            ?: return DriverResult.Error("تعذر قراءة خدمات الإدارة (mgmt_srv) من الراوتر.")
        val arr = extractArray(data)
        var targetObj: JSONObject? = null
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (readString(o, "Name").equals("HTTPS", ignoreCase = true)) {
                targetObj = o
                break
            }
        }
        if (targetObj == null) {
            return DriverResult.Error("لم يتم العثور على خدمة HTTPS في إعدادات هذا الراوتر.")
        }
        val payload = JSONObject(targetObj.toString()).apply {
            put("Name", "HTTPS")
            put("Mode", if (enabled) "LAN_WAN" else "LAN_ONLY")
            put("Port", port.coerceIn(1, 65535))
        }
        invalidateOid("mgmt_srv")
        return when (val r = rawRequest("PUT", "/cgi-bin/DAL?oid=mgmt_srv", payload)) {
            is DriverResult.Success -> {
                if (r.data.optString("result", "ZCFG_SUCCESS") == "ZCFG_SUCCESS") {
                    DriverResult.Success(Unit)
                } else {
                    DriverResult.Error("رفض الراوتر التعديل (${r.data.optString("result")} ${r.data.optString("ReplyMsg")}).")
                }
            }
            is DriverResult.Error -> r
        }
    }

    private fun formatRouterLogEntry(item: Any): String {
        return when (item) {
            is String -> item.trim()
            is JSONObject -> {
                val time = readString(item, "Time", "Date", "Timestamp", "time", "date")
                val level = readString(item, "Level", "Severity", "Type", "level", "severity")
                val cat = readString(item, "Category", "Module", "Facility", "category", "module")
                val msg = readString(item, "Message", "Log", "Content", "Desc", "msg", "log", "description")
                if (msg.isNotBlank()) {
                    buildString {
                        if (time.isNotBlank()) append("[$time] ")
                        if (level.isNotBlank()) append("[$level] ")
                        if (cat.isNotBlank()) append("$cat: ")
                        append(msg)
                    }.trim()
                } else {
                    item.toString()
                }
            }
            else -> item.toString().trim()
        }
    }

    override suspend fun getRouterLogs(): DriverResult<List<String>> {
        // Exact endpoint extracted from live VMG3625-T50B V550ABTL0b2z app.js NON_DAL_CGI list,
        // keeping legacy /cgi-bin/LogResult as fallback for sibling VMG8623-T50B builds.
        val endpoints = listOf(
            "/cgi-bin/Log?action=GET_LOG&oid=RDM_OID_LOG_CLASSIFY&iid=[1,0,0,0,0,0]",
            "/cgi-bin/Log?action=GET_LOG&oid=RDM_OID_LOG_CLASSIFY&iid=[2,0,0,0,0,0]",
            "/cgi-bin/LogResult?action=GET_LOG&oid=RDM_OID_LOG_CLASSIFY&iid=[1,0,0,0,0,0]"
        )
        for (ep in endpoints) {
            val res = rawRequest("GET", ep, verboseLog = false)
            if (res is DriverResult.Success) {
                val lines = RouterLogParser.parseLogs(res.data)
                    .map { redactSecrets(it).take(280) }
                if (lines.isNotEmpty()) {
                    log("Router logs loaded from $ep (${lines.size} lines)")
                    return DriverResult.Success(lines.takeLast(160).reversed())
                }
            }
            // Some builds return plain-text syslog lines instead of JSON
            val rawText = fetchCgiRawText(ep)
            if (!rawText.isNullOrBlank() && !rawText.contains("ZCFG_INVALID_OBJECT") && !rawText.trimStart().startsWith("<!DOCTYPE", true)) {
                val trimmed = rawText.trim()
                if (trimmed.startsWith("{")) {
                    val parsedJson = runCatching { RouterLogParser.parseLogs(JSONObject(trimmed)) }.getOrDefault(emptyList())
                        .map { redactSecrets(it).take(280) }
                    if (parsedJson.isNotEmpty()) {
                        log("Router JSON logs loaded from $ep (${parsedJson.size} lines)")
                        return DriverResult.Success(parsedJson.takeLast(160).reversed())
                    }
                } else if (!trimmed.startsWith("[")) {
                    val textLines = trimmed.lineSequence()
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                        .map { redactSecrets(it).take(280) }
                        .toList()
                    if (textLines.isNotEmpty()) {
                        log("Router text logs loaded from $ep (${textLines.size} lines)")
                        return DriverResult.Success(textLines.takeLast(160).reversed())
                    }
                }
            }
        }

        val data = fetchOid("sys_log") ?: fetchOid("logset")
            ?: return DriverResult.Error("تعذر قراءة سجل الراوتر (sys_log / logset غير متاح)")
        val out = RouterLogParser.parseLogs(data).map { redactSecrets(it).take(240) }
        return DriverResult.Success(out)
    }

    override suspend fun reboot(): DriverResult<Unit> {
        return when (val r = rawRequest("POST", "/cgi-bin/Reboot", JSONObject())) {
            is DriverResult.Success -> DriverResult.Success(Unit)
            is DriverResult.Error -> r
        }
    }

    override suspend fun factoryReset(): DriverResult<Unit> {
        return when (val r = rawRequest("POST", "/cgi-bin/RestoreDefault", JSONObject())) {
            is DriverResult.Success -> DriverResult.Success(Unit)
            is DriverResult.Error -> r
        }
    }

    override suspend fun logout() {
        if (sessionKey != null) {
            runCatching { rawRequest("POST", "/cgi-bin/UserLogout", JSONObject(), verboseLog = false) }
            runCatching { rawRequest("POST", "/UserLogout", JSONObject(), verboseLog = false) }
            runCatching { rawRequest("GET", "/cgi-bin/UserLogout", verboseLog = false) }
            log("Logged out from router ($effectiveHost)")
        }
        store?.clearZyxelSession(sessionStorageKey)
        store?.clearSessionsForRouter(profile.id)
        oidCache.clear()
        sessionKey = null
        aesKey = null
        useAesEncryption = false
    }

    private fun formatUptime(totalSec: Long): String {
        if (totalSec <= 0L) return "-"
        val days = totalSec / 86400
        val hours = (totalSec % 86400) / 3600
        val mins = (totalSec % 3600) / 60
        return "${days}ي ${hours}س ${mins}د"
    }
}
