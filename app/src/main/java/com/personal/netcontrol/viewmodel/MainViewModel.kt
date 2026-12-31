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
import com.personal.netcontrol.data.storage.CrashGuard
import com.personal.netcontrol.data.storage.SecureStore
import com.personal.netcontrol.tools.NetworkTools
import com.personal.netcontrol.ui.theme.DarkThemePalette
import com.personal.netcontrol.ui.theme.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

data class RouterWanUsageUi(
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val deltaRxBytes: Long = 0L,
    val deltaTxBytes: Long = 0L,
    val ifaceName: String = "",
    val rebootDetected: Boolean = false,
    val wrapDetected: Boolean = false,
    val updatedAtMs: Long = 0L,
    val prevUpdatedAtMs: Long? = null
)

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
    val deviceHistory: List<ConnectedDevice> = emptyList(),
    val blockedMacs: List<String> = emptyList(),
    val deviceAliases: Map<String, String> = emptyMap(),
    val alertMacs: Set<String> = emptySet(),
    val wifi24: WifiBandConfig = WifiBandConfig(band = "2.4GHz"),
    val wifi5: WifiBandConfig = WifiBandConfig(band = "5GHz"),
    val wifi24Loaded: Boolean = false,
    val wifi5Loaded: Boolean = false,
    val dslInfo: DslLineInfo = DslLineInfo(),
    val dnsConfig: DnsConfig = DnsConfig("1.1.1.1", "1.0.0.1"),
    val pppoeConfig: PppoeConfig = PppoeConfig(),
    // Extended full router features
    val guestWifis: List<GuestWifiConfig> = emptyList(),
    val ddnsConfig: DdnsConfig = DdnsConfig(),
    val natRules: List<PortForwardRule> = emptyList(),
    val lanDhcpConfig: LanDhcpConfig = LanDhcpConfig(),
    val staticLeases: List<StaticDhcpLease> = emptyList(),
    val lanDhcpLoaded: Boolean = false,
    val firewallConfig: FirewallConfig = FirewallConfig(),
    val firewallLoaded: Boolean = false,
    val parentalRules: List<ParentalRule> = emptyList(),
    val localDnsEntries: List<LocalDnsEntry> = emptyList(),
    val systemTimeConfig: SystemTimeConfig = SystemTimeConfig(),
    val systemTimeLoaded: Boolean = false,
    val mgmtServices: ManagementServiceStatus = ManagementServiceStatus(),
    val routerLogs: List<String> = emptyList(),
    val routerWanUsage: RouterWanUsageUi? = null,
    val quotaGb: Double = 140.0,
    val isBusy: Boolean = false,
    val feedbackMessage: String? = null,
    val errorMessage: String? = null,
    val diagnosticLogs: List<String> = emptyList(),
    val cardErrors: Map<String, String> = emptyMap(),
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
    val isCheckingCgnat: Boolean = false,
    val lastCrashReport: String? = null,
    val newlyDetectedDevices: List<ConnectedDevice> = emptyList(),
    val connectedModeIsRemote: Boolean? = null,
    val usingHttpFallback: Boolean = false,
    val pendingRsaPinPrompt: ZyxelVmg3625Driver.RsaPinPrompt? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val store = SecureStore(application)
    private var driver: RouterDriver? = null

    private val ioExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        if (throwable is CancellationException) return@CoroutineExceptionHandler
        CrashGuard.recordCaught(getApplication(), "COROUTINE_IO", throwable)
        val report = CrashGuard.loadLastCrash(getApplication())
        _uiState.update {
            it.copy(
                isConnecting = false,
                isBusy = false,
                connectionStage = "",
                errorMessage = "حدث خطأ غير متوقع (${throwable::class.java.simpleName}): ${throwable.message.orEmpty().take(120)}",
                lastCrashReport = report
            )
        }
    }

    private suspend fun <T> safeDriverCall(tag: String, block: suspend () -> DriverResult<T>): DriverResult<T> {
        return try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            CrashGuard.recordCaught(getApplication(), "REFRESH($tag)", e)
            DriverResult.Error("خطأ داخلي في $tag (${e::class.java.simpleName}): ${e.message.orEmpty().take(120)}")
        }
    }

    private val busyCount = AtomicInteger(0)

    private fun beginBusy() {
        busyCount.incrementAndGet()
        _uiState.update { it.copy(isBusy = true) }
    }

    private fun endBusy() {
        val remaining = busyCount.updateAndGet { (it - 1).coerceAtLeast(0) }
        _uiState.update { it.copy(isBusy = remaining > 0) }
    }

    private fun errorCard(key: String, message: String) {
        _uiState.update { it.copy(cardErrors = it.cardErrors + (key to message)) }
    }

    fun clearCardErrors() {
        _uiState.update { it.copy(cardErrors = emptyMap()) }
    }

    fun dismissCrashReport() {
        CrashGuard.clearLastCrash(getApplication())
        _uiState.update { it.copy(lastCrashReport = null) }
    }

    fun dismissNewDevicesAlert() {
        val routerId = _uiState.value.activeRouter?.id.orEmpty()
        if (routerId.isNotBlank()) store.clearPendingNewDevices(routerId)
        _uiState.update { it.copy(newlyDetectedDevices = emptyList()) }
    }

    private val _uiState = MutableStateFlow(
        AppUiState(
            darkMode = store.isDarkMode(),
            themeMode = ThemeMode.fromName(store.loadThemeMode()),
            darkPalette = DarkThemePalette.fromName(store.loadDarkPalette()),
            glassBlurPercent = store.loadGlassBlurPercent(),
            highRefreshEnabled = store.isHighRefreshEnabled(),
            showFpsOverlay = store.isShowFpsOverlay(),
            routers = store.loadRouters().map { it.copy(password = "") },
            deviceAliases = store.loadDeviceAliases(),
            alertMacs = store.loadAlertMacs(),
            quotaGb = store.loadQuotaGb(),
            lastCrashReport = CrashGuard.loadLastCrash(application)
        )
    )
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    init {
        store.lastLoadWarning?.let { warn ->
            _uiState.update { it.copy(errorMessage = warn) }
        }
        viewModelScope.launch(Dispatchers.IO) {
            val sig = runCatching { NetworkTools.getWifiSignalInfo(getApplication()) }.getOrNull()
            _uiState.update { it.copy(wifiSignal = sig) }
        }
    }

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
        val safeList = current.map { it.copy(password = "") }
        val safeProfile = profile.copy(password = "")
        _uiState.update {
            it.copy(
                routers = safeList,
                activeRouter = if (it.activeRouter?.id == profile.id) safeProfile else it.activeRouter,
                feedbackMessage = "تم حفظ الراوتر بنجاح"
            )
        }
    }

    fun deleteRouter(id: String) {
        val next = _uiState.value.routers.filterNot { it.id == id }
        store.saveRouters(next)
        store.clearSessionsForRouter(id)
        _uiState.update {
            it.copy(
                routers = next,
                activeRouter = if (it.activeRouter?.id == id) null else it.activeRouter,
                isConnected = if (it.activeRouter?.id == id) false else it.isConnected,
                connectedModeIsRemote = if (it.activeRouter?.id == id) null else it.connectedModeIsRemote,
                feedbackMessage = "تم حذف الراوتر"
            )
        }
    }

    fun exportRoutersJson(): String = store.exportRoutersJson(_uiState.value.routers)

    fun importRoutersJson(json: String) {
        runCatching {
            val parsed = store.importRoutersJson(json)
            val imported = parsed.routers
            if (imported.isEmpty()) error("الملف لا يحتوي على راوترات")
            val existingIds = _uiState.value.routers.map { it.id }.toSet()
            val added = imported.filterNot { it.id in existingIds }
            val skipped = imported.size - added.size
            val merged = _uiState.value.routers + added
            store.saveRouters(merged)
            val safeMerged = merged.map { it.copy(password = "") }
            val needsPass = parsed.needsPasswordCount
            val passNote = if (needsPass > 0) " — $needsPass راوتر يحتاج إعادة إدخال كلمة المرور." else ""
            val skipNote = if (skipped > 0) " (تم تخطي $skipped مكرر بنفس المعرف)" else ""
            _uiState.update {
                it.copy(
                    routers = safeMerged,
                    feedbackMessage = "تم استيراد ${added.size} راوتر$skipNote$passNote"
                )
            }
        }.onFailure {
            _uiState.update { st -> st.copy(errorMessage = "صيغة البيانات غير صالحة للاستيراد") }
        }
    }

    private var pendingRsaPinProfile: RouterProfile? = null
    private var pendingRsaPinOnSuccess: (() -> Unit)? = null

    fun confirmPendingRsaPin() {
        val prompt = _uiState.value.pendingRsaPinPrompt ?: return
        val profile = pendingRsaPinProfile ?: return
        val cb = pendingRsaPinOnSuccess ?: {}
        _uiState.update { it.copy(pendingRsaPinPrompt = null, errorMessage = null) }
        connectToRouter(profile, approvedRsaPinSha256 = prompt.sha256Hex, onSuccess = cb)
    }

    fun dismissPendingRsaPin() {
        pendingRsaPinProfile = null
        pendingRsaPinOnSuccess = null
        _uiState.update { it.copy(pendingRsaPinPrompt = null) }
    }

    fun connectToRouter(
        profile: RouterProfile,
        approvedRsaPinSha256: String? = null,
        onSuccess: () -> Unit
    ) {
        if (_uiState.value.isConnecting) {
            _uiState.update { it.copy(feedbackMessage = "جاري الاتصال بالفعل، انتظر لحظة...") }
            return
        }
        val full = (store.routerWithPassword(profile.id) ?: profile).copy(preferRemote = profile.preferRemote)
        if (full.modelType.isFullZyxelApi && full.password.isBlank()) {
            _uiState.update { it.copy(errorMessage = "يرجى تعديل الراوتر وإدخال كلمة مرور الدخول أولاً (أو جرّب وضع التجربة).") }
            return
        }
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            _uiState.update {
                it.copy(
                    isConnecting = true,
                    activeRouter = profile.copy(password = ""),
                    connectedModeIsRemote = full.isUsingRemote(),
                    connectionStage = "جاري الاتصال بالراوتر...",
                    errorMessage = null,
                    pendingRsaPinPrompt = null
                )
            }
            try {
                // Cleanly release any prior active router session before switching mode/router
                val prevDriver = driver
                driver = null
                if (prevDriver != null) {
                    runCatching { prevDriver.logout() }
                }
                val newDriver: RouterDriver = when (full.modelType) {
                    RouterModelType.DEMO -> DemoRouterDriver()
                    RouterModelType.ZYXEL_VMG3625_T50B,
                    RouterModelType.ZYXEL_GPON_PMG,
                    RouterModelType.ZYXEL_PMG5317,
                    RouterModelType.ZYXEL_GPON_PX,
                    RouterModelType.ZYXEL_DX5401 -> ZyxelVmg3625Driver(
                        full,
                        store,
                        approvedRsaPinSha256 = approvedRsaPinSha256
                    )
                    RouterModelType.HUAWEI_GPON_HG_EG,
                    RouterModelType.HUAWEI_HG8245H,
                    RouterModelType.HUAWEI_GPON_WIFI6,
                    RouterModelType.HUAWEI_EG8245H5,
                    RouterModelType.HUAWEI_DG8045,
                    RouterModelType.HUAWEI_HG630_DG8045,
                    RouterModelType.HUAWEI_HG630V2 -> HuaweiRouterDriver(full)
                    RouterModelType.ZTE_GPON_F6XX,
                    RouterModelType.ZTE_GPON_F673_H,
                    RouterModelType.ZTE_H1600,
                    RouterModelType.ZTE_H168N_H188A,
                    RouterModelType.ZTE_H198A -> ZteRouterDriver(full)
                    RouterModelType.TPLINK_GPON,
                    RouterModelType.TPLINK_XC220_G3V,
                    RouterModelType.TPLINK_TX6610_XZ000 -> TpLinkRouterDriver(full)
                    RouterModelType.FIBERHOME_GPON -> FiberHomeRouterDriver(full)
                    RouterModelType.NOKIA_GPON,
                    RouterModelType.NOKIA_XS_2426G -> NokiaRouterDriver(full)
                    RouterModelType.GENERIC_GPON_WEB -> GenericGponDriver(full)
                }
                driver = newDriver
                _uiState.update { it.copy(connectionStage = "جاري تسجيل الدخول...") }

                val loginRes = kotlinx.coroutines.withTimeoutOrNull(60_000L) {
                    newDriver.connectAndLogin()
                } ?: DriverResult.Error(
                    "الراوتر مش بيرد — انتهت مهلة الاتصال (60 ثانية). تحقق من تشغيل الراوتر أو جرّب التحويل إلى HTTP محلياً إن كان HTTPS معلّقاً."
                )

                when (val res = loginRes) {
                    is DriverResult.Success -> {
                        pendingRsaPinProfile = null
                        pendingRsaPinOnSuccess = null
                        val updatedProfile = full.copy(lastConnectedMillis = System.currentTimeMillis())
                        val safeUpdated = updatedProfile.copy(password = "")
                        val updatedList = _uiState.value.routers.map { if (it.id == updatedProfile.id) safeUpdated else it }
                        runCatching {
                            store.saveRouters(_uiState.value.routers.map { if (it.id == updatedProfile.id) updatedProfile else it })
                        }.onFailure { CrashGuard.recordCaught(getApplication(), "SAVE_ROUTERS_AFTER_LOGIN", it) }
                        val history = runCatching { store.loadDeviceHistory(updatedProfile.id) }.getOrDefault(emptyList())
                        _uiState.update {
                            it.copy(
                                routers = updatedList,
                                activeRouter = safeUpdated,
                                usingHttpFallback = (newDriver as? ZyxelVmg3625Driver)?.usedHttpFallback == true,
                                pendingRsaPinPrompt = null,
                                isConnecting = false,
                                isConnected = true,
                                overview = res.data,
                                deviceHistory = history,
                                diagnosticLogs = newDriver.diagnosticLog,
                                connectionStage = ""
                            )
                        }
                        refreshAllRouterData()
                        withContext(Dispatchers.Main) {
                            onSuccess()
                        }
                    }
                    is DriverResult.Error -> {
                        val pinPrompt = (newDriver as? ZyxelVmg3625Driver)?.pendingRsaPinConfirmation
                        if (pinPrompt != null) {
                            pendingRsaPinProfile = profile
                            pendingRsaPinOnSuccess = onSuccess
                        }
                        _uiState.update {
                            it.copy(
                                isConnecting = false,
                                isConnected = false,
                                connectionStage = "",
                                pendingRsaPinPrompt = pinPrompt,
                                errorMessage = if (pinPrompt != null) null else res.message,
                                diagnosticLogs = newDriver.diagnosticLog
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                CrashGuard.recordCaught(getApplication(), "CONNECT_TO_ROUTER", e)
                _uiState.update {
                    it.copy(
                        isConnecting = false,
                        isConnected = false,
                        connectionStage = "",
                        errorMessage = "فشل الاتصال بخطأ داخلي (${e::class.java.simpleName}): ${e.message.orEmpty().take(120)}",
                        lastCrashReport = CrashGuard.loadLastCrash(getApplication())
                    )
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
                    wifi24Loaded = false,
                    wifi5Loaded = false,
                    firewallLoaded = false,
                    lanDhcpLoaded = false,
                    systemTimeLoaded = false,
                    cardErrors = emptyMap(),
                    diagnosticLogs = d?.diagnosticLog ?: it.diagnosticLogs,
                    feedbackMessage = if (showToast) "تم تسجيل الخروج من الراوتر بنجاح — يمكنك الدخول الآن من أي مكان آخر" else null
                )
            }
        }
    }

    fun releaseRouterSession(onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            val activeId = _uiState.value.activeRouter?.id.orEmpty()
            val d = driver
            withContext(Dispatchers.IO) {
                runCatching { d?.logout() }
                if (activeId.isNotBlank()) {
                    runCatching { store.clearSessionsForRouter(activeId) }
                }
            }
            driver = null
            _uiState.update {
                it.copy(
                    isConnected = false,
                    overview = null,
                    wifi24Loaded = false,
                    wifi5Loaded = false,
                    firewallLoaded = false,
                    lanDhcpLoaded = false,
                    systemTimeLoaded = false,
                    cardErrors = emptyMap(),
                    diagnosticLogs = d?.diagnosticLog ?: it.diagnosticLogs,
                    feedbackMessage = "تم تحرير الجلسة! يمكنك الآن تسجيل الدخول في صفحة الراوتر دون خطأ Duplicated login."
                )
            }
            onComplete()
        }
    }

    suspend fun loadVaultCredentials(routerId: String): Pair<String, String>? = withContext(Dispatchers.IO) {
        if (routerId.isBlank()) return@withContext null
        val full = store.routerWithPassword(routerId) ?: return@withContext null
        if (full.password.isBlank()) null else (full.username.ifBlank { "admin" } to full.password)
    }

    suspend fun renewActiveRouterSession(): Boolean = withContext(Dispatchers.IO) {
        val active = _uiState.value.activeRouter ?: return@withContext false
        val full = (store.routerWithPassword(active.id) ?: return@withContext false)
            .copy(preferRemote = active.preferRemote)
        if (full.modelType.isFullZyxelApi && full.password.isBlank()) return@withContext false

        val d = driver ?: when (full.modelType) {
            RouterModelType.DEMO -> DemoRouterDriver()
            RouterModelType.ZYXEL_VMG3625_T50B,
            RouterModelType.ZYXEL_GPON_PMG,
            RouterModelType.ZYXEL_PMG5317,
            RouterModelType.ZYXEL_GPON_PX,
            RouterModelType.ZYXEL_DX5401 -> ZyxelVmg3625Driver(full, store)
            RouterModelType.HUAWEI_GPON_HG_EG,
            RouterModelType.HUAWEI_HG8245H,
            RouterModelType.HUAWEI_GPON_WIFI6,
            RouterModelType.HUAWEI_EG8245H5,
            RouterModelType.HUAWEI_DG8045,
            RouterModelType.HUAWEI_HG630_DG8045,
            RouterModelType.HUAWEI_HG630V2 -> HuaweiRouterDriver(full)
            RouterModelType.ZTE_GPON_F6XX,
            RouterModelType.ZTE_GPON_F673_H,
            RouterModelType.ZTE_H1600,
            RouterModelType.ZTE_H168N_H188A,
            RouterModelType.ZTE_H198A -> ZteRouterDriver(full)
            RouterModelType.TPLINK_GPON,
            RouterModelType.TPLINK_XC220_G3V,
            RouterModelType.TPLINK_TX6610_XZ000 -> TpLinkRouterDriver(full)
            RouterModelType.FIBERHOME_GPON -> FiberHomeRouterDriver(full)
            RouterModelType.NOKIA_GPON,
            RouterModelType.NOKIA_XS_2426G -> NokiaRouterDriver(full)
            RouterModelType.GENERIC_GPON_WEB -> GenericGponDriver(full)
        }.also { driver = it }

        when (val res = runCatching { d.connectAndLogin() }.getOrElse { DriverResult.Error(it.message.orEmpty()) }) {
            is DriverResult.Success -> {
                _uiState.update {
                    it.copy(
                        isConnected = true,
                        overview = res.data,
                        diagnosticLogs = d.diagnosticLog
                    )
                }
                true
            }
            is DriverResult.Error -> {
                _uiState.update { it.copy(diagnosticLogs = d.diagnosticLog) }
                false
            }
        }
    }

    private var refreshAllJob: kotlinx.coroutines.Job? = null
    private var refreshDevicesJob: kotlinx.coroutines.Job? = null
    @Volatile
    private var channelScanActive: Boolean = false

    fun refreshAllRouterData() {
        val d = driver ?: return
        if (channelScanActive) return
        refreshAllJob?.cancel()
        refreshAllJob = viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            beginBusy()
            try {
                _uiState.update { it.copy(cardErrors = emptyMap()) }
                val routerId = _uiState.value.activeRouter?.id.orEmpty()

                // Ordered core-first reads (Zyxel V550 single-session server handles sequential calls cleanly;
                // status/xDSL/lanhosts/Wi-Fi populate first before touching oid=wan).
                when (val r = safeDriverCall("overview") { d.getOverview() }) {
                    is DriverResult.Success -> _uiState.update { it.copy(overview = r.data) }
                    is DriverResult.Error -> errorCard("overview", r.message)
                }
                when (val r = safeDriverCall("dsl") { d.getDslLineInfo() }) {
                    is DriverResult.Success -> _uiState.update { it.copy(dslInfo = r.data) }
                    is DriverResult.Error -> errorCard("dsl", r.message)
                }
                when (val r = safeDriverCall("devices") { d.getConnectedDevices() }) {
                    is DriverResult.Success -> applyDevicesWithNewDetection(routerId, r.data)
                    is DriverResult.Error -> errorCard("devices", r.message)
                }
                when (val r = safeDriverCall("blocked") { d.getBlockedMacs() }) {
                    is DriverResult.Success -> _uiState.update { it.copy(blockedMacs = r.data) }
                    is DriverResult.Error -> errorCard("blocked", r.message)
                }
                when (val r = safeDriverCall("wifi24") { d.getWifiConfig("2.4GHz") }) {
                    is DriverResult.Success -> _uiState.update { it.copy(wifi24 = r.data, wifi24Loaded = true) }
                    is DriverResult.Error -> errorCard("wifi24", r.message)
                }
                when (val r = safeDriverCall("wifi5") { d.getWifiConfig("5GHz") }) {
                    is DriverResult.Success -> _uiState.update { it.copy(wifi5 = r.data, wifi5Loaded = true) }
                    is DriverResult.Error -> errorCard("wifi5", r.message)
                }
                // Secondary oid=wan reads run last so a wan failure never blocks core dashboard data
                when (val r = safeDriverCall("dns") { d.getDnsConfig() }) {
                    is DriverResult.Success -> _uiState.update { it.copy(dnsConfig = r.data) }
                    is DriverResult.Error -> errorCard("dns", r.message)
                }
                when (val r = safeDriverCall("pppoe") { d.getPppoeConfig() }) {
                    is DriverResult.Success -> _uiState.update { it.copy(pppoeConfig = r.data) }
                    is DriverResult.Error -> errorCard("pppoe", r.message)
                }
                _uiState.update { it.copy(diagnosticLogs = d.diagnosticLog) }
            } finally {
                endBusy()
            }
        }
    }

    private fun isLocallyAdministeredMac(mac: String): Boolean {
        val parts = mac.trim().split(":", "-")
        if (parts.isEmpty()) return false
        val firstByte = parts[0].toIntOrNull(16) ?: return false
        return (firstByte and 0x02) != 0
    }

    private fun normalizeKnownHostKey(hostName: String): String {
        val n = hostName.trim().lowercase()
        if (n.isBlank() || n == "*" || n == "unknown" || n == "جهاز متصل" || n == "جهاز غير معروف" || n.startsWith("android-")) {
            return ""
        }
        return n
    }

    private fun buildTrustedDeviceKey(device: ConnectedDevice): String {
        val host = normalizeKnownHostKey(device.hostName)
        val vendor = device.vendorClassId.trim().lowercase()
        return when {
            host.isNotBlank() && vendor.isNotBlank() -> "$host|$vendor"
            host.isNotBlank() -> host
            else -> device.macAddress.trim().lowercase()
        }
    }

    fun trustDevice(device: ConnectedDevice) {
        val routerId = _uiState.value.activeRouter?.id.orEmpty()
        if (routerId.isBlank() || device.macAddress.isBlank()) return
        val key = buildTrustedDeviceKey(device)
        val macLower = device.macAddress.trim().lowercase()
        val current = store.loadTrustedDevices(routerId).toMutableList()
        val idx = current.indexOfFirst { it.key == key || macLower in it.macs }
        if (idx >= 0) {
            val prev = current[idx]
            current[idx] = prev.copy(
                label = device.hostName.ifBlank { prev.label },
                macs = (listOf(macLower) + prev.macs).distinct().take(20),
                isTrusted = true
            )
        } else {
            current.add(
                SecureStore.TrustedDeviceRecord(
                    key = key,
                    label = device.hostName.ifBlank { macLower },
                    macs = listOf(macLower),
                    isTrusted = true,
                    alert = false
                )
            )
        }
        store.saveTrustedDevices(routerId, current)
        val remaining = _uiState.value.newlyDetectedDevices.filterNot {
            it.macAddress.lowercase() == macLower || buildTrustedDeviceKey(it) == key
        }
        store.savePendingNewDevices(routerId, remaining)
        _uiState.update { it.copy(newlyDetectedDevices = remaining) }
    }

    private fun applyDevicesWithNewDetection(routerId: String, onlineDevices: List<ConnectedDevice>) {
        val prevHistory = if (routerId.isNotBlank()) {
            runCatching { store.loadDeviceHistory(routerId) }.getOrDefault(emptyList())
        } else emptyList()
        val trustedRecords = if (routerId.isNotBlank()) {
            runCatching { store.loadTrustedDevices(routerId) }.getOrDefault(emptyList()).toMutableList()
        } else mutableListOf()
        var trustedDirty = false

        val prevKnown = prevHistory.map { it.macAddress.lowercase() }.toSet()
        // Only records with isTrusted == true suppress new-device alerts; alert-only records never grant trust.
        val approvedRecords = trustedRecords.filter { it.isTrusted }
        val trustedMacs = approvedRecords.flatMap { it.macs }.map { it.lowercase() }.toSet()
        val trustedKeys = approvedRecords.map { it.key }.toSet()

        val newDevs = if (prevKnown.isNotEmpty() || approvedRecords.isNotEmpty()) {
            onlineDevices.filter { d ->
                if (!d.isActive || d.macAddress.isBlank()) return@filter false
                val macLower = d.macAddress.lowercase()
                if (macLower in prevKnown || macLower in trustedMacs) return@filter false
                val key = buildTrustedDeviceKey(d)
                // Only suppress alert on randomized MAC when explicitly approved by the user in trusted_devices_$routerId
                if (key.isNotBlank() && key in trustedKeys) {
                    val idx = trustedRecords.indexOfFirst { it.key == key && it.isTrusted }
                    if (idx >= 0) {
                        val rec = trustedRecords[idx]
                        trustedRecords[idx] = rec.copy(macs = (listOf(macLower) + rec.macs).distinct().take(20))
                        trustedDirty = true
                    }
                    return@filter false
                }
                // Unknown devices (including unknown randomized MACs) MUST surface and NEVER be silently swallowed.
                true
            }
        } else emptyList()

        if (trustedDirty && routerId.isNotBlank()) {
            runCatching { store.saveTrustedDevices(routerId, trustedRecords) }
        }
        val mergedHistory = if (routerId.isNotBlank()) {
            runCatching { store.mergeDeviceHistory(routerId, onlineDevices) }.getOrNull()
        } else null
        val persistedPending = if (routerId.isNotBlank()) {
            runCatching { store.loadPendingNewDevices(routerId) }.getOrDefault(emptyList())
        } else emptyList()
        val combinedPending = (persistedPending + _uiState.value.newlyDetectedDevices + newDevs)
            .distinctBy { it.macAddress.lowercase() }
            .filterNot { d ->
                val macLower = d.macAddress.lowercase()
                val key = buildTrustedDeviceKey(d)
                macLower in trustedMacs || (key.isNotBlank() && key in trustedKeys)
            }
        if (routerId.isNotBlank()) {
            runCatching { store.savePendingNewDevices(routerId, combinedPending) }
        }
        _uiState.update {
            it.copy(
                devices = onlineDevices,
                deviceHistory = mergedHistory ?: it.deviceHistory,
                newlyDetectedDevices = combinedPending
            )
        }
    }

    fun refreshDevices() {
        val d = driver ?: return
        if (channelScanActive) return
        refreshDevicesJob?.cancel()
        refreshDevicesJob = viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            beginBusy()
            try {
                val devs = safeDriverCall("devices") { d.getConnectedDevices() }
                val blk = safeDriverCall("blocked") { d.getBlockedMacs() }
                val loadedDevs = (devs as? DriverResult.Success)?.data
                val routerId = _uiState.value.activeRouter?.id.orEmpty()
                if (loadedDevs != null) {
                    applyDevicesWithNewDetection(routerId, loadedDevs)
                }
                _uiState.update { st ->
                    st.copy(
                        blockedMacs = (blk as? DriverResult.Success)?.data ?: st.blockedMacs,
                        diagnosticLogs = d.diagnosticLog
                    )
                }
            } finally {
                endBusy()
            }
        }
    }

    fun forgetDevice(mac: String) {
        val routerId = _uiState.value.activeRouter?.id.orEmpty()
        if (routerId.isBlank()) return
        val next = store.forgetDeviceHistory(routerId, mac)
        _uiState.update {
            it.copy(
                deviceHistory = next,
                feedbackMessage = "تم إزالة الجهاز من السجل"
            )
        }
    }

    fun blockDevice(mac: String) {
        val d = driver ?: return
        viewModelScope.launch(Dispatchers.IO) {
            beginBusy()
            when (val r = d.blockMac(mac)) {
                is DriverResult.Success -> {
                    _uiState.update { it.copy(feedbackMessage = "تم حظر الجهاز ($mac)") }
                    refreshDevices()
                }
                is DriverResult.Error -> _uiState.update { it.copy(errorMessage = r.message) }
            }
            endBusy()
        }
    }

    fun unblockDevice(mac: String) {
        val d = driver ?: return
        viewModelScope.launch(Dispatchers.IO) {
            beginBusy()
            when (val r = d.unblockMac(mac)) {
                is DriverResult.Success -> {
                    _uiState.update { it.copy(feedbackMessage = "تم فك الحظر عن ($mac)") }
                    refreshDevices()
                }
                is DriverResult.Error -> _uiState.update { it.copy(errorMessage = r.message) }
            }
            endBusy()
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
        val macLower = mac.trim().lowercase()
        val routerId = _uiState.value.activeRouter?.id.orEmpty()
        val nextAlerts = store.toggleAlertMac(macLower).toMutableSet()
        var enabled = macLower in nextAlerts
        if (routerId.isNotBlank() && macLower.isNotBlank()) {
            val device = _uiState.value.devices.firstOrNull { it.macAddress.equals(macLower, ignoreCase = true) }
                ?: _uiState.value.deviceHistory.firstOrNull { it.macAddress.equals(macLower, ignoreCase = true) }
            val key = device?.let { buildTrustedDeviceKey(it) } ?: macLower
            val records = store.loadTrustedDevices(routerId).toMutableList()
            val idx = records.indexOfFirst { it.key == key || macLower in it.macs }
            if (idx >= 0) {
                val prev = records[idx]
                enabled = !prev.alert
                records[idx] = prev.copy(
                    macs = (listOf(macLower) + prev.macs).distinct().take(20),
                    alert = enabled
                )
            } else {
                enabled = macLower in nextAlerts
                records.add(
                    SecureStore.TrustedDeviceRecord(
                        key = key,
                        label = device?.hostName?.ifBlank { macLower } ?: macLower,
                        macs = listOf(macLower),
                        isTrusted = false,
                        alert = enabled
                    )
                )
            }
            store.saveTrustedDevices(routerId, records)
            val updatedRec = records.first { it.key == key || macLower in it.macs }
            if (enabled) {
                nextAlerts.addAll(updatedRec.macs.map { it.lowercase() })
            } else {
                nextAlerts.removeAll(updatedRec.macs.map { it.lowercase() }.toSet())
            }
            records.filter { it.alert }.forEach { rec -> nextAlerts.addAll(rec.macs.map { it.lowercase() }) }
        }
        _uiState.update {
            it.copy(
                alertMacs = nextAlerts,
                feedbackMessage = if (enabled) "تم تفعيل تنبيه هذا الجهاز" else "تم إيقاف تنبيه هذا الجهاز"
            )
        }
    }

    fun updateWifi(config: WifiBandConfig) {
        val d = driver ?: return
        viewModelScope.launch(Dispatchers.IO) {
            beginBusy()
            when (val r = d.updateWifiConfig(config)) {
                is DriverResult.Success -> {
                    when (val re = d.getWifiConfig(config.band)) {
                        is DriverResult.Success -> {
                            val verified = re.data
                            val reqClean = config.channel.trim()
                            val reqAuto = reqClean.isBlank() || reqClean.startsWith("Auto", ignoreCase = true)
                            val reqNum = if (reqAuto) null else Regex("\\d+").find(reqClean)?.value
                            val gotAuto = verified.channel.startsWith("Auto", ignoreCase = true)
                            val gotNum = Regex("\\d+").find(verified.channel)?.value
                            val channelMatched = if (reqAuto) gotAuto else (reqNum == null || gotNum == reqNum)
                            val passMatched = config.password.isBlank() || verified.password.isBlank() || verified.password == config.password
                            _uiState.update {
                                it.copy(
                                    wifi24 = if (config.band.startsWith("2")) verified else it.wifi24,
                                    wifi5 = if (config.band.startsWith("5")) verified else it.wifi5,
                                    feedbackMessage = if (channelMatched && passMatched) {
                                        "تم حفظ إعدادات ${config.band} على الراوتر (القناة: ${verified.channel})"
                                    } else null,
                                    errorMessage = when {
                                        !channelMatched -> "الراوتر لم يطبّق القناة $reqClean (ما زالت: ${verified.channel})"
                                        !passMatched -> "الراوتر لم يطبّق كلمة مرور الواي فاي الجديدة — الباسورد القديم لا يزال فعّالاً."
                                        else -> null
                                    },
                                    diagnosticLogs = d.diagnosticLog
                                )
                            }
                        }
                        is DriverResult.Error -> _uiState.update {
                            it.copy(
                                feedbackMessage = null,
                                errorMessage = "تم إرسال التعديل للراوتر لكن تعذرت إعادة قراءة الإعدادات للتأكد: ${re.message}",
                                diagnosticLogs = d.diagnosticLog
                            )
                        }
                    }
                }
                is DriverResult.Error -> _uiState.update {
                    it.copy(errorMessage = r.message, diagnosticLogs = d.diagnosticLog)
                }
            }
            endBusy()
        }
    }

    suspend fun scanWifiChannelsFromRouter(band: String): DriverResult<ChannelScanReport> {
        val d = driver ?: return DriverResult.Error("غير متصل بالراوتر حالياً.")
        if (channelScanActive) {
            return DriverResult.Error("فحص القنوات جارٍ حالياً — انتظر قليلاً قبل إعادة المحاولة.")
        }
        channelScanActive = true
        refreshAllJob?.cancel()
        refreshDevicesJob?.cancel()
        return try {
            val result = d.scanWifiChannels(band)
            _uiState.update { it.copy(diagnosticLogs = d.diagnosticLog) }
            result
        } finally {
            channelScanActive = false
        }
    }

    fun refreshDslInfo() {
        val d = driver ?: return
        viewModelScope.launch(Dispatchers.IO) {
            beginBusy()
            when (val r = d.getDslLineInfo()) {
                is DriverResult.Success -> _uiState.update { it.copy(dslInfo = r.data) }
                is DriverResult.Error -> _uiState.update { it.copy(errorMessage = r.message) }
            }
            refreshWanUsage()
            endBusy()
        }
    }

    fun applyDns(dns: DnsConfig) {
        val d = driver ?: return
        viewModelScope.launch(Dispatchers.IO) {
            beginBusy()
            when (val r = d.updateDnsConfig(dns)) {
                is DriverResult.Success -> _uiState.update {
                    it.copy(
                        dnsConfig = dns,
                        feedbackMessage = "تم تطبيق DNS (${dns.primary})",
                        diagnosticLogs = d.diagnosticLog
                    )
                }
                is DriverResult.Error -> _uiState.update { it.copy(errorMessage = r.message) }
            }
            endBusy()
        }
    }

    fun savePppoe(config: PppoeConfig) {
        val d = driver ?: return
        viewModelScope.launch(Dispatchers.IO) {
            beginBusy()
            when (val r = d.updatePppoeConfig(config)) {
                is DriverResult.Success -> _uiState.update {
                    it.copy(pppoeConfig = config, feedbackMessage = "تم تحديث إعدادات PPPoE")
                }
                is DriverResult.Error -> _uiState.update { it.copy(errorMessage = r.message) }
            }
            endBusy()
        }
    }

    // ==================== EXTENDED FULL ROUTER ACTIONS ====================

    fun loadGuestWifis() {
        val d = driver ?: return
        viewModelScope.launch(Dispatchers.IO) {
            beginBusy()
            val r = d.getGuestWifiConfigs()
            _uiState.update { st ->
                st.copy(guestWifis = (r as? DriverResult.Success)?.data ?: st.guestWifis)
            }
            endBusy()
        }
    }

    fun saveGuestWifi(config: GuestWifiConfig) {
        val d = driver ?: return
        viewModelScope.launch(Dispatchers.IO) {
            beginBusy()
            when (val r = d.updateGuestWifiConfig(config)) {
                is DriverResult.Success -> {
                    _uiState.update { it.copy(feedbackMessage = "تم تحديث شبكة الضيوف (${config.ssid})") }
                    loadGuestWifis()
                }
                is DriverResult.Error -> _uiState.update { it.copy(errorMessage = r.message) }
            }
            endBusy()
        }
    }

    fun loadDdns() {
        val d = driver ?: return
        viewModelScope.launch(Dispatchers.IO) {
            beginBusy()
            val r = d.getDdnsConfig()
            _uiState.update { st ->
                st.copy(ddnsConfig = (r as? DriverResult.Success)?.data ?: st.ddnsConfig)
            }
            endBusy()
        }
    }

    fun saveDdns(config: DdnsConfig) {
        val d = driver ?: return
        viewModelScope.launch(Dispatchers.IO) {
            beginBusy()
            when (val r = d.updateDdnsConfig(config)) {
                is DriverResult.Success -> _uiState.update {
                    it.copy(
                        ddnsConfig = config.copy(status = if (config.enabled) "مفعّل وتم الحفظ" else "غير مفعّل"),
                        feedbackMessage = "تم حفظ إعدادات DDNS بنجاح"
                    )
                }
                is DriverResult.Error -> _uiState.update { it.copy(errorMessage = r.message) }
            }
            endBusy()
        }
    }

    fun loadNatRules() {
        val d = driver ?: return
        viewModelScope.launch(Dispatchers.IO) {
            beginBusy()
            val r = d.getPortForwardRules()
            _uiState.update { st ->
                st.copy(natRules = (r as? DriverResult.Success)?.data ?: st.natRules)
            }
            endBusy()
        }
    }

    fun addNatRule(rule: PortForwardRule) {
        val d = driver ?: return
        viewModelScope.launch(Dispatchers.IO) {
            beginBusy()
            when (val r = d.addPortForwardRule(rule)) {
                is DriverResult.Success -> {
                    _uiState.update { it.copy(feedbackMessage = "تمت إضافة قاعدة فتح المنفذ") }
                    loadNatRules()
                }
                is DriverResult.Error -> _uiState.update { it.copy(errorMessage = r.message) }
            }
            endBusy()
        }
    }

    fun deleteNatRule(index: Int) {
        val d = driver ?: return
        viewModelScope.launch(Dispatchers.IO) {
            beginBusy()
            when (val r = d.deletePortForwardRule(index)) {
                is DriverResult.Success -> {
                    _uiState.update { it.copy(feedbackMessage = "تم حذف القاعدة") }
                    loadNatRules()
                }
                is DriverResult.Error -> _uiState.update { it.copy(errorMessage = r.message) }
            }
            endBusy()
        }
    }

    fun loadLanDhcp() {
        val d = driver ?: return
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            beginBusy()
            try {
                val cfg = safeDriverCall("lan_dhcp") { d.getLanDhcpConfig() }
                val leases = safeDriverCall("static_dhcp") { d.getStaticDhcpLeases() }
                _uiState.update { st ->
                    val nextErrors = st.cardErrors.toMutableMap()
                    when (cfg) {
                        is DriverResult.Success -> nextErrors.remove("lan_dhcp")
                        is DriverResult.Error -> nextErrors["lan_dhcp"] = cfg.message
                    }
                    st.copy(
                        lanDhcpConfig = (cfg as? DriverResult.Success)?.data ?: st.lanDhcpConfig,
                        lanDhcpLoaded = cfg is DriverResult.Success,
                        staticLeases = (leases as? DriverResult.Success)?.data ?: st.staticLeases,
                        cardErrors = nextErrors,
                        diagnosticLogs = d.diagnosticLog
                    )
                }
            } finally {
                endBusy()
            }
        }
    }

    fun saveLanDhcp(config: LanDhcpConfig) {
        val d = driver ?: return
        if (!_uiState.value.lanDhcpLoaded) {
            _uiState.update { it.copy(errorMessage = "لا يمكن حفظ إعدادات LAN/DHCP قبل نجاح قراءتها من الراوتر.") }
            return
        }
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            beginBusy()
            try {
                when (val r = d.updateLanDhcpConfig(config)) {
                    is DriverResult.Success -> _uiState.update {
                        it.copy(lanDhcpConfig = config, feedbackMessage = "تم حفظ إعدادات LAN / DHCP", diagnosticLogs = d.diagnosticLog)
                    }
                    is DriverResult.Error -> _uiState.update { it.copy(errorMessage = r.message, diagnosticLogs = d.diagnosticLog) }
                }
            } finally {
                endBusy()
            }
        }
    }

    fun addStaticLease(lease: StaticDhcpLease) {
        val d = driver ?: return
        viewModelScope.launch(Dispatchers.IO) {
            beginBusy()
            when (val r = d.addStaticDhcpLease(lease)) {
                is DriverResult.Success -> {
                    _uiState.update { it.copy(feedbackMessage = "تم تثبيت الـ IP بنجاح") }
                    loadLanDhcp()
                }
                is DriverResult.Error -> _uiState.update { it.copy(errorMessage = r.message) }
            }
            endBusy()
        }
    }

    fun deleteStaticLease(index: Int) {
        val d = driver ?: return
        viewModelScope.launch(Dispatchers.IO) {
            beginBusy()
            when (val r = d.deleteStaticDhcpLease(index)) {
                is DriverResult.Success -> {
                    _uiState.update { it.copy(feedbackMessage = "تم حذف الـ IP الثابت") }
                    loadLanDhcp()
                }
                is DriverResult.Error -> _uiState.update { it.copy(errorMessage = r.message) }
            }
            endBusy()
        }
    }

    fun loadFirewall() {
        val d = driver ?: return
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            beginBusy()
            try {
                val r = safeDriverCall("firewall") { d.getFirewallConfig() }
                _uiState.update { st ->
                    val nextErrors = st.cardErrors.toMutableMap()
                    when (r) {
                        is DriverResult.Success -> nextErrors.remove("firewall")
                        is DriverResult.Error -> nextErrors["firewall"] = r.message
                    }
                    st.copy(
                        firewallConfig = (r as? DriverResult.Success)?.data ?: st.firewallConfig,
                        firewallLoaded = r is DriverResult.Success,
                        cardErrors = nextErrors,
                        errorMessage = (r as? DriverResult.Error)?.message,
                        diagnosticLogs = d.diagnosticLog
                    )
                }
            } finally {
                endBusy()
            }
        }
    }

    fun saveFirewall(config: FirewallConfig) {
        val d = driver ?: return
        if (!_uiState.value.firewallLoaded) {
            _uiState.update { it.copy(errorMessage = "لا يمكن حفظ إعدادات الحماية قبل نجاح قراءتها من الراوتر.") }
            return
        }
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            beginBusy()
            try {
                when (val r = d.updateFirewallConfig(config)) {
                    is DriverResult.Success -> _uiState.update {
                        it.copy(firewallConfig = config, feedbackMessage = "تم حفظ إعدادات الجدار الناري وQoS", diagnosticLogs = d.diagnosticLog)
                    }
                    is DriverResult.Error -> _uiState.update { it.copy(errorMessage = r.message, diagnosticLogs = d.diagnosticLog) }
                }
            } finally {
                endBusy()
            }
        }
    }

    fun loadParental() {
        val d = driver ?: return
        viewModelScope.launch(Dispatchers.IO) {
            beginBusy()
            val r = d.getParentalRules()
            _uiState.update { st ->
                st.copy(parentalRules = (r as? DriverResult.Success)?.data ?: st.parentalRules)
            }
            endBusy()
        }
    }

    fun addParental(rule: ParentalRule) {
        val d = driver ?: return
        viewModelScope.launch(Dispatchers.IO) {
            beginBusy()
            when (val r = d.addParentalRule(rule)) {
                is DriverResult.Success -> {
                    _uiState.update { it.copy(feedbackMessage = "تمت إضافة قاعدة الرقابة الأبوية") }
                    loadParental()
                }
                is DriverResult.Error -> _uiState.update { it.copy(errorMessage = r.message) }
            }
            endBusy()
        }
    }

    fun deleteParental(index: Int) {
        val d = driver ?: return
        viewModelScope.launch(Dispatchers.IO) {
            beginBusy()
            when (val r = d.deleteParentalRule(index)) {
                is DriverResult.Success -> {
                    _uiState.update { it.copy(feedbackMessage = "تم حذف القاعدة") }
                    loadParental()
                }
                is DriverResult.Error -> _uiState.update { it.copy(errorMessage = r.message) }
            }
            endBusy()
        }
    }

    fun loadLocalDns() {
        val d = driver ?: return
        viewModelScope.launch(Dispatchers.IO) {
            beginBusy()
            val r = d.getLocalDnsEntries()
            _uiState.update { st ->
                st.copy(localDnsEntries = (r as? DriverResult.Success)?.data ?: st.localDnsEntries)
            }
            endBusy()
        }
    }

    fun addLocalDns(entry: LocalDnsEntry) {
        val d = driver ?: return
        viewModelScope.launch(Dispatchers.IO) {
            beginBusy()
            when (val r = d.addLocalDnsEntry(entry)) {
                is DriverResult.Success -> {
                    _uiState.update { it.copy(feedbackMessage = "تمت إضافة سجل DNS محلي") }
                    loadLocalDns()
                }
                is DriverResult.Error -> _uiState.update { it.copy(errorMessage = r.message) }
            }
            endBusy()
        }
    }

    fun deleteLocalDns(index: Int) {
        val d = driver ?: return
        viewModelScope.launch(Dispatchers.IO) {
            beginBusy()
            when (val r = d.deleteLocalDnsEntry(index)) {
                is DriverResult.Success -> {
                    _uiState.update { it.copy(feedbackMessage = "تم حذف السجل") }
                    loadLocalDns()
                }
                is DriverResult.Error -> _uiState.update { it.copy(errorMessage = r.message) }
            }
            endBusy()
        }
    }

    fun loadSystemInfoAndLogs() {
        val d = driver ?: return
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            beginBusy()
            try {
                val t = safeDriverCall("system_time") { d.getSystemTimeConfig() }
                val m = safeDriverCall("mgmt_srv") { d.getManagementServices() }
                val l = safeDriverCall("router_logs") { d.getRouterLogs() }
                _uiState.update { st ->
                    val nextErrors = st.cardErrors.toMutableMap()
                    when (t) {
                        is DriverResult.Success -> nextErrors.remove("system_time")
                        is DriverResult.Error -> nextErrors["system_time"] = t.message
                    }
                    st.copy(
                        systemTimeConfig = (t as? DriverResult.Success)?.data ?: st.systemTimeConfig,
                        systemTimeLoaded = t is DriverResult.Success,
                        mgmtServices = (m as? DriverResult.Success)?.data ?: st.mgmtServices,
                        routerLogs = (l as? DriverResult.Success)?.data ?: st.routerLogs,
                        cardErrors = nextErrors,
                        diagnosticLogs = d.diagnosticLog
                    )
                }
            } finally {
                endBusy()
            }
        }
    }

    fun saveSystemTime(config: SystemTimeConfig) {
        val d = driver ?: return
        if (!_uiState.value.systemTimeLoaded) {
            _uiState.update { it.copy(errorMessage = "لا يمكن حفظ إعدادات الوقت قبل نجاح قراءتها من الراوتر.") }
            return
        }
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            beginBusy()
            try {
                when (val r = d.updateSystemTimeConfig(config)) {
                    is DriverResult.Success -> _uiState.update {
                        it.copy(systemTimeConfig = config, feedbackMessage = "تم تحديث إعدادات الوقت وNTP", diagnosticLogs = d.diagnosticLog)
                    }
                    is DriverResult.Error -> _uiState.update { it.copy(errorMessage = r.message, diagnosticLogs = d.diagnosticLog) }
                }
            } finally {
                endBusy()
            }
        }
    }

    fun rebootRouter() {
        val d = driver ?: return
        viewModelScope.launch(Dispatchers.IO) {
            beginBusy()
            when (val r = d.reboot()) {
                is DriverResult.Success -> _uiState.update {
                    it.copy(feedbackMessage = "تم إرسال أمر إعادة تشغيل الراوتر")
                }
                is DriverResult.Error -> _uiState.update { it.copy(errorMessage = r.message) }
            }
            endBusy()
        }
    }

    fun factoryResetRouter() {
        val d = driver ?: return
        viewModelScope.launch(Dispatchers.IO) {
            beginBusy()
            when (val r = d.factoryReset()) {
                is DriverResult.Success -> _uiState.update {
                    it.copy(feedbackMessage = "تم إرسال أمر إعادة ضبط المصنع")
                }
                is DriverResult.Error -> _uiState.update { it.copy(errorMessage = r.message) }
            }
            endBusy()
        }
    }

    fun refreshWanUsage() {
        viewModelScope.launch(Dispatchers.IO) {
            val d = driver
            val routerId = _uiState.value.activeRouter?.id.orEmpty()
            if (d != null && routerId.isNotBlank() && _uiState.value.isConnected) {
                val r = runCatching { d.getWanTrafficCounters() }.getOrNull()
                val counters = (r as? DriverResult.Success)?.data
                if (counters != null) {
                    val now = System.currentTimeMillis()
                    val prev = store.loadRouterTrafficSnapshot(routerId)
                    val delta = if (prev != null) {
                        com.personal.netcontrol.data.driver.TrafficUsageLogic.computeDelta(
                            prevRx = prev.prevRx,
                            prevTx = prev.prevTx,
                            currRx = counters.bytesReceived,
                            currTx = counters.bytesSent,
                            prevUptimeSec = prev.uptimeSec,
                            currUptimeSec = counters.uptimeSec
                        )
                    } else null
                    store.saveRouterTrafficSnapshot(
                        routerId = routerId,
                        prevRx = counters.bytesReceived,
                        prevTx = counters.bytesSent,
                        updatedAtMs = now,
                        ifaceName = counters.ifaceName,
                        uptimeSec = counters.uptimeSec
                    )
                    _uiState.update {
                        it.copy(
                            routerWanUsage = RouterWanUsageUi(
                                rxBytes = counters.bytesReceived,
                                txBytes = counters.bytesSent,
                                deltaRxBytes = delta?.deltaRx ?: 0L,
                                deltaTxBytes = delta?.deltaTx ?: 0L,
                                ifaceName = counters.ifaceName,
                                rebootDetected = delta?.rebootDetected == true,
                                wrapDetected = delta?.wrapDetected == true,
                                updatedAtMs = now,
                                prevUpdatedAtMs = prev?.updatedAtMs?.takeIf { ts -> ts > 0L }
                            )
                        )
                    }
                }
            }
        }
    }

    fun updateQuotaGb(gb: Double) {
        store.saveQuotaGb(gb)
        _uiState.update { it.copy(quotaGb = gb, feedbackMessage = "تم تحديث حجم الباقة إلى ${gb.toInt()} GB") }
    }

    fun refreshWifiSignal() {
        viewModelScope.launch(Dispatchers.IO) {
            val sig = runCatching { NetworkTools.getWifiSignalInfo(getApplication()) }.getOrNull()
            _uiState.update { it.copy(wifiSignal = sig) }
        }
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
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            val gw = NetworkTools.detectGatewayIp(app)
            if (gw.isNullOrBlank()) {
                _uiState.update {
                    it.copy(
                        isScanningLan = false,
                        errorMessage = "تعذر معرفة عنوان الراوتر (البوابة) من الشبكة الحالية. تأكد إنك متصل بواي فاي الراوتر."
                    )
                }
                return@launch
            }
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
                    devices = latestDevices,
                    errorMessage = if (enriched.isEmpty()) "انتهى الفحص ولم يرد أي جهاز على هذه الشبكة — جرّب إيقاف وإعادة تشغيل الواي فاي." else st.errorMessage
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
        viewModelScope.launch(Dispatchers.IO) {
            beginBusy()
            when (val r = d.updateHttpsRemoteAccess(enabled, port)) {
                is DriverResult.Success -> {
                    _uiState.update {
                        it.copy(
                            mgmtServices = it.mgmtServices.copy(httpsWan = enabled, httpsPort = port),
                            feedbackMessage = if (enabled) "تم تفعيل HTTPS WAN على بورت $port" else "تم إغلاق الوصول الخارجي HTTPS WAN",
                            diagnosticLogs = d.diagnosticLog
                        )
                    }
                    loadSystemInfoAndLogs()
                }
                is DriverResult.Error -> _uiState.update {
                    it.copy(errorMessage = r.message, diagnosticLogs = d.diagnosticLog)
                }
            }
            endBusy()
        }
    }

    override fun onCleared() {
        val d = driver
        driver = null
        if (d != null) {
            kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                runCatching { d.logout() }
            }
        }
        super.onCleared()
    }
}
