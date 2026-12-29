package com.personal.netcontrol.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.personal.netcontrol.data.driver.DemoRouterDriver
import com.personal.netcontrol.data.driver.FiberHomeRouterDriver
import com.personal.netcontrol.data.driver.GenericGponDriver
import com.personal.netcontrol.data.driver.HuaweiRouterDriver
import com.personal.netcontrol.data.driver.NokiaRouterDriver
import com.personal.netcontrol.data.driver.RouterDriver
import com.personal.netcontrol.data.driver.TpLinkRouterDriver
import com.personal.netcontrol.data.driver.ZteRouterDriver
import com.personal.netcontrol.data.driver.ZyxelVmg3625Driver
import com.personal.netcontrol.data.model.*
import com.personal.netcontrol.data.storage.SecureStore
import com.personal.netcontrol.tools.NetworkTools
import com.personal.netcontrol.ui.theme.DarkThemePalette
import com.personal.netcontrol.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AppUiState(
    val darkMode: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val darkPalette: DarkThemePalette = DarkThemePalette.MIDNIGHT_VIOLET,
    val glassBlurPercent: Int = 78,
    val highRefreshEnabled: Boolean = true,
    val showFpsOverlay: Boolean = false,
    val maxDisplayHz: Int = 60,
    val routers: List<RouterProfile> = emptyList(),
    val activeRouter: RouterProfile? = null,
    val isConnecting: Boolean = false,
    val connectionStage: String = "",
    val isConnected: Boolean = false,
    val overview: RouterOverview? = null,
    val devices: List<ConnectedDevice> = emptyList(),
    val blockedMacs: List<String> = emptyList(),
    val deviceAliases: Map<String, String> = emptyMap(),
    val alertMacs: Set<String> = emptySet(),
    val wifi24: WifiBandConfig = WifiBandConfig(band = "2.4GHz"),
    val wifi5: WifiBandConfig = WifiBandConfig(band = "5GHz"),
    val dslInfo: DslLineInfo = DslLineInfo(),
    val dnsConfig: DnsConfig = DnsConfig("1.1.1.1", "1.0.0.1"),
    val pppoeConfig: PppoeConfig = PppoeConfig(),
    // Extended full router features
    val guestWifis: List<GuestWifiConfig> = emptyList(),
    val ddnsConfig: DdnsConfig = DdnsConfig(),
    val natRules: List<PortForwardRule> = emptyList(),
    val lanDhcpConfig: LanDhcpConfig = LanDhcpConfig(),
    val staticLeases: List<StaticDhcpLease> = emptyList(),
    val firewallConfig: FirewallConfig = FirewallConfig(),
    val parentalRules: List<ParentalRule> = emptyList(),
    val localDnsEntries: List<LocalDnsEntry> = emptyList(),
    val systemTimeConfig: SystemTimeConfig = SystemTimeConfig(),
    val mgmtServices: ManagementServiceStatus = ManagementServiceStatus(),
    val routerLogs: List<String> = emptyList(),
    val phoneUsage: PhoneUsageStats = PhoneUsageStats(),
    val quotaGb: Double = 140.0,
    val isBusy: Boolean = false,
    val feedbackMessage: String? = null,
    val errorMessage: String? = null,
    val diagnosticLogs: List<String> = emptyList(),
    // Tools state
    val speedTest: SpeedTestState = SpeedTestState(),
    val pingResult: PingResult? = null,
    val isPinging: Boolean = false,
    val dnsBenchmarks: List<DnsBenchmarkItem> = emptyList(),
    val isBenchmarkingDns: Boolean = false,
    val wifiSignal: WifiSignalInfo? = null,
    val lanHosts: List<LanScanHost> = emptyList(),
    val isScanningLan: Boolean = false,
    val cgnatResult: CgnatCheckResult? = null,
    val isCheckingCgnat: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val store = SecureStore(application)
    private var driver: RouterDriver? = null

    private val _uiState = MutableStateFlow(
        AppUiState(
            darkMode = store.isDarkMode(),
            themeMode = ThemeMode.fromName(store.loadThemeMode()),
            darkPalette = DarkThemePalette.fromName(store.loadDarkPalette()),
            glassBlurPercent = store.loadGlassBlurPercent(),
            highRefreshEnabled = store.isHighRefreshEnabled(),
            showFpsOverlay = store.isShowFpsOverlay(),
            routers = store.loadRouters(),
            deviceAliases = store.loadDeviceAliases(),
            alertMacs = store.loadAlertMacs(),
            quotaGb = store.loadQuotaGb(),
            wifiSignal = runCatching { NetworkTools.getWifiSignalInfo(application) }.getOrNull(),
            phoneUsage = runCatching { NetworkTools.getPhoneMonthlyUsage(application) }.getOrDefault(PhoneUsageStats())
        )
    )
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    fun toggleDarkMode() {
        val nextDark = !_uiState.value.darkMode
        val mode = if (nextDark) ThemeMode.DARK else ThemeMode.LIGHT
        store.saveThemeMode(mode.name)
        _uiState.update { it.copy(darkMode = nextDark, themeMode = mode) }
    }

    fun setThemeMode(mode: ThemeMode) {
        store.saveThemeMode(mode.name)
        val isDarkFlag = mode != ThemeMode.LIGHT
        _uiState.update { it.copy(themeMode = mode, darkMode = isDarkFlag) }
    }

    fun setDarkPalette(palette: DarkThemePalette) {
        store.saveDarkPalette(palette.name)
        _uiState.update { it.copy(darkPalette = palette) }
    }

    fun setGlassBlurPercent(pct: Int) {
        val clamped = pct.coerceIn(0, 100)
        store.saveGlassBlurPercent(clamped)
        _uiState.update { it.copy(glassBlurPercent = clamped) }
    }

    fun setHighRefreshEnabled(enabled: Boolean) {
        store.setHighRefreshEnabled(enabled)
        _uiState.update { it.copy(highRefreshEnabled = enabled) }
    }

    fun setShowFpsOverlay(enabled: Boolean) {
        store.setShowFpsOverlay(enabled)
        _uiState.update { it.copy(showFpsOverlay = enabled) }
    }

    fun updateMaxDisplayHz(hz: Int) {
        if (hz > 0 && _uiState.value.maxDisplayHz != hz) {
            _uiState.update { it.copy(maxDisplayHz = hz) }
        }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null, errorMessage = null) }
    }

    fun saveRouter(profile: RouterProfile) {
        val current = _uiState.value.routers.toMutableList()
        val idx = current.indexOfFirst { it.id == profile.id }
        if (idx >= 0) current[idx] = profile else current.add(profile)
        store.saveRouters(current)
        _uiState.update {
            it.copy(
                routers = current,
                activeRouter = if (it.activeRouter?.id == profile.id) profile else it.activeRouter,
                feedbackMessage = "تم حفظ الراوتر بنجاح"
            )
        }
    }

    fun deleteRouter(id: String) {
        val next = _uiState.value.routers.filterNot { it.id == id }
        store.saveRouters(next)
        _uiState.update {
            it.copy(
                routers = next,
                activeRouter = if (it.activeRouter?.id == id) null else it.activeRouter,
                isConnected = if (it.activeRouter?.id == id) false else it.isConnected,
                feedbackMessage = "تم حذف الراوتر"
            )
        }
    }

    fun exportRoutersJson(): String = store.exportRoutersJson(_uiState.value.routers)

    fun importRoutersJson(json: String) {
        runCatching {
            val imported = store.importRoutersJson(json)
            if (imported.isEmpty()) error("الملف لا يحتوي على راوترات")
            val merged = (_uiState.value.routers + imported).distinctBy { it.id }
            store.saveRouters(merged)
            _uiState.update { it.copy(routers = merged, feedbackMessage = "تم استيراد ${imported.size} راوتر") }
        }.onFailure {
            _uiState.update { st -> st.copy(errorMessage = "صيغة البيانات غير صالحة للاستيراد") }
        }
    }

    fun connectToRouter(profile: RouterProfile, onSuccess: () -> Unit) {
        if (profile.modelType.isFullZyxelApi && profile.password.isBlank()) {
            _uiState.update { it.copy(errorMessage = "يرجى تعديل الراوتر وإدخال كلمة مرور الدخول أولاً (أو جرّب وضع التجربة).") }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isConnecting = true,
                    activeRouter = profile,
                    connectionStage = "جاري الاتصال بالراوتر...",
                    errorMessage = null
                )
            }
            val newDriver: RouterDriver = when (profile.modelType) {
                RouterModelType.DEMO -> DemoRouterDriver()
                RouterModelType.ZYXEL_VMG3625_T50B,
                RouterModelType.ZYXEL_GPON_PMG,
                RouterModelType.ZYXEL_GPON_PX -> ZyxelVmg3625Driver(profile, store)
                RouterModelType.HUAWEI_GPON_HG_EG,
                RouterModelType.HUAWEI_GPON_WIFI6,
                RouterModelType.HUAWEI_DG8045,
                RouterModelType.HUAWEI_HG630_DG8045 -> HuaweiRouterDriver(profile)
                RouterModelType.ZTE_GPON_F6XX,
                RouterModelType.ZTE_GPON_F673_H,
                RouterModelType.ZTE_H168N_H188A -> ZteRouterDriver(profile)
                RouterModelType.TPLINK_GPON -> TpLinkRouterDriver(profile)
                RouterModelType.FIBERHOME_GPON -> FiberHomeRouterDriver(profile)
                RouterModelType.NOKIA_GPON -> NokiaRouterDriver(profile)
                RouterModelType.GENERIC_GPON_WEB -> GenericGponDriver(profile)
            }
            driver = newDriver
            _uiState.update { it.copy(connectionStage = "جاري تسجيل الدخول...") }

            when (val res = newDriver.connectAndLogin()) {
                is DriverResult.Success -> {
                    val updatedProfile = profile.copy(lastConnectedMillis = System.currentTimeMillis())
                    val updatedList = _uiState.value.routers.map { if (it.id == updatedProfile.id) updatedProfile else it }
                    store.saveRouters(updatedList)
                    _uiState.update {
                        it.copy(
                            routers = updatedList,
                            activeRouter = updatedProfile,
                            isConnecting = false,
                            isConnected = true,
                            overview = res.data,
                            diagnosticLogs = newDriver.diagnosticLog,
                            connectionStage = ""
                        )
                    }
                    refreshAllRouterData()
                    onSuccess()
                }
                is DriverResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isConnecting = false,
                            isConnected = false,
                            connectionStage = "",
                            errorMessage = res.message,
                            diagnosticLogs = newDriver.diagnosticLog
                        )
                    }
                }
            }
        }
    }

    fun disconnect(showToast: Boolean = true) {
        viewModelScope.launch {
            val d = driver
            d?.logout()
            driver = null
            _uiState.update {
                it.copy(
                    isConnected = false,
                    overview = null,
                    diagnosticLogs = d?.diagnosticLog ?: it.diagnosticLogs,
                    feedbackMessage = if (showToast) "تم تسجيل الخروج من الراوتر بنجاح — يمكنك الدخول الآن من أي مكان آخر" else null
                )
            }
        }
    }

    fun releaseRouterSession(onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            val d = driver
            runCatching { d?.logout() }
            driver = null
            _uiState.update {
                it.copy(
                    isConnected = false,
                    overview = null,
                    diagnosticLogs = d?.diagnosticLog ?: it.diagnosticLogs,
                    feedbackMessage = "تم تحرير الجلسة! يمكنك الآن تسجيل الدخول في صفحة الراوتر دون خطأ Duplicated login."
                )
            }
            onComplete()
        }
    }

    fun refreshAllRouterData() {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val ov = (d.getOverview() as? DriverResult.Success)?.data
            val devs = (d.getConnectedDevices() as? DriverResult.Success)?.data
            val blk = (d.getBlockedMacs() as? DriverResult.Success)?.data
            val w24 = (d.getWifiConfig("2.4GHz") as? DriverResult.Success)?.data
            val w5 = (d.getWifiConfig("5GHz") as? DriverResult.Success)?.data
            val dsl = (d.getDslLineInfo() as? DriverResult.Success)?.data
            val dns = (d.getDnsConfig() as? DriverResult.Success)?.data
            val pppoe = (d.getPppoeConfig() as? DriverResult.Success)?.data
            _uiState.update {
                it.copy(
                    isBusy = false,
                    overview = ov ?: it.overview,
                    devices = devs ?: it.devices,
                    blockedMacs = blk ?: it.blockedMacs,
                    wifi24 = w24 ?: it.wifi24,
                    wifi5 = w5 ?: it.wifi5,
                    dslInfo = dsl ?: it.dslInfo,
                    dnsConfig = dns ?: it.dnsConfig,
                    pppoeConfig = pppoe ?: it.pppoeConfig,
                    diagnosticLogs = d.diagnosticLog
                )
            }
        }
    }

    fun refreshDevices() {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val devs = d.getConnectedDevices()
            val blk = d.getBlockedMacs()
            _uiState.update { st ->
                st.copy(
                    isBusy = false,
                    devices = (devs as? DriverResult.Success)?.data ?: st.devices,
                    blockedMacs = (blk as? DriverResult.Success)?.data ?: st.blockedMacs,
                    diagnosticLogs = d.diagnosticLog
                )
            }
        }
    }

    fun blockDevice(mac: String) {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            when (val r = d.blockMac(mac)) {
                is DriverResult.Success -> {
                    _uiState.update { it.copy(feedbackMessage = "تم حظر الجهاز ($mac)") }
                    refreshDevices()
                }
                is DriverResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = r.message) }
            }
        }
    }

    fun unblockDevice(mac: String) {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            when (val r = d.unblockMac(mac)) {
                is DriverResult.Success -> {
                    _uiState.update { it.copy(feedbackMessage = "تم فك الحظر عن ($mac)") }
                    refreshDevices()
                }
                is DriverResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = r.message) }
            }
        }
    }

    fun saveDeviceAlias(mac: String, alias: String) {
        store.saveDeviceAlias(mac, alias)
        _uiState.update {
            it.copy(
                deviceAliases = store.loadDeviceAliases(),
                feedbackMessage = "تم حفظ اسم الجهاز"
            )
        }
    }

    fun toggleDeviceAlert(mac: String) {
        val next = store.toggleAlertMac(mac)
        _uiState.update {
            it.copy(
                alertMacs = next,
                feedbackMessage = if (mac.lowercase() in next) "تم تفعيل تنبيه هذا الجهاز" else "تم إيقاف تنبيه هذا الجهاز"
            )
        }
    }

    fun updateWifi(config: WifiBandConfig) {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            when (val r = d.updateWifiConfig(config)) {
                is DriverResult.Success -> {
                    val verified = (d.getWifiConfig(config.band) as? DriverResult.Success)?.data ?: config
                    val reqClean = config.channel.trim()
                    val reqAuto = reqClean.isBlank() || reqClean.startsWith("Auto", ignoreCase = true)
                    val reqNum = if (reqAuto) null else Regex("\\d+").find(reqClean)?.value
                    val gotAuto = verified.channel.startsWith("Auto", ignoreCase = true)
                    val gotNum = Regex("\\d+").find(verified.channel)?.value
                    val channelMatched = if (reqAuto) gotAuto else (reqNum == null || gotNum == reqNum)
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            wifi24 = if (config.band.startsWith("2")) verified else it.wifi24,
                            wifi5 = if (config.band.startsWith("5")) verified else it.wifi5,
                            feedbackMessage = if (channelMatched) {
                                "تم حفظ إعدادات ${config.band} على الراوتر (القناة: ${verified.channel})"
                            } else null,
                            errorMessage = if (!channelMatched) {
                                "الراوتر لم يطبّق القناة $reqClean (ما زالت: ${verified.channel})"
                            } else null,
                            diagnosticLogs = d.diagnosticLog
                        )
                    }
                }
                is DriverResult.Error -> _uiState.update {
                    it.copy(isBusy = false, errorMessage = r.message, diagnosticLogs = d.diagnosticLog)
                }
            }
        }
    }

    suspend fun scanWifiChannelsFromRouter(band: String): DriverResult<ChannelScanReport> {
        val d = driver ?: return DriverResult.Error("غير متصل بالراوتر حالياً.")
        val result = d.scanWifiChannels(band)
        _uiState.update { it.copy(diagnosticLogs = d.diagnosticLog) }
        return result
    }

    fun refreshDslInfo() {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            when (val r = d.getDslLineInfo()) {
                is DriverResult.Success -> _uiState.update { it.copy(isBusy = false, dslInfo = r.data) }
                is DriverResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = r.message) }
            }
        }
    }

    fun applyDns(dns: DnsConfig) {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            when (val r = d.updateDnsConfig(dns)) {
                is DriverResult.Success -> _uiState.update {
                    it.copy(
                        isBusy = false,
                        dnsConfig = dns,
                        feedbackMessage = "تم تطبيق DNS (${dns.primary})",
                        diagnosticLogs = d.diagnosticLog
                    )
                }
                is DriverResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = r.message) }
            }
        }
    }

    fun savePppoe(config: PppoeConfig) {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            when (val r = d.updatePppoeConfig(config)) {
                is DriverResult.Success -> _uiState.update {
                    it.copy(isBusy = false, pppoeConfig = config, feedbackMessage = "تم تحديث إعدادات PPPoE")
                }
                is DriverResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = r.message) }
            }
        }
    }

    // ==================== EXTENDED FULL ROUTER ACTIONS ====================

    fun loadGuestWifis() {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val r = d.getGuestWifiConfigs()
            _uiState.update { st ->
                st.copy(isBusy = false, guestWifis = (r as? DriverResult.Success)?.data ?: st.guestWifis)
            }
        }
    }

    fun saveGuestWifi(config: GuestWifiConfig) {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            when (val r = d.updateGuestWifiConfig(config)) {
                is DriverResult.Success -> {
                    _uiState.update { it.copy(feedbackMessage = "تم تحديث شبكة الضيوف (${config.ssid})") }
                    loadGuestWifis()
                }
                is DriverResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = r.message) }
            }
        }
    }

    fun loadDdns() {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val r = d.getDdnsConfig()
            _uiState.update { st ->
                st.copy(isBusy = false, ddnsConfig = (r as? DriverResult.Success)?.data ?: st.ddnsConfig)
            }
        }
    }

    fun saveDdns(config: DdnsConfig) {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            when (val r = d.updateDdnsConfig(config)) {
                is DriverResult.Success -> _uiState.update {
                    it.copy(
                        isBusy = false,
                        ddnsConfig = config.copy(status = if (config.enabled) "مفعّل وتم الحفظ" else "غير مفعّل"),
                        feedbackMessage = "تم حفظ إعدادات DDNS بنجاح"
                    )
                }
                is DriverResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = r.message) }
            }
        }
    }

    fun loadNatRules() {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val r = d.getPortForwardRules()
            _uiState.update { st ->
                st.copy(isBusy = false, natRules = (r as? DriverResult.Success)?.data ?: st.natRules)
            }
        }
    }

    fun addNatRule(rule: PortForwardRule) {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            when (val r = d.addPortForwardRule(rule)) {
                is DriverResult.Success -> {
                    _uiState.update { it.copy(feedbackMessage = "تمت إضافة قاعدة فتح المنفذ") }
                    loadNatRules()
                }
                is DriverResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = r.message) }
            }
        }
    }

    fun deleteNatRule(index: Int) {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            when (val r = d.deletePortForwardRule(index)) {
                is DriverResult.Success -> {
                    _uiState.update { it.copy(feedbackMessage = "تم حذف القاعدة") }
                    loadNatRules()
                }
                is DriverResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = r.message) }
            }
        }
    }

    fun loadLanDhcp() {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val cfg = d.getLanDhcpConfig()
            val leases = d.getStaticDhcpLeases()
            _uiState.update { st ->
                st.copy(
                    isBusy = false,
                    lanDhcpConfig = (cfg as? DriverResult.Success)?.data ?: st.lanDhcpConfig,
                    staticLeases = (leases as? DriverResult.Success)?.data ?: st.staticLeases
                )
            }
        }
    }

    fun saveLanDhcp(config: LanDhcpConfig) {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            when (val r = d.updateLanDhcpConfig(config)) {
                is DriverResult.Success -> _uiState.update {
                    it.copy(isBusy = false, lanDhcpConfig = config, feedbackMessage = "تم حفظ إعدادات LAN / DHCP")
                }
                is DriverResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = r.message) }
            }
        }
    }

    fun addStaticLease(lease: StaticDhcpLease) {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            when (val r = d.addStaticDhcpLease(lease)) {
                is DriverResult.Success -> {
                    _uiState.update { it.copy(feedbackMessage = "تم تثبيت الـ IP بنجاح") }
                    loadLanDhcp()
                }
                is DriverResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = r.message) }
            }
        }
    }

    fun deleteStaticLease(index: Int) {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            when (val r = d.deleteStaticDhcpLease(index)) {
                is DriverResult.Success -> {
                    _uiState.update { it.copy(feedbackMessage = "تم حذف الـ IP الثابت") }
                    loadLanDhcp()
                }
                is DriverResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = r.message) }
            }
        }
    }

    fun loadFirewall() {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val r = d.getFirewallConfig()
            _uiState.update { st ->
                st.copy(isBusy = false, firewallConfig = (r as? DriverResult.Success)?.data ?: st.firewallConfig)
            }
        }
    }

    fun saveFirewall(config: FirewallConfig) {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            when (val r = d.updateFirewallConfig(config)) {
                is DriverResult.Success -> _uiState.update {
                    it.copy(isBusy = false, firewallConfig = config, feedbackMessage = "تم حفظ إعدادات الجدار الناري وQoS")
                }
                is DriverResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = r.message) }
            }
        }
    }

    fun loadParental() {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val r = d.getParentalRules()
            _uiState.update { st ->
                st.copy(isBusy = false, parentalRules = (r as? DriverResult.Success)?.data ?: st.parentalRules)
            }
        }
    }

    fun addParental(rule: ParentalRule) {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            when (val r = d.addParentalRule(rule)) {
                is DriverResult.Success -> {
                    _uiState.update { it.copy(feedbackMessage = "تمت إضافة قاعدة الرقابة الأبوية") }
                    loadParental()
                }
                is DriverResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = r.message) }
            }
        }
    }

    fun deleteParental(index: Int) {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            when (val r = d.deleteParentalRule(index)) {
                is DriverResult.Success -> {
                    _uiState.update { it.copy(feedbackMessage = "تم حذف القاعدة") }
                    loadParental()
                }
                is DriverResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = r.message) }
            }
        }
    }

    fun loadLocalDns() {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val r = d.getLocalDnsEntries()
            _uiState.update { st ->
                st.copy(isBusy = false, localDnsEntries = (r as? DriverResult.Success)?.data ?: st.localDnsEntries)
            }
        }
    }

    fun addLocalDns(entry: LocalDnsEntry) {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            when (val r = d.addLocalDnsEntry(entry)) {
                is DriverResult.Success -> {
                    _uiState.update { it.copy(feedbackMessage = "تمت إضافة سجل DNS محلي") }
                    loadLocalDns()
                }
                is DriverResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = r.message) }
            }
        }
    }

    fun deleteLocalDns(index: Int) {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            when (val r = d.deleteLocalDnsEntry(index)) {
                is DriverResult.Success -> {
                    _uiState.update { it.copy(feedbackMessage = "تم حذف السجل") }
                    loadLocalDns()
                }
                is DriverResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = r.message) }
            }
        }
    }

    fun loadSystemInfoAndLogs() {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val t = d.getSystemTimeConfig()
            val m = d.getManagementServices()
            val l = d.getRouterLogs()
            _uiState.update { st ->
                st.copy(
                    isBusy = false,
                    systemTimeConfig = (t as? DriverResult.Success)?.data ?: st.systemTimeConfig,
                    mgmtServices = (m as? DriverResult.Success)?.data ?: st.mgmtServices,
                    routerLogs = (l as? DriverResult.Success)?.data ?: st.routerLogs
                )
            }
        }
    }

    fun saveSystemTime(config: SystemTimeConfig) {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            when (val r = d.updateSystemTimeConfig(config)) {
                is DriverResult.Success -> _uiState.update {
                    it.copy(isBusy = false, systemTimeConfig = config, feedbackMessage = "تم تحديث إعدادات الوقت وNTP")
                }
                is DriverResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = r.message) }
            }
        }
    }

    fun rebootRouter() {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            when (val r = d.reboot()) {
                is DriverResult.Success -> _uiState.update {
                    it.copy(isBusy = false, feedbackMessage = "تم إرسال أمر إعادة تشغيل الراوتر")
                }
                is DriverResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = r.message) }
            }
        }
    }

    fun factoryResetRouter() {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            when (val r = d.factoryReset()) {
                is DriverResult.Success -> _uiState.update {
                    it.copy(isBusy = false, feedbackMessage = "تم إرسال أمر إعادة ضبط المصنع")
                }
                is DriverResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = r.message) }
            }
        }
    }

    fun refreshPhoneUsage() {
        val stats = runCatching { NetworkTools.getPhoneMonthlyUsage(getApplication()) }
            .getOrDefault(PhoneUsageStats())
        _uiState.update { it.copy(phoneUsage = stats) }
    }

    fun updateQuotaGb(gb: Double) {
        store.saveQuotaGb(gb)
        _uiState.update { it.copy(quotaGb = gb, feedbackMessage = "تم تحديث حجم الباقة إلى ${gb.toInt()} GB") }
    }

    fun refreshWifiSignal() {
        val sig = runCatching { NetworkTools.getWifiSignalInfo(getApplication()) }.getOrNull()
        _uiState.update { it.copy(wifiSignal = sig) }
    }

    fun runPing(host: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isPinging = true) }
            val result = NetworkTools.runPing(host, count = 5)
            _uiState.update { it.copy(isPinging = false, pingResult = result) }
        }
    }

    fun runDnsBenchmark() {
        viewModelScope.launch {
            _uiState.update { it.copy(isBenchmarkingDns = true) }
            val list = NetworkTools.benchmarkDnsServers()
            _uiState.update { it.copy(isBenchmarkingDns = false, dnsBenchmarks = list) }
        }
    }

    fun runLanScan() {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val gw = NetworkTools.detectGatewayIp(app)
            val phoneIp = NetworkTools.getWifiSignalInfo(app).localIp
            _uiState.update { it.copy(isScanningLan = true, lanHosts = emptyList()) }

            val d = driver
            val latestDevices = if (d != null) {
                (d.getConnectedDevices() as? DriverResult.Success)?.data ?: _uiState.value.devices
            } else {
                _uiState.value.devices
            }
            val aliases = _uiState.value.deviceAliases
            val byIp = latestDevices.associateBy { it.ipAddress.trim() }

            val rawHosts = NetworkTools.scanLan(gw)
            val enriched = rawHosts.map { h ->
                val dev = byIp[h.ip.trim()]
                val isPhone = phoneIp.isNotBlank() && phoneIp != "-" && h.ip.trim() == phoneIp.trim()
                val customAlias = dev?.let { aliases[it.macAddress.lowercase()] ?: aliases[it.macAddress.uppercase()] ?: aliases[it.macAddress] }
                val resolvedName = when {
                    h.isRouter -> {
                        val model = _uiState.value.overview?.modelName.orEmpty()
                        if (model.isNotBlank()) "الراوتر الرئيسي ($model)" else "الراوتر الرئيسي"
                    }
                    !customAlias.isNullOrBlank() -> customAlias
                    dev != null && dev.hostName.isNotBlank() && !dev.hostName.equals("Unknown", ignoreCase = true) -> dev.hostName
                    isPhone -> "هذا الهاتف (${android.os.Build.MODEL})"
                    h.hostName.isNotBlank() && h.hostName != "جهاز متصل" -> h.hostName
                    dev != null -> "جهاز متصل (بدون اسم)"
                    d == null -> "جهاز متصل (سجّل دخول للراوتر لعرض الاسم)"
                    else -> "جهاز غير معروف"
                }
                h.copy(
                    hostName = resolvedName,
                    macAddress = dev?.macAddress.orEmpty(),
                    connectionType = dev?.connectionType?.label.orEmpty(),
                    isThisPhone = isPhone
                )
            }
            _uiState.update { st ->
                st.copy(
                    isScanningLan = false,
                    lanHosts = enriched,
                    devices = latestDevices
                )
            }
        }
    }

    fun runSpeedTest() {
        if (_uiState.value.speedTest.isRunning) return
        viewModelScope.launch {
            NetworkTools.runSpeedTest { progress ->
                _uiState.update { it.copy(speedTest = progress) }
            }
        }
    }

    fun checkCgnatStatus() {
        val d = driver
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingCgnat = true) }
            val wanIp = if (d != null) {
                (d.getPppoeConfig() as? DriverResult.Success)?.data?.externalIp.orEmpty()
                    .ifBlank { _uiState.value.pppoeConfig.externalIp }
            } else {
                _uiState.value.pppoeConfig.externalIp
            }
            val publicIp = NetworkTools.fetchPublicIp().orEmpty()
            val isPrivateWan = NetworkTools.isCgnatOrPrivateIp(wanIp)
            val mismatch = wanIp.isNotBlank() && publicIp.isNotBlank() && wanIp != publicIp
            val isCgnat = isPrivateWan || mismatch
            val summary = when {
                publicIp.isBlank() -> "تعذر جلب الـ IP العام. تأكد من اتصال الإنترنت."
                wanIp.isBlank() -> "تم جلب الـ IP العام ($publicIp) لكن لم يتوفر WAN IP من الراوتر للمقارنة."
                isPrivateWan -> "خطك داخل نطاق CGNAT/خاص ($wanIp) ولا يطابق الـ IP العام ($publicIp). الحل الأفضل: Tailscale."
                mismatch -> "الـ WAN IP ($wanIp) مختلف عن الـ IP العام ($publicIp) — على الأغلب يوجد CGNAT. يُفضّل استخدام Tailscale."
                else -> "ممتاز! لديك IP عام حقيقي ($publicIp) يطابق WAN IP — خطك يدعم الدخول المباشر عبر DDNS + HTTPS WAN."
            }
            _uiState.update {
                it.copy(
                    isCheckingCgnat = false,
                    cgnatResult = CgnatCheckResult(
                        wanIp = wanIp,
                        publicIp = publicIp,
                        isCgnat = isCgnat,
                        summary = summary
                    )
                )
            }
        }
    }

    fun saveHttpsRemoteAccess(enabled: Boolean, port: Int) {
        val d = driver ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            when (val r = d.updateHttpsRemoteAccess(enabled, port)) {
                is DriverResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            mgmtServices = it.mgmtServices.copy(httpsWan = enabled, httpsPort = port),
                            feedbackMessage = if (enabled) "تم تفعيل HTTPS WAN على بورت $port" else "تم إغلاق الوصول الخارجي HTTPS WAN",
                            diagnosticLogs = d.diagnosticLog
                        )
                    }
                    loadSystemInfoAndLogs()
                }
                is DriverResult.Error -> _uiState.update {
                    it.copy(isBusy = false, errorMessage = r.message, diagnosticLogs = d.diagnosticLog)
                }
            }
        }
    }
}
