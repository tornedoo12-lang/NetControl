package com.personal.netcontrol.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.Job
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.personal.netcontrol.data.model.DriverResult
import com.personal.netcontrol.data.model.ChannelScanReport
import com.personal.netcontrol.data.model.WifiBandConfig
import com.personal.netcontrol.tools.NetworkTools
import com.personal.netcontrol.tools.QrCodeGenerator
import com.personal.netcontrol.ui.components.*
import com.personal.netcontrol.ui.theme.LocalNcColors
import com.personal.netcontrol.ui.theme.NcColors
import com.personal.netcontrol.viewmodel.AppUiState
import kotlinx.coroutines.launch

@Composable
fun WifiScreen(
    state: AppUiState,
    onRefresh: () -> Unit,
    onSave: (WifiBandConfig) -> Unit,
    onBack: (() -> Unit)? = null,
    onScanFromRouter: (suspend (String) -> DriverResult<ChannelScanReport>)? = null,
    onOpenRouterWeb: (() -> Unit)? = null
) {
    val nc = LocalNcColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val modelType = state.activeRouter?.modelType
    if (modelType != null && !modelType.supportsWifi) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ScreenTopBar(title = "إعدادات الواي فاي", onBack = onBack)
            GlassCard(cornerRadius = 20.dp, contentPadding = 18.dp) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconBadge(Icons.Rounded.WifiOff, NcColors.WarningAmber, size = 44.dp)
                    Column {
                        Text("لا يدعم الواي فاي", color = nc.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text(
                            "الموديل ${modelType.label} يعمل كطرفية سلكية فقط (Ethernet) ولا يحتوي على راديو Wi-Fi.",
                            color = nc.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
        return
    }
    var bandIndex by remember { mutableIntStateOf(0) }
    val activeBand = if (bandIndex == 0) state.wifi24 else state.wifi5
    val is5GHz = bandIndex == 1

    val availableChannels = remember(activeBand.possibleChannels, is5GHz) {
        val defaults = if (is5GHz) listOf(36, 40, 44, 48, 149, 153, 157, 161) else (1..13).toList()
        activeBand.possibleChannels.ifEmpty { defaults }.distinct().sorted()
    }

    fun normalizeChannelChoice(raw: String): String {
        val c = raw.trim()
        return if (c.isBlank() || c.startsWith("Auto", ignoreCase = true)) {
            "Auto"
        } else {
            Regex("\\d+").find(c)?.value ?: "Auto"
        }
    }

    var isEditing by remember(bandIndex) { mutableStateOf(false) }
    var showPass by remember { mutableStateOf(false) }
    var showQr by remember { mutableStateOf(false) }

    var ssid by remember(activeBand) { mutableStateOf(activeBand.ssid) }
    var password by remember(activeBand) { mutableStateOf(activeBand.password) }
    var maxClients by remember(activeBand) { mutableStateOf(activeBand.maxClients.toString()) }
    var isHidden by remember(activeBand) { mutableStateOf(activeBand.isHidden) }
    var wps by remember(activeBand) { mutableStateOf(activeBand.wpsEnabled) }
    var bandEnabled by remember(activeBand) { mutableStateOf(activeBand.enabled) }
    var selectedChannel by remember(activeBand) { mutableStateOf(normalizeChannelChoice(activeBand.channel)) }
    var selectedBandwidth by remember(activeBand) { mutableStateOf(activeBand.bandwidth) }
    var selectedSecurityMode by remember(activeBand) { mutableStateOf(activeBand.securityMode) }

    var isScanningChannels by remember(bandIndex) { mutableStateOf(false) }
    var scanReport by remember(bandIndex) { mutableStateOf<ChannelScanReport?>(null) }
    var channelNote by remember(bandIndex) { mutableStateOf<String?>(null) }
    var scanJob by remember { mutableStateOf<Job?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            scanJob?.cancel()
            isScanningChannels = false
        }
    }

    LaunchedEffect(state.feedbackMessage, state.errorMessage) {
        val err = state.errorMessage
        val ok = state.feedbackMessage
        if (!err.isNullOrBlank() && channelNote?.startsWith("جارٍ") == true) {
            channelNote = err
        } else if (!ok.isNullOrBlank() && channelNote?.startsWith("جارٍ") == true) {
            channelNote = "✓ $ok"
        }
    }

    fun runMobileChannelScan(fallbackNote: String = "") {
        isScanningChannels = true
        scanJob = scope.launch {
            val report = NetworkTools.scanBestWifiChannel(
                context = context,
                is5GHz = is5GHz,
                allowedChannels = availableChannels,
                ownSsid = activeBand.ssid,
                fallbackNote = fallbackNote
            )
            scanReport = report
            isScanningChannels = false
            if (report.errorMessage != null) {
                channelNote = "فحص الهاتف (يحتاج GPS/الموقع): ${report.errorMessage}"
            } else {
                selectedChannel = report.bestChannel.toString()
                val wideHint = if (report.wideBandNeighborsCount > 0) " • ${report.wideBandNeighborsCount} شبكة عريضة" else ""
                channelNote = "✓ أفضل قناة (${report.sourceLabel}): ${report.bestChannel} (تم فحص ${report.totalNetworksScanned} شبكة$wideHint)"
            }
        }
    }

    var pendingFallbackNote by remember { mutableStateOf("") }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            runMobileChannelScan(pendingFallbackNote)
        } else {
            isScanningChannels = false
            channelNote = "فحص الهاتف يحتاج صلاحية الموقع/GPS لقراءة الشبكات القريبة (فحص الراوتر لا يحتاج موقع)."
        }
    }

    fun startMobileScanWithPermission(fallbackNote: String) {
        pendingFallbackNote = fallbackNote
        val hasFine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (hasFine) {
            runMobileChannelScan(fallbackNote)
        } else {
            isScanningChannels = false
            locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    val isRemoteMode = state.activeRouter?.isUsingRemote() == true
    var showChannelStatusShortcut by remember(bandIndex) { mutableStateOf(false) }

    fun triggerBestChannelScan() {
        if (isScanningChannels) return
        channelNote = null
        showChannelStatusShortcut = false
        val routerScanner = onScanFromRouter
        if (routerScanner == null) {
            if (isRemoteMode) {
                channelNote = "أنت متصل عن بُعد — لا يمكن الاعتماد على فحص واي فاي الموبايل. افتح Channel Status داخل الراوتر."
                showChannelStatusShortcut = true
            } else {
                startMobileScanWithPermission("")
            }
            return
        }
        isScanningChannels = true
        channelNote = "جارٍ فحص القنوات من داخل الراوتر (بدون حاجة للموقع/GPS — بحد أقصى 45 ثانية)..."
        val startedAt = System.currentTimeMillis()
        scanJob = scope.launch {
            when (val r = routerScanner(activeBand.band)) {
                is DriverResult.Success -> {
                    val secs = ((System.currentTimeMillis() - startedAt) / 1000.0)
                    scanReport = r.data
                    isScanningChannels = false
                    selectedChannel = r.data.bestChannel.toString()
                    val wideHint = if (r.data.wideBandNeighborsCount > 0) " • ${r.data.wideBandNeighborsCount} شبكة عريضة" else ""
                    channelNote = "✓ أفضل قناة من الراوتر: ${r.data.bestChannel} (تم فحص ${r.data.totalNetworksScanned} شبكة$wideHint) في ${"%.1f".format(secs)} ثانية"
                }
                is DriverResult.Error -> {
                    if (isRemoteMode) {
                        isScanningChannels = false
                        scanReport = null
                        showChannelStatusShortcut = true
                        channelNote = "أنت متصل عن بُعد — لم تتطابق واجهة القراءة المباشرة في الراوتر بعد، ولن نستخدم فحص الموبايل لأنه بعيد عن الراوتر. افتح Channel Status مباشرة أو أرسل سجل التشخيص."
                    } else {
                        showChannelStatusShortcut = true
                        startMobileScanWithPermission(r.message)
                    }
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 132.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenTopBar(
                title = "إعدادات الواي فاي",
                onBack = onBack,
                actions = {
                    RoundIconButton(icon = Icons.Rounded.QrCode2, tint = NcColors.SoftViolet, onClick = { showQr = true })
                    RoundIconButton(icon = Icons.Rounded.Refresh, onClick = onRefresh)
                }
            )
        }

        item {
            val supports5G = state.activeRouter?.modelType?.supports5GHz != false
            LaunchedEffect(supports5G) {
                if (!supports5G && bandIndex != 0) bandIndex = 0
            }
            if (supports5G) {
                PillSegmentedControl(
                    options = listOf("2.4 جيجاهرتز", "5 جيجاهرتز"),
                    selectedIndex = bandIndex,
                    onSelect = { bandIndex = it }
                )
            } else {
                StatusPill(
                    text = "هذا الموديل يدعم تردد 2.4 جيجاهرتز فقط (${state.activeRouter?.modelType?.brand ?: ""})",
                    color = NcColors.ElectricBlue
                )
            }
        }

        item {
            GlassCard(cornerRadius = 24.dp, contentPadding = 18.dp) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        IconBadge(
                            icon = if (bandIndex == 0) Icons.Rounded.Wifi else Icons.Rounded.WifiTethering,
                            tint = if (bandIndex == 0) NcColors.ElectricBlue else NcColors.RoyalViolet
                        )
                        Column {
                            Text(
                                text = if (bandIndex == 0) "شبكة 2.4 جيجاهرتز" else "شبكة 5 جيجاهرتز",
                                color = nc.textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            Text(
                                text = "القناة: ${activeBand.channel} • ${activeBand.standard}",
                                color = nc.textSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                    StatusPill(
                        text = if (activeBand.enabled) "مفعّلة" else "مغلقة",
                        color = if (activeBand.enabled) NcColors.SuccessGreen else NcColors.DangerRose
                    )
                }

                Spacer(Modifier.height(16.dp))

                if (!isEditing) {
                    // View Mode
                    InfoCopyRow(
                        label = "اسم الشبكة (SSID)",
                        value = activeBand.ssid.ifBlank { "-" },
                        onCopy = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("SSID", activeBand.ssid))
                        }
                    )
                    Spacer(Modifier.height(10.dp))
                    InfoCopyRow(
                        label = "كلمة مرور الواي فاي",
                        value = if (showPass) activeBand.password else "•".repeat(activeBand.password.length.coerceAtLeast(8)),
                        trailingIcon = if (showPass) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        onTrailing = { showPass = !showPass },
                        onCopy = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("WiFi Password", activeBand.password))
                        }
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        StatusChip("أقصى أجهزة: ${activeBand.maxClients}", NcColors.SkyBlue)
                        StatusChip(if (activeBand.isHidden) "مخفية" else "ظاهرة", if (activeBand.isHidden) NcColors.WarningAmber else NcColors.SuccessGreen)
                        StatusChip(if (activeBand.wpsEnabled) "WPS مفعّل" else "WPS مغلق", nc.textSecondary)
                        if (activeBand.bandwidth.isNotBlank()) {
                            StatusChip("العرض: ${activeBand.bandwidth}", NcColors.CyanGlow)
                        }
                        if (activeBand.securityMode.isNotBlank()) {
                            StatusChip(activeBand.securityMode, NcColors.SoftViolet)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GradientButton(
                            text = "تعديل",
                            icon = Icons.Rounded.Edit,
                            onClick = { isEditing = true },
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = { showQr = true },
                            modifier = Modifier.height(52.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Rounded.QrCode2, null, tint = NcColors.SoftViolet)
                            Spacer(Modifier.width(6.dp))
                            Text("QR", color = nc.textPrimary, fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    // Edit Mode
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = ssid,
                            onValueChange = { ssid = it },
                            label = { Text("اسم الشبكة (SSID)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("كلمة المرور (8 أحرف على الأقل)") },
                            singleLine = true,
                            visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showPass = !showPass }) {
                                    Icon(if (showPass) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = maxClients,
                            onValueChange = { maxClients = it.filter { ch -> ch.isDigit() } },
                            label = { Text("أقصى عدد أجهزة (1 - 32)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "القناة (Channel)",
                            color = nc.textSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = selectedChannel == "Auto",
                                onClick = { selectedChannel = "Auto" },
                                label = { Text("تلقائي", fontSize = 11.5.sp) }
                            )
                            availableChannels.forEach { ch ->
                                val isBest = scanReport?.bestChannel == ch
                                FilterChip(
                                    selected = selectedChannel == ch.toString(),
                                    onClick = { selectedChannel = ch.toString() },
                                    label = {
                                        Text(
                                            text = if (isBest) "★ $ch" else "$ch",
                                            fontSize = 11.5.sp,
                                            color = if (isBest && selectedChannel != ch.toString()) NcColors.SuccessGreen else Color.Unspecified
                                        )
                                    }
                                )
                            }
                        }
                        if (activeBand.supportedBandwidths.isNotEmpty()) {
                            Text(
                                text = "عرض القناة (Bandwidth) — تجريبي",
                                color = NcColors.WarningAmber,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                activeBand.supportedBandwidths.forEach { bw ->
                                    FilterChip(
                                        selected = selectedBandwidth.equals(bw, ignoreCase = true),
                                        onClick = { selectedBandwidth = bw },
                                        label = { Text(bw, fontSize = 11.5.sp) }
                                    )
                                }
                            }
                        }
                        if (activeBand.supportedSecurityModes.isNotEmpty()) {
                            Text(
                                text = "وضع التشفير / الأمان (SecurityMode) — تجريبي، غير مُعلن في قدرات الراوتر",
                                color = NcColors.WarningAmber,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                activeBand.supportedSecurityModes.forEach { mode ->
                                    FilterChip(
                                        selected = selectedSecurityMode.equals(mode, ignoreCase = true),
                                        onClick = { selectedSecurityMode = mode },
                                        label = { Text(mode, fontSize = 11.5.sp) }
                                    )
                                }
                            }
                            Text(
                                text = "ملاحظة اختبار حي (VMG3625-T50B): أُرسل WPA3-SAE ورُفض على 5GHz بـ ZCFG_INVALID_PARAM_VALUE وبقي التشفير WPA2-Personal.",
                                color = nc.textSecondary.copy(alpha = 0.85f),
                                fontSize = 9.5.sp
                            )
                        }
                        val bwChangedUi = activeBand.supportedBandwidths.isNotEmpty() &&
                            !selectedBandwidth.trim().equals(activeBand.bandwidth.trim(), ignoreCase = true)
                        val secChangedUi = activeBand.supportedSecurityModes.isNotEmpty() &&
                            !selectedSecurityMode.trim().equals(activeBand.securityMode.trim(), ignoreCase = true)
                        val ssidChangedUi = ssid.trim() != activeBand.ssid.trim()
                        val passChangedUi = password != activeBand.password
                        val chChangedUi = selectedChannel != normalizeChannelChoice(activeBand.channel)
                        val combinedExperimentalError = (bwChangedUi && secChangedUi) ||
                            ((bwChangedUi || secChangedUi) && (ssidChangedUi || passChangedUi || chChangedUi))
                        if (activeBand.supportedBandwidths.isNotEmpty() || activeBand.supportedSecurityModes.isNotEmpty()) {
                            Text(
                                text = if (combinedExperimentalError) {
                                    "⚠ ممنوع دمج تعديل عرض القناة أو التشفير مع أي تغيير آخر (اسم الشبكة / كلمة المرور / القناة / أو بعضهما) — غيّر قيمة واحدة فقط."
                                } else {
                                    "تحذير: غيّر قيمة واحدة فقط في كل حفظ (يفضّل البقاء على 2.4GHz أثناء تجربة 5GHz). سيتم التحقق بإعادة قراءة الإعداد من الراوتر بعد الحفظ."
                                },
                                color = if (combinedExperimentalError) NcColors.DangerRose else NcColors.WarningAmber.copy(alpha = 0.9f),
                                fontSize = 10.sp,
                                fontWeight = if (combinedExperimentalError) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                        SwitchRow("إخفاء الشبكة", "لن تظهر عند البحث عن الشبكات", isHidden) { isHidden = it }
                        SwitchRow("WPS (اتصال سريع)", "يفضّل إيقافه لزيادة الأمان", wps) { wps = it }
                        if (bandIndex == 1) {
                            SwitchRow("تفعيل شبكة 5 جيجاهرتز", "سرعة أعلى ومدى أقصر", bandEnabled) { bandEnabled = it }
                        }

                        var pendingConfirmSave by remember { mutableStateOf<WifiBandConfig?>(null) }
                        if (pendingConfirmSave != null) {
                            val target = pendingConfirmSave!!
                            val changeSummary = if (bwChangedUi) {
                                "عرض القناة: ${activeBand.bandwidth} → ${target.bandwidth}"
                            } else {
                                "وضع التشفير: ${activeBand.securityMode} → ${target.securityMode}"
                            }
                            AlertDialog(
                                onDismissRequest = { pendingConfirmSave = null },
                                containerColor = nc.cardElevatedColor,
                                title = { Text("تأكيد تغيير تجريبي (${activeBand.band})", color = nc.textPrimary, fontWeight = FontWeight.Bold) },
                                text = {
                                    Text(
                                        text = "أنت على وشك تطبيق تغيير تجريبي واحد:\n$changeSummary\n\nيُنصح بالبقاء متصلاً على شبكة 2.4GHz أثناء تجربة 5GHz. سيتم إرسال الحقل المتغير فقط والتحقق من القيمة الجديدة بإعادة قراءة الراوتر.",
                                        color = nc.textSecondary,
                                        fontSize = 13.sp
                                    )
                                },
                                confirmButton = {
                                    TextButton(onClick = {
                                        val toSave = pendingConfirmSave!!
                                        pendingConfirmSave = null
                                        onSave(toSave)
                                        isEditing = false
                                    }) {
                                        Text("تأكيد وتطبيق", color = NcColors.WarningAmber, fontWeight = FontWeight.Bold)
                                    }
                                },
                                dismissButton = {
                                    TextButton(onClick = { pendingConfirmSave = null }) {
                                        Text("إلغاء", color = nc.textSecondary)
                                    }
                                }
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            GradientButton(
                                text = "حفظ",
                                icon = Icons.Rounded.Save,
                                loading = state.isBusy,
                                enabled = !combinedExperimentalError,
                                onClick = {
                                    val count = (maxClients.toIntOrNull() ?: 32).coerceIn(1, 32)
                                    val updated = activeBand.copy(
                                        ssid = ssid.trim(),
                                        password = password,
                                        maxClients = count,
                                        isHidden = isHidden,
                                        wpsEnabled = wps,
                                        enabled = bandEnabled,
                                        channel = selectedChannel,
                                        bandwidth = selectedBandwidth,
                                        securityMode = selectedSecurityMode
                                    )
                                    if (bwChangedUi || secChangedUi) {
                                        pendingConfirmSave = updated
                                    } else {
                                        onSave(updated)
                                        isEditing = false
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = { isEditing = false },
                                modifier = Modifier.height(52.dp),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Text("إلغاء", color = nc.textSecondary)
                            }
                        }
                    }
                }
            }
        }

        // Dedicated Channels & Best-Channel Optimizer Card
        item {
            GlassCard(cornerRadius = 22.dp, contentPadding = 16.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            IconBadge(Icons.Rounded.Radar, NcColors.CyanGlow, size = 40.dp)
                            Column {
                                Text(
                                    text = "القنوات وفحص أفضل قناة",
                                    color = nc.textPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                                Text(
                                    text = "الحالية على الراوتر: ${activeBand.channel}",
                                    color = nc.textSecondary,
                                    fontSize = 11.5.sp
                                )
                            }
                        }
                        StatusPill(
                            text = if (selectedChannel == "Auto") "تلقائي" else "قناة $selectedChannel",
                            color = NcColors.SkyBlue
                        )
                    }

                    // Selectable channel chips row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = selectedChannel == "Auto",
                            onClick = { selectedChannel = "Auto" },
                            label = { Text("تلقائي (Auto)", fontSize = 11.5.sp) }
                        )
                        availableChannels.forEach { ch ->
                            val isBest = scanReport?.bestChannel == ch
                            FilterChip(
                                selected = selectedChannel == ch.toString(),
                                onClick = { selectedChannel = ch.toString() },
                                label = {
                                    Text(
                                        text = if (isBest) "★ $ch" else "$ch",
                                        fontSize = 11.5.sp,
                                        fontWeight = if (isBest) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isBest && selectedChannel != ch.toString()) NcColors.SuccessGreen else Color.Unspecified
                                    )
                                }
                            )
                        }
                    }

                    // Scan & Apply action buttons
                    GradientButton(
                        text = if (isScanningChannels) "جارٍ فحص الشبكات القريبة..." else "فحص أفضل قناة واختيارها",
                        icon = Icons.Rounded.AutoFixHigh,
                        loading = isScanningChannels,
                        onClick = { triggerBestChannelScan() },
                        modifier = Modifier.fillMaxWidth()
                    )

                    val currentNormalized = normalizeChannelChoice(activeBand.channel)
                    val selectedChInt = selectedChannel.toIntOrNull()
                    val isSelectedDfs = bandIndex == 1 && selectedChInt != null && selectedChInt in 52..144
                    if (isSelectedDfs) {
                        Text(
                            text = "⚠ القناة $selectedChannel قناة رادار (DFS) — قد يتأخر اتصال بعض الأجهزة أو يُحجب فحص القنوات عليها. يُنصح بقناة غير DFS مثل 36 أو 40 أو 44 أو 48.",
                            color = NcColors.WarningAmber,
                            fontSize = 11.5.sp
                        )
                    }

                    val bestSuggested = scanReport?.bestChannel?.toString()?.takeIf { it != currentNormalized }
                    val targetToApply = if (selectedChannel != currentNormalized) selectedChannel else bestSuggested
                    val isAlreadyActive = targetToApply == null
                    val applyLabel = when {
                        isAlreadyActive -> if (currentNormalized == "Auto") {
                            "القناة التلقائية (Auto) مفعّلة حالياً"
                        } else {
                            "القناة $currentNormalized مفعّلة حالياً على الراوتر"
                        }
                        targetToApply == "Auto" -> "تطبيق القناة التلقائية (Auto) على الراوتر"
                        bestSuggested != null && targetToApply == bestSuggested && selectedChannel == currentNormalized ->
                            "تطبيق القناة المقترحة ($targetToApply) على الراوتر الآن"
                        else -> "تطبيق القناة $targetToApply على الراوتر الآن"
                    }

                    if (selectedChannel != currentNormalized || scanReport != null) {
                        val accentColor = if (isAlreadyActive) nc.textSecondary else NcColors.SuccessGreen
                        OutlinedButton(
                            onClick = {
                                val ch = targetToApply ?: return@OutlinedButton
                                selectedChannel = ch
                                channelNote = if (ch == "Auto") {
                                    "جارٍ تفعيل القناة التلقائية على الراوتر..."
                                } else {
                                    "جارٍ تطبيق القناة $ch على الراوتر..."
                                }
                                onSave(activeBand.copy(channel = ch))
                            },
                            enabled = !state.isBusy && !isAlreadyActive,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, accentColor.copy(alpha = if (isAlreadyActive) 0.35f else 0.65f))
                        ) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = accentColor, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = applyLabel,
                                color = accentColor,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp
                            )
                        }
                    }

                    channelNote?.let { msg ->
                        Text(
                            text = msg,
                            color = if (msg.startsWith("✓")) NcColors.SuccessGreen else NcColors.WarningAmber,
                            fontSize = 12.sp
                        )
                    }

                    if (showChannelStatusShortcut && onOpenRouterWeb != null) {
                        OutlinedButton(
                            onClick = onOpenRouterWeb,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, NcColors.CyanGlow.copy(alpha = 0.65f))
                        ) {
                            Icon(Icons.Rounded.OpenInBrowser, null, tint = NcColors.CyanGlow, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "فتح Channel Status داخل صفحة الراوتر",
                                color = NcColors.CyanGlow,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                        }
                    }

                    // Visual channel congestion chart after scan
                    scanReport?.takeIf { it.errorMessage == null && it.scores.isNotEmpty() }?.let { report ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.04f))
                                .border(1.dp, nc.cardBorderColor.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "جودة القنوات (الأعلى = أقل ازدحاماً)",
                                    color = nc.textSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                StatusPill(
                                    text = "المصدر: ${report.sourceLabel}",
                                    color = if (report.sourceLabel == "الراوتر") NcColors.SuccessGreen else NcColors.CyanGlow
                                )
                            }
                            if (report.sourceDetail.isNotBlank()) {
                                Text(
                                    text = report.sourceDetail,
                                    color = nc.textSecondary.copy(alpha = 0.85f),
                                    fontSize = 10.sp
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(104.dp)
                                    .horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                report.scores.forEach { cs ->
                                    val barColor = when {
                                        cs.isRecommended -> NcColors.SuccessGreen
                                        cs.score >= 70 -> NcColors.CyanGlow
                                        cs.score >= 45 -> NcColors.WarningAmber
                                        else -> NcColors.DangerRose
                                    }
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Bottom,
                                        modifier = Modifier
                                            .width(30.dp)
                                            .clickable { selectedChannel = cs.channel.toString() }
                                    ) {
                                        Text(
                                            text = "${cs.score}",
                                            color = if (cs.isRecommended) NcColors.SuccessGreen else nc.textSecondary,
                                            fontSize = 9.5.sp
                                        )
                                        Spacer(Modifier.height(3.dp))
                                        Box(
                                            modifier = Modifier
                                                .width(18.dp)
                                                .height((cs.score * 0.62f).coerceAtLeast(8f).dp)
                                                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                                .background(barColor)
                                        )
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            text = "${cs.channel}",
                                            color = if (selectedChannel == cs.channel.toString()) Color.White else nc.textSecondary,
                                            fontSize = 10.sp,
                                            fontWeight = if (cs.isRecommended || selectedChannel == cs.channel.toString()) FontWeight.Bold else FontWeight.Normal
                                        )
                                    }
                                }
                            }
                            if (report.wideBandNeighborsCount > 0) {
                                Text(
                                    text = "تم احتساب تداخل ${report.wideBandNeighborsCount} شبكة مجاورة بعرض قناة عريض (40/80/160MHz).",
                                    color = NcColors.CyanGlow.copy(alpha = 0.88f),
                                    fontSize = 10.sp
                                )
                            }
                            if (report.usedCachedResults) {
                                Text(
                                    text = "ملاحظة: أندرويد حدّ من الفحص اللحظي فتم التحليل باستخدام أحدث نتائج محفوظة على الهاتف.",
                                    color = NcColors.WarningAmber.copy(alpha = 0.9f),
                                    fontSize = 10.sp
                                )
                            }
                            Text(
                                text = if (is5GHz) {
                                    "توصية Zyxel الرسمية: 40/80MHz على القنوات 36، 40، 44، 48 (قنوات DFS 52–140 قد تمنع الفحص الداخلي للراوتر)."
                                } else {
                                    "توصية Zyxel الرسمية: 20MHz على القنوات غير المتداخلة 1 أو 6 أو 11."
                                },
                                color = nc.textSecondary.copy(alpha = 0.85f),
                                fontSize = 10.sp
                            )
                            if (is5GHz) {
                                Text(
                                    text = "تنبيه أمان (80MHz / WPA3): يُنصح بالاتصال بشبكة 2.4GHz أثناء تجربة تعديلات 5GHz. جرّب 80MHz وحدها ثم WPA3 وحدها. إذا انقطع الاتصال أثناء التطبيق فلن يعمل الرجوع التلقائي عبر جلسة مقطوعة — أعد الاتصال وتحقق من الحالة الحالية قبل أي إرسال جديد.",
                                    color = NcColors.WarningAmber,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        if (!state.overview?.guestSsid.isNullOrBlank()) {
            item {
                GlassCard(cornerRadius = 18.dp, contentPadding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        IconBadge(Icons.Rounded.PersonAddAlt1, NcColors.CyanGlow, size = 38.dp)
                        Column {
                            Text("شبكة الضيوف المكتشفة", color = nc.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(state.overview?.guestSsid.orEmpty(), color = nc.textSecondary, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }

    if (showQr) {
        val qrBitmap = remember(activeBand.ssid, activeBand.password, activeBand.isHidden) {
            QrCodeGenerator.generateWifiQr(activeBand.ssid.ifBlank { "WiFi" }, activeBand.password, activeBand.isHidden)
        }
        AlertDialog(
            onDismissRequest = { showQr = false },
            containerColor = nc.cardElevatedColor,
            title = { Text("مشاركة الواي فاي بـ QR", color = nc.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White)
                            .padding(12.dp)
                    ) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "WiFi QR Code",
                            modifier = Modifier.size(210.dp)
                        )
                    }
                    Text(activeBand.ssid, color = nc.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("امسح الكود بكاميرا أي هاتف للاتصال مباشرة", color = nc.textSecondary, fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = { showQr = false }) {
                    Text("تم", color = NcColors.SkyBlue, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun InfoCopyRow(
    label: String,
    value: String,
    onCopy: () -> Unit,
    trailingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onTrailing: (() -> Unit)? = null
) {
    val nc = LocalNcColors.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = nc.textSecondary, fontSize = 12.sp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(nc.cardElevatedColor)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(value, color = nc.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f))
            if (trailingIcon != null && onTrailing != null) {
                IconButton(onClick = onTrailing, modifier = Modifier.size(32.dp)) {
                    Icon(trailingIcon, null, tint = nc.textSecondary, modifier = Modifier.size(18.dp))
                }
            }
            IconButton(onClick = onCopy, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.ContentCopy, null, tint = NcColors.SkyBlue, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun StatusChip(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val nc = LocalNcColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(nc.cardElevatedColor)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = nc.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(subtitle, color = nc.textSecondary, fontSize = 11.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
