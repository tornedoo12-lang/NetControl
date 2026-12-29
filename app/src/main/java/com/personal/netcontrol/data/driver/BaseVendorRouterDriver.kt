package com.personal.netcontrol.data.driver

import android.util.Base64
import com.personal.netcontrol.data.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/**
 * Shared safe base class for native non-Zyxel vendor router drivers (Huawei, ZTE, TP-Link, FiberHome, Nokia).
 * - Uses strict single-attempt login (avoids ISP lockout timers).
 * - Logs redacted diagnostic details (HTTP codes, endpoint signatures, parsed field counts — never passwords/tokens).
 * - Gracefully delegates unsupported or ISP-restricted write actions to Smart WebView (via "وضع المتصفح الذكي").
 */
abstract class BaseVendorRouterDriver(
    protected val profile: RouterProfile
) : RouterDriver {

    private val _logs = mutableListOf<String>()
    override val diagnosticLog: List<String> get() = _logs.toList()

    protected val activeHost: String = profile.activeHost()
    protected val scheme: String = if (profile.useHttps) "https" else "http"
    protected val baseUrl: String = "$scheme://$activeHost"
    protected val isRemote: Boolean = profile.isUsingRemote()
    protected val jsonMedia = "application/json; charset=utf-8".toMediaType()

    protected val client = LocalNetworkClient.buildLanClient(
        targetHost = activeHost,
        allowSelfSigned = isRemote && profile.trustSelfSignedRemote,
        allowCleartext = !isRemote
    )

    protected var reachable: Boolean = false
    protected var nativeAuthenticated: Boolean = false
    protected var lastHttpCode: Int = 0
    protected var detectedTitle: String = ""
    protected var detectedModel: String = profile.modelType.label
    protected var detectedFirmware: String = profile.modelType.brand
    protected var detectedMac: String = ""
    protected var cachedDevices: List<ConnectedDevice> = emptyList()
    protected var cachedWifi24: WifiBandConfig = WifiBandConfig(
        band = "2.4GHz",
        enabled = false,
        ssid = "",
        channel = "-",
        standard = "-"
    )
    protected var cachedWifi5: WifiBandConfig = WifiBandConfig(
        band = "5GHz",
        enabled = false,
        ssid = if (!profile.modelType.supports5GHz) "غير مدعوم لهذا الموديل" else "",
        channel = "-",
        standard = "-"
    )
    protected var cachedDslOrPon: DslLineInfo = DslLineInfo(
        status = "غير مقروء بعد",
        modulation = if (profile.modelType.isGpon) "GPON" else profile.modelType.brand,
        qualityPercent = 0,
        qualityLabel = "بانتظار القراءة",
        channelType = "-"
    )

    protected fun log(msg: String) {
        val clean = redact(msg)
        _logs.add(clean)
        if (_logs.size > 80) _logs.removeAt(0)
    }

    private fun redact(input: String): String {
        var out = input
        val pass = profile.password
        if (pass.length >= 3) out = out.replace(pass, "***")
        return out.replace(Regex("(password|passwd|pwd|token|csrf|onttoken|session|cookie|stok)([=:\"']+)[^&\\s,\"'}]+", RegexOption.IGNORE_CASE)) { m ->
            "${m.groupValues[1]}${m.groupValues[2]}***"
        }
    }

    protected fun smartWebNotice(): String =
        "موديل ${profile.modelType.brand} يعمل بوضع المتصفح الذكي لهذا الإجراء — سيتم فتح صفحة الراوتر الذكية بالدخول التلقائي."

    protected fun sha256Hex(input: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    protected fun toBase64(input: String): String =
        Base64.encodeToString(input.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

    protected fun extractTitle(html: String): String =
        Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1)
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            .orEmpty()

    protected data class HttpReply(val code: Int, val body: String, val server: String = "", val ok: Boolean = code in 200..299)

    protected suspend fun httpGet(path: String, headers: Map<String, String> = emptyMap()): HttpReply? =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = if (path.startsWith("http")) path else "$baseUrl$path"
                val b = Request.Builder().url(url).get()
                    .header("User-Agent", "NetControl/2.36")
                    .header("Referer", "$baseUrl/")
                headers.forEach { (k, v) -> b.header(k, v) }
                client.newCall(b.build()).execute().use { resp ->
                    HttpReply(resp.code, resp.body?.string().orEmpty().take(120_000), resp.header("Server").orEmpty())
                }
            }.getOrNull()
        }

    protected suspend fun httpPostForm(
        path: String,
        fields: Map<String, String>,
        headers: Map<String, String> = emptyMap()
    ): HttpReply? = withContext(Dispatchers.IO) {
        runCatching {
            val form = FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()
            val url = if (path.startsWith("http")) path else "$baseUrl$path"
            val b = Request.Builder().url(url).post(form)
                .header("User-Agent", "NetControl/2.36")
                .header("Referer", "$baseUrl/")
                .header("Origin", baseUrl)
            headers.forEach { (k, v) -> b.header(k, v) }
            client.newCall(b.build()).execute().use { resp ->
                HttpReply(resp.code, resp.body?.string().orEmpty().take(120_000), resp.header("Server").orEmpty())
            }
        }.getOrNull()
    }

    protected suspend fun httpPostJson(
        path: String,
        json: JSONObject,
        headers: Map<String, String> = emptyMap()
    ): HttpReply? = withContext(Dispatchers.IO) {
        runCatching {
            val url = if (path.startsWith("http")) path else "$baseUrl$path"
            val b = Request.Builder().url(url).post(json.toString().toRequestBody(jsonMedia))
                .header("User-Agent", "NetControl/2.36")
                .header("Referer", "$baseUrl/")
                .header("Origin", baseUrl)
                .header("X-Requested-With", "XMLHttpRequest")
            headers.forEach { (k, v) -> b.header(k, v) }
            client.newCall(b.build()).execute().use { resp ->
                HttpReply(resp.code, resp.body?.string().orEmpty().take(120_000), resp.header("Server").orEmpty())
            }
        }.getOrNull()
    }

    protected fun parseJsonArraySafe(raw: String): JSONArray? {
        val t = raw.trim()
        return runCatching {
            when {
                t.startsWith("[") -> JSONArray(t)
                t.startsWith("{") -> {
                    val obj = JSONObject(t)
                    val arr = obj.optJSONArray("Object")
                        ?: obj.optJSONArray("data")
                        ?: obj.optJSONArray("hosts")
                        ?: obj.optJSONArray("list")
                        ?: obj.optJSONArray("devices")
                    arr
                }
                else -> null
            }
        }.getOrNull()
    }

    protected fun opticalQuality(rxDbm: Double): Pair<Int, String> = when {
        rxDbm == 0.0 -> 0 to "غير متاح"
        rxDbm in -23.0..-8.0 -> 96 to "ممتاز (GPON)"
        rxDbm in -26.0..-23.0 -> 78 to "جيد (GPON)"
        rxDbm in -28.0..-26.0 -> 52 to "مقبول (ضعف بسيط)"
        rxDbm < -28.0 -> 25 to "إشارة فايبر ضعيفة"
        else -> 65 to "تحقق من شدة الإشارة"
    }

    protected fun buildBaseOverview(): RouterOverview {
        val modeStatus = when {
            nativeAuthenticated -> "متصل أصلياً (API) • HTTP $lastHttpCode"
            reachable -> "متاح (HTTP $lastHttpCode) • جاهز للتحكم الذكي"
            else -> "جاهز للمتصفح الذكي"
        }
        return RouterOverview(
            modelName = detectedModel.ifBlank { profile.modelType.label }.take(42),
            firmwareVersion = detectedFirmware.ifBlank { profile.modelType.brand },
            host = activeHost,
            isConnected = reachable,
            uptimeText = if (nativeAuthenticated) "Native ${profile.modelType.brand}" else "Smart Web",
            connectedCount = cachedDevices.size,
            connectionQuality = if (profile.modelType.isGpon) "GPON فايبر" else profile.modelType.brand,
            lanMac = detectedMac,
            wanStatus = modeStatus,
            wanRxKbps = 0,
            wanTxKbps = 0,
            dhcpStart = "-",
            dhcpEnd = "-",
            guestSsid = ""
        )
    }

    override suspend fun getOverview(): DriverResult<RouterOverview> = DriverResult.Success(buildBaseOverview())
    override suspend fun getConnectedDevices(): DriverResult<List<ConnectedDevice>> = DriverResult.Success(cachedDevices)
    override suspend fun getBlockedMacs(): DriverResult<List<String>> = DriverResult.Success(emptyList())
    override suspend fun blockMac(mac: String): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun unblockMac(mac: String): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun getWifiConfig(band: String): DriverResult<WifiBandConfig> =
        DriverResult.Success(if (band.startsWith("5")) cachedWifi5 else cachedWifi24)
    override suspend fun updateWifiConfig(config: WifiBandConfig): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun getGuestWifiConfigs(): DriverResult<List<GuestWifiConfig>> = DriverResult.Success(emptyList())
    override suspend fun updateGuestWifiConfig(config: GuestWifiConfig): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun getDslLineInfo(): DriverResult<DslLineInfo> = DriverResult.Success(cachedDslOrPon)
    override suspend fun getDnsConfig(): DriverResult<DnsConfig> = DriverResult.Success(DnsConfig("", ""))
    override suspend fun updateDnsConfig(config: DnsConfig): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun getPppoeConfig(): DriverResult<PppoeConfig> = DriverResult.Success(PppoeConfig())
    override suspend fun updatePppoeConfig(config: PppoeConfig): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun getDdnsConfig(): DriverResult<DdnsConfig> = DriverResult.Success(DdnsConfig())
    override suspend fun updateDdnsConfig(config: DdnsConfig): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun getPortForwardRules(): DriverResult<List<PortForwardRule>> = DriverResult.Success(emptyList())
    override suspend fun addPortForwardRule(rule: PortForwardRule): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun deletePortForwardRule(index: Int): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun getLanDhcpConfig(): DriverResult<LanDhcpConfig> = DriverResult.Success(LanDhcpConfig(routerIp = activeHost))
    override suspend fun updateLanDhcpConfig(config: LanDhcpConfig): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun getStaticDhcpLeases(): DriverResult<List<StaticDhcpLease>> = DriverResult.Success(emptyList())
    override suspend fun addStaticDhcpLease(lease: StaticDhcpLease): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun deleteStaticDhcpLease(index: Int): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun getFirewallConfig(): DriverResult<FirewallConfig> = DriverResult.Success(FirewallConfig())
    override suspend fun updateFirewallConfig(config: FirewallConfig): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun getParentalRules(): DriverResult<List<ParentalRule>> = DriverResult.Success(emptyList())
    override suspend fun addParentalRule(rule: ParentalRule): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun deleteParentalRule(index: Int): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun getLocalDnsEntries(): DriverResult<List<LocalDnsEntry>> = DriverResult.Success(emptyList())
    override suspend fun addLocalDnsEntry(entry: LocalDnsEntry): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun deleteLocalDnsEntry(index: Int): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun getSystemTimeConfig(): DriverResult<SystemTimeConfig> = DriverResult.Success(SystemTimeConfig())
    override suspend fun updateSystemTimeConfig(config: SystemTimeConfig): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun getManagementServices(): DriverResult<ManagementServiceStatus> =
        DriverResult.Success(ManagementServiceStatus(httpLan = !profile.useHttps, httpsLan = profile.useHttps))
    override suspend fun updateHttpsRemoteAccess(enabled: Boolean, port: Int): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun getRouterLogs(): DriverResult<List<String>> = DriverResult.Success(_logs.toList())
    override suspend fun reboot(): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun factoryReset(): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun logout() {
        nativeAuthenticated = false
        log("${profile.modelType.brand} driver session closed")
    }
}
