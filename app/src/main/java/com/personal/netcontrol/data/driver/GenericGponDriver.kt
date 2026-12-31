package com.personal.netcontrol.data.driver

import com.personal.netcontrol.data.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * Driver for non-Zyxel GPON/VDSL routers (Huawei, ZTE, FiberHome, Nokia, TP-Link, Generic GPON).
 * Probes HTTP/HTTPS reachability, identifies vendor signatures from headers/HTML title,
 * and clearly directs management actions to the built-in auto-login Smart Router WebView
 * instead of sending incompatible Zyxel DAL API requests.
 */
class GenericGponDriver(
    private val profile: RouterProfile
) : RouterDriver {

    private val _logs = mutableListOf<String>()
    override val diagnosticLog: List<String> get() = _logs.toList()

    private val activeHost = profile.activeHost()
    private val scheme = if (profile.useHttps) "https" else "http"
    private val baseUrl = "$scheme://$activeHost"
    private val isRemote = profile.isUsingRemote()

    private val client = LocalNetworkClient.buildLanClient(
        targetHost = activeHost,
        allowSelfSigned = isRemote && profile.trustSelfSignedRemote,
        allowCleartext = !isRemote
    )

    private var detectedTitle: String = ""
    private var detectedVendor: String = profile.modelType.brand
    private var lastHttpCode: Int = 0
    private var reachable: Boolean = false

    private fun log(msg: String) {
        _logs.add(msg)
        if (_logs.size > 40) _logs.removeAt(0)
    }

    private fun smartWebNotice(): String =
        "موديل ${profile.modelType.brand} يعمل بوضع المتصفح الذكي — افتح «صفحة الراوتر الذكية» للدخول التلقائي وتعديل هذا الإعداد."

    override suspend fun connectAndLogin(): DriverResult<RouterOverview> = withContext(Dispatchers.IO) {
        log("GPON Probe Target: $baseUrl (model=${profile.modelType.name}, mode=${if (isRemote) "REMOTE" else "LOCAL"})")
        val req = Request.Builder()
            .url("$baseUrl/")
            .get()
            .header("User-Agent", "NetControl/2.12")
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                lastHttpCode = resp.code
                val server = resp.header("Server").orEmpty()
                val body = resp.body?.string().orEmpty().take(12_000)
                val titleMatch = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                    .find(body)?.groupValues?.getOrNull(1)
                    ?.replace(Regex("\\s+"), " ")
                    ?.trim()
                    .orEmpty()

                detectedTitle = titleMatch
                val signature = "$server $titleMatch $body".lowercase()
                detectedVendor = when {
                    signature.contains("huawei") || signature.contains("hg8245") || signature.contains("eg8145") || signature.contains("hg8145") || signature.contains("eg8245") || signature.contains("eg8041") || signature.contains("txt_username") -> "Huawei GPON"
                    signature.contains("zte") || signature.contains("zxhn") || signature.contains("f670") || signature.contains("f660") || signature.contains("f680") || signature.contains("f673") || signature.contains("frm_username") -> "ZTE GPON"
                    signature.contains("fiberhome") || signature.contains("an5506") || signature.contains("hg6143") || signature.contains("hg6245") || signature.contains("hg6543") -> "FiberHome GPON"
                    signature.contains("nokia") || signature.contains("alcatel") || signature.contains("g-2425") || signature.contains("g-240w") || signature.contains("g-140w") || signature.contains("xs-2426") || signature.contains("alhn-") -> "Nokia GPON"
                    signature.contains("tp-link") || signature.contains("tplink") || signature.contains("xx230") || signature.contains("xc220") || signature.contains("tx-6610") || signature.contains("xz000") -> "TP-Link GPON"
                    signature.contains("zyxel") -> "Zyxel"
                    else -> profile.modelType.brand
                }
                reachable = true
                log("HTTP $lastHttpCode | Server=${server.ifBlank { "-" }} | Title=${titleMatch.ifBlank { "-" }} | Detected=$detectedVendor")
                getOverview()
            }
        }.getOrElse { err ->
            val msg = err.message ?: "خطأ غير معروف"
            log("GPON Probe Error: $msg")
            DriverResult.Error("تعذر الوصول إلى $baseUrl — تأكد من العنوان والاتصال (HTTP/HTTPS): $msg")
        }
    }

    override suspend fun getOverview(): DriverResult<RouterOverview> {
        val labelModel = if (detectedTitle.isNotBlank()) detectedTitle.take(40) else profile.modelType.label
        val modeLabel = if (reachable) "متاح (HTTP $lastHttpCode) • وضع المتصفح الذكي" else "جاهز للمتصفح الذكي"
        return DriverResult.Success(
            RouterOverview(
                modelName = labelModel,
                firmwareVersion = detectedVendor,
                host = activeHost,
                isConnected = reachable,
                uptimeText = "GPON / Smart Web",
                connectedCount = 0,
                connectionQuality = if (profile.modelType.isGpon) "GPON فايبر" else "متصفح ذكي",
                lanMac = "",
                wanStatus = modeLabel,
                wanRxKbps = 0,
                wanTxKbps = 0,
                dhcpStart = "-",
                dhcpEnd = "-",
                guestSsid = ""
            )
        )
    }

    override suspend fun getConnectedDevices(): DriverResult<List<ConnectedDevice>> = DriverResult.Error(smartWebNotice())
    override suspend fun getBlockedMacs(): DriverResult<List<String>> = DriverResult.Error(smartWebNotice())
    override suspend fun blockMac(mac: String): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun unblockMac(mac: String): DriverResult<Unit> = DriverResult.Error(smartWebNotice())

    override suspend fun getWifiConfig(band: String): DriverResult<WifiBandConfig> =
        DriverResult.Success(
            WifiBandConfig(
                band = band,
                enabled = false,
                ssid = "",
                channel = "-",
                standard = "-"
            )
        )

    override suspend fun updateWifiConfig(config: WifiBandConfig): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun getGuestWifiConfigs(): DriverResult<List<GuestWifiConfig>> = DriverResult.Error(smartWebNotice())
    override suspend fun updateGuestWifiConfig(config: GuestWifiConfig): DriverResult<Unit> = DriverResult.Error(smartWebNotice())

    override suspend fun getDslLineInfo(): DriverResult<DslLineInfo> = DriverResult.Success(
        DslLineInfo(
            status = if (reachable) "متاح (HTTP $lastHttpCode)" else "غير متصل",
            modulation = if (profile.modelType.isGpon) "GPON / Fiber ONT ($detectedVendor)" else detectedVendor,
            uptime = "غير مقروء عبر API",
            qualityPercent = 0,
            qualityLabel = "غير مقروء عبر API",
            annexMode = if (profile.modelType.isGpon) "GPON" else "Smart Web"
        )
    )

    override suspend fun getDnsConfig(): DriverResult<DnsConfig> = DriverResult.Success(DnsConfig("", ""))
    override suspend fun updateDnsConfig(config: DnsConfig): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun getPppoeConfig(): DriverResult<PppoeConfig> = DriverResult.Success(PppoeConfig())
    override suspend fun updatePppoeConfig(config: PppoeConfig): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun getDdnsConfig(): DriverResult<DdnsConfig> = DriverResult.Success(DdnsConfig())
    override suspend fun updateDdnsConfig(config: DdnsConfig): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun getPortForwardRules(): DriverResult<List<PortForwardRule>> = DriverResult.Error(smartWebNotice())
    override suspend fun addPortForwardRule(rule: PortForwardRule): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun deletePortForwardRule(index: Int): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun getLanDhcpConfig(): DriverResult<LanDhcpConfig> = DriverResult.Success(LanDhcpConfig(routerIp = activeHost))
    override suspend fun updateLanDhcpConfig(config: LanDhcpConfig): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun getStaticDhcpLeases(): DriverResult<List<StaticDhcpLease>> = DriverResult.Error(smartWebNotice())
    override suspend fun addStaticDhcpLease(lease: StaticDhcpLease): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun deleteStaticDhcpLease(index: Int): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun getFirewallConfig(): DriverResult<FirewallConfig> = DriverResult.Success(FirewallConfig())
    override suspend fun updateFirewallConfig(config: FirewallConfig): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun getParentalRules(): DriverResult<List<ParentalRule>> = DriverResult.Error(smartWebNotice())
    override suspend fun addParentalRule(rule: ParentalRule): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun deleteParentalRule(index: Int): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun getLocalDnsEntries(): DriverResult<List<LocalDnsEntry>> = DriverResult.Error(smartWebNotice())
    override suspend fun addLocalDnsEntry(entry: LocalDnsEntry): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun deleteLocalDnsEntry(index: Int): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun getSystemTimeConfig(): DriverResult<SystemTimeConfig> = DriverResult.Success(SystemTimeConfig())
    override suspend fun updateSystemTimeConfig(config: SystemTimeConfig): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun getManagementServices(): DriverResult<ManagementServiceStatus> = DriverResult.Success(
        ManagementServiceStatus(httpLan = !profile.useHttps, httpsLan = profile.useHttps)
    )
    override suspend fun updateHttpsRemoteAccess(enabled: Boolean, port: Int): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun getRouterLogs(): DriverResult<List<String>> = DriverResult.Success(_logs.toList())
    override suspend fun reboot(): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun factoryReset(): DriverResult<Unit> = DriverResult.Error(smartWebNotice())
    override suspend fun logout() {
        log("Generic GPON session closed")
    }
}
