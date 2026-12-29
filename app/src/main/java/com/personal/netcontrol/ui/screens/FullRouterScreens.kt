package com.personal.netcontrol.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.netcontrol.data.model.*
import com.personal.netcontrol.tools.QrCodeGenerator
import com.personal.netcontrol.ui.components.*
import com.personal.netcontrol.ui.theme.LocalNcColors
import com.personal.netcontrol.ui.theme.NcColors
import com.personal.netcontrol.viewmodel.AppUiState

// ==================== 1. DDNS SCREEN ====================

@Composable
fun DdnsScreen(
    state: AppUiState,
    onRefresh: () -> Unit,
    onSave: (DdnsConfig) -> Unit,
    onBack: () -> Unit
) {
    val nc = LocalNcColors.current
    LaunchedEffect(Unit) { onRefresh() }

    val cfg = state.ddnsConfig
    var enabled by remember(cfg) { mutableStateOf(cfg.enabled) }
    var provider by remember(cfg) { mutableStateOf(cfg.provider.ifBlank { "No-IP" }) }
    var hostname by remember(cfg) { mutableStateOf(cfg.hostname) }
    var username by remember(cfg) { mutableStateOf(cfg.username) }
    var password by remember { mutableStateOf("") }
    var wildcard by remember(cfg) { mutableStateOf(cfg.wildcard) }
    var updateUrl by remember(cfg) { mutableStateOf(cfg.updateUrl) }
    var showPass by remember { mutableStateOf(false) }
    var providerMenu by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenTopBar(
                title = "إعدادات DDNS",
                onBack = onBack,
                actions = { RoundIconButton(Icons.Rounded.Refresh, onRefresh) }
            )
        }
        item {
            GlassCard(cornerRadius = 22.dp, contentPadding = 16.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        IconBadge(Icons.Rounded.Language, NcColors.CyanGlow)
                        Column {
                            Text("DNS الديناميكي (DDNS)", color = nc.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("اربط IP منزلك باسم نطاق ثابت دائماً", color = nc.textSecondary, fontSize = 11.sp)
                        }
                    }
                    StatusPill(cfg.status, if (cfg.enabled) NcColors.SuccessGreen else nc.textSecondary)
                }
                Spacer(Modifier.height(14.dp))
                SimpleToggleRow("تفعيل خدمة DDNS", enabled) { enabled = it }
                Spacer(Modifier.height(12.dp))

                Text("مزود الخدمة", color = nc.textSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(4.dp))
                Box {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(nc.cardElevatedColor)
                            .clickable { providerMenu = true }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(provider, color = nc.textPrimary, fontWeight = FontWeight.SemiBold)
                        Icon(Icons.Rounded.ArrowDropDown, null, tint = nc.textSecondary)
                    }
                    DropdownMenu(
                        expanded = providerMenu,
                        onDismissRequest = { providerMenu = false },
                        containerColor = nc.cardElevatedColor
                    ) {
                        DdnsProviders.list.forEach { p ->
                            DropdownMenuItem(
                                text = { Text(p, color = nc.textPrimary) },
                                onClick = { provider = p; providerMenu = false }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = hostname,
                    onValueChange = { hostname = it },
                    label = { Text("اسم النطاق (Hostname) مثال: home.ddns.net") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("اسم المستخدم / البريد") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("كلمة المرور أو التوكن (اتركه فارغاً إن لم يتغير)") },
                    singleLine = true,
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPass = !showPass }) {
                            Icon(if (showPass) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                if (provider.contains("Custom", true)) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = updateUrl,
                        onValueChange = { updateUrl = it },
                        label = { Text("رابط التحديث المخصص (Update URL)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(10.dp))
                SimpleToggleRow("تفعيل Wildcard (*.domain)", wildcard) { wildcard = it }
                Spacer(Modifier.height(16.dp))
                GradientButton(
                    text = "حفظ إعدادات DDNS",
                    icon = Icons.Rounded.Save,
                    loading = state.isBusy,
                    onClick = {
                        onSave(
                            DdnsConfig(
                                enabled = enabled,
                                provider = provider,
                                hostname = hostname.trim(),
                                username = username.trim(),
                                password = password,
                                wildcard = wildcard,
                                updateUrl = updateUrl.trim()
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

// ==================== 2. NAT / PORT FORWARDING ====================

@Composable
fun NatPortForwardScreen(
    state: AppUiState,
    onRefresh: () -> Unit,
    onAdd: (PortForwardRule) -> Unit,
    onDelete: (Int) -> Unit,
    onBack: () -> Unit
) {
    val nc = LocalNcColors.current
    var showAdd by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { onRefresh() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenTopBar(
                title = "فتح المنافذ (NAT)",
                onBack = onBack,
                actions = {
                    RoundIconButton(Icons.Rounded.Add, tint = NcColors.SkyBlue, onClick = { showAdd = true })
                    RoundIconButton(Icons.Rounded.Refresh, onClick = onRefresh)
                }
            )
        }
        if (state.natRules.isEmpty()) {
            item { EmptyStateCard(Icons.Rounded.SwapHoriz, "لا توجد قواعد فتح منافذ حالياً", "اضغط + لإضافة قاعدة جديدة (مثلاً لسيرفر أو كاميرا أو ألعاب).") }
        } else {
            items(state.natRules, key = { "${it.index}_${it.name}" }) { r ->
                GlassCard(cornerRadius = 18.dp, contentPadding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.SwapHoriz, NcColors.ElectricBlue, size = 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(r.name, color = nc.textPrimary, fontWeight = FontWeight.Bold)
                            Text("${r.protocol} • خارجي: ${r.externalPortStart} ← ${r.internalIp}:${r.internalPortStart}", color = nc.textSecondary, fontSize = 11.sp)
                        }
                        IconButton(onClick = { onDelete(r.index) }) {
                            Icon(Icons.Rounded.Delete, null, tint = NcColors.DangerRose)
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var protocol by remember { mutableStateOf("TCP") }
        var extPort by remember { mutableStateOf("8080") }
        var intIp by remember { mutableStateOf("192.168.1.") }
        var intPort by remember { mutableStateOf("80") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            containerColor = nc.cardElevatedColor,
            title = { Text("إضافة قاعدة Port Forwarding", color = nc.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("اسم الخدمة") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("TCP", "UDP", "ALL").forEach { p ->
                            FilterChip(selected = protocol == p, onClick = { protocol = p }, label = { Text(p) })
                        }
                    }
                    OutlinedTextField(value = extPort, onValueChange = { extPort = it.filter(Char::isDigit) }, label = { Text("المنفذ الخارجي") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                    OutlinedTextField(value = intIp, onValueChange = { intIp = it }, label = { Text("عنوان IP الداخلي") }, singleLine = true)
                    OutlinedTextField(value = intPort, onValueChange = { intPort = it.filter(Char::isDigit) }, label = { Text("المنفذ الداخلي") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isNotBlank() && extPort.isNotBlank() && intIp.isNotBlank()) {
                        onAdd(PortForwardRule(0, name, protocol, extPort, extPort, intIp, intPort, intPort, true))
                        showAdd = false
                    }
                }) { Text("إضافة", color = NcColors.SkyBlue, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("إلغاء", color = nc.textSecondary) } }
        )
    }
}

// ==================== 3. LAN / DHCP + STATIC IP ====================

@Composable
fun DhcpLanScreen(
    state: AppUiState,
    onRefresh: () -> Unit,
    onSaveLan: (LanDhcpConfig) -> Unit,
    onAddLease: (StaticDhcpLease) -> Unit,
    onDeleteLease: (Int) -> Unit,
    onBack: () -> Unit
) {
    val nc = LocalNcColors.current
    LaunchedEffect(Unit) { onRefresh() }
    val cfg = state.lanDhcpConfig
    var poolStart by remember(cfg) { mutableStateOf(cfg.poolStart) }
    var poolEnd by remember(cfg) { mutableStateOf(cfg.poolEnd) }
    var dhcpEn by remember(cfg) { mutableStateOf(cfg.dhcpEnabled) }
    var showAddLease by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenTopBar(
                title = "الشبكة المحلية و DHCP",
                onBack = onBack,
                actions = {
                    RoundIconButton(Icons.Rounded.Add, tint = NcColors.SoftViolet, onClick = { showAddLease = true })
                    RoundIconButton(Icons.Rounded.Refresh, onClick = onRefresh)
                }
            )
        }
        item {
            GlassCard(cornerRadius = 22.dp, contentPadding = 16.dp) {
                Text("نطاق عناوين DHCP", color = nc.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text("IP الراوتر: ${cfg.routerIp} • قناع: ${cfg.subnetMask}", color = nc.textSecondary, fontSize = 12.sp)
                if (!state.lanDhcpLoaded) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        state.cardErrors["lan_dhcp"] ?: "الحفظ معطّل حتى تنجح قراءة إعدادات LAN/DHCP من الراوتر.",
                        color = NcColors.WarningAmber,
                        fontSize = 11.sp
                    )
                }
                Spacer(Modifier.height(10.dp))
                SimpleToggleRow("تفعيل خادم DHCP", dhcpEn) { if (state.lanDhcpLoaded) dhcpEn = it }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(value = poolStart, onValueChange = { if (state.lanDhcpLoaded) poolStart = it }, enabled = state.lanDhcpLoaded, label = { Text("بداية النطاق") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = poolEnd, onValueChange = { if (state.lanDhcpLoaded) poolEnd = it }, enabled = state.lanDhcpLoaded, label = { Text("نهاية النطاق") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                GradientButton(
                    text = if (state.lanDhcpLoaded) "حفظ نطاق DHCP" else "الحفظ معطّل حتى تنجح القراءة",
                    icon = Icons.Rounded.Save,
                    enabled = state.lanDhcpLoaded && !state.isBusy,
                    loading = state.isBusy,
                    onClick = { onSaveLan(cfg.copy(dhcpEnabled = dhcpEn, poolStart = poolStart, poolEnd = poolEnd)) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        item { SectionTitle("تثبيت عناوين IP (Static DHCP)") }
        if (state.staticLeases.isEmpty()) {
            item { EmptyStateCard(Icons.Rounded.PinDrop, "لا توجد عناوين ثابتة", "اضغط + لتثبيت IP محدد لجهاز عبر عنوان MAC.") }
        } else {
            items(state.staticLeases, key = { "${it.index}_${it.macAddress}" }) { lease ->
                GlassCard(cornerRadius = 18.dp, contentPadding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.PinDrop, NcColors.SoftViolet, size = 38.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(lease.hostName.ifBlank { lease.ipAddress }, color = nc.textPrimary, fontWeight = FontWeight.Bold)
                            Text("${lease.ipAddress} • ${lease.macAddress.uppercase()}", color = nc.textSecondary, fontSize = 11.sp)
                        }
                        IconButton(onClick = { onDeleteLease(lease.index) }) {
                            Icon(Icons.Rounded.Delete, null, tint = NcColors.DangerRose)
                        }
                    }
                }
            }
        }
    }

    if (showAddLease) {
        var host by remember { mutableStateOf("") }
        var mac by remember { mutableStateOf("") }
        var ip by remember { mutableStateOf("192.168.1.") }
        AlertDialog(
            onDismissRequest = { showAddLease = false },
            containerColor = nc.cardElevatedColor,
            title = { Text("تثبيت IP لجهاز", color = nc.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text("اسم الجهاز") }, singleLine = true)
                    OutlinedTextField(value = mac, onValueChange = { mac = it }, label = { Text("عنوان MAC") }, singleLine = true)
                    OutlinedTextField(value = ip, onValueChange = { ip = it }, label = { Text("عنوان IP الثابت") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (mac.isNotBlank() && ip.isNotBlank()) {
                        onAddLease(StaticDhcpLease(0, mac, ip, host, true))
                        showAddLease = false
                    }
                }) { Text("حفظ", color = NcColors.SkyBlue, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showAddLease = false }) { Text("إلغاء", color = nc.textSecondary) } }
        )
    }
}

// ==================== 4. GUEST WI-FI ====================

@Composable
fun GuestWifiScreen(
    state: AppUiState,
    onRefresh: () -> Unit,
    onSave: (GuestWifiConfig) -> Unit,
    onBack: () -> Unit
) {
    val nc = LocalNcColors.current
    var qrTarget by remember { mutableStateOf<GuestWifiConfig?>(null) }
    var editTarget by remember { mutableStateOf<GuestWifiConfig?>(null) }
    LaunchedEffect(Unit) { onRefresh() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenTopBar(
                title = "شبكات الضيوف (Guest Wi-Fi)",
                onBack = onBack,
                actions = { RoundIconButton(Icons.Rounded.Refresh, onRefresh) }
            )
        }
        if (state.guestWifis.isEmpty()) {
            item { EmptyStateCard(Icons.Rounded.PersonAddAlt1, "جاري تحميل شبكات الضيوف...", "اضغط تحديث لإعادة الجلب من الراوتر.") }
        } else {
            items(state.guestWifis, key = { it.index }) { g ->
                GlassCard(cornerRadius = 20.dp, contentPadding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.WifiTethering, if (g.enabled) NcColors.SuccessGreen else nc.textSecondary, size = 42.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(g.ssid, color = nc.textPrimary, fontWeight = FontWeight.Bold)
                            Text("${g.band} • أقصى أجهزة: ${g.maxClients}", color = nc.textSecondary, fontSize = 11.sp)
                        }
                        Switch(checked = g.enabled, onCheckedChange = { onSave(g.copy(enabled = it)) })
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { editTarget = g }) {
                            Icon(Icons.Rounded.Edit, null, tint = NcColors.SkyBlue, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("تعديل", color = NcColors.SkyBlue)
                        }
                        TextButton(onClick = { qrTarget = g }) {
                            Icon(Icons.Rounded.QrCode2, null, tint = NcColors.SoftViolet, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("QR", color = NcColors.SoftViolet)
                        }
                    }
                }
            }
        }
    }

    if (editTarget != null) {
        val g = editTarget!!
        var ssid by remember { mutableStateOf(g.ssid) }
        var pass by remember { mutableStateOf(g.password) }
        var max by remember { mutableStateOf(g.maxClients.toString()) }
        var hide by remember { mutableStateOf(g.isHidden) }
        AlertDialog(
            onDismissRequest = { editTarget = null },
            containerColor = nc.cardElevatedColor,
            title = { Text("تعديل شبكة الضيوف (${g.band})", color = nc.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = ssid, onValueChange = { ssid = it }, label = { Text("اسم الشبكة") }, singleLine = true)
                    OutlinedTextField(value = pass, onValueChange = { pass = it }, label = { Text("كلمة المرور") }, singleLine = true)
                    OutlinedTextField(value = max, onValueChange = { max = it.filter(Char::isDigit) }, label = { Text("أقصى أجهزة") }, singleLine = true)
                    SimpleToggleRow("إخفاء شبكة الضيوف", hide) { hide = it }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onSave(g.copy(ssid = ssid, password = pass, maxClients = (max.toIntOrNull() ?: 8).coerceIn(1, 32), isHidden = hide))
                    editTarget = null
                }) { Text("حفظ", color = NcColors.SkyBlue, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { editTarget = null }) { Text("إلغاء", color = nc.textSecondary) } }
        )
    }

    if (qrTarget != null) {
        val g = qrTarget!!
        val bmp = remember(g.ssid, g.password) { QrCodeGenerator.generateWifiQr(g.ssid, g.password, g.isHidden) }
        AlertDialog(
            onDismissRequest = { qrTarget = null },
            containerColor = nc.cardElevatedColor,
            title = { Text("QR شبكة الضيوف", color = nc.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Box(modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(Color.White).padding(10.dp)) {
                        Image(bitmap = bmp.asImageBitmap(), contentDescription = null, modifier = Modifier.size(190.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(g.ssid, color = nc.textPrimary, fontWeight = FontWeight.Bold)
                }
            },
            confirmButton = { TextButton(onClick = { qrTarget = null }) { Text("تم", color = NcColors.SkyBlue) } }
        )
    }
}

// ==================== 5. FIREWALL & QoS ====================

@Composable
fun FirewallScreen(
    state: AppUiState,
    onRefresh: () -> Unit,
    onSave: (FirewallConfig) -> Unit,
    onBack: () -> Unit
) {
    val nc = LocalNcColors.current
    LaunchedEffect(Unit) { onRefresh() }
    val cfg = state.firewallConfig
    val loaded = state.firewallLoaded
    val loadErr = state.cardErrors["firewall"]
    var enabled by remember(cfg, loaded) { mutableStateOf(cfg.enabled) }
    var level by remember(cfg, loaded) { mutableStateOf(cfg.level) }
    var dos by remember(cfg, loaded) { mutableStateOf(cfg.dosProtection) }
    var denyPing by remember(cfg, loaded) { mutableStateOf(cfg.denyPingWan) }
    var ipv6Fw by remember(cfg, loaded) { mutableStateOf(cfg.ipv6Firewall) }
    var qos by remember(cfg, loaded) { mutableStateOf(cfg.qosEnabled) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ScreenTopBar("الجدار الناري و QoS", onBack = onBack, actions = { RoundIconButton(Icons.Rounded.Refresh, onRefresh) }) }
        if (!loaded || !loadErr.isNullOrBlank()) {
            item {
                GlassCard(cornerRadius = 18.dp, contentPadding = 14.dp) {
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.WarningAmber, null, tint = NcColors.WarningAmber, modifier = Modifier.size(18.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "القيم المعروضة غير مؤكدة — تم تعطيل الحفظ لحماية إعدادات الراوتر",
                                color = NcColors.WarningAmber,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                            Text(
                                loadErr ?: "جاري قراءة إعدادات الحماية من الراوتر... اضغط تحديث إذا لم تُحمّل.",
                                color = nc.textSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }
        item {
            GlassCard(cornerRadius = 22.dp, contentPadding = 16.dp) {
                SimpleToggleRow("تفعيل الجدار الناري (Firewall)", enabled) { if (loaded) enabled = it }
                Spacer(Modifier.height(10.dp))
                Text("مستوى الحماية", color = nc.textSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Low", "Medium", "High").forEach { lv ->
                        FilterChip(
                            selected = level.equals(lv, true),
                            enabled = loaded,
                            onClick = { level = lv },
                            label = { Text(lv) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                SimpleToggleRow("الحماية من هجمات DoS", dos) { if (loaded) dos = it }
                Spacer(Modifier.height(8.dp))
                SimpleToggleRow("منع Ping من الإنترنت (WAN)", denyPing) { if (loaded) denyPing = it }
                Spacer(Modifier.height(8.dp))
                SimpleToggleRow("جدار ناري IPv6", ipv6Fw) { if (loaded) ipv6Fw = it }
                Spacer(Modifier.height(8.dp))
                SimpleToggleRow("تفعيل QoS (أولوية البيانات)", qos) { if (loaded) qos = it }
                Spacer(Modifier.height(16.dp))
                GradientButton(
                    text = if (loaded) "حفظ إعدادات الحماية" else "الحفظ معطّل حتى تنجح القراءة",
                    icon = Icons.Rounded.Security,
                    enabled = loaded && !state.isBusy,
                    loading = state.isBusy,
                    onClick = { onSave(FirewallConfig(enabled, level, dos, denyPing, ipv6Fw, qos)) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

// ==================== 6. PARENTAL CONTROL ====================

@Composable
fun ParentalControlScreen(
    state: AppUiState,
    onRefresh: () -> Unit,
    onAdd: (ParentalRule) -> Unit,
    onDelete: (Int) -> Unit,
    onBack: () -> Unit
) {
    val nc = LocalNcColors.current
    var showAdd by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { onRefresh() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenTopBar(
                title = "الرقابة الأبوية والجدولة",
                onBack = onBack,
                actions = {
                    RoundIconButton(Icons.Rounded.Add, tint = NcColors.WarningAmber, onClick = { showAdd = true })
                    RoundIconButton(Icons.Rounded.Refresh, onClick = onRefresh)
                }
            )
        }
        if (state.parentalRules.isEmpty()) {
            item { EmptyStateCard(Icons.Rounded.FamilyRestroom, "لا توجد قواعد رقابة أبوية", "اضغط + لتحديد وقت قطع الإنترنت عن جهاز معين.") }
        } else {
            items(state.parentalRules, key = { "${it.index}_${it.name}" }) { r ->
                GlassCard(cornerRadius = 18.dp, contentPadding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.Schedule, NcColors.WarningAmber, size = 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(r.name, color = nc.textPrimary, fontWeight = FontWeight.Bold)
                            Text("${r.days} • ${r.startTime} - ${r.endTime}", color = nc.textSecondary, fontSize = 11.sp)
                            Text(r.macAddress.uppercase(), color = NcColors.SoftViolet, fontSize = 10.sp)
                        }
                        IconButton(onClick = { onDelete(r.index) }) {
                            Icon(Icons.Rounded.Delete, null, tint = NcColors.DangerRose)
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var mac by remember { mutableStateOf("") }
        var start by remember { mutableStateOf("22:00") }
        var end by remember { mutableStateOf("07:00") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            containerColor = nc.cardElevatedColor,
            title = { Text("إضافة قاعدة جدولة", color = nc.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("الاسم (مثال: نوم الأطفال)") }, singleLine = true)
                    OutlinedTextField(value = mac, onValueChange = { mac = it }, label = { Text("عنوان MAC") }, singleLine = true)
                    OutlinedTextField(value = start, onValueChange = { start = it }, label = { Text("من الساعة (22:00)") }, singleLine = true)
                    OutlinedTextField(value = end, onValueChange = { end = it }, label = { Text("إلى الساعة (07:00)") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isNotBlank() && mac.isNotBlank()) {
                        onAdd(ParentalRule(0, name, mac, "كل الأيام", start, end, true))
                        showAdd = false
                    }
                }) { Text("إضافة", color = NcColors.SkyBlue, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("إلغاء", color = nc.textSecondary) } }
        )
    }
}

// ==================== 7. LOCAL DNS HOSTS ====================

@Composable
fun LocalDnsScreen(
    state: AppUiState,
    onRefresh: () -> Unit,
    onAdd: (LocalDnsEntry) -> Unit,
    onDelete: (Int) -> Unit,
    onBack: () -> Unit
) {
    val nc = LocalNcColors.current
    var showAdd by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { onRefresh() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenTopBar(
                title = "أسماء DNS المحلية",
                onBack = onBack,
                actions = {
                    RoundIconButton(Icons.Rounded.Add, tint = NcColors.CyanGlow, onClick = { showAdd = true })
                    RoundIconButton(Icons.Rounded.Refresh, onClick = onRefresh)
                }
            )
        }
        if (state.localDnsEntries.isEmpty()) {
            item { EmptyStateCard(Icons.Rounded.Dns, "لا توجد سجلات DNS محلية", "اضغط + لربط اسم محلي (مثل nas.home) بعنوان IP داخل البيت.") }
        } else {
            items(state.localDnsEntries, key = { "${it.index}_${it.hostName}" }) { e ->
                GlassCard(cornerRadius = 18.dp, contentPadding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.Dns, NcColors.CyanGlow, size = 38.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(e.hostName, color = nc.textPrimary, fontWeight = FontWeight.Bold)
                            Text(e.ipAddress, color = nc.textSecondary, fontSize = 12.sp)
                        }
                        IconButton(onClick = { onDelete(e.index) }) {
                            Icon(Icons.Rounded.Delete, null, tint = NcColors.DangerRose)
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var host by remember { mutableStateOf("") }
        var ip by remember { mutableStateOf("192.168.1.") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            containerColor = nc.cardElevatedColor,
            title = { Text("إضافة سجل DNS محلي", color = nc.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text("اسم النطاق (مثال: tv.home)") }, singleLine = true)
                    OutlinedTextField(value = ip, onValueChange = { ip = it }, label = { Text("عنوان IP") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (host.isNotBlank() && ip.isNotBlank()) {
                        onAdd(LocalDnsEntry(0, host, ip))
                        showAdd = false
                    }
                }) { Text("حفظ", color = NcColors.SkyBlue, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("إلغاء", color = nc.textSecondary) } }
        )
    }
}

// ==================== 8. SYSTEM TIME / SERVICES / LOGS ====================

@Composable
fun SystemServicesScreen(
    state: AppUiState,
    onRefresh: () -> Unit,
    onSaveTime: (SystemTimeConfig) -> Unit,
    onCheckCgnat: () -> Unit,
    onSaveHttpsRemote: (Boolean, Int) -> Unit,
    onBack: () -> Unit
) {
    val nc = LocalNcColors.current
    LaunchedEffect(Unit) { onRefresh() }
    val t = state.systemTimeConfig
    val svc = state.mgmtServices
    var ntp1 by remember(t) { mutableStateOf(t.ntpServer1) }
    var ntp2 by remember(t) { mutableStateOf(t.ntpServer2) }
    var tz by remember(t) { mutableStateOf(t.timezone) }
    var httpsWanEnabled by remember(svc) { mutableStateOf(svc.httpsWan) }
    var httpsPortText by remember(svc) { mutableStateOf((if (svc.httpsPort == 443 && !svc.httpsWan) 8443 else svc.httpsPort).toString()) }
    var logQuery by remember { mutableStateOf("") }
    var logFilter by remember { mutableIntStateOf(0) } // 0=All,1=Error,2=Warn,3=Info

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ScreenTopBar("الوصول عن بُعد والخدمات", onBack = onBack, actions = { RoundIconButton(Icons.Rounded.Refresh, onRefresh) }) }

        // CGNAT Check Card
        item {
            GlassCard(cornerRadius = 22.dp, contentPadding = 16.dp) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    IconBadge(Icons.Rounded.Public, NcColors.CyanGlow, size = 40.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("فحص CGNAT (هل خطك يدعم الدخول المباشر؟)", color = nc.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("يقارن WAN IP بالـ IP العام للإنترنت", color = nc.textSecondary, fontSize = 11.sp)
                    }
                }
                state.cgnatResult?.let { res ->
                    Spacer(Modifier.height(10.dp))
                    StatusPill(
                        text = when {
                            res.publicIp.isBlank() -> "تعذر الفحص"
                            res.isCgnat -> "CGNAT — استخدم Tailscale"
                            else -> "IP عام حقيقي — يدعم الدخول المباشر ✓"
                        },
                        color = when {
                            res.publicIp.isBlank() -> NcColors.WarningAmber
                            res.isCgnat -> NcColors.DangerRose
                            else -> NcColors.SuccessGreen
                        }
                    )
                    Spacer(Modifier.height(6.dp))
                    if (res.wanIp.isNotBlank()) Text("WAN IP: ${res.wanIp}", color = nc.textSecondary, fontSize = 12.sp)
                    if (res.publicIp.isNotBlank()) Text("Public IP: ${res.publicIp}", color = nc.textSecondary, fontSize = 12.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(res.summary, color = nc.textPrimary.copy(alpha = 0.9f), fontSize = 12.sp)
                }
                Spacer(Modifier.height(12.dp))
                GradientButton(
                    text = if (state.isCheckingCgnat) "جاري الفحص..." else "فحص حالة الخط الآن",
                    icon = Icons.Rounded.NetworkCheck,
                    loading = state.isCheckingCgnat,
                    enabled = !state.isCheckingCgnat,
                    onClick = onCheckCgnat,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // HTTPS WAN Remote Access Card
        item {
            GlassCard(cornerRadius = 22.dp, contentPadding = 16.dp) {
                Text("الوصول الخارجي الآمن (HTTPS WAN)", color = nc.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    "غيّر كلمة مرور الراوتر الافتراضية أولاً واستخدم بورت عالي (مثل 8443). لا تفتح HTTP أو SSH أو Telnet للإنترنت.",
                    color = NcColors.WarningAmber,
                    fontSize = 11.5.sp
                )
                Spacer(Modifier.height(10.dp))
                SimpleToggleRow("تفعيل HTTPS من الإنترنت (LAN & WAN)", httpsWanEnabled) { httpsWanEnabled = it }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = httpsPortText,
                    onValueChange = { httpsPortText = it.filter { ch -> ch.isDigit() }.take(5) },
                    label = { Text("بورت HTTPS (مثال: 8443)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                GradientButton(
                    text = "حفظ إعدادات الوصول عن بُعد",
                    icon = Icons.Rounded.VpnLock,
                    loading = state.isBusy,
                    onClick = {
                        val port = httpsPortText.toIntOrNull()?.coerceIn(1, 65535) ?: 443
                        onSaveHttpsRemote(httpsWanEnabled, port)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item {
            GlassCard(cornerRadius = 22.dp, contentPadding = 16.dp) {
                Text("الوقت وخوادم NTP", color = nc.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text("وقت الراوتر: ${t.currentTime}", color = nc.textSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(value = ntp1, onValueChange = { ntp1 = it }, label = { Text("خادم NTP الأساسي") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = ntp2, onValueChange = { ntp2 = it }, label = { Text("خادم NTP الثانوي") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = tz, onValueChange = { tz = it }, label = { Text("المنطقة الزمنية") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                GradientButton(
                    text = "حفظ الوقت",
                    icon = Icons.Rounded.Schedule,
                    loading = state.isBusy,
                    onClick = { onSaveTime(t.copy(ntpServer1 = ntp1, ntpServer2 = ntp2, timezone = tz)) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        item { SectionTitle("خدمات الإدارة (للمراجعة الأمنية)") }
        item {
            GlassCard(cornerRadius = 20.dp, contentPadding = 14.dp) {
                ServiceStatusRow("HTTP (LAN)", svc.httpLan)
                ServiceStatusRow("HTTPS (LAN)", svc.httpsLan)
                ServiceStatusRow("HTTPS (WAN • بورت ${svc.httpsPort})", svc.httpsWan, warnIfOn = true)
                ServiceStatusRow("SSH (LAN)", svc.sshLan, warnIfOn = true)
                ServiceStatusRow("Telnet (LAN)", svc.telnetLan, warnIfOn = true)
                ServiceStatusRow("Ping من WAN", svc.pingWan, warnIfOn = true)
            }
        }
        item { SectionTitle("سجل نظام الراوتر (${state.routerLogs.size})") }
        item {
            val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    androidx.compose.foundation.lazy.LazyRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val labels = listOf("الكل", "خطأ", "تحذير", "معلومات")
                        items(labels.size) { idx ->
                            FilterChip(
                                selected = logFilter == idx,
                                onClick = { logFilter = idx },
                                label = { Text(labels[idx], fontSize = 11.sp) }
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            val filteredNow = filterRouterLogs(state.routerLogs, logFilter, logQuery)
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(filteredNow.joinToString("\n")))
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "نسخ السجل", tint = NcColors.SkyBlue, modifier = Modifier.size(18.dp))
                    }
                }
                OutlinedTextField(
                    value = logQuery,
                    onValueChange = { logQuery = it },
                    placeholder = { Text("بحث في السجل (مثال: DHCP أو PPP أو WiFi)") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        val filteredLogs = filterRouterLogs(state.routerLogs, logFilter, logQuery)
        if (filteredLogs.isEmpty()) {
            item {
                GlassCard(cornerRadius = 14.dp, contentPadding = 16.dp) {
                    Text(
                        if (state.routerLogs.isEmpty()) "لا توجد سجلات محمّلة بعد — اضغط تحديث بالأعلى لقراءتها من الراوتر."
                        else "لا توجد أسطر مطابقة للفلتر أو البحث الحالي.",
                        color = nc.textSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        } else {
            items(filteredLogs) { line ->
                val sevColor = routerLogSeverityColor(line, nc.textSecondary)
                GlassCard(cornerRadius = 14.dp, contentPadding = 12.dp) {
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .padding(top = 5.dp)
                                .size(7.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(sevColor)
                        )
                        Text(line, color = nc.textPrimary.copy(alpha = 0.9f), fontSize = 11.sp, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private fun filterRouterLogs(logs: List<String>, filterIdx: Int, query: String): List<String> {
    val q = query.trim().lowercase()
    return logs.filter { line ->
        val low = line.lowercase()
        val matchSev = when (filterIdx) {
            1 -> low.contains("err") || low.contains("fail") || low.contains("crit") || low.contains("emerg") || low.contains("alert") || low.contains("خطأ")
            2 -> low.contains("warn") || low.contains("timeout") || low.contains("drop") || low.contains("denied") || low.contains("تحذير")
            3 -> low.contains("info") || low.contains("notice") || low.contains("dhcp") || low.contains("up") || low.contains("connected")
            else -> true
        }
        val matchQuery = q.isBlank() || low.contains(q)
        matchSev && matchQuery
    }
}

private fun routerLogSeverityColor(line: String, fallback: Color): Color {
    val low = line.lowercase()
    return when {
        low.contains("err") || low.contains("fail") || low.contains("crit") || low.contains("emerg") -> NcColors.DangerRose
        low.contains("warn") || low.contains("timeout") || low.contains("drop") || low.contains("denied") -> NcColors.WarningAmber
        low.contains("connected") || low.contains("success") -> NcColors.SuccessGreen
        else -> fallback
    }
}

@Composable
private fun SimpleToggleRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val nc = LocalNcColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(nc.cardElevatedColor)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, color = nc.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ServiceStatusRow(label: String, on: Boolean, warnIfOn: Boolean = false) {
    val nc = LocalNcColors.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = nc.textPrimary, fontSize = 13.sp)
        StatusPill(
            text = if (on) "مفعّل" else "مغلق",
            color = when {
                on && warnIfOn -> NcColors.WarningAmber
                on -> NcColors.SuccessGreen
                else -> nc.textSecondary
            }
        )
    }
}

@Composable
private fun EmptyStateCard(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String) {
    val nc = LocalNcColors.current
    GlassCard(cornerRadius = 22.dp, contentPadding = 26.dp) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, null, tint = NcColors.SoftViolet, modifier = Modifier.size(44.dp))
            Text(title, color = nc.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(subtitle, color = nc.textSecondary, fontSize = 12.sp)
        }
    }
}
