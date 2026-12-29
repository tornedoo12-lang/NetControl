package com.personal.netcontrol.data.driver

import com.personal.netcontrol.data.model.*
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Full native driver for Huawei VDSL Home Gateway (EchoLife DG8045, HG630V2, HG633, DN8245V-56)
 * and Huawei GPON ONT (HG8245*, EG8145*, EG8245*, EG8041X6).
 *
 * - Auto HTTPS ↔ HTTP fallback (DG8045 ships with https://192.168.1.1 / admin).
 * - Strips Huawei JSON hijack wrappers ("while(1); /*...*/" or "/*...*/").
 * - Supports Huawei SCRAM-SHA256 (user_login_nonce -> user_login_proof), salted SHA-256 user_login,
 *   DG8045/HG633 CSRF SHA-256 login (single-attempt safety), and GPON /asp/GetRandCount.asp + /login.cgi.
 * - Reads real device info, DSL stats (rate/SNR/attenuation/errors), connected LAN/Wi-Fi devices,
 *   Wi-Fi 2.4GHz & 5GHz config, WAN status, and supports Wi-Fi updates, reboot, and logout.
 */
class HuaweiRouterDriver(profile: RouterProfile) : BaseVendorRouterDriver(profile) {

    private var csrfToken: String = ""
    private var csrfParam: String = ""
    private var isHomeGwApi: Boolean = false
    private var activeBaseUrl: String = baseUrl
    private var cachedWifi24Raw: JSONObject? = null
    private var cachedWifi5Raw: JSONObject? = null

    private fun fullUrl(path: String): String =
        if (path.startsWith("http")) path else "$activeBaseUrl$path"

    private fun stripHuaweiJson(raw: String): String = raw
        .trim()
        .removePrefix("while(1);")
        .trim()
        .removePrefix("/*")
        .removeSuffix("*/")
        .trim()

    private fun parseJsonObj(raw: String): JSONObject? =
        runCatching {
            val cleaned = stripHuaweiJson(raw)
            if (cleaned.startsWith("{")) JSONObject(cleaned) else null
        }.getOrNull()

    private fun parseHuaweiArray(raw: String, vararg nestedKeys: String): JSONArray? {
        val cleaned = stripHuaweiJson(raw)
        if (cleaned.startsWith("[")) return runCatching { JSONArray(cleaned) }.getOrNull()
        val obj = parseJsonObj(cleaned) ?: return null
        for (k in listOf(*nestedKeys, "data", "list", "List", "hosts", "Hosts", "WlanBasic", "SSIDList")) {
            obj.optJSONArray(k)?.let { if (it.length() > 0) return it }
        }
        return parseJsonArraySafe(cleaned)
    }

    override suspend fun connectAndLogin(): DriverResult<RouterOverview> {
        log("Huawei Probe: $baseUrl (model=${profile.modelType.name}, mode=${if (isRemote) "REMOTE" else "LOCAL"})")

        // Auto HTTPS ↔ HTTP fallback so DG8045 works regardless of initial toggle
        var root = httpGet(fullUrl("/"))
        if (root == null) {
            val altScheme = if (scheme == "https") "http" else "https"
            val altUrl = "$altScheme://$activeHost"
            val altRoot = httpGet("$altUrl/")
            if (altRoot != null) {
                activeBaseUrl = altUrl
                root = altRoot
                log("Huawei switched scheme to $activeBaseUrl")
            }
        }
        if (root == null) {
            return DriverResult.Error("تعذر الوصول إلى $baseUrl — تأكد من العنوان (DG8045: https://192.168.1.1 أو GPON: 192.168.100.1).")
        }

        reachable = true
        lastHttpCode = root.code
        detectedTitle = extractTitle(root.body)
        if (detectedTitle.isNotBlank()) detectedModel = detectedTitle
        log("GET / -> HTTP ${root.code} title=${detectedTitle.ifBlank { "-" }}")

        // Unauthenticated pre-read of device info (supported on many DG8045/HG630V2 builds)
        httpGet(fullUrl("/api/system/deviceinfo"))?.takeIf { it.ok }?.let { r ->
            parseJsonObj(r.body)?.let { obj ->
                val m = obj.optString("ModelName", obj.optString("DeviceName", "")).trim()
                val fw = obj.optString("SoftwareVersion", "").trim()
                if (m.isNotBlank()) detectedModel = m
                if (fw.isNotBlank()) detectedFirmware = fw
                log("Pre-login deviceinfo HTTP ${r.code}: model=$detectedModel fw=$detectedFirmware")
            }
        }

        if (profile.password.isBlank()) {
            log("No password saved — refusing to report connected")
            return DriverResult.Error("يرجى إدخال كلمة مرور الدخول للراوتر أولاً — بدون تسجيل دخول ناجح لا يمكن عرض بيانات الراوتر.")
        }

        // Branch 1: Huawei HomeGW REST API (DG8045, HG630V2, HG633, DN8245V-56)
        val looksHomeGw = !profile.modelType.isGpon ||
            root.body.contains("csrf_param") ||
            root.body.contains("csrf_token") ||
            detectedModel.contains("DG8045", true) ||
            detectedModel.contains("HG630", true) ||
            detectedModel.contains("HG633", true) ||
            detectedModel.contains("DN8245", true)

        if (looksHomeGw) {
            val ok = tryHomeGwLogin(root.body)
            if (ok) {
                isHomeGwApi = true
                nativeAuthenticated = true
                refreshHomeGwData()
                return DriverResult.Success(buildBaseOverview())
            }
        }

        // Branch 2: Huawei GPON EchoLife/OptiXstar API (HG8245*, EG8145*, EG8041X6)
        if (profile.modelType.isGpon) {
            val okGpon = tryGponOntLogin()
            if (okGpon) {
                isHomeGwApi = false
                nativeAuthenticated = true
                refreshGponOntData()
                return DriverResult.Success(buildBaseOverview())
            }
        }

        // Login rejected in both branches — report honestly instead of fake "متصل"
        log("Huawei native login rejected for user=${profile.username.ifBlank { "admin" }}")
        return DriverResult.Error(
            "الراوتر رفض اسم المستخدم أو كلمة المرور على ${profile.activeHost()}. " +
                "راجع بيانات الدخول المكتوبة على ظهر الراوتر، أو افتح صفحة الراوتر الذكية لتسجيل الدخول مباشرة."
        )
    }

    private fun extractCsrf(html: String) {
        Regex("name=\"csrf_param\"\\s+content=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.let { csrfParam = it }
        Regex("name=\"csrf_token\"\\s+content=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.let { csrfToken = it }
    }

    private fun updateCsrfFromJson(json: JSONObject?) {
        if (json == null) return
        val c = json.optJSONObject("csrf") ?: json.optJSONObject("Menu")?.optJSONObject("csrf")
        val p = c?.optString("csrf_param", "").orEmpty()
            .ifBlank { json.optString("csrf_param", "") }
        val t = c?.optString("csrf_token", "").orEmpty()
            .ifBlank { json.optString("csrf_token", "") }
        if (p.isNotBlank()) csrfParam = p
        if (t.isNotBlank()) csrfToken = t
    }

    private fun isHuaweiOkJson(json: JSONObject?): Boolean {
        if (json == null) return false
        val errReason = json.optString("ErrReason", "").trim()
        if (errReason.equals("Success", ignoreCase = true)) return true
        val errStr = json.optString("errorCategory", "").trim()
        if (errStr.equals("ok", ignoreCase = true) || errStr == "0") return true
        if (json.has("errorCategory") && json.optInt("errorCategory", -1) == 0) return true
        if (json.has("err") && json.optInt("err", -1) == 0) return true
        return json.optBoolean("ok", false)
    }

    private fun csrfJson(): JSONObject = JSONObject().apply {
        put("csrf_param", csrfParam)
        put("csrf_token", csrfToken)
    }

    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim().lowercase()
        val len = clean.length / 2
        val out = ByteArray(len)
        for (i in 0 until len) {
            out[i] = clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }

    private fun bytesToHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    private fun pbkdf2Sha256(password: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations.coerceIn(1, 200_000), 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    private fun randomHex(byteCount: Int): String {
        val buf = ByteArray(byteCount)
        SecureRandom().nextBytes(buf)
        return bytesToHex(buf)
    }

    private suspend fun requestLoginNonce(user: String, clientNonce: String): Pair<Int, JSONObject?> {
        val resp = httpPostJson(
            fullUrl("/api/system/user_login_nonce"),
            JSONObject().apply {
                put("csrf", csrfJson())
                put("data", JSONObject().apply {
                    put("username", user)
                    put("firstnonce", clientNonce)
                })
            }
        ) ?: return 0 to null
        val json = if (resp.ok) parseJsonObj(resp.body) else null
        updateCsrfFromJson(json)
        return resp.code to json
    }

    private suspend fun tryHomeGwLogin(rootHtml: String): Boolean {
        extractCsrf(rootHtml)
        if (csrfParam.isBlank() || csrfToken.isBlank()) {
            httpGet(fullUrl("/html/index.html"))?.takeIf { it.ok }?.let { extractCsrf(it.body) }
        }
        val user = profile.username.ifBlank { "admin" }
        val pass = profile.password
        val clientNonce = randomHex(32)

        // Step 1: Nonce request (safe — does NOT count as a failed password attempt).
        // Per HuaweiRouteReverseAPI, if response reports Menu.csrf_err, refresh CSRF and retry once.
        var (nonceCode, nJson) = requestLoginNonce(user, clientNonce)
        val hasCsrfErr = nJson?.optJSONObject("Menu")?.has("csrf_err") == true ||
            nJson?.optString("errorCategory", "").equals("csrf_err", ignoreCase = true) ||
            nJson?.optString("ErrReason", "")?.contains("csrf", ignoreCase = true) == true
        if (hasCsrfErr) {
            val prevParam = csrfParam
            val prevToken = csrfToken
            updateCsrfFromJson(nJson)
            if (csrfParam != prevParam || csrfToken != prevToken) {
                log("Huawei nonce csrf_err — refreshing CSRF token and retrying nonce once")
                val retry = requestLoginNonce(user, clientNonce)
                nonceCode = retry.first
                nJson = retry.second
            }
        }

        if (nJson != null) {
            updateCsrfFromJson(nJson)
            val dataObj = nJson.optJSONObject("data") ?: nJson
            val saltHex = dataObj.optString("salt", nJson.optString("salt", ""))
            val iterations = dataObj.optInt("iterations", nJson.optInt("iterations", 0))
            val serverNonce = dataObj.optString("servernonce", nJson.optString("servernonce", ""))
            val legacyNonce = dataObj.optString("nonce", nJson.optString("nonce", ""))
            log("Huawei nonce HTTP $nonceCode: scram=${saltHex.isNotBlank() && iterations > 0 && serverNonce.isNotBlank()} legacy=${legacyNonce.isNotBlank()}")

            // Variant A: RFC 5802 / Huawei SCRAM-SHA256 (user_login_proof)
            if (saltHex.isNotBlank() && iterations > 0 && serverNonce.isNotBlank()) {
                val okScram = runCatching {
                    val salt = hexToBytes(saltHex)
                    val saltedPassword = pbkdf2Sha256(pass, salt, iterations)
                    val clientKey = hmacSha256(saltedPassword, "Client Key".toByteArray(Charsets.UTF_8))
                    val storedKey = java.security.MessageDigest.getInstance("SHA-256").digest(clientKey)
                    val authMessage = "$clientNonce,$serverNonce,$serverNonce".toByteArray(Charsets.UTF_8)
                    val clientSig = hmacSha256(storedKey, authMessage)
                    val clientProof = ByteArray(clientKey.size) { i -> (clientKey[i].toInt() xor clientSig[i].toInt()).toByte() }
                    val proofHex = bytesToHex(clientProof)

                    val proofResp = httpPostJson(
                        fullUrl("/api/system/user_login_proof"),
                        JSONObject().apply {
                            put("csrf", csrfJson())
                            put("data", JSONObject().apply {
                                put("clientproof", proofHex)
                                put("finalnonce", serverNonce)
                            })
                        }
                    ) ?: return@runCatching false
                    val pJson = parseJsonObj(proofResp.body)
                    updateCsrfFromJson(pJson)
                    val ok = proofResp.ok && (isHuaweiOkJson(pJson) || (pJson != null && !pJson.has("errorCategory") && pJson.has("serversignature")))
                    log("Huawei SCRAM proof HTTP ${proofResp.code} ok=$ok")
                    ok
                }.getOrDefault(false)
                if (okScram) return true
            }

            // Variant B: Salted SHA-256 /api/system/user_login with nonce
            if (legacyNonce.isNotBlank()) {
                val passHash = sha256Hex("$user:${sha256Hex(pass)}:$legacyNonce")
                val loginResp = httpPostJson(
                    fullUrl("/api/system/user_login"),
                    JSONObject().apply {
                        put("csrf", csrfJson())
                        put("data", JSONObject().apply {
                            put("username", user)
                            put("password", passHash)
                            put("firstnonce", legacyNonce)
                        })
                    }
                )
                val lJson = loginResp?.let { parseJsonObj(it.body) }
                updateCsrfFromJson(lJson)
                val ok = loginResp?.ok == true && isHuaweiOkJson(lJson)
                log("Huawei nonce login HTTP ${loginResp?.code ?: 0} ok=$ok")
                if (ok) return true
                return false
            }
        }

        // Variant C: DG8045 / HG630V2 / HG633 classic CSRF SHA-256 Base64 login (single attempt — zero lockout)
        if (csrfParam.isNotBlank() && csrfToken.isNotBlank()) {
            val innerHex = sha256Hex(pass)
            val passB64 = toBase64(innerHex)
            val combined = sha256Hex(user + passB64 + csrfParam + csrfToken)
            val loginResp = httpPostJson(
                fullUrl("/api/system/user_login"),
                JSONObject().apply {
                    put("csrf", csrfJson())
                    put("data", JSONObject().apply {
                        put("UserName", user)
                        put("Password", combined)
                    })
                }
            )
            val lJson = loginResp?.let { parseJsonObj(it.body) }
            updateCsrfFromJson(lJson)
            val ok = loginResp?.ok == true && isHuaweiOkJson(lJson)
            val err = lJson?.optString("errorCategory", lJson.optString("ErrReason", "")) ?: ""
            log("Huawei DG8045 login HTTP ${loginResp?.code ?: 0} err=${err.ifBlank { "-" }} ok=$ok")
            return ok
        }
        return false
    }

    private suspend fun tryGponOntLogin(): Boolean {
        val tokResp = httpPostForm(fullUrl("/asp/GetRandCount.asp"), emptyMap())
            ?: httpGet(fullUrl("/asp/GetRandCount.asp"))
            ?: return false
        val token = tokResp.body.trim().removePrefix("\uFEFF")
        if (!tokResp.ok || token.length !in 16..128 || !token.all { it.isLetterOrDigit() }) {
            log("Huawei GPON GetRandCount -> HTTP ${tokResp.code} len=${token.length}")
            return false
        }
        val loginResp = httpPostForm(
            fullUrl("/login.cgi"),
            mapOf(
                "UserName" to profile.username.ifBlank { "root" },
                "PassWord" to toBase64(profile.password),
                "Language" to "english",
                "x.X_HW_Token" to token
            )
        ) ?: return false
        log("Huawei GPON login.cgi -> HTTP ${loginResp.code}")
        val bodyLow = loginResp.body.lowercase()
        val looksRejected = bodyLow.contains("wrong") || bodyLow.contains("invalid") ||
            bodyLow.contains("login.asp") || bodyLow.contains("txt_username")
        return loginResp.ok && !looksRejected
    }

    private suspend fun refreshHomeGwData() {
        // 1) Device Info
        httpGet(fullUrl("/api/system/deviceinfo"))?.takeIf { it.ok }?.body?.let { body ->
            parseJsonObj(body)?.let { obj ->
                val m = obj.optString("ModelName", obj.optString("DeviceName", "")).trim()
                val fw = obj.optString("SoftwareVersion", "").trim()
                val sn = obj.optString("SerialNumber", "").trim()
                if (m.isNotBlank()) detectedModel = m
                if (fw.isNotBlank()) detectedFirmware = fw
                if (sn.isNotBlank()) detectedMac = sn
                log("DG8045 deviceinfo OK: model=$detectedModel fw=$detectedFirmware")
            }
        }

        // 2) DSL Line Info (DG8045 VDSL2 / ADSL2+ stats)
        for (dslEp in listOf("/api/ntwk/dslstatus", "/api/system/diagnose_dsl", "/api/ntwk/dsl")) {
            val r = httpGet(fullUrl(dslEp)) ?: continue
            if (!r.ok) continue
            val obj = parseJsonObj(r.body) ?: continue
            val downKbps = obj.optDouble("DownstreamCurrRate", obj.optDouble("DownCurrRate", obj.optDouble("downRate", 0.0)))
            val upKbps = obj.optDouble("UpstreamCurrRate", obj.optDouble("UpCurrRate", obj.optDouble("upRate", 0.0)))
            val maxDownKbps = obj.optDouble("DownstreamMaxRate", obj.optDouble("DownMaxRate", 0.0))
            val maxUpKbps = obj.optDouble("UpstreamMaxRate", obj.optDouble("UpMaxRate", 0.0))
            val snrDown = obj.optDouble("DownstreamNoiseMargin", obj.optDouble("DownSnrMargin", 0.0)).let { if (it > 80) it / 10.0 else it }
            val snrUp = obj.optDouble("UpstreamNoiseMargin", obj.optDouble("UpSnrMargin", 0.0)).let { if (it > 80) it / 10.0 else it }
            val attnDown = obj.optDouble("DownstreamAttenuation", obj.optDouble("DownAttenuation", 0.0)).let { if (it > 100) it / 10.0 else it }
            val attnUp = obj.optDouble("UpstreamAttenuation", obj.optDouble("UpAttenuation", 0.0)).let { if (it > 100) it / 10.0 else it }
            val mod = obj.optString("ModulationType", obj.optString("Standard", obj.optString("LineStatus", "")))
            if (downKbps > 0 || upKbps > 0 || snrDown > 0) {
                val downMbps = downKbps / 1000.0
                val upMbps = upKbps / 1000.0
                val maxDownMbps = maxDownKbps / 1000.0
                val maxUpMbps = maxUpKbps / 1000.0
                val qPct = when {
                    snrDown >= 15.0 -> 95
                    snrDown >= 10.0 -> 80
                    snrDown >= 6.0 -> 60
                    snrDown > 0.0 -> 40
                    else -> 0
                }
                val qLabel = when {
                    qPct >= 90 -> "ممتاز"
                    qPct >= 75 -> "جيد جداً"
                    qPct >= 55 -> "متوسط"
                    qPct > 0 -> "ضعيف"
                    else -> "غير مقروء"
                }
                cachedDslOrPon = DslLineInfo(
                    status = obj.optString("Status", "").ifBlank { if (downMbps > 0) "Up" else "غير مقروء" },
                    modulation = mod.ifBlank { "غير متوفر" },
                    downRateMbps = downMbps,
                    upRateMbps = upMbps,
                    maxDownMbps = maxDownMbps,
                    maxUpMbps = maxUpMbps,
                    snrDownDb = snrDown,
                    snrUpDb = snrUp,
                    attnDownDb = attnDown,
                    attnUpDb = attnUp,
                    qualityPercent = qPct,
                    qualityLabel = qLabel,
                    crcDown = obj.optInt("DownstreamCRC", obj.optInt("CRC", 0)),
                    fecDown = obj.optInt("DownstreamFEC", obj.optInt("FEC", 0)),
                    channelType = obj.optString("ChannelType", obj.optString("InterleaveMode", "-")).ifBlank { "-" },
                    annexMode = if (mod.contains("VDSL", true)) "VDSL2" else if (mod.contains("ADSL", true)) "ADSL" else ""
                )
                log("DG8045 DSL[$dslEp] OK: down=${"%.1f".format(downMbps)}M up=${"%.1f".format(upMbps)}M snr=${"%.1f".format(snrDown)}")
                break
            }
        }

        // 3) Connected Hosts
        for (hostEp in listOf("/api/system/HostInfo", "/api/system/hostinfo")) {
            val r = httpGet(fullUrl(hostEp)) ?: continue
            if (!r.ok) continue
            val arr = parseHuaweiArray(r.body) ?: continue
            if (arr.length() == 0) continue
            val out = mutableListOf<ConnectedDevice>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val ip = o.optString("IPAddress", o.optString("ip", ""))
                val mac = o.optString("MACAddress", o.optString("mac", ""))
                if (ip.isBlank() && mac.isBlank()) continue
                val iface = o.optString("InterfaceType", o.optString("Layer2Interface", "")).lowercase()
                val connType = when {
                    iface.contains("5g") || iface.contains("wlan2") || iface.contains("ac") || o.optString("Frequency", "").contains("5") -> DeviceConnectionType.WIFI_5
                    iface.contains("802") || iface.contains("wifi") || iface.contains("wlan") || iface.contains("2.4") -> DeviceConnectionType.WIFI_24
                    iface.contains("eth") || iface.contains("lan") -> DeviceConnectionType.LAN
                    else -> DeviceConnectionType.UNKNOWN
                }
                out.add(
                    ConnectedDevice(
                        id = mac.ifBlank { ip },
                        hostName = o.optString("HostName", o.optString("name", "جهاز متصل")).ifBlank { "جهاز متصل" },
                        ipAddress = ip,
                        macAddress = mac,
                        connectionType = connType,
                        isActive = o.optBoolean("Active", true)
                    )
                )
            }
            if (out.isNotEmpty()) {
                cachedDevices = out
                log("DG8045 hosts[$hostEp]=${cachedDevices.size}")
                break
            }
        }

        // 4) Wi-Fi 2.4GHz & 5GHz Basic Info
        for (wifiEp in listOf("/api/ntwk/WlanBasic", "/api/ntwk/wlanbasic")) {
            val r = httpGet(fullUrl(wifiEp)) ?: continue
            if (!r.ok) continue
            val arr = parseHuaweiArray(r.body) ?: continue
            var foundAny = false
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val ssid = o.optString("SSID", o.optString("WifiSsid", ""))
                if (ssid.isBlank()) continue
                val band = o.optString("FrequencyBand", o.optString("band", o.optString("WifiFrequency", if (i > 0) "5GHz" else "2.4GHz")))
                val is5G = band.contains("5") || o.optInt("ID", 0) >= 5
                val cfg = WifiBandConfig(
                    band = if (is5G) "5GHz" else "2.4GHz",
                    enabled = o.optBoolean("Enable", o.optBoolean("WifiEnable", true)),
                    ssid = ssid,
                    isHidden = o.optBoolean("SSIDAdvertisementEnabled", true).not(),
                    channel = o.optString("Channel", o.optString("WifiChannel", "Auto")).ifBlank { "Auto" },
                    standard = o.optString("Standard", o.optString("WifiMode", "")),
                    password = o.optString("WpaPreSharedKey", o.optString("PreSharedKey", ""))
                )
                if (is5G) {
                    cachedWifi5 = cfg
                    cachedWifi5Raw = o
                } else {
                    cachedWifi24 = cfg
                    cachedWifi24Raw = o
                }
                foundAny = true
            }
            if (foundAny) {
                log("DG8045 WiFi[$wifiEp] OK: 2.4='${cachedWifi24.ssid}'(ch=${cachedWifi24.channel}) 5='${cachedWifi5.ssid}'(ch=${cachedWifi5.channel})")
                break
            }
        }
    }

    override suspend fun updateWifiConfig(config: WifiBandConfig): DriverResult<Unit> {
        if (config.band.startsWith("5") && (!profile.modelType.supports5GHz || detectedModel.contains("DG8045", true))) {
            return DriverResult.Error("راوتر Huawei EchoLife DG8045 يدعم تردد 2.4GHz فقط (لا يحتوي على راديو 5GHz).")
        }
        if (!nativeAuthenticated || !isHomeGwApi) return DriverResult.Error(smartWebNotice())
        val is5G = config.band.startsWith("5")
        val raw = (if (is5G) cachedWifi5Raw else cachedWifi24Raw)?.let { JSONObject(it.toString()) } ?: JSONObject()
        raw.put("SSID", config.ssid)
        raw.put("Enable", config.enabled)
        raw.put("Channel", if (config.channel.equals("Auto", true) || config.channel.isBlank()) "0" else config.channel)
        if (config.password.isNotBlank()) {
            raw.put("WpaPreSharedKey", config.password)
        }
        val payload = JSONObject().apply {
            put("csrf", csrfJson())
            put("data", raw)
        }
        for (ep in listOf("/api/ntwk/WlanBasic", "/api/ntwk/wlanbasic")) {
            val resp = httpPostJson(fullUrl(ep), payload) ?: continue
            val j = parseJsonObj(resp.body)
            updateCsrfFromJson(j)
            val err = j?.optString("errorCategory", "") ?: ""
            log("DG8045 WiFi save[$ep] HTTP ${resp.code} err=${err.ifBlank { "-" }}")
            if (resp.ok && (err == "ok" || err == "0" || j?.optInt("errorCategory", -1) == 0)) {
                if (is5G) cachedWifi5 = config else cachedWifi24 = config
                return DriverResult.Success(Unit)
            }
        }
        return DriverResult.Error(smartWebNotice())
    }

    override suspend fun reboot(): DriverResult<Unit> {
        if (!nativeAuthenticated || !isHomeGwApi) return DriverResult.Error(smartWebNotice())
        val resp = httpPostJson(
            fullUrl("/api/system/reboot"),
            JSONObject().apply {
                put("csrf", csrfJson())
                put("data", JSONObject())
            }
        )
        log("DG8045 reboot HTTP ${resp?.code ?: 0}")
        return if (resp?.ok == true) DriverResult.Success(Unit) else DriverResult.Error(smartWebNotice())
    }

    private suspend fun refreshGponOntData() {
        // Optical power (Rx / Tx dBm)
        httpGet(fullUrl("/html/amp/opticinfo/getOpticInfo.asp"))?.takeIf { it.ok }?.body?.let { body ->
            val rx = Regex("rxPower\\s*[:=]\\s*['\"]?(-?\\d+(?:\\.\\d+)?)", RegexOption.IGNORE_CASE).find(body)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
                ?: Regex("(-?\\d{1,2}\\.\\d{1,2})\\s*dBm", RegexOption.IGNORE_CASE).find(body)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
                ?: 0.0
            val (qPct, qLabel) = opticalQuality(rx)
            cachedDslOrPon = DslLineInfo(
                status = if (rx != 0.0 && rx > -29.0) "Up (GPON)" else "غير مقروء",
                modulation = if (rx != 0.0) "GPON Optical (Rx: $rx dBm)" else "GPON",
                qualityPercent = if (rx != 0.0) qPct else 0,
                qualityLabel = if (rx != 0.0) qLabel else "غير مقروء",
                channelType = "-",
                annexMode = "GPON"
            )
            log("Huawei GPON opticinfo: rx=$rx dBm")
        }

        // Connected LAN devices: parse row-by-row so MAC and IP ALWAYS come from the same row
        httpGet(fullUrl("/html/bbsp/common/GetLanUserDevInfo.asp"))?.takeIf { it.ok }?.body?.let { body ->
            val macRe = Regex("((?:[0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2})")
            val ipRe = Regex("\\b(\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3})\\b")
            val rows = if (body.contains("<tr", ignoreCase = true)) {
                body.split(Regex("<tr", RegexOption.IGNORE_CASE))
            } else {
                body.split("\n")
            }
            val devices = mutableListOf<ConnectedDevice>()
            for (row in rows) {
                val mac = macRe.find(row)?.value?.uppercase() ?: continue
                val ip = ipRe.find(row)?.value.orEmpty()
                if (devices.any { it.macAddress == mac }) continue
                devices.add(
                    ConnectedDevice(
                        id = mac,
                        hostName = "جهاز شبكة ${devices.size + 1}",
                        ipAddress = ip,
                        macAddress = mac,
                        connectionType = DeviceConnectionType.UNKNOWN,
                        isActive = true
                    )
                )
            }
            if (devices.isNotEmpty()) {
                cachedDevices = devices
                log("Huawei GPON hosts parsed=${cachedDevices.size}")
            }
        }
    }

    override suspend fun getOverview(): DriverResult<RouterOverview> {
        if (!nativeAuthenticated) {
            return DriverResult.Error("غير مسجّل دخول على الراوتر. أعد إدخال كلمة المرور وحاول مجدداً.")
        }
        if (isHomeGwApi) refreshHomeGwData() else refreshGponOntData()
        return DriverResult.Success(buildBaseOverview())
    }

    override suspend fun logout() {
        if (nativeAuthenticated) {
            if (isHomeGwApi) {
                runCatching {
                    httpPostJson(
                        fullUrl("/api/system/user_logout"),
                        JSONObject().apply { put("csrf", csrfJson()) }
                    )
                }
            } else {
                runCatching { httpPostForm(fullUrl("/logout.cgi"), emptyMap()) }
            }
        }
        super.logout()
    }
}
