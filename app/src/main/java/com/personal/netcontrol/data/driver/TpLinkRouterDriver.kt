package com.personal.netcontrol.data.driver

import com.personal.netcontrol.data.model.*
import org.json.JSONObject

/**
 * Native read driver for TP-Link GPON / XPON routers (XX230v, XC220-G3v, TX-6610, XZ000).
 * - Safely probes /cgi/getParm (classic Agile/RSA param endpoint) and /cgi-bin/luci
 * - Logs exact API signature for live tuning without risking lockouts.
 * - Routes unsupported write actions seamlessly to Smart WebView with official TP-Link manual path.
 */
class TpLinkRouterDriver(profile: RouterProfile) : BaseVendorRouterDriver(profile) {

    private var hasAgileGetParm: Boolean = false

    override suspend fun connectAndLogin(): DriverResult<RouterOverview> {
        log("TP-Link Probe: $baseUrl (model=${profile.modelType.name}, mode=${if (isRemote) "REMOTE" else "LOCAL"})")
        val root = httpGet("/")
        if (root == null) {
            return DriverResult.Error("تعذر الوصول إلى $baseUrl — تأكد من العنوان وبروتوكول HTTPS/HTTP.")
        }
        reachable = true
        lastHttpCode = root.code
        detectedTitle = extractTitle(root.body)
        if (detectedTitle.isNotBlank()) detectedModel = detectedTitle
        log("GET / -> HTTP ${root.code} title=${detectedTitle.ifBlank { "-" }}")

        // Safe read-only probe for TP-Link Agile Config / GPON API
        val parmResp = httpPostForm("/cgi/getParm", emptyMap())
        if (parmResp != null && parmResp.ok && (parmResp.body.contains("nn=") || parmResp.body.contains("ee="))) {
            hasAgileGetParm = true
            log("TP-Link /cgi/getParm detected (RSA Agile API)")
        } else {
            val luciResp = httpGet("/cgi-bin/luci")
            if (luciResp != null && luciResp.ok) {
                log("TP-Link /cgi-bin/luci detected (HTTP ${luciResp.code})")
            }
        }

        // Safe best-effort login only on classic TP-Link Basic auth / tokenless form if present
        if (profile.password.isNotBlank() && !hasAgileGetParm) {
            val authToken = toBase64("${profile.username.ifBlank { "admin" }}:${profile.password}")
            val loginResp = httpPostForm(
                "/cgi-bin/luci/;stok=/login?form=login",
                mapOf("operation" to "login", "password" to profile.password),
                headers = mapOf("Authorization" to "Basic $authToken")
            )
            if (loginResp != null && loginResp.ok && loginResp.body.contains("stok")) {
                nativeAuthenticated = true
                log("TP-Link LuCI login OK")
            } else {
                log("TP-Link native login requires browser JS RSA encryption — using safe Smart Web mode")
            }
        } else if (hasAgileGetParm) {
            log("TP-Link RSA login delegated cleanly to Smart WebView to prevent lockout")
        }

        return DriverResult.Success(buildBaseOverview())
    }
}
