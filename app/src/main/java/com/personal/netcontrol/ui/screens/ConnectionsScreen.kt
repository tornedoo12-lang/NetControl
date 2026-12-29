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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.netcontrol.data.driver.DetectedRouter
import com.personal.netcontrol.data.driver.RouterAutoDetector
import com.personal.netcontrol.data.model.RouterModelType
import com.personal.netcontrol.data.model.RouterProfile
import com.personal.netcontrol.tools.NetworkTools
import com.personal.netcontrol.ui.components.*
import com.personal.netcontrol.ui.theme.DarkThemePalette
import com.personal.netcontrol.ui.theme.LocalNcColors
import com.personal.netcontrol.ui.theme.NcColors
import com.personal.netcontrol.viewmodel.AppUiState
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
fun ConnectionsScreen(
    state: AppUiState,
    onToggleDarkMode: () -> Unit,
    onSelectDarkPalette: (DarkThemePalette) -> Unit,
    onOpenAppearance: () -> Unit = {},
    onConnect: (RouterProfile) -> Unit,
    onSaveRouter: (RouterProfile) -> Unit,
    onDeleteRouter: (String) -> Unit,
    onExportJson: () -> String,
    onImportJson: (String) -> Unit,
    onOpenTool: (String) -> Unit
) {
    val nc = LocalNcColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showMoreMenu by remember { mutableStateOf(false) }
    var showPalettePicker by remember { mutableStateOf(false) }
    var editingRouter by remember { mutableStateOf<RouterProfile?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var detectedDraft by remember { mutableStateOf<DetectedRouter?>(null) }
    var isAutoScanning by remember { mutableStateOf(false) }
    var scanMessage by remember { mutableStateOf<String?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf<String?>(null) }
    var showLogs by remember { mutableStateOf(false) }

    if (showPalettePicker) {
        DarkPalettePickerDialog(
            selected = state.darkPalette,
            isDarkMode = state.darkMode,
            onSelect = { onSelectDarkPalette(it) },
            onDismiss = { showPalettePicker = false }
        )
    }

    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(nc.accentBrush),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Router,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "نت كنترول",
                            color = nc.textPrimary,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "إدارة الراوتر • v${com.personal.netcontrol.BuildConfig.VERSION_NAME}",
                            color = nc.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                    RoundIconButton(
                        icon = Icons.Rounded.Palette,
                        onClick = onOpenAppearance,
                        tint = NcColors.CyanGlow
                    )
                    Spacer(Modifier.width(8.dp))
                    RoundIconButton(
                        icon = if (state.darkMode) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        onClick = onToggleDarkMode,
                        tint = if (state.darkMode) NcColors.SoftViolet else NcColors.ElectricBlue
                    )
                    Spacer(Modifier.width(8.dp))
                    Box {
                        RoundIconButton(
                            icon = Icons.Rounded.MoreVert,
                            onClick = { showMoreMenu = true }
                        )
                        DropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false },
                            containerColor = nc.cardElevatedColor
                        ) {
                            DropdownMenuItem(
                                text = { Text("الإعدادات والمظهر", color = nc.textPrimary) },
                                leadingIcon = { Icon(Icons.Rounded.Palette, null, tint = NcColors.CyanGlow) },
                                onClick = {
                                    showMoreMenu = false
                                    onOpenAppearance()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("تصدير الاتصالات (JSON)", color = nc.textPrimary) },
                                leadingIcon = { Icon(Icons.Rounded.Upload, null, tint = NcColors.SkyBlue) },
                                onClick = {
                                    showMoreMenu = false
                                    showExportDialog = onExportJson()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("استيراد الاتصالات (JSON)", color = nc.textPrimary) },
                                leadingIcon = { Icon(Icons.Rounded.Download, null, tint = NcColors.SoftViolet) },
                                onClick = {
                                    showMoreMenu = false
                                    showImportDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("سجل التشخيص (Zyxel Log)", color = nc.textPrimary) },
                                leadingIcon = { Icon(Icons.Rounded.Terminal, null, tint = NcColors.CyanGlow) },
                                onClick = {
                                    showMoreMenu = false
                                    showLogs = true
                                }
                            )
                        }
                    }
                }
            }

            item { SectionTitle("الشبكات المحفوظة") }

            items(state.routers, key = { it.id }) { router ->
                val isThisConnecting = state.isConnecting && state.activeRouter?.id == router.id
                SavedRouterCard(
                    profile = router,
                    isConnecting = isThisConnecting,
                    connectionStage = state.connectionStage,
                    onConnect = { onConnect(router) },
                    onConnectWithMode = { useRemote -> onConnect(router.copy(preferRemote = useRemote)) },
                    onEdit = { editingRouter = router },
                    onDelete = { onDeleteRouter(router.id) }
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            detectedDraft = null
                            showAddDialog = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, NcColors.ElectricBlue.copy(alpha = 0.55f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = NcColors.ElectricBlue.copy(alpha = 0.10f),
                            contentColor = NcColors.SkyBlue
                        )
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("إضافة راوتر جديد", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                    GradientButton(
                        text = if (isAutoScanning) "جارٍ اكتشاف موديل الراوتر..." else "اكتشاف راوتر الشبكة تلقائياً",
                        icon = Icons.Rounded.AutoFixHigh,
                        loading = isAutoScanning,
                        onClick = {
                            if (!isAutoScanning) {
                                isAutoScanning = true
                                scanMessage = null
                                scope.launch {
                                    val gw = NetworkTools.detectGatewayIp(context).orEmpty()
                                    val found = RouterAutoDetector.detectOnNetwork(gw)
                                    isAutoScanning = false
                                    if (found != null) {
                                        scanMessage = "✓ تم اكتشاف: ${found.detectedName} (${found.host})"
                                        detectedDraft = found
                                        showAddDialog = true
                                    } else {
                                        scanMessage = "لم يتم اكتشاف راوتر تلقائياً — تأكد من الاتصال بالواي فاي أو أضفه يدوياً."
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    scanMessage?.let { msg ->
                        Text(
                            text = msg,
                            color = if (msg.startsWith("✓")) NcColors.SuccessGreen else NcColors.WarningAmber,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                    }
                }
            }

            item { SectionTitle("أدوات الشبكة (بدون تسجيل دخول)") }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ToolGridItem(
                            title = "اختبار السرعة",
                            icon = Icons.Rounded.Speed,
                            tint = NcColors.SuccessGreen,
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenTool("speed") }
                        )
                        ToolGridItem(
                            title = "اختبار Ping",
                            icon = Icons.Rounded.NetworkPing,
                            tint = NcColors.ElectricBlue,
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenTool("ping") }
                        )
                        ToolGridItem(
                            title = "إشارة الواي فاي",
                            icon = Icons.Rounded.WifiFind,
                            tint = NcColors.RoyalViolet,
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenTool("signal") }
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ToolGridItem(
                            title = "اختبار DNS",
                            icon = Icons.Rounded.Dns,
                            tint = NcColors.CyanGlow,
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenTool("dns_bench") }
                        )
                        ToolGridItem(
                            title = "فاحص الشبكة",
                            icon = Icons.Rounded.Radar,
                            tint = NcColors.WarningAmber,
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenTool("lan") }
                        )
                        ToolGridItem(
                            title = "صفحة الراوتر",
                            icon = Icons.Rounded.Public,
                            tint = NcColors.SoftViolet,
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenTool("web") }
                        )
                    }
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                GlassCard(cornerRadius = 18.dp, contentPadding = 14.dp) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        IconBadge(Icons.Rounded.VerifiedUser, NcColors.SuccessGreen, size = 38.dp)
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("تشفير ما بعد الكم", color = nc.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                StatusPill("ML-KEM-768", NcColors.SuccessGreen)
                            }
                            Text(
                                "بيانات الدخول والجلسات محمية محلياً بتشفير هجين ما بعد الكم (ML-KEM-768 + AES-256-GCM + Android Keystore) مع تفضيل TLS 1.3.",
                                color = nc.textSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (showLogs) {
        val logText = if (state.diagnosticLogs.isEmpty()) "لا توجد سجلات بعد — جرّب الضغط على اتصال سريع أولاً." else state.diagnosticLogs.joinToString("\n\n")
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
                    Text(logText, color = nc.textSecondary, fontSize = 11.sp)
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
                TextButton(onClick = { showLogs = false }) { Text("إغلاق", color = nc.textSecondary) }
            }
        )
    }

    if (showAddDialog || editingRouter != null) {
        val defaultGw = remember { NetworkTools.detectGatewayIp(context).orEmpty() }
        RouterFormDialog(
            existing = editingRouter,
            prefilledDetected = if (editingRouter == null) detectedDraft else null,
            defaultGateway = defaultGw,
            onDismiss = {
                showAddDialog = false
                editingRouter = null
                detectedDraft = null
            },
            onSave = { profile ->
                onSaveRouter(profile)
                showAddDialog = false
                editingRouter = null
                detectedDraft = null
            }
        )
    }

    if (showExportDialog != null) {
        val json = showExportDialog!!
        AlertDialog(
            onDismissRequest = { showExportDialog = null },
            containerColor = nc.cardElevatedColor,
            title = { Text("تصدير الاتصالات (بدون كلمات مرور)", color = nc.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = json,
                    onValueChange = {},
                    readOnly = true,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("NetControl Routers", json))
                    showExportDialog = null
                }) {
                    Text("نسخ JSON", color = NcColors.SkyBlue, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showExportDialog = null }) {
                    Text("إغلاق", color = nc.textSecondary)
                }
            }
        )
    }

    if (showImportDialog) {
        var input by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            containerColor = nc.cardElevatedColor,
            title = { Text("استيراد الاتصالات", color = nc.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text("الصق نص JSON هنا...") },
                    minLines = 5,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onImportJson(input)
                    showImportDialog = false
                }) {
                    Text("استيراد", color = NcColors.SkyBlue, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) {
                    Text("إلغاء", color = nc.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun SavedRouterCard(
    profile: RouterProfile,
    isConnecting: Boolean,
    connectionStage: String,
    onConnect: () -> Unit,
    onConnectWithMode: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val nc = LocalNcColors.current
    var menuOpen by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = nc.cardColor,
        border = BorderStroke(
            1.dp,
            if (profile.modelType == RouterModelType.DEMO)
                Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 0.28f), NcColors.RoyalViolet.copy(alpha = 0.55f))
                )
            else
                nc.glassRimBrush
        )
    ) {
        Column(
            modifier = Modifier
                .background(nc.glassSheenBrush)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                VendorLogoAvatar(
                    brand = profile.modelType.brand,
                    isDemo = profile.modelType == RouterModelType.DEMO,
                    size = 54.dp,
                    cornerRadius = 16.dp
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(profile.name, color = nc.textPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        StatusPill(
                            text = if (profile.modelType == RouterModelType.DEMO) "محاكاة" else profile.modelType.brand,
                            color = if (profile.modelType == RouterModelType.DEMO) NcColors.SoftViolet else NcColors.SkyBlue
                        )
                        if (profile.modelType.isGpon) {
                            StatusPill(text = "GPON", color = NcColors.CyanGlow)
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "${profile.modelType.label} • ${profile.host}",
                        color = nc.textSecondary,
                        fontSize = 12.sp
                    )
                    if (profile.firmwareVersion.isNotBlank()) {
                        Text(
                            "FW: ${profile.firmwareVersion} • ${if (profile.useHttps) "HTTPS" else "HTTP"}",
                            color = nc.textSecondary.copy(alpha = 0.75f),
                            fontSize = 11.sp
                        )
                    }
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Rounded.MoreHoriz, null, tint = nc.textSecondary)
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        containerColor = nc.cardElevatedColor
                    ) {
                        DropdownMenuItem(
                            text = { Text("تعديل بيانات الدخول", color = nc.textPrimary) },
                            leadingIcon = { Icon(Icons.Rounded.Edit, null, tint = NcColors.SkyBlue) },
                            onClick = {
                                menuOpen = false
                                onEdit()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("حذف", color = NcColors.DangerRose) },
                            leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = NcColors.DangerRose) },
                            onClick = {
                                menuOpen = false
                                onDelete()
                            }
                        )
                    }
                }
            }

            if (profile.remoteHost.isNotBlank() && profile.modelType != RouterModelType.DEMO) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onConnectWithMode(false) },
                        enabled = !isConnecting,
                        modifier = Modifier.weight(1f).height(42.dp),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        border = BorderStroke(
                            1.dp,
                            if (!profile.preferRemote) NcColors.ElectricBlue else nc.cardBorderColor
                        )
                    ) {
                        Icon(Icons.Rounded.Home, null, modifier = Modifier.size(16.dp), tint = NcColors.SoftViolet)
                        Spacer(Modifier.width(5.dp))
                        Text("دخول محلي", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = nc.textPrimary, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onConnectWithMode(true) },
                        enabled = !isConnecting,
                        modifier = Modifier.weight(1f).height(42.dp),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        border = BorderStroke(
                            1.dp,
                            if (profile.preferRemote) NcColors.CyanGlow else nc.cardBorderColor
                        )
                    ) {
                        Icon(Icons.Rounded.Public, null, modifier = Modifier.size(16.dp), tint = NcColors.CyanGlow)
                        Spacer(Modifier.width(5.dp))
                        Text("دخول عن بُعد", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = nc.textPrimary, maxLines = 1)
                    }
                }
            }

            GradientButton(
                text = when {
                    isConnecting -> connectionStage.ifBlank { "جاري الاتصال..." }
                    profile.isUsingRemote() -> "اتصال عن بُعد (${profile.activeHost()})"
                    else -> "اتصال سريع"
                },
                icon = if (profile.isUsingRemote()) Icons.Rounded.Public else Icons.Rounded.Bolt,
                loading = isConnecting,
                onClick = onConnect,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun ToolGridItem(
    title: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val nc = LocalNcColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(nc.cardColor)
            .background(nc.glassSheenBrush)
            .border(1.dp, nc.glassRimBrush, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        IconBadge(icon = icon, tint = tint, size = 42.dp, cornerRadius = 13.dp)
        Text(
            text = title,
            color = nc.textPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun RouterFormDialog(
    existing: RouterProfile?,
    prefilledDetected: DetectedRouter? = null,
    defaultGateway: String,
    onDismiss: () -> Unit,
    onSave: (RouterProfile) -> Unit
) {
    val nc = LocalNcColors.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(existing?.name ?: prefilledDetected?.detectedName ?: "راوتر المنزل") }
    var model by remember { mutableStateOf(existing?.modelType ?: prefilledDetected?.modelType ?: RouterModelType.ZYXEL_VMG3625_T50B) }
    var host by remember { mutableStateOf(existing?.host ?: prefilledDetected?.host ?: defaultGateway) }
    var remoteHost by remember { mutableStateOf(existing?.remoteHost ?: "") }
    var preferRemote by remember { mutableStateOf(existing?.preferRemote ?: false) }
    var trustSelfSignedRemote by remember { mutableStateOf(existing?.trustSelfSignedRemote ?: false) }
    var username by remember { mutableStateOf(existing?.username ?: prefilledDetected?.suggestedUsername ?: model.defaultUser) }
    var password by remember { mutableStateOf(existing?.password ?: "") }
    var useHttps by remember { mutableStateOf(existing?.useHttps ?: prefilledDetected?.useHttps ?: model.defaultHttps) }
    var showPass by remember { mutableStateOf(false) }
    var detectedFw by remember { mutableStateOf(existing?.firmwareVersion ?: prefilledDetected?.firmwareVersion.orEmpty()) }
    var isDetecting by remember { mutableStateOf(false) }
    var detectMsg by remember {
        mutableStateOf(
            prefilledDetected?.let {
                "✓ ${it.confidenceLabel}: ${it.detectedName}${if (it.firmwareVersion.isNotBlank()) " (${it.firmwareVersion})" else ""}"
            }
        )
    }
    var modelMenu by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = nc.cardElevatedColor,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                VendorLogoAvatar(
                    brand = model.brand,
                    isDemo = model == RouterModelType.DEMO,
                    size = 42.dp,
                    cornerRadius = 12.dp
                )
                Text(
                    if (existing == null) "إضافة راوتر" else "تعديل بيانات الراوتر",
                    color = nc.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("اسم مميز للراوتر") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = "${model.brand} — ${model.label}",
                            onValueChange = {},
                            readOnly = true,
                            label = {
                                Text(
                                    "نوع الموديل (${if (model.isGpon) "GPON فايبر" else if (model == RouterModelType.DEMO) "تجريبي" else "VDSL"})"
                                )
                            },
                            trailingIcon = {
                                IconButton(onClick = { modelMenu = true }) {
                                    Icon(Icons.Rounded.ArrowDropDown, null)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .clickable { modelMenu = true }
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            if (!isDetecting) {
                                isDetecting = true
                                detectMsg = "جارٍ فحص الراوتر وتحديد الموديل..."
                                scope.launch {
                                    val target = if (preferRemote && remoteHost.isNotBlank()) remoteHost else host
                                    val found = if (target.isNotBlank()) {
                                        RouterAutoDetector.detectHost(target, allowSelfSignedRemote = trustSelfSignedRemote)
                                            ?: if (!preferRemote) RouterAutoDetector.detectOnNetwork(defaultGateway) else null
                                    } else {
                                        RouterAutoDetector.detectOnNetwork(defaultGateway)
                                    }
                                    isDetecting = false
                                    if (found != null) {
                                        model = found.modelType
                                        useHttps = found.useHttps
                                        if (found.firmwareVersion.isNotBlank()) detectedFw = found.firmwareVersion
                                        if (existing == null) {
                                            host = found.host
                                            username = found.suggestedUsername
                                            if (name == "راوتر المنزل" || name.isBlank()) name = found.detectedName
                                        }
                                        detectMsg = "✓ ${found.confidenceLabel}: ${found.detectedName}${if (found.firmwareVersion.isNotBlank()) " (${found.firmwareVersion})" else ""} • ${if (found.useHttps) "HTTPS" else "HTTP"}"
                                    } else {
                                        detectMsg = "تعذر تحديد الموديل تلقائياً — اختره يدوياً من القائمة أو تأكد من الاتصال."
                                    }
                                }
                            }
                        },
                        enabled = !isDetecting,
                        modifier = Modifier.fillMaxWidth().height(42.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, NcColors.CyanGlow.copy(alpha = 0.55f))
                    ) {
                        if (isDetecting) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = NcColors.CyanGlow)
                        } else {
                            Icon(Icons.Rounded.AutoFixHigh, null, modifier = Modifier.size(17.dp), tint = NcColors.CyanGlow)
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (isDetecting) "جارٍ الاكتشاف..." else "اكتشاف الموديل تلقائياً",
                            color = NcColors.CyanGlow,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    detectMsg?.let { msg ->
                        Text(
                            text = msg,
                            color = when {
                                msg.startsWith("✓") -> NcColors.SuccessGreen
                                msg.startsWith("جارٍ") -> NcColors.SkyBlue
                                else -> NcColors.WarningAmber
                            },
                            fontSize = 11.sp
                        )
                    }
                    Text(
                        text = when {
                            model == RouterModelType.DEMO -> "محاكاة كاملة بدون راوتر حقيقي"
                            model.isFullZyxelApi -> "✓ تحكم كامل عبر Zyxel API مباشر${if (model.isGpon) " + قراءة إشارة الألياف GPON" else ""}"
                            else -> "ℹ وضع المتصفح الذكي (فحص الاتصال + دخول تلقائي في صفحة الراوتر)"
                        },
                        color = if (model.isFullZyxelApi) NcColors.SuccessGreen else NcColors.CyanGlow,
                        fontSize = 11.sp
                    )
                }
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("العنوان المحلي (مثال 192.168.1.1)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = remoteHost,
                    onValueChange = { remoteHost = it },
                    label = { Text("الدخول عن بُعد (اختياري: ddns:8443)") },
                    placeholder = { Text("myhome.ddns.net:8443") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (remoteHost.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("استخدام العنوان البعيد عند الاتصال", color = nc.textSecondary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Switch(checked = preferRemote, onCheckedChange = { preferRemote = it })
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("قبول شهادة HTTPS الذاتية للراوتر", color = nc.textSecondary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Switch(checked = trustSelfSignedRemote, onCheckedChange = { trustSelfSignedRemote = it })
                    }
                }
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("اسم المستخدم") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("كلمة مرور الدخول") },
                    singleLine = true,
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPass = !showPass }) {
                            Icon(if (showPass) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("استخدام HTTPS (موصى به لـ Zyxel)", color = nc.textSecondary, fontSize = 12.sp)
                    Switch(checked = useHttps, onCheckedChange = { useHttps = it })
                }
            }
        },
        confirmButton = {
            GradientButton(
                text = "حفظ",
                onClick = {
                    val cleanRemote = remoteHost.trim()
                        .removePrefix("https://")
                        .removePrefix("http://")
                        .trimEnd('/')
                    onSave(
                        RouterProfile(
                            id = existing?.id ?: UUID.randomUUID().toString(),
                            name = name.ifBlank { "راوتر" },
                            modelType = model,
                            host = host.trim().ifBlank { "192.168.1.1" },
                            useHttps = useHttps,
                            username = username.trim().ifBlank { "admin" },
                            password = password,
                            firmwareVersion = detectedFw.ifBlank { if (model == RouterModelType.ZYXEL_VMG3625_T50B) "V550ABTL0b2z" else "" },
                            remoteHost = cleanRemote,
                            trustSelfSignedRemote = trustSelfSignedRemote,
                            preferRemote = if (cleanRemote.isBlank()) false else preferRemote
                        )
                    )
                },
                modifier = Modifier.height(44.dp)
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء", color = nc.textSecondary)
            }
        }
    )

    if (modelMenu) {
        RouterModelPickerDialog(
            selected = model,
            onSelect = { picked ->
                model = picked
                if (existing == null) {
                    host = picked.defaultHost
                    useHttps = picked.defaultHttps
                    username = picked.defaultUser
                }
                modelMenu = false
            },
            onDismiss = { modelMenu = false }
        )
    }
}

@Composable
private fun RouterModelPickerDialog(
    selected: RouterModelType,
    onSelect: (RouterModelType) -> Unit,
    onDismiss: () -> Unit
) {
    val nc = LocalNcColors.current
    var filter by remember { mutableStateOf("GPON") } // ALL, GPON, VDSL
    val filtered = remember(filter) {
        when (filter) {
            "GPON" -> RouterModelType.entries.filter { it.isGpon }
            "VDSL" -> RouterModelType.entries.filter { !it.isGpon && it != RouterModelType.DEMO }
            else -> RouterModelType.entries
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = nc.cardElevatedColor,
        title = {
            Text("اختر موديل الراوتر", color = nc.textPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = filter == "ALL",
                        onClick = { filter = "ALL" },
                        label = { Text("الكل", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = filter == "GPON",
                        onClick = { filter = "GPON" },
                        label = { Text("GPON فايبر", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = filter == "VDSL",
                        onClick = { filter = "VDSL" },
                        label = { Text("VDSL", fontSize = 11.sp) }
                    )
                }

                Column(
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    filtered.forEach { entry ->
                        val isSel = entry == selected
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSelect(entry) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSel) NcColors.ElectricBlue.copy(alpha = 0.22f) else nc.cardColor,
                            border = BorderStroke(
                                1.dp,
                                if (isSel) NcColors.ElectricBlue else nc.cardBorderColor
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                VendorLogoAvatar(
                                    brand = entry.brand,
                                    isDemo = entry == RouterModelType.DEMO,
                                    size = 42.dp,
                                    cornerRadius = 12.dp
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = entry.brand,
                                            color = nc.textPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                        if (entry.isGpon) {
                                            StatusPill(text = "GPON", color = NcColors.CyanGlow)
                                        } else if (entry != RouterModelType.DEMO) {
                                            StatusPill(text = "VDSL", color = NcColors.SoftViolet)
                                        }
                                        Spacer(Modifier.weight(1f))
                                        StatusPill(
                                            text = when {
                                                entry == RouterModelType.DEMO -> "تجربة"
                                                entry.isFullZyxelApi -> "API كامل"
                                                else -> "متصفح ذكي"
                                            },
                                            color = if (entry.isFullZyxelApi) NcColors.SuccessGreen else NcColors.SkyBlue
                                        )
                                    }
                                    Text(
                                        text = entry.label,
                                        color = nc.textSecondary,
                                        fontSize = 11.5.sp
                                    )
                                    if (entry != RouterModelType.DEMO) {
                                        Text(
                                            text = "افتراضي: ${entry.defaultHost} • ${if (entry.defaultHttps) "HTTPS" else "HTTP"} • ${entry.defaultUser}",
                                            color = nc.textSecondary.copy(alpha = 0.72f),
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("إغلاق", color = nc.textSecondary)
            }
        }
    )
}

