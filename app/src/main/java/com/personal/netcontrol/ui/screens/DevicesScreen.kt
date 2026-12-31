package com.personal.netcontrol.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.netcontrol.data.model.ConnectedDevice
import com.personal.netcontrol.data.model.DeviceConnectionType
import kotlinx.coroutines.launch
import com.personal.netcontrol.ui.components.*
import com.personal.netcontrol.ui.theme.LocalNcColors
import com.personal.netcontrol.ui.theme.NcColors
import com.personal.netcontrol.viewmodel.AppUiState

@Composable
fun DevicesScreen(
    state: AppUiState,
    onRefresh: () -> Unit,
    onBlock: (String) -> Unit,
    onUnblock: (String) -> Unit,
    onSaveAlias: (String, String) -> Unit,
    onToggleAlert: (String) -> Unit,
    onForgetDevice: (String) -> Unit = {},
    onTrustDevice: (ConnectedDevice) -> Unit = {},
    onBack: (() -> Unit)? = null
) {
    val nc = LocalNcColors.current
    val clipboard = LocalClipboardManager.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var tabIndex by remember { mutableIntStateOf(0) }
    var renameTarget by remember { mutableStateOf<ConnectedDevice?>(null) }
    var blockConfirm by remember { mutableStateOf<ConnectedDevice?>(null) }
    var detailsTarget by remember { mutableStateOf<ConnectedDevice?>(null) }
    var showAddMac by remember { mutableStateOf(false) }

    val onlineMacs = remember(state.devices) { state.devices.map { it.macAddress.lowercase() }.toSet() }
    val blockedSet = remember(state.blockedMacs) { state.blockedMacs.map { it.lowercase() }.toSet() }
    val offlineDevices = remember(state.deviceHistory, onlineMacs, blockedSet) {
        state.deviceHistory.filter {
            val mac = it.macAddress.lowercase()
            mac !in onlineMacs && mac !in blockedSet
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
                title = "الأجهزة المتصلة",
                onBack = onBack,
                actions = {
                    RoundIconButton(icon = Icons.Rounded.PersonAddDisabled, tint = NcColors.DangerRose, onClick = { showAddMac = true })
                    RoundIconButton(icon = Icons.Rounded.Refresh, onClick = onRefresh)
                }
            )
        }

        item {
            PillSegmentedControl(
                options = listOf(
                    "متصل (${state.devices.size})",
                    "سابقاً (${offlineDevices.size})",
                    "محظور (${state.blockedMacs.size})"
                ),
                selectedIndex = tabIndex,
                onSelect = { tabIndex = it }
            )
        }

        when (tabIndex) {
            0 -> {
                if (state.devices.isEmpty()) {
                    item {
                        GlassCard(cornerRadius = 22.dp, contentPadding = 28.dp) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Rounded.DevicesOther, null, tint = nc.textSecondary, modifier = Modifier.size(44.dp))
                                Text("لا توجد أجهزة ظاهرة حالياً", color = nc.textPrimary, fontWeight = FontWeight.Bold)
                                Text("اضغط تحديث لإعادة الفحص من الراوتر", color = nc.textSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                } else {
                    items(state.devices, key = { it.macAddress }) { device ->
                        val alias = state.deviceAliases[device.macAddress.lowercase()]
                        val isAlertOn = device.macAddress.lowercase() in state.alertMacs
                        DeviceCard(
                            device = device,
                            displayName = alias ?: device.hostName,
                            isAlertOn = isAlertOn,
                            isOffline = false,
                            onOpenDetails = { detailsTarget = device },
                            onRename = { renameTarget = device },
                            onToggleAlert = { onToggleAlert(device.macAddress) },
                            onBlock = { blockConfirm = device },
                            onForget = null,
                            onTrust = { onTrustDevice(device) }
                        )
                    }
                }
            }
            1 -> {
                if (offlineDevices.isEmpty()) {
                    item {
                        GlassCard(cornerRadius = 22.dp, contentPadding = 28.dp) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Rounded.History, null, tint = nc.textSecondary, modifier = Modifier.size(44.dp))
                                Text("لا توجد أجهزة غير متصلة مسجّلة", color = nc.textPrimary, fontWeight = FontWeight.Bold)
                                Text("يتم حفظ الأجهزة التي اتصلت فعلياً بالراوتر تلقائياً لتسهيل متابعتها أو حظرها لاحقاً.", color = nc.textSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                } else {
                    items(offlineDevices, key = { "off_${it.macAddress}" }) { device ->
                        val alias = state.deviceAliases[device.macAddress.lowercase()]
                        val isAlertOn = device.macAddress.lowercase() in state.alertMacs
                        DeviceCard(
                            device = device,
                            displayName = alias ?: device.hostName,
                            isAlertOn = isAlertOn,
                            isOffline = true,
                            onOpenDetails = { detailsTarget = device },
                            onRename = { renameTarget = device },
                            onToggleAlert = { onToggleAlert(device.macAddress) },
                            onBlock = { blockConfirm = device },
                            onForget = { onForgetDevice(device.macAddress) }
                        )
                    }
                }
            }
            else -> {
                if (state.blockedMacs.isEmpty()) {
                    item {
                        GlassCard(cornerRadius = 22.dp, contentPadding = 28.dp) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Rounded.Shield, null, tint = NcColors.SuccessGreen, modifier = Modifier.size(46.dp))
                                Text("لا توجد أجهزة محظورة", color = nc.textPrimary, fontWeight = FontWeight.Bold)
                                Text("يمكنك حظر أي جهاز من تبويب الأجهزة أو إضافة MAC يدوياً.", color = nc.textSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                } else {
                    items(state.blockedMacs, key = { it }) { mac ->
                        val alias = state.deviceAliases[mac.lowercase()]
                        GlassCard(cornerRadius = 20.dp, contentPadding = 14.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconBadge(Icons.Rounded.Block, NcColors.DangerRose, size = 42.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(alias ?: "جهاز محظور", color = nc.textPrimary, fontWeight = FontWeight.Bold)
                                    Text(mac.uppercase(), color = nc.textSecondary, fontSize = 12.sp)
                                }
                                TextButton(onClick = { onUnblock(mac) }) {
                                    Text("فك الحظر", color = NcColors.SuccessGreen, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (detailsTarget != null) {
        val d = detailsTarget!!
        val lowerMac = d.macAddress.lowercase()
        val alias = state.deviceAliases[lowerMac]
        val isOnline = lowerMac in onlineMacs
        val isBlocked = lowerMac in blockedSet
        val isAlertOn = lowerMac in state.alertMacs
        AlertDialog(
            onDismissRequest = { detailsTarget = null },
            containerColor = nc.cardElevatedColor,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    IconBadge(deviceIconFor(d), deviceColorFor(d, nc.textSecondary), size = 38.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(alias ?: d.hostName, color = nc.textPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(
                            if (isOnline) "متصل الآن" else if (d.lastSeenMillis > 0L) "آخر ظهور: ${formatRelativeTimeAr(d.lastSeenMillis)}" else "غير متصل",
                            color = if (isOnline) NcColors.SuccessGreen else nc.textSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DetailLine("عنوان IP", d.ipAddress.ifBlank { "-" })
                    DetailLine("عنوان MAC", d.macAddress.uppercase())
                    DetailLine("نوع الاتصال", d.connectionType.label + if (d.isGuestWifi) " (ضيوف)" else "")
                    if (d.deviceTypeLabel.isNotBlank()) DetailLine("نوع الجهاز", d.deviceTypeLabel)
                    if (d.vendorClassId.isNotBlank()) DetailLine("معرّف المصنّع", d.vendorClassId)
                    if (d.identitySource.isNotBlank()) {
                        DetailLine(
                            "مصدر التعريف",
                            "${identitySourceLabelAr(d.identitySource)} (${confidenceLabelAr(d.confidence)})"
                        )
                    }
                    if (d.signalDbm != null) DetailLine("قوة الإشارة", "${d.signalDbm} dBm")
                    if (d.signalBars != null) DetailLine("مستوى الإشارة", "${d.signalBars} / 5")
                    if (d.snrDb != null) DetailLine("نقاء الإشارة (SNR)", "${d.snrDb} dB")
                    if (d.phyRateMbps != null) DetailLine("سرعة الربط (PHY)", "${d.phyRateMbps} Mbps")
                    if (d.bytesRx > 0L) DetailLine("البيانات المستلمة", formatBytesCompact(d.bytesRx))
                    if (d.bytesTx > 0L) DetailLine("البيانات المرسلة", formatBytesCompact(d.bytesTx))
                    if (d.addressSource.isNotBlank()) DetailLine("مصدر العنوان", d.addressSource)
                    if (d.leaseRemainingSec != null && d.leaseRemainingSec > 0) {
                        DetailLine("صلاحية DHCP", formatLeaseDurationAr(d.leaseRemainingSec))
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        if (d.ipAddress.isNotBlank()) {
                            OutlinedButton(
                                onClick = { clipboard.setText(AnnotatedString(d.ipAddress)) },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(vertical = 8.dp)
                            ) {
                                Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("نسخ IP", fontSize = 11.sp)
                            }
                        }
                        OutlinedButton(
                            onClick = { clipboard.setText(AnnotatedString(d.macAddress.uppercase())) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(vertical = 8.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("نسخ MAC", fontSize = 11.sp)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                detailsTarget = null
                                renameTarget = d
                            },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(vertical = 8.dp)
                        ) {
                            Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("تسمية", fontSize = 11.sp)
                        }
                        OutlinedButton(
                            onClick = { onToggleAlert(d.macAddress) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(vertical = 8.dp)
                        ) {
                            Icon(
                                if (isAlertOn) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsNone,
                                null,
                                tint = if (isAlertOn) NcColors.WarningAmber else nc.textSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (isAlertOn) "إيقاف التنبيه" else "تنبيه", fontSize = 11.sp)
                        }
                    }
                    if (d.identitySource != "randomized_mac") {
                        OutlinedButton(
                            onClick = {
                                scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                    val hintIp = d.ipAddress.ifBlank { state.activeRouter?.host }
                                    val res = com.personal.netcontrol.tools.WakeOnLan.sendMagicPacket(
                                        rawMac = d.macAddress,
                                        hintIpv4 = hintIp
                                    )
                                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                        val msg = if (res.isSuccess) {
                                            "تم إرسال حزمة Wake-on-LAN (3 محاولات) إلى ${d.macAddress.uppercase()}"
                                        } else {
                                            "تعذر إرسال Wake-on-LAN: ${res.exceptionOrNull()?.message ?: "خطأ غير معروف"}"
                                        }
                                        android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(vertical = 8.dp)
                        ) {
                            Icon(Icons.Rounded.PowerSettingsNew, null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("تشغيل الجهاز (Wake-on-LAN)", fontSize = 11.sp)
                        }
                        Text(
                            "يعمل مع الأجهزة السلكية (Ethernet/LAN) الداعمة لـ WoL على نفس الشبكة المحلية.",
                            color = nc.textSecondary,
                            fontSize = 10.sp
                        )
                    } else {
                        Text(
                            "تم إخفاء Wake-on-LAN لأن الجهاز يستخدم MAC عشوائي.",
                            color = NcColors.WarningAmber,
                            fontSize = 10.sp
                        )
                    }
                }
            },
            confirmButton = {
                if (isBlocked) {
                    TextButton(onClick = {
                        onUnblock(d.macAddress)
                        detailsTarget = null
                    }) {
                        Text("فك الحظر", color = NcColors.SuccessGreen, fontWeight = FontWeight.Bold)
                    }
                } else {
                    TextButton(onClick = {
                        detailsTarget = null
                        blockConfirm = d
                    }) {
                        Text("حظر", color = NcColors.DangerRose, fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                Row {
                    if (!isOnline && !isBlocked) {
                        TextButton(onClick = {
                            onForgetDevice(d.macAddress)
                            detailsTarget = null
                        }) {
                            Text("نسيان", color = NcColors.WarningAmber)
                        }
                    }
                    TextButton(onClick = { detailsTarget = null }) {
                        Text("إغلاق", color = nc.textSecondary)
                    }
                }
            }
        )
    }

    if (renameTarget != null) {
        val target = renameTarget!!
        var name by remember { mutableStateOf(state.deviceAliases[target.macAddress.lowercase()] ?: target.hostName) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = nc.cardElevatedColor,
            title = { Text("تسمية الجهاز", color = nc.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("الاسم المخصص (مثال: موبايل أحمد)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onSaveAlias(target.macAddress, name)
                    renameTarget = null
                }) {
                    Text("حفظ", color = NcColors.SkyBlue, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("إلغاء", color = nc.textSecondary) }
            }
        )
    }

    if (blockConfirm != null) {
        val target = blockConfirm!!
        AlertDialog(
            onDismissRequest = { blockConfirm = null },
            containerColor = nc.cardElevatedColor,
            title = { Text("حظر الجهاز؟", color = nc.textPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("سيتم حظر ${target.hostName} (${target.macAddress.uppercase()}) من الاتصال بالواي فاي.", color = nc.textSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    onBlock(target.macAddress)
                    blockConfirm = null
                }) {
                    Text("حظر الآن", color = NcColors.DangerRose, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { blockConfirm = null }) { Text("إلغاء", color = nc.textSecondary) }
            }
        )
    }

    if (showAddMac) {
        var macInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddMac = false },
            containerColor = nc.cardElevatedColor,
            title = { Text("حظر عنوان MAC يدوياً", color = nc.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = macInput,
                    onValueChange = { macInput = it },
                    placeholder = { Text("AA:BB:CC:DD:EE:FF") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (macInput.isNotBlank()) onBlock(macInput.trim())
                    showAddMac = false
                }) {
                    Text("حظر", color = NcColors.DangerRose, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddMac = false }) { Text("إلغاء", color = nc.textSecondary) }
            }
        )
    }
}

private fun deviceIconFor(device: ConnectedDevice) = when {
    device.deviceTypeLabel.contains("تلفاز") -> Icons.Rounded.Tv
    device.deviceTypeLabel.contains("كمبيوتر") -> Icons.Rounded.Laptop
    device.deviceTypeLabel.contains("ألعاب") -> Icons.Rounded.SportsEsports
    device.deviceTypeLabel.contains("طابعة") -> Icons.Rounded.Print
    device.deviceTypeLabel.contains("كاميرا") -> Icons.Rounded.Videocam
    device.deviceTypeLabel.contains("مقوي") -> Icons.Rounded.Router
    device.connectionType == DeviceConnectionType.LAN -> Icons.Rounded.SettingsEthernet
    device.connectionType == DeviceConnectionType.WIFI_5 -> Icons.Rounded.Smartphone
    device.connectionType == DeviceConnectionType.WIFI_24 -> Icons.Rounded.Devices
    else -> Icons.Rounded.DeviceUnknown
}

private fun deviceColorFor(device: ConnectedDevice, fallback: Color): Color = when {
    device.isGuestWifi -> NcColors.WarningAmber
    device.connectionType == DeviceConnectionType.WIFI_5 -> NcColors.SoftViolet
    device.connectionType == DeviceConnectionType.WIFI_24 -> NcColors.SkyBlue
    device.connectionType == DeviceConnectionType.LAN -> NcColors.CyanGlow
    else -> fallback
}

@Composable
private fun DeviceCard(
    device: ConnectedDevice,
    displayName: String,
    isAlertOn: Boolean,
    isOffline: Boolean,
    onOpenDetails: () -> Unit,
    onRename: () -> Unit,
    onToggleAlert: () -> Unit,
    onBlock: () -> Unit,
    onForget: (() -> Unit)?,
    onTrust: (() -> Unit)? = null
) {
    val nc = LocalNcColors.current
    val badgeIcon = deviceIconFor(device)
    val badgeColor = if (isOffline) nc.textSecondary else deviceColorFor(device, nc.textSecondary)

    GlassCard(
        cornerRadius = 22.dp,
        contentPadding = 14.dp,
        onClick = onOpenDetails
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(badgeIcon, badgeColor, size = 46.dp, cornerRadius = 15.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(displayName, color = nc.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(Modifier.height(3.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusPill(device.connectionType.label, badgeColor)
                    if (device.isGuestWifi) {
                        StatusPill("ضيوف", NcColors.WarningAmber)
                    } else if (device.deviceTypeLabel.isNotBlank()) {
                        StatusPill(device.deviceTypeLabel, NcColors.CyanGlow)
                    } else if (device.identitySource.isNotBlank()) {
                        val srcColor = if (device.identitySource == "randomized_mac") NcColors.WarningAmber else nc.textSecondary
                        StatusPill(identitySourceLabelAr(device.identitySource), srcColor)
                    }
                }
                if (device.identitySource == "randomized_mac" && device.deviceTypeLabel.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text("${identitySourceLabelAr(device.identitySource)} • ${confidenceLabelAr(device.confidence)}", color = NcColors.WarningAmber, fontSize = 11.sp)
                }
                if (isOffline && device.lastSeenMillis > 0L) {
                    Spacer(Modifier.height(3.dp))
                    Text("آخر ظهور: ${formatRelativeTimeAr(device.lastSeenMillis)}", color = nc.textSecondary, fontSize = 11.sp)
                }
            }
            Icon(Icons.Rounded.ChevronLeft, contentDescription = "تفاصيل", tint = nc.textSecondary, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            MetaChip("IP", device.ipAddress.ifBlank { "-" }, Modifier.weight(0.9f))
            MetaChip("MAC", device.macAddress.uppercase(), Modifier.weight(1.3f))
        }
        val hasRadioOrTraffic = !isOffline && (
            device.signalDbm != null || device.signalBars != null ||
                device.phyRateMbps != null || device.bytesRx > 0L || device.bytesTx > 0L
            )
        if (hasRadioOrTraffic) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                when {
                    device.signalDbm != null -> MetaChip("إشارة", "${device.signalDbm}dBm", Modifier.weight(1f))
                    device.signalBars != null -> MetaChip("إشارة", "${device.signalBars}/5", Modifier.weight(1f))
                }
                if (device.phyRateMbps != null) {
                    MetaChip("سرعة", "${device.phyRateMbps}Mbps", Modifier.weight(1f))
                }
                if (device.bytesRx > 0L || device.bytesTx > 0L) {
                    MetaChip("استهلاك", formatBytesCompact(device.bytesRx + device.bytesTx), Modifier.weight(1f))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(
                    onClick = onBlock,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NcColors.DangerRose),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Icon(Icons.Rounded.Block, null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("حظر", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                if (onForget != null) {
                    OutlinedButton(
                        onClick = onForget,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text("نسيان", fontSize = 12.sp, color = nc.textSecondary)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (onTrust != null) {
                    TextButton(onClick = onTrust) {
                        Icon(Icons.Rounded.VerifiedUser, null, tint = NcColors.SuccessGreen, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("موثوق", color = NcColors.SuccessGreen, fontSize = 12.sp)
                    }
                }
                TextButton(onClick = onRename) {
                    Icon(Icons.Rounded.Edit, null, tint = NcColors.SkyBlue, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("تسمية", color = NcColors.SkyBlue, fontSize = 12.sp)
                }
                IconButton(onClick = onToggleAlert, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = if (isAlertOn) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsNone,
                        contentDescription = "تنبيه",
                        tint = if (isAlertOn) NcColors.WarningAmber else nc.textSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    val nc = LocalNcColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(nc.cardColor.copy(alpha = 0.6f))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(value, color = nc.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Text(label, color = nc.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun MetaChip(label: String, value: String, modifier: Modifier = Modifier) {
    val nc = LocalNcColors.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(nc.cardElevatedColor)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(value, color = nc.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        Text(label, color = nc.textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

private fun formatBytesCompact(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(java.util.Locale.US, "%.2f GB", gb)
        mb >= 1.0 -> String.format(java.util.Locale.US, "%.1f MB", mb)
        kb >= 1.0 -> String.format(java.util.Locale.US, "%.0f KB", kb)
        else -> "$bytes B"
    }
}

private fun formatLeaseDurationAr(sec: Int): String {
    val d = sec / 86400
    val h = (sec % 86400) / 3600
    val m = (sec % 3600) / 60
    return when {
        d > 0 -> "${d}ي ${h}س"
        h > 0 -> "${h}س ${m}د"
        else -> "${m}د"
    }
}

private fun formatRelativeTimeAr(timestampMs: Long): String {
    val diffSec = ((System.currentTimeMillis() - timestampMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60 -> "الآن"
        diffSec < 3600 -> "منذ ${diffSec / 60} د"
        diffSec < 86400 -> "منذ ${diffSec / 3600} س"
        else -> "منذ ${diffSec / 86400} ي"
    }
}

private fun identitySourceLabelAr(source: String): String = when (source) {
    "manual" -> "يدوي"
    "hostname" -> "اسم الجهاز"
    "dhcp_vendor" -> "معرّف DHCP"
    "oui" -> "الشركة المصنّعة"
    "randomized_mac" -> "MAC عشوائي"
    "mac" -> "عنوان MAC"
    else -> "غير معروف"
}

private fun confidenceLabelAr(confidence: Int): String = when {
    confidence >= 85 -> "ثقة عالية"
    confidence >= 55 -> "ثقة متوسطة"
    else -> "ثقة منخفضة"
}
