package com.personal.netcontrol.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import android.net.Uri
import com.personal.netcontrol.data.model.RouterModelType
import com.personal.netcontrol.data.model.menuGuideFor
import com.personal.netcontrol.ui.components.FloatingBottomNav
import com.personal.netcontrol.ui.components.GlassAmbientBackdrop
import com.personal.netcontrol.ui.screens.*
import com.personal.netcontrol.ui.theme.LocalNcColors
import com.personal.netcontrol.ui.theme.NcColors
import com.personal.netcontrol.viewmodel.MainViewModel

@Composable
fun NetControlApp(viewModel: MainViewModel) {
    val state by viewModel.uiState.collectAsState()
    val nc = LocalNcColors.current
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: "connections"

    val snackbarHostState = remember { SnackbarHostState() }

    val activeModel = state.activeRouter?.modelType
    val isSmartWebRouter = activeModel != null && !activeModel.isFullZyxelApi && activeModel != RouterModelType.DEMO
    val smartWebRoutes = remember {
        setOf(
            "devices", "access_control", "guest_wifi", "dns", "ddns", "pppoe",
            "nat", "dhcp_lan", "firewall", "parental", "local_dns",
            "system_time", "system_services", "router_logs", "advanced", "dsl", "wifi_power"
        )
    }

    fun openSmartWebFor(section: String) {
        val guide = activeModel?.menuGuideFor(section).orEmpty()
        val encoded = Uri.encode(guide)
        navController.navigate("web?guide=$encoded&autoOpen=true") {
            launchSingleTop = true
        }
    }

    fun navigateSmart(route: String) {
        if (isSmartWebRouter && route.substringBefore("?") in smartWebRoutes) {
            openSmartWebFor(route)
        } else {
            navController.navigate(route) {
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(state.feedbackMessage, state.errorMessage) {
        val err = state.errorMessage
        if (!err.isNullOrBlank() && err.contains("وضع المتصفح الذكي")) {
            viewModel.clearFeedback()
            openSmartWebFor(currentRoute)
            return@LaunchedEffect
        }
        val msg = err ?: state.feedbackMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
            viewModel.clearFeedback()
        }
    }

    val showBottomBar = state.isConnected && currentRoute in setOf("dashboard", "devices", "wifi", "tools")

    val crashReport = state.lastCrashReport
    if (!crashReport.isNullOrBlank()) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        AlertDialog(
            onDismissRequest = { viewModel.dismissCrashReport() },
            title = { Text("تقرير انهيار محفوظ") },
            text = {
                androidx.compose.foundation.layout.Column(
                    modifier = Modifier.heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "تم حفظ آخر خطأ تلقائياً (بدون كلمات مرور أو أسرار). انسخه أو شاركه لنُصلحه بدقة:",
                        fontSize = 12.sp
                    )
                    androidx.compose.runtime.CompositionLocalProvider(
                        androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr
                    ) {
                        androidx.compose.foundation.text.selection.SelectionContainer {
                            Text(
                                text = crashReport,
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 240.dp)
                                    .verticalScroll(rememberScrollState())
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("NetControl-crash", crashReport))
                }) { Text("نسخ") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_SUBJECT, "NetControl crash report")
                            putExtra(android.content.Intent.EXTRA_TEXT, crashReport)
                        }
                        ctx.startActivity(android.content.Intent.createChooser(send, "مشاركة تقرير الانهيار"))
                    }) { Text("مشاركة") }
                    TextButton(onClick = { viewModel.dismissCrashReport() }) { Text("إغلاق") }
                }
            }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(nc.bgBrush)
    ) {
        // Glowing ambient orbs behind all frosted glass surfaces
        GlassAmbientBackdrop()

        NavHost(
            navController = navController,
            startDestination = "connections",
            modifier = Modifier.fillMaxSize(),
            enterTransition = { fadeIn(animationSpec = tween(150)) },
            exitTransition = { fadeOut(animationSpec = tween(110)) },
            popEnterTransition = { fadeIn(animationSpec = tween(150)) },
            popExitTransition = { fadeOut(animationSpec = tween(110)) }
        ) {
            composable("connections") {
                ConnectionsScreen(
                    state = state,
                    onToggleDarkMode = { viewModel.toggleDarkMode() },
                    onSelectDarkPalette = { viewModel.setDarkPalette(it) },
                    onOpenAppearance = {
                        navController.navigate("appearance") { launchSingleTop = true }
                    },
                    onConnect = { profile ->
                        viewModel.connectToRouter(profile) {
                            navController.navigate("dashboard") {
                                popUpTo("connections") { inclusive = false }
                                launchSingleTop = true
                            }
                        }
                    },
                    onSaveRouter = { viewModel.saveRouter(it) },
                    onDeleteRouter = { viewModel.deleteRouter(it) },
                    onExportJson = { viewModel.exportRoutersJson() },
                    onImportJson = { viewModel.importRoutersJson(it) },
                    onOpenTool = { tool ->
                        if (tool == "web") navController.navigate("web")
                        else navController.navigate("tools_standalone?tool=$tool")
                    }
                )
            }

            composable("dashboard") {
                DashboardScreen(
                    state = state,
                    onToggleDarkMode = { viewModel.toggleDarkMode() },
                    onSelectDarkPalette = { viewModel.setDarkPalette(it) },
                    onRefresh = { viewModel.refreshAllRouterData() },
                    onSwitchRouter = {
                        viewModel.disconnect()
                        navController.popBackStack("connections", inclusive = false)
                    },
                    onNavigate = { route -> navigateSmart(route) },
                    onDismissNewDevices = { viewModel.dismissNewDevicesAlert() },
                    onBlockNewDevice = { mac ->
                        viewModel.blockDevice(mac)
                        viewModel.dismissNewDevicesAlert()
                    }
                )
            }

            composable("devices") {
                DevicesScreen(
                    state = state,
                    onRefresh = { viewModel.refreshDevices() },
                    onBlock = { viewModel.blockDevice(it) },
                    onUnblock = { viewModel.unblockDevice(it) },
                    onSaveAlias = { mac, alias -> viewModel.saveDeviceAlias(mac, alias) },
                    onToggleAlert = { viewModel.toggleDeviceAlert(it) },
                    onForgetDevice = { viewModel.forgetDevice(it) },
                    onTrustDevice = { viewModel.trustDevice(it) }
                )
            }

            composable("wifi") {
                WifiScreen(
                    state = state,
                    onRefresh = { viewModel.refreshAllRouterData() },
                    onSave = { viewModel.updateWifi(it) },
                    onScanFromRouter = { viewModel.scanWifiChannelsFromRouter(it) },
                    onOpenRouterWeb = {
                        val guide = if (activeModel?.isFullZyxelApi == true) {
                            "Network Setting ← Wireless ← Channel Status"
                        } else {
                            activeModel?.menuGuideFor("wifi").orEmpty()
                        }
                        navController.navigate("web?guide=${Uri.encode(guide)}&autoOpen=true") {
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable("tools") {
                ToolsScreen(
                    state = state,
                    onRunSpeedTest = { viewModel.runSpeedTest() },
                    onRunPing = { viewModel.runPing(it) },
                    onRunDnsBenchmark = { viewModel.runDnsBenchmark() },
                    onRefreshSignal = { viewModel.refreshWifiSignal() },
                    onScanLan = { viewModel.runLanScan() },
                    onOpenDataUsage = { navController.navigate("data_usage") }
                )
            }

            composable(
                route = "tools_standalone?tool={tool}",
                arguments = listOf(navArgument("tool") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                })
            ) { entry ->
                val tool = entry.arguments?.getString("tool")
                ToolsScreen(
                    state = state,
                    initialTool = tool,
                    onRunSpeedTest = { viewModel.runSpeedTest() },
                    onRunPing = { viewModel.runPing(it) },
                    onRunDnsBenchmark = { viewModel.runDnsBenchmark() },
                    onRefreshSignal = { viewModel.refreshWifiSignal() },
                    onScanLan = { viewModel.runLanScan() },
                    onOpenDataUsage = { navController.navigate("data_usage") },
                    onBack = { navController.popBackStack() }
                )
            }

            composable("line_info") {
                LineInfoScreen(
                    state = state,
                    onRefresh = { viewModel.refreshDslInfo() },
                    onBack = { navController.popBackStack() }
                )
            }

            composable("data_usage") {
                DataUsageScreen(
                    state = state,
                    onRefresh = { viewModel.refreshPhoneUsage() },
                    onSetQuota = { viewModel.updateQuotaGb(it) },
                    onBack = { navController.popBackStack() }
                )
            }

            composable("dns") {
                DnsScreen(
                    state = state,
                    onRefresh = { viewModel.refreshAllRouterData() },
                    onApplyDns = { viewModel.applyDns(it) },
                    onBack = { navController.popBackStack() }
                )
            }

            composable("access_control") {
                AccessControlScreen(
                    state = state,
                    onRefresh = { viewModel.refreshDevices() },
                    onBlock = { viewModel.blockDevice(it) },
                    onUnblock = { viewModel.unblockDevice(it) },
                    onBack = { navController.popBackStack() }
                )
            }

            composable("pppoe") {
                PppoeScreen(
                    state = state,
                    onSave = { viewModel.savePppoe(it) },
                    onBack = { navController.popBackStack() }
                )
            }

            composable("advanced") {
                AdvancedScreen(
                    state = state,
                    onReboot = { viewModel.rebootRouter() },
                    onFactoryReset = { viewModel.factoryResetRouter() },
                    onOpenTool = { t -> navController.navigate("tools_standalone?tool=$t") },
                    onBack = { navController.popBackStack() }
                )
            }

            composable("wifi_power") {
                WifiPowerScreen(
                    state = state,
                    onSave = { viewModel.updateWifi(it) },
                    onBack = { navController.popBackStack() }
                )
            }

            composable("ddns") {
                DdnsScreen(
                    state = state,
                    onRefresh = { viewModel.loadDdns() },
                    onSave = { viewModel.saveDdns(it) },
                    onBack = { navController.popBackStack() }
                )
            }

            composable("nat") {
                NatPortForwardScreen(
                    state = state,
                    onRefresh = { viewModel.loadNatRules() },
                    onAdd = { viewModel.addNatRule(it) },
                    onDelete = { viewModel.deleteNatRule(it) },
                    onBack = { navController.popBackStack() }
                )
            }

            composable("dhcp_lan") {
                DhcpLanScreen(
                    state = state,
                    onRefresh = { viewModel.loadLanDhcp() },
                    onSaveLan = { viewModel.saveLanDhcp(it) },
                    onAddLease = { viewModel.addStaticLease(it) },
                    onDeleteLease = { viewModel.deleteStaticLease(it) },
                    onBack = { navController.popBackStack() }
                )
            }

            composable("guest_wifi") {
                GuestWifiScreen(
                    state = state,
                    onRefresh = { viewModel.loadGuestWifis() },
                    onSave = { viewModel.saveGuestWifi(it) },
                    onBack = { navController.popBackStack() }
                )
            }

            composable("firewall") {
                FirewallScreen(
                    state = state,
                    onRefresh = { viewModel.loadFirewall() },
                    onSave = { viewModel.saveFirewall(it) },
                    onBack = { navController.popBackStack() }
                )
            }

            composable("parental") {
                ParentalControlScreen(
                    state = state,
                    onRefresh = { viewModel.loadParental() },
                    onAdd = { viewModel.addParental(it) },
                    onDelete = { viewModel.deleteParental(it) },
                    onBack = { navController.popBackStack() }
                )
            }

            composable("local_dns") {
                LocalDnsScreen(
                    state = state,
                    onRefresh = { viewModel.loadLocalDns() },
                    onAdd = { viewModel.addLocalDns(it) },
                    onDelete = { viewModel.deleteLocalDns(it) },
                    onBack = { navController.popBackStack() }
                )
            }

            composable("system_services") {
                SystemServicesScreen(
                    state = state,
                    onRefresh = { viewModel.loadSystemInfoAndLogs() },
                    onSaveTime = { viewModel.saveSystemTime(it) },
                    onCheckCgnat = { viewModel.checkCgnatStatus() },
                    onSaveHttpsRemote = { enabled, port -> viewModel.saveHttpsRemoteAccess(enabled, port) },
                    onBack = { navController.popBackStack() }
                )
            }

            composable("web") {
                RouterWebScreen(
                    state = state,
                    autoOpenEmbedded = isSmartWebRouter,
                    onReleaseSession = { onDone -> viewModel.releaseRouterSession(onDone) },
                    onRenewSession = { viewModel.renewActiveRouterSession() },
                    onLoadVaultCredentials = { id -> viewModel.loadVaultCredentials(id) },
                    onBack = { navController.popBackStack() }
                )
            }

            composable(
                route = "web?guide={guide}&autoOpen={autoOpen}",
                arguments = listOf(
                    navArgument("guide") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("autoOpen") {
                        type = NavType.BoolType
                        defaultValue = true
                    }
                )
            ) { entry ->
                val guide = entry.arguments?.getString("guide").orEmpty()
                val autoOpen = entry.arguments?.getBoolean("autoOpen") ?: true
                RouterWebScreen(
                    state = state,
                    guideText = guide.ifBlank { null },
                    autoOpenEmbedded = autoOpen,
                    onReleaseSession = { onDone -> viewModel.releaseRouterSession(onDone) },
                    onRenewSession = { viewModel.renewActiveRouterSession() },
                    onLoadVaultCredentials = { id -> viewModel.loadVaultCredentials(id) },
                    onBack = { navController.popBackStack() }
                )
            }

            composable("advisor") {
                SecurityAdvisorScreen(
                    state = state,
                    onRefresh = { viewModel.refreshAllRouterData() },
                    onNavigate = { route -> navigateSmart(route) },
                    onBack = { navController.popBackStack() }
                )
            }

            composable("appearance") {
                AppearanceSettingsScreen(
                    state = state,
                    onSelectPalette = { viewModel.setDarkPalette(it) },
                    onSelectThemeMode = { viewModel.setThemeMode(it) },
                    onChangeGlassBlur = { viewModel.setGlassBlurPercent(it) },
                    onToggleHighRefresh = { viewModel.setHighRefreshEnabled(it) },
                    onToggleShowFps = { viewModel.setShowFpsOverlay(it) },
                    onBack = { navController.popBackStack() }
                )
            }
        }

        if (state.showFpsOverlay) {
            LiveFpsBadge(
                targetHz = if (state.highRefreshEnabled) state.maxDisplayHz else 60,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(start = 10.dp, top = 4.dp)
            )
        }

        if (showBottomBar) {
            FloatingBottomNav(
                currentRoute = currentRoute,
                connectedDevicesCount = state.devices.size,
                onNavigate = { target ->
                    if (currentRoute != target) {
                        if (target == "dashboard") {
                            if (!navController.popBackStack("dashboard", inclusive = false)) {
                                navController.navigate("dashboard") {
                                    popUpTo("connections") { inclusive = false }
                                    launchSingleTop = true
                                }
                            }
                        } else if (isSmartWebRouter && target in smartWebRoutes) {
                            openSmartWebFor(target)
                        } else {
                            navController.navigate(target) {
                                popUpTo("dashboard") {
                                    inclusive = false
                                    saveState = false
                                }
                                launchSingleTop = true
                                restoreState = false
                            }
                        }
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 8.dp, start = 16.dp, end = 16.dp)
        ) { data ->
            Snackbar(
                shape = RoundedCornerShape(16.dp),
                containerColor = nc.cardElevatedColor,
                contentColor = nc.textPrimary
            ) {
                Text(data.visuals.message, color = nc.textPrimary)
            }
        }

        state.pendingRsaPinPrompt?.let { prompt ->
            AlertDialog(
                onDismissRequest = { viewModel.dismissPendingRsaPin() },
                containerColor = nc.cardElevatedColor,
                title = {
                    Text(
                        text = if (prompt.isKeyChange) "تحذير: تغيّر بصمة مفتاح الراوتر" else "تأكيد بصمة مفتاح الراوتر",
                        color = if (prompt.isKeyChange) NcColors.DangerRose else nc.textPrimary,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (prompt.isKeyChange) {
                                "مفتاح التشفير (RSA) للراوتر ${prompt.host} (${prompt.scheme}) تغيّر عن البصمة المحفوظة سابقاً. لم يتم إرسال كلمة المرور بعد."
                            } else {
                                "هذه أول مرة تتصل فيها بالراوتر ${prompt.host} (${prompt.scheme}). تحقق من البصمة التالية قبل السماح بإرسال كلمة المرور:"
                            },
                            color = nc.textSecondary,
                            fontSize = 13.sp
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = nc.cardColor
                        ) {
                            Text(
                                text = prompt.groupedFingerprint,
                                color = nc.textPrimary,
                                fontSize = 12.sp,
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                        Text(
                            text = "لن تُحفظ البصمة إلا بعد نجاح تسجيل الدخول فعلياً.",
                            color = nc.textSecondary,
                            fontSize = 11.sp
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { viewModel.confirmPendingRsaPin() }) {
                        Text(
                            text = if (prompt.isKeyChange) "إعادة التثبيت والمتابعة" else "تأكيد والمتابعة",
                            color = if (prompt.isKeyChange) NcColors.WarningAmber else NcColors.SuccessGreen,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.dismissPendingRsaPin() }) {
                        Text("إلغاء", color = nc.textSecondary)
                    }
                }
            )
        }
    }
}

@Composable
private fun LiveFpsBadge(
    targetHz: Int,
    modifier: Modifier = Modifier
) {
    val nc = LocalNcColors.current
    var fps by remember { mutableIntStateOf(targetHz) }

    DisposableEffect(Unit) {
        val choreographer = android.view.Choreographer.getInstance()
        var frameCount = 0
        var lastTimeNs = System.nanoTime()
        var active = true
        val callback = object : android.view.Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (!active) return
                frameCount++
                val elapsed = frameTimeNanos - lastTimeNs
                if (elapsed >= 500_000_000L) {
                    val measured = ((frameCount * 1_000_000_000.0) / elapsed).toInt().coerceIn(1, 240)
                    fps = measured
                    frameCount = 0
                    lastTimeNs = frameTimeNanos
                }
                choreographer.postFrameCallback(this)
            }
        }
        choreographer.postFrameCallback(callback)
        onDispose {
            active = false
            choreographer.removeFrameCallback(callback)
        }
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = Color.Black.copy(alpha = 0.65f),
        border = androidx.compose.foundation.BorderStroke(1.dp, nc.cardBorderColor.copy(alpha = 0.8f))
    ) {
        Text(
            text = "$fps FPS • $targetHz Hz",
            color = if (fps >= (targetHz * 0.8f)) NcColors.SuccessGreen else NcColors.WarningAmber,
            fontSize = 10.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}
