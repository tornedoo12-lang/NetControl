package com.personal.netcontrol.data.driver

import com.personal.netcontrol.data.model.*
import org.json.JSONObject

/**
 * Native read driver for ZTE GPON ONT (ZXHN F670L, F660, F680, F609, F673AV9, F6600P, H1600)
 * and ZTE VDSL (H168N, H188A, H198A).
 * - Supports modern ZTE LUA/JSON login_token + SHA-256(password + token)
 * - Supports classic Frm_Logintoken HTML login
 * - Reads device info, connected LAN devices, Wi-Fi info, and optical/DSL status when exposed.
 */
class ZteRouterDriver(profile: RouterProfile) : BaseVendorRouterDriver(profile) {

    private var isModernLua: Boolean = false

    override suspend fun connectAndLogin(): DriverResult<RouterOverview> {
        log("ZTE Probe: $baseUrl (model=${profile.modelType.name}, mode=${if (isRemote) "REMOTE" else "LOCAL"})")
        val root = httpGet("/")
        if (root == null) {
            return DriverResult.Error("تعذر الوصول إلى $baseUrl — تأكد من العنوان والاتصال (HTTP/HTTPS).")
        }
        reachable = true
        lastHttpCode = root.code
        detectedTitle = extractTitle(root.body)
        if (detectedTitle.isNotBlank()) detectedModel = detectedTitle
        log("GET / -> HTTP ${root.code} title=${detectedTitle.ifBlank { "-" }}")

        if (profile.password.isBlank()) {
            return DriverResult.Success(buildBaseOverview())
        }

        // Branch 1: Modern ZTE LUA/XML API
        if (tryModernLuaLogin()) {
            isModernLua = true
            nativeAuthenticated = true
            refreshModernLuaData()
            return DriverResult.Success(buildBaseOverview())
        }

        // Branch 2: Classic Frm_Logintoken form login
        if (tryClassicFormLogin(root.body)) {
            isModernLua = false
            nativeAuthenticated = true
            return DriverResult.Success(buildBaseOverview())
        }

        log("ZTE native login not accepted by ISP firmware — keeping safe Smart Web mode")
        return DriverResult.Success(buildBaseOverview())
    }

    private suspend fun tryModernLuaLogin(): Boolean {
        val tokResp = httpGet("/?_type=loginData&_tag=login_token") ?: return false
        if (!tokResp.ok || tokResp.body.isBlank()) {
            log("ZTE login_token -> HTTP ${tokResp.code}")
            return false
        }
        val token = Regex("<ajax_response_xml_root>\\s*([^<]+)\\s*</ajax_response_xml_root>", RegexOption.IGNORE_CASE)
            .find(tokResp.body)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        if (token.isBlank()) {
            log("ZTE login_token: no XML token")
            return false
        }
        val hashed = sha256Hex(profile.password + token)
        val loginResp = httpPostForm(
            "/?_type=loginData&_tag=login_entry",
            mapOf(
                "Username" to profile.username.ifBlank { "admin" },
                "Password" to hashed,
                "action" to "login"
            )
        ) ?: return false
        log("ZTE LUA login -> HTTP ${loginResp.code}")
        val okJson = runCatching { JSONObject(loginResp.body) }.getOrNull()
        return if (okJson != null) {
            okJson.optInt("login_need_refresh", 0) == 1 || okJson.optString("loginErrMsg", "").isBlank()
        } else {
            loginResp.ok && !loginResp.body.contains("loginErrMsg", true)
        }
    }

    private suspend fun tryClassicFormLogin(rootHtml: String): Boolean {
        val token = Regex("Frm_Logintoken[\"']?\\s*(?:value=|,)\\s*[\"']?(\\d+)", RegexOption.IGNORE_CASE)
            .find(rootHtml)?.groupValues?.getOrNull(1).orEmpty()
        if (token.isBlank()) return false
        val loginResp = httpPostForm(
            "/",
            mapOf(
                "action" to "login",
                "Username" to profile.username.ifBlank { "admin" },
                "Password" to profile.password,
                "Frm_Logintoken" to token
            )
        ) ?: return false
        log("ZTE classic login -> HTTP ${loginResp.code}")
        return loginResp.ok && !loginResp.body.contains("Frm_Logintoken", true)
    }

    private suspend fun refreshModernLuaData() {
        httpGet("/?_type=menuData&_tag=accessdev_landevs_lua.lua")?.takeIf { it.ok }?.body?.let { body ->
            val macMatches = Regex("((?:[0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2})").findAll(body).map { it.value.uppercase() }.distinct().toList()
            val ipMatches = Regex("\\b(192\\.168\\.\\d+\\.\\d+)\\b").findAll(body).map { it.value }.distinct().toList()
            if (macMatches.isNotEmpty()) {
                cachedDevices = macMatches.mapIndexed { idx, mac ->
                    ConnectedDevice(
                        id = mac,
                        hostName = "جهاز ZTE ${idx + 1}",
                        ipAddress = ipMatches.getOrElse(idx) { "" },
                        macAddress = mac,
                        connectionType = DeviceConnectionType.UNKNOWN,
                        isActive = true
                    )
                }
                log("ZTE hosts parsed=${cachedDevices.size}")
            }
        }
        httpGet("/?_type=menuData&_tag=pon_info_lua.lua")?.takeIf { it.ok }?.body?.let { body ->
            val rx = Regex("(-?\\d{1,2}\\.\\d{1,2})\\s*dBm", RegexOption.IGNORE_CASE).find(body)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0
            if (rx != 0.0) {
                val (qPct, qLabel) = opticalQuality(rx)
                cachedDslOrPon = DslLineInfo(
                    status = "Up (GPON)",
                    modulation = "ZTE GPON Optical (Rx: $rx dBm)",
                    qualityPercent = qPct,
                    qualityLabel = qLabel,
                    annexMode = "GPON"
                )
                log("ZTE GPON optical rx=$rx dBm")
            }
        }
    }

    override suspend fun getOverview(): DriverResult<RouterOverview> {
        if (nativeAuthenticated && isModernLua) refreshModernLuaData()
        return DriverResult.Success(buildBaseOverview())
    }

    override suspend fun logout() {
        if (nativeAuthenticated && isModernLua) {
            runCatching { httpPostForm("/?_type=loginData&_tag=logout_entry", mapOf("IF_LogOff" to "1")) }
        }
        super.logout()
    }
}
