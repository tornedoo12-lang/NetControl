package com.personal.netcontrol.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.personal.netcontrol.ui.components.*
import com.personal.netcontrol.ui.theme.LocalNcColors
import com.personal.netcontrol.ui.theme.NcColors
import com.personal.netcontrol.viewmodel.AppUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ToolsScreen(
    state: AppUiState,
    initialTool: String? = null,
    onRunSpeedTest: () -> Unit,
    onRunPing: (String) -> Unit,
    onRunDnsBenchmark: () -> Unit,
    onRefreshSignal: () -> Unit,
    onScanLan: () -> Unit,
    onOpenDataUsage: () -> Unit,
    onBack: (() -> Unit)? = null
) {
    val nc = LocalNcColors.current
    var activeTool by remember(initialTool) { mutableStateOf(initialTool) }

    when (activeTool) {
        "speed" -> SpeedTestToolView(state, onRunSpeedTest) { activeTool = null }
        "ping" -> PingToolView(state, onRunPing) { activeTool = null }
        "dns_bench" -> DnsBenchToolView(state, onRunDnsBenchmark) { activeTool = null }
        "signal" -> WifiSignalToolView(state, onRefreshSignal) { activeTool = null }
        "lan" -> LanScanToolView(state, onScanLan) { activeTool = null }
        "source" -> SourceCodeToolView { activeTool = null }
        "fixture" -> if (com.personal.netcontrol.BuildConfig.DEBUG) SanitizedFixtureToolView(state) { activeTool = null } else activeTool = null
        else -> {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item { ScreenTopBar("الأدوات", onBack = onBack) }

                // Featured Speed Test Card
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .clickable { activeTool = "speed" },
                        shape = RoundedCornerShape(24.dp),
                        color = Color.Transparent
                    ) {
                        Row(
                            modifier = Modifier
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(NcColors.ElectricBlue.copy(alpha = 0.35f), NcColors.RoyalViolet.copy(alpha = 0.35f))
                                    )
                                )
                                .padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconBadge(Icons.Rounded.Speed, NcColors.CyanGlow, size = 50.dp, cornerRadius = 16.dp)
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("اختبار السرعة (Fast.com)", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Text("قياس سرعة الإنترنت عبر Fast.com (Netflix)", color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp)
                            }
                            StatusPill("ابدأ", NcColors.SuccessGreen)
                        }
                    }
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            ToolCard("اختبار Ping", "قياس وقت الاستجابة", Icons.Rounded.NetworkPing, NcColors.ElectricBlue, Modifier.weight(1f)) {
                                activeTool = "ping"
                            }
                            ToolCard("اختبار DNS", "مقارنة أسرع خادم", Icons.Rounded.Dns, NcColors.CyanGlow, Modifier.weight(1f)) {
                                activeTool = "dns_bench"
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            ToolCard("إشارة الواي فاي", "قوة الإشارة بالمكان", Icons.Rounded.WifiFind, NcColors.RoyalViolet, Modifier.weight(1f)) {
                                activeTool = "signal"
                            }
                            ToolCard("الأجهزة على الشبكة", "فحص بدون دخول الراوتر", Icons.Rounded.Radar, NcColors.WarningAmber, Modifier.weight(1f)) {
                                activeTool = "lan"
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            ToolCard("استهلاك هذا الهاتف", "اليوم والشهر", Icons.Rounded.DataUsage, NcColors.SuccessGreen, Modifier.weight(1f)) {
                                onOpenDataUsage()
                            }
                            if (com.personal.netcontrol.BuildConfig.DEBUG) {
                                ToolCard("كود وسورس البرنامج", "عرض ونسخ ملفات الكود", Icons.Rounded.Code, NcColors.SoftViolet, Modifier.weight(1f)) {
                                    activeTool = "source"
                                }
                            }
                        }
                        if (com.personal.netcontrol.BuildConfig.DEBUG) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                ToolCard("عيّنة تشخيص منقّحة", "بدون أسرار أو MAC (DEBUG)", Icons.Rounded.BugReport, NcColors.CyanGlow, Modifier.weight(1f)) {
                                    activeTool = "fixture"
                                }
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val nc = LocalNcColors.current
    GlassCard(modifier = modifier, cornerRadius = 20.dp, contentPadding = 16.dp, onClick = onClick) {
        IconBadge(icon, tint, size = 44.dp, cornerRadius = 14.dp)
        Spacer(Modifier.height(12.dp))
        Text(title, color = nc.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Spacer(Modifier.height(2.dp))
        Text(subtitle, color = nc.textSecondary, fontSize = 11.sp)
    }
}

@Composable
private fun SpeedTestToolView(
    state: AppUiState,
    onStart: () -> Unit,
    onBack: () -> Unit
) {
    val nc = LocalNcColors.current
    val context = LocalContext.current
    val st = state.speedTest
    val fastUrl = "https://fast.com/ar/"

    val liveMbps = when {
        st.isRunning && st.progress >= 0.70f && st.uploadMbps > 0 -> st.uploadMbps
        st.downloadMbps > 0 -> st.downloadMbps
        else -> 0.0
    }
    val gaugeFraction = (liveMbps / 100.0).toFloat().coerceIn(0f, 1f)
    val animatedSweep by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (st.isRunning && st.progress > 0f) maxOf(gaugeFraction, 0.08f) else gaugeFraction,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 350),
        label = "speedSweep"
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenTopBar(
                title = "اختبار السرعة",
                onBack = onBack,
                actions = {
                    RoundIconButton(
                        icon = Icons.Rounded.OpenInBrowser,
                        tint = NcColors.SoftViolet,
                        onClick = {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fastUrl))) }
                        }
                    )
                }
            )
        }

        // Animated Fast.com Speedometer Card
        item {
            GlassCard(cornerRadius = 26.dp, contentPadding = 22.dp) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StatusPill("Fast.com • Netflix OCA", NcColors.CyanGlow)

                    Box(
                        modifier = Modifier.size(210.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize().padding(10.dp)) {
                            val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
                                width = 16.dp.toPx(),
                                cap = androidx.compose.ui.graphics.StrokeCap.Round
                            )
                            drawArc(
                                color = Color.White.copy(alpha = 0.09f),
                                startAngle = 140f,
                                sweepAngle = 260f,
                                useCenter = false,
                                style = stroke
                            )
                            drawArc(
                                brush = Brush.sweepGradient(
                                    listOf(NcColors.CyanGlow, NcColors.ElectricBlue, NcColors.RoyalViolet, NcColors.CyanGlow)
                                ),
                                startAngle = 140f,
                                sweepAngle = 260f * animatedSweep,
                                useCenter = false,
                                style = stroke
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
                                Text(
                                    text = "%.1f".format(liveMbps),
                                    color = nc.textPrimary,
                                    fontSize = 44.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = "Mbps",
                                color = NcColors.CyanGlow,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (st.isRunning && st.progress >= 0.70f) "رفع (Upload)" else "تحميل (Download)",
                                color = nc.textSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }

                    Text(
                        text = st.stage,
                        color = nc.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )

                    if (st.isRunning) {
                        LinearProgressIndicator(
                            progress = { st.progress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(50)),
                            color = NcColors.ElectricBlue,
                            trackColor = Color.White.copy(alpha = 0.1f)
                        )
                    }

                    if (st.serverInfo.isNotBlank()) {
                        CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
                            Text(
                                text = st.serverInfo,
                                color = nc.textSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                }
            }
        }

        // Result Cards (Download / Upload / Ping)
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SpeedStatCard("التحميل", "%.1f".format(st.downloadMbps), "Mbps", Icons.Rounded.ArrowDownward, NcColors.CyanGlow, Modifier.weight(1f))
                SpeedStatCard("الرفع", "%.1f".format(st.uploadMbps), "Mbps", Icons.Rounded.ArrowUpward, NcColors.SoftViolet, Modifier.weight(1f))
                SpeedStatCard("البنج", if (st.pingMs > 0) "%.0f".format(st.pingMs) else "-", "ms", Icons.Rounded.NetworkPing, NcColors.WarningAmber, Modifier.weight(1f))
            }
        }

        // Error card if Fast.com unreachable
        st.error?.let { err ->
            item {
                GlassCard(cornerRadius = 18.dp, contentPadding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        IconBadge(Icons.Rounded.ErrorOutline, NcColors.DangerRose, size = 36.dp, cornerRadius = 11.dp)
                        Text(err, color = NcColors.DangerRose, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        // Primary Start button + Browser fallback
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GradientButton(
                    text = when {
                        st.isRunning -> "جاري القياس عبر Fast.com..."
                        st.downloadMbps > 0 -> "إعادة القياس عبر Fast.com"
                        else -> "ابدأ القياس عبر Fast.com"
                    },
                    onClick = onStart,
                    loading = st.isRunning,
                    enabled = !st.isRunning,
                    icon = Icons.Rounded.Speed
                )
                OutlinedButton(
                    onClick = {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fastUrl))) }
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("فتح موقع Fast.com في المتصفح", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun SpeedStatCard(
    label: String,
    value: String,
    unit: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier
) {
    val nc = LocalNcColors.current
    GlassCard(modifier = modifier, cornerRadius = 18.dp, contentPadding = 12.dp) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconBadge(icon, tint, size = 34.dp, cornerRadius = 10.dp)
            Text(label, color = nc.textSecondary, fontSize = 11.sp)
            CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
                Text(value, color = nc.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
            Text(unit, color = tint, fontSize = 10.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun PingToolView(state: AppUiState, onRunPing: (String) -> Unit, onBack: () -> Unit) {
    val nc = LocalNcColors.current
    var host by remember { mutableStateOf("1.1.1.1") }
    val res = state.pingResult

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ScreenTopBar("اختبار Ping", onBack = onBack) }
        item {
            GlassCard(cornerRadius = 20.dp, contentPadding = 16.dp) {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("العنوان أو السيرفر (مثال 8.8.8.8)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("1.1.1.1", "8.8.8.8", "google.com").forEach { quick ->
                        AssistChip(onClick = { host = quick }, label = { Text(quick, fontSize = 11.sp) })
                    }
                }
                Spacer(Modifier.height(12.dp))
                GradientButton(
                    text = "ابدأ اختبار Ping",
                    icon = Icons.Rounded.NetworkPing,
                    loading = state.isPinging,
                    onClick = { onRunPing(host) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        if (res != null) {
            item {
                GlassCard(cornerRadius = 20.dp, contentPadding = 16.dp) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("المتوسط: ${"%.1f".format(res.avgMs)} ms", color = NcColors.CyanGlow, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        StatusPill("فقدان: ${res.packetLossPercent}%", if (res.packetLossPercent == 0) NcColors.SuccessGreen else NcColors.DangerRose)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("أقل: ${"%.1f".format(res.minMs)} ms • أعلى: ${"%.1f".format(res.maxMs)} ms", color = nc.textSecondary, fontSize = 12.sp)
                    Spacer(Modifier.height(10.dp))
                    res.samples.forEachIndexed { idx, s ->
                        Text("#${idx + 1}: $s", color = nc.textPrimary, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun DnsBenchToolView(state: AppUiState, onRun: () -> Unit, onBack: () -> Unit) {
    val nc = LocalNcColors.current
    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ScreenTopBar("اختبار DNS", onBack = onBack) }
        item {
            GradientButton(
                text = "فحص ومقارنة أسرع خادم DNS",
                icon = Icons.Rounded.Dns,
                loading = state.isBenchmarkingDns,
                onClick = onRun,
                modifier = Modifier.fillMaxWidth()
            )
        }
        items(state.dnsBenchmarks) { item ->
            val ok = item.latencyMs != null
            GlassCard(cornerRadius = 18.dp, contentPadding = 14.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.Dns, if (ok) NcColors.CyanGlow else NcColors.DangerRose, size = 38.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.name, color = nc.textPrimary, fontWeight = FontWeight.Bold)
                        Text(item.server, color = nc.textSecondary, fontSize = 12.sp)
                    }
                    StatusPill(
                        text = if (ok) "${item.latencyMs} ms" else "غير متاح",
                        color = if (ok) NcColors.SuccessGreen else NcColors.DangerRose
                    )
                }
            }
        }
    }
}

@Composable
private fun WifiSignalToolView(state: AppUiState, onRefresh: () -> Unit, onBack: () -> Unit) {
    val nc = LocalNcColors.current
    val sig = state.wifiSignal
    LaunchedEffect(Unit) { onRefresh() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenTopBar(
                "إشارة الواي فاي",
                onBack = onBack,
                actions = { RoundIconButton(Icons.Rounded.Refresh, onRefresh) }
            )
        }
        if (sig != null) {
            item {
                GlassCard(cornerRadius = 24.dp, contentPadding = 22.dp) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(sig.ssid, color = nc.textPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text("${sig.rssiDbm} dBm", color = NcColors.SoftViolet, fontSize = 40.sp, fontWeight = FontWeight.Bold)
                        StatusPill("${sig.qualityLabel} (${sig.qualityPercent}%)", NcColors.SuccessGreen)
                        LinearProgressIndicator(
                            progress = { sig.qualityPercent / 100f },
                            modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)),
                            color = NcColors.RoyalViolet,
                            trackColor = nc.cardElevatedColor
                        )
                    }
                }
            }
            item {
                GlassCard(cornerRadius = 20.dp, contentPadding = 16.dp) {
                    SignalRow("سرعة الربط (Link Speed)", "${sig.linkSpeedMbps} Mbps")
                    SignalRow("التردد", "${sig.frequencyMhz} MHz")
                    SignalRow("عنوان هاتفك", sig.localIp)
                    SignalRow("بوابة الراوتر", sig.gatewayIp)
                }
            }
        }
    }
}

@Composable
private fun SignalRow(label: String, value: String) {
    val nc = LocalNcColors.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = nc.textSecondary, fontSize = 13.sp)
        Text(value, color = nc.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}

@Composable
private fun LanScanToolView(state: AppUiState, onScan: () -> Unit, onBack: () -> Unit) {
    val nc = LocalNcColors.current
    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ScreenTopBar("فاحص الشبكة المحلية", onBack = onBack) }
        item {
            GradientButton(
                text = if (state.isScanningLan) "جاري فحص الشبكة..." else "بدء فحص الأجهزة المتصلة",
                icon = Icons.Rounded.Radar,
                loading = state.isScanningLan,
                onClick = onScan,
                modifier = Modifier.fillMaxWidth()
            )
        }
        items(state.lanHosts) { h ->
            GlassCard(cornerRadius = 18.dp, contentPadding = 14.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(
                        icon = when {
                            h.isRouter -> Icons.Rounded.Router
                            h.isThisPhone -> Icons.Rounded.Smartphone
                            else -> Icons.Rounded.Devices
                        },
                        tint = when {
                            h.isRouter -> NcColors.SoftViolet
                            h.isThisPhone -> NcColors.CyanGlow
                            else -> NcColors.SkyBlue
                        },
                        size = 40.dp
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = h.ip,
                            color = nc.textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp
                        )
                        Text(
                            text = h.hostName,
                            color = when {
                                h.isRouter -> NcColors.SoftViolet
                                h.isThisPhone -> NcColors.CyanGlow
                                else -> nc.textSecondary
                            },
                            fontSize = 12.5.sp,
                            fontWeight = if (h.isRouter || h.isThisPhone) FontWeight.SemiBold else FontWeight.Normal
                        )
                        val meta = listOfNotNull(
                            h.connectionType.takeIf { it.isNotBlank() },
                            h.macAddress.takeIf { it.isNotBlank() }
                        ).joinToString(" • ")
                        if (meta.isNotBlank()) {
                            Text(
                                text = meta,
                                color = nc.textSecondary.copy(alpha = 0.72f),
                                fontSize = 10.5.sp
                            )
                        }
                    }
                    StatusPill("${h.latencyMs} ms", NcColors.SuccessGreen)
                }
            }
        }
    }
}

@Composable
private fun SourceCodeToolView(onBack: () -> Unit) {
    val nc = LocalNcColors.current
    val context = LocalContext.current
    val files = remember {
        runCatching { context.assets.list("src")?.sorted().orEmpty() }.getOrDefault(emptyList())
    }
    var selectedFile by remember(files) { mutableStateOf(files.firstOrNull().orEmpty()) }
    var searchQuery by remember { mutableStateOf("") }
    var copiedFeedback by remember { mutableStateOf(false) }
    var fileContent by remember { mutableStateOf("") }
    var isLoadingFile by remember { mutableStateOf(false) }

    LaunchedEffect(selectedFile) {
        if (selectedFile.isBlank()) {
            fileContent = ""
            isLoadingFile = false
            return@LaunchedEffect
        }
        isLoadingFile = true
        fileContent = withContext(Dispatchers.IO) {
            runCatching {
                context.assets.open("src/$selectedFile").bufferedReader().use { it.readText() }
            }.getOrDefault("")
        }
        isLoadingFile = false
    }

    LaunchedEffect(copiedFeedback) {
        if (copiedFeedback) {
            kotlinx.coroutines.delay(1_600)
            copiedFeedback = false
        }
    }

    // No silent truncation — render every line or every search match
    val filteredLines = remember(fileContent, searchQuery) {
        val all = fileContent.lines()
        if (searchQuery.isBlank()) {
            all
        } else {
            all.mapIndexedNotNull { idx, line ->
                if (line.contains(searchQuery, ignoreCase = true)) "${idx + 1}: $line" else null
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenTopBar(
                title = "كود وسورس البرنامج",
                onBack = onBack,
                actions = {
                    RoundIconButton(
                        icon = if (copiedFeedback) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        tint = if (copiedFeedback) NcColors.SuccessGreen else NcColors.CyanGlow,
                        onClick = {
                            if (fileContent.isNotBlank()) {
                                val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                cm.setPrimaryClip(android.content.ClipData.newPlainText(selectedFile, fileContent))
                                copiedFeedback = true
                            }
                        }
                    )
                }
            )
        }

        item {
            GlassCard(cornerRadius = 20.dp, contentPadding = 14.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("ملفات المصدر (${files.size} ملف Kotlin)", color = nc.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("خالي تماماً من أي بيانات سرية أو كلمات مرور", color = NcColors.SuccessGreen, fontSize = 11.sp)
                    }
                    StatusPill(selectedFile.ifBlank { "-" }, NcColors.SoftViolet)
                }
                Spacer(Modifier.height(10.dp))
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(files) { fname ->
                        val active = fname == selectedFile
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    selectedFile = fname
                                    copiedFeedback = false
                                },
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) NcColors.ElectricBlue.copy(alpha = 0.28f) else nc.cardElevatedColor,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (active) NcColors.ElectricBlue else nc.cardBorderColor
                            )
                        ) {
                            Text(
                                text = fname,
                                color = if (active) Color.White else nc.textSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("بحث داخل الملف") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item {
            GlassCard(cornerRadius = 18.dp, contentPadding = 12.dp) {
                CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "// $selectedFile (${fileContent.lines().size} lines, ${fileContent.length / 1024} KB)",
                            color = NcColors.CyanGlow,
                            fontSize = 11.sp,
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                        )
                        val shownNote = when {
                            isLoadingFile -> "جارٍ تحميل الملف..."
                            searchQuery.isNotBlank() -> "نتائج البحث: ${filteredLines.size} سطر من ${fileContent.lines().size}"
                            else -> "يتم عرض الملف كاملاً (${filteredLines.size} سطر)"
                        }
                        Text(
                            text = shownNote,
                            color = nc.textSecondary,
                            fontSize = 10.5.sp
                        )
                        if (isLoadingFile) {
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }

        if (!isLoadingFile && filteredLines.isNotEmpty()) {
            items(filteredLines.size) { index ->
                CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
                    Text(
                        text = filteredLines[index],
                        color = nc.textPrimary,
                        fontSize = 10.5.sp,
                        lineHeight = 15.sp,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun SanitizedFixtureToolView(
    state: AppUiState,
    onBack: () -> Unit
) {
    val nc = LocalNcColors.current
    val context = LocalContext.current
    var includeSanitizedLogs by remember { mutableStateOf(false) }
    var reviewedConfirmed by remember { mutableStateOf(false) }
    var copiedFeedback by remember { mutableStateOf(false) }

    val fixtureJson = remember(
        state.overview,
        state.dslInfo,
        state.wifi24,
        state.wifi5,
        state.devices,
        state.diagnosticLogs,
        includeSanitizedLogs
    ) {
        val ov = state.overview
        val dsl = state.dslInfo
        val sections = linkedMapOf<String, Any?>(
            "overview" to org.json.JSONObject().apply {
                put("modelName", ov?.modelName.orEmpty())
                put("firmwareVersion", ov?.firmwareVersion.orEmpty())
                put("connectionQuality", ov?.connectionQuality.orEmpty())
                put("connectedCount", ov?.connectedCount ?: 0)
            },
            "dsl" to org.json.JSONObject().apply {
                put("status", dsl.status)
                put("modulation", dsl.modulation)
                put("downRateMbps", dsl.downRateMbps)
                put("upRateMbps", dsl.upRateMbps)
                put("snrDownDb", dsl.snrDownDb)
                put("snrUpDb", dsl.snrUpDb)
                put("attnDownDb", dsl.attnDownDb)
                put("attnUpDb", dsl.attnUpDb)
                put("channelType", dsl.channelType)
                put("rateUnitNote", dsl.rateUnitNote)
            },
            "wifiSchema" to org.json.JSONArray().apply {
                listOf(state.wifi24, state.wifi5).forEach { w ->
                    put(org.json.JSONObject().apply {
                        put("band", w.band)
                        put("enabled", w.enabled)
                        put("channel", w.channel)
                        put("standard", w.standard)
                        put("maxClients", w.maxClients)
                        put("possibleChannelsCount", w.possibleChannels.size)
                    })
                }
            },
            "devices" to org.json.JSONArray().apply {
                state.devices.forEach { d ->
                    put(org.json.JSONObject().apply {
                        put("hostName", d.hostName)
                        put("macAddress", d.macAddress)
                        put("ipAddress", d.ipAddress)
                        put("connectionType", d.connectionType.name)
                        put("isGuestWifi", d.isGuestWifi)
                        put("signalDbm", d.signalDbm)
                        put("signalBars", d.signalBars)
                        put("snrDb", d.snrDb)
                        put("phyRateMbps", d.phyRateMbps)
                    })
                }
            }
        )
        com.personal.netcontrol.data.storage.FixtureSanitizer.buildFixtureBundle(
            modelName = ov?.modelName.orEmpty(),
            firmwareVersion = ov?.firmwareVersion.orEmpty(),
            sections = sections,
            rawLogs = state.diagnosticLogs,
            includeSanitizedLogs = includeSanitizedLogs
        )
    }

    LaunchedEffect(copiedFeedback) {
        if (copiedFeedback) {
            kotlinx.coroutines.delay(1_600)
            copiedFeedback = false
        }
    }

    val previewLines = remember(fixtureJson) { fixtureJson.lines() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenTopBar(
                title = "عيّنة تشخيص منقّحة",
                onBack = onBack
            )
        }

        item {
            GlassCard(cornerRadius = 20.dp, contentPadding = 14.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "معاينة إلزامية قبل النسخ أو المشاركة",
                        color = nc.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Text(
                        "تُحذف كلمات المرور وSSID وBSSID وDNS وPPPoE وTR-069/ACS والأرقام التسلسلية وأي IP عام. تُستبدل عناوين MAC بتسلسل وهمي (AA:BB:CC:00:00:xx) داخل الذاكرة فقط بدون أي Hashing أو رفع تلقائي.",
                        color = nc.textSecondary,
                        fontSize = 11.5.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("تضمين أسطر السجل النظيفة فقط", color = nc.textPrimary, fontSize = 12.sp)
                        Switch(
                            checked = includeSanitizedLogs,
                            onCheckedChange = {
                                includeSanitizedLogs = it
                                reviewedConfirmed = false
                            }
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { reviewedConfirmed = !reviewedConfirmed },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = reviewedConfirmed,
                            onCheckedChange = { reviewedConfirmed = it }
                        )
                        Text(
                            "راجعت المعاينة وأؤكد خلوّها من أي بيانات شخصية",
                            color = nc.textPrimary,
                            fontSize = 11.5.sp
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                cm.setPrimaryClip(android.content.ClipData.newPlainText("NetControl-fixture.json", fixtureJson))
                                copiedFeedback = true
                            },
                            enabled = reviewedConfirmed,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = NcColors.ElectricBlue)
                        ) {
                            Icon(if (copiedFeedback) Icons.Rounded.Check else Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (copiedFeedback) "تم النسخ" else "نسخ JSON", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "NetControl sanitized fixture")
                                    putExtra(Intent.EXTRA_TEXT, fixtureJson)
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "مشاركة العيّنة المنقّحة"))
                            },
                            enabled = reviewedConfirmed,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("مشاركة", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        items(previewLines.size) { idx ->
            CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
                Text(
                    text = previewLines[idx],
                    color = nc.textPrimary,
                    fontSize = 10.5.sp,
                    lineHeight = 15.sp,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
