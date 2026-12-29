package com.personal.netcontrol.data.driver

import com.personal.netcontrol.data.model.*
import org.json.JSONObject

/**
 * Native read driver for Nokia / Alcatel-Lucent GPON ONT (G-2425G-A, G-240W-C, G-140W-F, XS-2426G).
 * - Default IP per Nokia product guide: 192.168.1.254 (HTTPS), default user: userAdmin
 * - Safely extracts CSRF token if present and reads status / GPON optical / LAN hosts when exposed.
 * - Routes unsupported write operations seamlessly to Smart WebView with official Nokia manual path.
 */
class NokiaRouterDriver(profile: RouterProfile) : BaseVendorRouterDriver(profile) {

    private var csrfToken: String = ""

    override suspend fun connectAndLogin(): DriverResult<RouterOverview> {
        log("Nokia Probe: $baseUrl (model=${profile.modelType.name}, mode=${if (isRemote) "REMOTE" else "LOCAL"})")
        val root = httpGet("/")
        if (root == null) {
            return DriverResult.Error("تعذر الوصول إلى $baseUrl — العنوان الافتراضي لراوترات Nokia غالباً 192.168.1.254.")
        }
        reachable = true
        lastHttpCode = root.code
        detectedTitle = extractTitle(root.body)
        if (detectedTitle.isNotBlank()) detectedModel = detectedTitle
        log("GET / -> HTTP ${root.code} title=${detectedTitle.ifBlank { "-" }}")

        if (profile.password.isBlank()) return DriverResult.Success(buildBaseOverview())

        csrfToken = Regex("csrf[_-]?token[\"']?\\s*[:=]\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
            .find(root.body)?.groupValues?.getOrNull(1).orEmpty()

        val loginResp = httpPostForm(
            "/login_app.cgi",
            buildMap {
                put("name", profile.username.ifBlank { "userAdmin" })
                put("pswd", profile.password)
                if (csrfToken.isNotBlank()) put("csrf_token", csrfToken)
            }
        ) ?: httpPostForm(
            "/login.cgi",
            mapOf(
                "username" to profile.username.ifBlank { "userAdmin" },
                "password" to profile.password
            )
        )

        if (loginResp != null && loginResp.ok && !loginResp.body.contains("login_app", true)) {
            log("Nokia login -> HTTP ${loginResp.code}")
            nativeAuthenticated = true
            refreshNokiaData()
        } else {
            log("Nokia native login not accepted by ISP firmware — keeping safe Smart Web mode")
        }
        return DriverResult.Success(buildBaseOverview())
    }

    private suspend fun refreshNokiaData() {
        httpGet("/gpon_app.cgi?gpon")?.takeIf { it.ok }?.body?.let { body ->
            val rx = Regex("(-?\\d{1,2}\\.\\d{1,2})\\s*dBm", RegexOption.IGNORE_CASE).find(body)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0
            if (rx != 0.0) {
                val (qPct, qLabel) = opticalQuality(rx)
                cachedDslOrPon = DslLineInfo(
                    status = "Up (GPON)",
                    modulation = "Nokia GPON (Rx: $rx dBm)",
                    qualityPercent = qPct,
                    qualityLabel = qLabel,
                    annexMode = "GPON"
                )
                log("Nokia GPON optical rx=$rx dBm")
            }
        }
        httpGet("/lan_app.cgi?lan")?.takeIf { it.ok }?.body?.let { body ->
            val macMatches = Regex("((?:[0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2})").findAll(body).map { it.value.uppercase() }.distinct().toList()
            val ipMatches = Regex("\\b(192\\.168\\.\\d+\\.\\d+)\\b").findAll(body).map { it.value }.distinct().toList()
            if (macMatches.isNotEmpty()) {
                cachedDevices = macMatches.mapIndexed { idx, mac ->
                    ConnectedDevice(
                        id = mac,
                        hostName = "جهاز Nokia ${idx + 1}",
                        ipAddress = ipMatches.getOrElse(idx) { "" },
                        macAddress = mac,
                        connectionType = DeviceConnectionType.UNKNOWN,
                        isActive = true
                    )
                }
                log("Nokia hosts parsed=${cachedDevices.size}")
            }
        }
    }

    override suspend fun getOverview(): DriverResult<RouterOverview> {
        if (nativeAuthenticated) refreshNokiaData()
        return DriverResult.Success(buildBaseOverview())
    }
}
