package com.personal.netcontrol.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.netcontrol.data.model.RouterModelType
import com.personal.netcontrol.ui.components.*
import com.personal.netcontrol.ui.theme.DarkThemePalette
import com.personal.netcontrol.ui.theme.LocalNcColors
import com.personal.netcontrol.ui.theme.NcColors
import com.personal.netcontrol.viewmodel.AppUiState

@Composable
fun DashboardScreen(
    state: AppUiState,
    onToggleDarkMode: () -> Unit,
    onSelectDarkPalette: (DarkThemePalette) -> Unit,
    onRefresh: () -> Unit,
    onSwitchRouter: () -> Unit,
    onNavigate: (String) -> Unit,
    onDismissNewDevices: () -> Unit = {},
    onBlockNewDevice: (String) -> Unit = {}
) {
    val nc = LocalNcColors.current
    val context = LocalContext.current
    val router = state.activeRouter
    val ov = state.overview
    var showLogs by remember { mutableStateOf(false) }
    var showPalettePicker by remember { mutableStateOf(false) }

    if (showPalettePicker) {
        DarkPalettePickerDialog(
            selected = state.darkPalette,
            isDarkMode = state.darkMode,
            onSelect = { onSelectDarkPalette(it) },
            onDismiss = { showPalettePicker = false }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onSwitchRouter)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = router?.name ?: "راوتري",
                                color = nc.textPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Icon(Icons.Rounded.KeyboardArrowDown, null, tint = nc.textSecondary)
                        }
                        val isRemoteConnected = state.connectedModeIsRemote ?: (router?.isUsingRemote() == true)
                        Text(
                            text = when {
                                router?.modelType == RouterModelType.DEMO -> "نت كنترول • وضع التجربة"
                                router?.modelType?.isFullZyxelApi == false -> if (router.modelType.isGpon) "نت كنترول • GPON (متصفح ذكي)" else "نت كنترول • وضع المتصفح الذكي"
                                isRemoteConnected -> "نت كنترول • متصل عن بُعد"
                                else -> "نت كنترول • متصل محلياً"
                            },
                            color = if (isRemoteConnected) NcColors.CyanGlow else nc.textSecondary,
                            fontSize = 12.sp
                        )
                        if (state.usingHttpFallback) {
                            Text(
                                text = "⚠ دخول HTTP محلي — HTTPS لا يستجيب (كلمة المرور مشفرة بـ RSA)",
                                color = NcColors.WarningAmber,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
                RoundIconButton(icon = Icons.Rounded.Refresh, onClick = onRefresh)
                Spacer(Modifier.width(6.dp))
                RoundIconButton(
                    icon = Icons.Rounded.Palette,
                    onClick = { onNavigate("appearance") },
                    tint = NcColors.CyanGlow
                )
                Spacer(Modifier.width(6.dp))
                RoundIconButton(
                    icon = if (state.darkMode) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    onClick = onToggleDarkMode,
                    tint = if (state.darkMode) NcColors.SoftViolet else NcColors.ElectricBlue
                )
                Spacer(Modifier.width(6.dp))
                RoundIconButton(
                    icon = Icons.AutoMirrored.Rounded.Logout,
                    onClick = onSwitchRouter,
                    tint = NcColors.DangerRose
                )
            }
        }

        if (state.newlyDetectedDevices.isNotEmpty()) {
            item {
                GlassCard(cornerRadius = 18.dp, contentPadding = 14.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.NotificationsActive, null, tint = NcColors.CyanGlow, modifier = Modifier.size(18.dp))
                                Text(
                                    "تنبيه (عند الفتح): ${state.newlyDetectedDevices.size} جهاز جديد متصل بالشبكة",
                                    color = NcColors.CyanGlow,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp
                                )
                            }
                            TextButton(onClick = onDismissNewDevices, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                                Text("تجاهل", fontSize = 11.5.sp, color = nc.textSecondary)
                            }
                        }
                        state.newlyDetectedDevices.take(4).forEach { nd ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(nd.hostName, color = nc.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                    Text("${nd.ipAddress} • ${nd.macAddress.uppercase()}", color = nc.textSecondary, fontSize = 10.5.sp)
                                }
                                TextButton(
                                    onClick = { onBlockNewDevice(nd.macAddress) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                ) {
                                    Text("حظر", color = NcColors.DangerRose, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (state.cardErrors.isNotEmpty()) {
            item {
                GlassCard(cornerRadius = 16.dp, contentPadding = 12.dp) {
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.WarningAmber, null, tint = NcColors.WarningAmber, modifier = Modifier.size(18.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "تعذرت قراءة ${state.cardErrors.size} قسم (قد تظهر آخر قيم محفوظة):",
                                color = NcColors.WarningAmber,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp
                            )
                            state.cardErrors.forEach { (key, msg) ->
                                val label = when (key) {
                                    "overview" -> "الحالة العامة"
                                    "devices" -> "الأجهزة"
                                    "blocked" -> "المحظورين"
                                    "wifi24" -> "واي فاي 2.4GHz"
                                    "wifi5" -> "واي فاي 5GHz"
                                    "dsl" -> "خط DSL"
                                    "dns" -> "DNS"
                                    "pppoe" -> "WAN/PPPoE"
                                    else -> key
                                }
                                Text("• $label: $msg", color = nc.textSecondary, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }

        // Hero Status Card (Frosted Glass over dynamic ambient glow)
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                color = Color.Transparent,
                border = BorderStroke(1.dp, nc.glassRimBrush)
            ) {
                Column(
                    modifier = Modifier
                        .background(nc.heroBrush)
                        .background(nc.glassSheenBrush)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        VendorLogoAvatar(
                            brand = router?.modelType?.brand ?: "Zyxel",
                            isDemo = router?.modelType == RouterModelType.DEMO,
                            size = 56.dp,
                            cornerRadius = 16.dp
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(NcColors.SuccessGreen)
                                )
                                Text(
                                    text = ov?.modelName ?: router?.modelType?.label ?: "VMG3625-T50B",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    maxLines = 1
                                )
                            }
                            Text(
                                text = router?.activeHost() ?: ov?.host ?: "192.168.1.1",
                                color = Color.White.copy(alpha = 0.78f),
                                fontSize = 12.5.sp
                            )
                            Text(
                                text = "التشغيل: ${ov?.uptimeText ?: "-"} • ${ov?.firmwareVersion ?: ""}",
                                color = Color.White.copy(alpha = 0.6f),
                                fontSize = 10.5.sp,
                                maxLines = 1
                            )
                        }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "الأجهزة: ${state.devices.size}",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                            StatusPill(
                                text = ov?.connectionQuality ?: "ممتاز",
                                color = NcColors.SuccessGreen
                            )
                        }
                    }

                    // Mini speed row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.Black.copy(alpha = 0.22f))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.ArrowDownward, null, tint = NcColors.CyanGlow, modifier = Modifier.size(16.dp))
                            Text(
                                "تحميل ${"%.1f".format(state.dslInfo.downRateMbps)} Mbps",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.ArrowUpward, null, tint = NcColors.SoftViolet, modifier = Modifier.size(16.dp))
                            Text(
                                "رفع ${"%.1f".format(state.dslInfo.upRateMbps)} Mbps",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // 4 Quick Action Tiles
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QuickActionTile("الواي فاي", Icons.Rounded.Wifi, NcColors.CyanGlow, { onNavigate("wifi") }, Modifier.weight(1f))
                        QuickActionTile("الأجهزة", Icons.Rounded.Devices, NcColors.SoftViolet, { onNavigate("devices") }, Modifier.weight(1f))
                        QuickActionTile("DNS", Icons.Rounded.Shield, NcColors.SkyBlue, { onNavigate("dns") }, Modifier.weight(1f))
                        QuickActionTile("متقدم", Icons.Rounded.Tune, NcColors.WarningAmber, { onNavigate("advanced") }, Modifier.weight(1f))
                    }
                }
            }
        }

        // Group 1: Network
        item { SectionTitle("الشبكة") }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsRowCard(
                    title = "إعدادات الواي فاي",
                    subtitle = "شبكتي 2.4GHz و 5GHz + رمز QR للمشاركة",
                    icon = Icons.Rounded.Wifi,
                    iconTint = NcColors.ElectricBlue,
                    onClick = { onNavigate("wifi") }
                )
                SettingsRowCard(
                    title = "شبكات الضيوف (Guest Wi-Fi)",
                    subtitle = "تفعيل/إخفاء وتعديل شبكات الضيوف + QR",
                    icon = Icons.Rounded.WifiTethering,
                    iconTint = NcColors.CyanGlow,
                    onClick = { onNavigate("guest_wifi") }
                )
                SettingsRowCard(
                    title = "الأجهزة المتصلة",
                    subtitle = "${state.devices.size} متصل • ${state.blockedMacs.size} محظور",
                    icon = Icons.Rounded.Devices,
                    iconTint = NcColors.RoyalViolet,
                    onClick = { onNavigate("devices") }
                )
                SettingsRowCard(
                    title = "الشبكة المحلية و DHCP",
                    subtitle = "نطاق العناوين وتثبيت IP ثابت (Static DHCP)",
                    icon = Icons.Rounded.PinDrop,
                    iconTint = NcColors.SoftViolet,
                    onClick = { onNavigate("dhcp_lan") }
                )
                SettingsRowCard(
                    title = "معلومات الخط (VDSL2)",
                    subtitle = "تحميل ${"%.1f".format(state.dslInfo.downRateMbps)} / رفع ${"%.1f".format(state.dslInfo.upRateMbps)} Mbps",
                    icon = Icons.AutoMirrored.Rounded.ShowChart,
                    iconTint = NcColors.SuccessGreen,
                    onClick = { onNavigate("line_info") }
                )
                SettingsRowCard(
                    title = "استهلاك هذا الهاتف",
                    subtitle = "متابعة الباقة (واي فاي + بيانات الموبايل)",
                    icon = Icons.Rounded.DataUsage,
                    iconTint = NcColors.WarningAmber,
                    onClick = { onNavigate("data_usage") }
                )
            }
        }

        // Group 2: Security
        item { SectionTitle("الحماية والأمان") }
        item {
            val advisorSummary = remember(
                state.firewallConfig,
                state.mgmtServices,
                state.dslInfo,
                state.wifi24,
                state.wifi5,
                state.dnsConfig,
                state.guestWifis,
                state.natRules,
                state.devices.size,
                state.blockedMacs.size,
                state.alertMacs.size,
                state.activeRouter
            ) {
                computeRouterAdvice(state)
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsRowCard(
                    title = "اقتراحات تحسين الجودة والأمان",
                    subtitle = if (advisorSummary.actionCount > 0) {
                        "التقييم ${advisorSummary.overallScore}/100 • ${advisorSummary.actionCount} توصيات لتحسين السرعة والأمان"
                    } else {
                        "التقييم ${advisorSummary.overallScore}/100 • إعداداتك ممتازة حالياً"
                    },
                    icon = Icons.Rounded.AutoAwesome,
                    iconTint = NcColors.CyanGlow,
                    onClick = { onNavigate("advisor") }
                )
                SettingsRowCard(
                    title = "التحكم في الوصول (MAC Filter)",
                    subtitle = "قائمة الحظر وإضافة عناوين MAC يدوياً",
                    icon = Icons.Rounded.Block,
                    iconTint = NcColors.DangerRose,
                    onClick = { onNavigate("access_control") }
                )
                SettingsRowCard(
                    title = "الجدار الناري و QoS",
                    subtitle = "مستوى الحماية، DoS، منع Ping من WAN، وQoS",
                    icon = Icons.Rounded.Shield,
                    iconTint = NcColors.SuccessGreen,
                    onClick = { onNavigate("firewall") }
                )
                SettingsRowCard(
                    title = "الرقابة الأبوية والجدولة",
                    subtitle = "تحديد أوقات فصل الإنترنت عن أجهزة محددة",
                    icon = Icons.Rounded.FamilyRestroom,
                    iconTint = NcColors.WarningAmber,
                    onClick = { onNavigate("parental") }
                )
                SettingsRowCard(
                    title = "إعدادات DNS (قوالب جاهزة)",
                    subtitle = "الحالي: ${state.dnsConfig.primary} / ${state.dnsConfig.secondary}",
                    icon = Icons.Rounded.Security,
                    iconTint = NcColors.CyanGlow,
                    onClick = { onNavigate("dns") }
                )
                SettingsRowCard(
                    title = "إعدادات PPPoE",
                    subtitle = state.pppoeConfig.username.ifBlank { "بيانات اشتراك مزود الخدمة" },
                    icon = Icons.Rounded.Cable,
                    iconTint = NcColors.SkyBlue,
                    onClick = { onNavigate("pppoe") }
                )
            }
        }

        // Group 3: Remote Access & Routing (including DDNS!)
        item { SectionTitle("الوصول والتوجيه (DDNS & NAT)") }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsRowCard(
                    title = "إعدادات DDNS",
                    subtitle = if (state.ddnsConfig.hostname.isNotBlank()) "${state.ddnsConfig.provider}: ${state.ddnsConfig.hostname}" else "No-IP / DynDNS / DuckDNS / مخصص",
                    icon = Icons.Rounded.Language,
                    iconTint = NcColors.CyanGlow,
                    onClick = { onNavigate("ddns") }
                )
                SettingsRowCard(
                    title = "فتح المنافذ (Port Forwarding / NAT)",
                    subtitle = "توجيه منافذ TCP/UDP لأجهزة الشبكة الداخلية",
                    icon = Icons.Rounded.SwapHoriz,
                    iconTint = NcColors.ElectricBlue,
                    onClick = { onNavigate("nat") }
                )
                SettingsRowCard(
                    title = "أسماء DNS المحلية",
                    subtitle = "ربط أسماء نطاقات داخلية مثل nas.home",
                    icon = Icons.Rounded.Dns,
                    iconTint = NcColors.SoftViolet,
                    onClick = { onNavigate("local_dns") }
                )
            }
        }

        // Group 4: System & Advanced
        item { SectionTitle("النظام والمتقدم") }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsRowCard(
                    title = "الإعدادات والمظهر",
                    subtitle = "لون التطبيق، الوضع الليلي/النهاري، التمويه الزجاجي، و120Hz",
                    icon = Icons.Rounded.Palette,
                    iconTint = NcColors.CyanGlow,
                    onClick = { onNavigate("appearance") }
                )
                SettingsRowCard(
                    title = "الوقت والخدمات وسجل الراوتر",
                    subtitle = "خوادم NTP، حالة HTTP/SSH/Telnet، وسجل النظام",
                    icon = Icons.Rounded.Schedule,
                    iconTint = NcColors.SkyBlue,
                    onClick = { onNavigate("system_services") }
                )
                SettingsRowCard(
                    title = "إعدادات متقدمة",
                    subtitle = "إعادة تشغيل، ضبط مصنع، قياس السرعة، Ping",
                    icon = Icons.Rounded.SettingsSuggest,
                    iconTint = NcColors.WarningAmber,
                    onClick = { onNavigate("advanced") }
                )
                SettingsRowCard(
                    title = "صفحة الراوتر الذكية",
                    subtitle = "WebView مع نسخ سريع لاسم المستخدم والباسورد",
                    icon = Icons.Rounded.Public,
                    iconTint = NcColors.SoftViolet,
                    onClick = { onNavigate("web") }
                )
                SettingsRowCard(
                    title = "قوة الإشارة والسرعة العامة",
                    subtitle = "قوة الإرسال (${state.wifi24.txPowerPercent}%) • معيار ${state.wifi24.standard}",
                    icon = Icons.Rounded.NetworkCheck,
                    iconTint = NcColors.SuccessGreen,
                    onClick = { onNavigate("wifi_power") }
                )
                SettingsRowCard(
                    title = "سجل التشخيص التقني",
                    subtitle = "عرض استجابات الـ API الخاصة بالراوتر (للتطوير)",
                    icon = Icons.Rounded.Terminal,
                    iconTint = nc.textSecondary,
                    onClick = { showLogs = true }
                )
                SettingsRowCard(
                    title = "تسجيل خروج من الراوتر",
                    subtitle = "ينهي الجلسة الحالية حتى لا تظهر رسالة الجلسة مشغولة من مكان آخر",
                    icon = Icons.AutoMirrored.Rounded.Logout,
                    iconTint = NcColors.DangerRose,
                    onClick = onSwitchRouter
                )
            }
        }
    }

    if (showLogs) {
        val logText = if (state.diagnosticLogs.isEmpty()) "لا توجد سجلات بعد." else state.diagnosticLogs.joinToString("\n\n")
        AlertDialog(
            onDismissRequest = { showLogs = false },
            containerColor = nc.cardElevatedColor,
            title = { Text("سجل التشخيص (Zyxel API)", color = nc.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = logText,
                        color = nc.textSecondary,
                        fontSize = 11.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("NetControl Zyxel Log", logText))
                    showLogs = false
                }) {
                    Text("نسخ السجل", color = NcColors.SkyBlue, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogs = false }) {
                    Text("إغلاق", color = nc.textSecondary)
                }
            }
        )
    }
}
