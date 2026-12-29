package com.personal.netcontrol.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.netcontrol.data.model.ConnectedDevice
import com.personal.netcontrol.data.model.DeviceConnectionType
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
    onBack: (() -> Unit)? = null
) {
    val nc = LocalNcColors.current
    var tabIndex by remember { mutableIntStateOf(0) }
    var renameTarget by remember { mutableStateOf<ConnectedDevice?>(null) }
    var blockConfirm by remember { mutableStateOf<ConnectedDevice?>(null) }
    var showAddMac by remember { mutableStateOf(false) }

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
                    "الأجهزة الحالية (${state.devices.size})",
                    "المحظورون (${state.blockedMacs.size})"
                ),
                selectedIndex = tabIndex,
                onSelect = { tabIndex = it }
            )
        }

        if (tabIndex == 0) {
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
                        onRename = { renameTarget = device },
                        onToggleAlert = { onToggleAlert(device.macAddress) },
                        onBlock = { blockConfirm = device }
                    )
                }
            }
        } else {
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

@Composable
private fun DeviceCard(
    device: ConnectedDevice,
    displayName: String,
    isAlertOn: Boolean,
    onRename: () -> Unit,
    onToggleAlert: () -> Unit,
    onBlock: () -> Unit
) {
    val nc = LocalNcColors.current
    val badgeIcon = when (device.connectionType) {
        DeviceConnectionType.LAN -> Icons.Rounded.Tv
        DeviceConnectionType.WIFI_5 -> Icons.Rounded.Smartphone
        DeviceConnectionType.WIFI_24 -> Icons.Rounded.Devices
        DeviceConnectionType.UNKNOWN -> Icons.Rounded.DeviceUnknown
    }
    val badgeColor = when (device.connectionType) {
        DeviceConnectionType.WIFI_5 -> NcColors.SoftViolet
        DeviceConnectionType.WIFI_24 -> NcColors.SkyBlue
        DeviceConnectionType.LAN -> NcColors.CyanGlow
        DeviceConnectionType.UNKNOWN -> nc.textSecondary
    }

    GlassCard(cornerRadius = 22.dp, contentPadding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(badgeIcon, badgeColor, size = 46.dp, cornerRadius = 15.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(displayName, color = nc.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(Modifier.height(2.dp))
                StatusPill(device.connectionType.label, badgeColor)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            MetaChip("IP", device.ipAddress, Modifier.weight(0.9f))
            MetaChip("MAC", device.macAddress.uppercase(), Modifier.weight(1.3f))
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Button(
                onClick = onBlock,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = NcColors.DangerRose),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                modifier = Modifier.height(38.dp)
            ) {
                Icon(Icons.Rounded.Block, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("حظر", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = onRename) {
                    Icon(Icons.Rounded.Edit, null, tint = NcColors.SkyBlue, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("تسمية", color = NcColors.SkyBlue, fontSize = 12.sp)
                }
                IconButton(onClick = onToggleAlert, modifier = Modifier.size(38.dp)) {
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
        Text(value, color = nc.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        Text(label, color = nc.textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}
