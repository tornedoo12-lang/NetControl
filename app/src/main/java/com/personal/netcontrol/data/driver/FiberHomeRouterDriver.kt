package com.personal.netcontrol.data.driver

import com.personal.netcontrol.data.model.*
import org.json.JSONObject

/**
 * Native read driver for FiberHome GPON ONT (AN5506-04, HG6143D, HG6245D, HG6543C).
 * - Supports /cgi-bin/ajax (get_session_id + do_login) and probes Boa formLogin signature
 * - Reads device info, optical Rx/Tx power, and connected LAN hosts when exposed.
 * - Delegates restricted write operations cleanly to Smart WebView with official FiberHome manual path.
 */
class FiberHomeRouterDriver(profile: RouterProfile) : BaseVendorRouterDriver(profile) {

    private var sessionId: String = ""

    override suspend fun connectAndLogin(): DriverResult<RouterOverview> {
        log("FiberHome Probe: $baseUrl (model=${profile.modelType.name}, mode=${if (isRemote) "REMOTE" else "LOCAL"})")
        val root = httpGet("/")
        if (root == null) {
            return DriverResult.Error("تعذر الوصول إلى $baseUrl — تأكد من العنوان والاتصال (HTTP).")
        }
        reachable = true
        lastHttpCode = root.code
        detectedTitle = extractTitle(root.body)
        if (detectedTitle.isNotBlank()) detectedModel = detectedTitle
        log("GET / -> HTTP ${root.code} title=${detectedTitle.ifBlank { "-" }}")

        if (profile.password.isBlank()) return DriverResult.Success(buildBaseOverview())

        // Branch 1: Newer FiberHome /cgi-bin/ajax JSON API (HG6143D / HG6245D / HG6543C)
        if (tryAjaxLogin()) {
            nativeAuthenticated = true
            refreshAjaxData()
            return DriverResult.Success(buildBaseOverview())
        }

        // Branch 2: Classic AN5506 /boaform/admin/formLogin probe
        val boaResp = httpPostForm(
            "/boaform/admin/formLogin",
            mapOf(
                "username" to profile.username.ifBlank { "admin" },
                "psd" to profile.password
            )
        )
        if (boaResp != null && boaResp.ok && !boaResp.body.contains("formLogin", true)) {
            nativeAuthenticated = true
            log("FiberHome boaform login OK")
        } else {
            log("FiberHome native login not accepted by ISP firmware — keeping safe Smart Web mode")
        }
        return DriverResult.Success(buildBaseOverview())
    }

    private suspend fun tryAjaxLogin(): Boolean {
        val sessResp = httpGet("/cgi-bin/ajax?ajaxmethod=get_session_id") ?: return false
        if (!sessResp.ok || !sessResp.body.trim().startsWith("{")) {
            log("FiberHome ajax get_session_id -> HTTP ${sessResp.code}")
            return false
        }
        val sessJson = runCatching { JSONObject(sessResp.body) }.getOrNull() ?: return false
        sessionId = sessJson.optString("sessionid", sessJson.optString("sessionId", ""))
        val loginResp = httpPostForm(
            "/cgi-bin/ajax",
            mapOf(
                "ajaxmethod" to "do_login",
                "username" to profile.username.ifBlank { "admin" },
                "loginpd" to sha256Hex(profile.password),
                "sessionid" to sessionId
            )
        ) ?: return false
        log("FiberHome ajax do_login -> HTTP ${loginResp.code}")
        val obj = runCatching { JSONObject(loginResp.body) }.getOrNull() ?: return false
        return obj.optInt("login_result", -1) == 0 || obj.optString("result").equals("ok", true)
    }

    private suspend fun refreshAjaxData() {
        httpGet("/cgi-bin/ajax?ajaxmethod=get_device_info&_=${System.currentTimeMillis()}")?.takeIf { it.ok }?.body?.let { body ->
            runCatching { JSONObject(body) }.getOrNull()?.let { obj ->
                detectedModel = obj.optString("ModelName", obj.optString("model", detectedModel))
                detectedFirmware = obj.optString("SoftwareVersion", obj.optString("sw_ver", detectedFirmware))
                log("FiberHome deviceinfo OK: model=$detectedModel")
            }
        }
        httpGet("/cgi-bin/ajax?ajaxmethod=get_optical_info&_=${System.currentTimeMillis()}")?.takeIf { it.ok }?.body?.let { body ->
            val rx = Regex("(-?\\d{1,2}\\.\\d{1,2})\\s*dBm", RegexOption.IGNORE_CASE).find(body)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0
            if (rx != 0.0) {
                val (qPct, qLabel) = opticalQuality(rx)
                cachedDslOrPon = DslLineInfo(
                    status = "Up (GPON)",
                    modulation = "FiberHome GPON (Rx: $rx dBm)",
                    qualityPercent = qPct,
                    qualityLabel = qLabel,
                    annexMode = "GPON"
                )
                log("FiberHome optical rx=$rx dBm")
            }
        }
        httpGet("/cgi-bin/ajax?ajaxmethod=get_lan_user_info&_=${System.currentTimeMillis()}")?.takeIf { it.ok }?.body?.let { body ->
            val arr = parseJsonArraySafe(body)
            if (arr != null && arr.length() > 0) {
                val out = mutableListOf<ConnectedDevice>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val ip = o.optString("IP", o.optString("ip", ""))
                    val mac = o.optString("MAC", o.optString("mac", ""))
                    if (ip.isBlank() && mac.isBlank()) continue
                    out.add(
                        ConnectedDevice(
                            id = mac.ifBlank { ip },
                            hostName = o.optString("HostName", o.optString("name", "جهاز FiberHome")).ifBlank { "جهاز FiberHome" },
                            ipAddress = ip,
                            macAddress = mac,
                            connectionType = DeviceConnectionType.UNKNOWN,
                            isActive = true
                        )
                    )
                }
                if (out.isNotEmpty()) cachedDevices = out
                log("FiberHome hosts=${cachedDevices.size}")
            }
        }
    }

    override suspend fun getOverview(): DriverResult<RouterOverview> {
        if (nativeAuthenticated) refreshAjaxData()
        return DriverResult.Success(buildBaseOverview())
    }
}
