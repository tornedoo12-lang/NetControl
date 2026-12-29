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
import com.personal.netcontrol.data.model.DnsCatalog
import com.personal.netcontrol.data.model.DnsCategory
import com.personal.netcontrol.data.model.DnsConfig
import com.personal.netcontrol.ui.components.*
import com.personal.netcontrol.ui.theme.LocalNcColors
import com.personal.netcontrol.ui.theme.NcColors
import com.personal.netcontrol.viewmodel.AppUiState

@Composable
fun DnsScreen(
    state: AppUiState,
    onRefresh: () -> Unit,
    onApplyDns: (DnsConfig) -> Unit,
    onBack: () -> Unit
) {
    val nc = LocalNcColors.current
    var showCustomDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenTopBar(
                title = "إعدادات DNS",
                onBack = onBack,
                actions = {
                    RoundIconButton(Icons.Rounded.Edit, tint = NcColors.SkyBlue, onClick = { showCustomDialog = true })
                    RoundIconButton(Icons.Rounded.Refresh, onClick = onRefresh)
                }
            )
        }

        // Current DNS
        item {
            GlassCard(cornerRadius = 22.dp, contentPadding = 16.dp) {
                Text("القيم الحالية", color = nc.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                DnsValueRow("DNS الأساسي", state.dnsConfig.primary, NcColors.SkyBlue)
                Spacer(Modifier.height(8.dp))
                DnsValueRow("DNS الثانوي", state.dnsConfig.secondary, NcColors.SoftViolet)
            }
        }

        DnsCategory.entries.forEach { category ->
            val tint = when (category) {
                DnsCategory.FAMILY -> NcColors.DangerRose
                DnsCategory.FAST -> NcColors.ElectricBlue
                DnsCategory.GAMING -> NcColors.RoyalViolet
                DnsCategory.SECURITY -> NcColors.WarningAmber
            }
            val icon = when (category) {
                DnsCategory.FAMILY -> Icons.Rounded.FamilyRestroom
                DnsCategory.FAST -> Icons.Rounded.Bolt
                DnsCategory.GAMING -> Icons.Rounded.SportsEsports
                DnsCategory.SECURITY -> Icons.Rounded.VerifiedUser
            }

            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                ) {
                    Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
                    Text(category.title, color = nc.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }

            items(DnsCatalog.presets.filter { it.category == category }) { preset ->
                val isActive = state.dnsConfig.primary == preset.primary
                GlassCard(cornerRadius = 18.dp, contentPadding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(icon, tint, size = 40.dp, cornerRadius = 12.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(preset.name, color = nc.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("${preset.primary} / ${preset.secondary}", color = nc.textSecondary, fontSize = 11.sp)
                            Text(preset.note, color = tint.copy(alpha = 0.9f), fontSize = 10.sp)
                        }
                        if (isActive) {
                            StatusPill("مطبّق", NcColors.SuccessGreen)
                        } else {
                            Button(
                                onClick = { onApplyDns(DnsConfig(preset.primary, preset.secondary)) },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = tint.copy(alpha = 0.22f)),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier.height(36.dp)
                            ) {
                                Text("تطبيق", color = tint, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCustomDialog) {
        var primary by remember { mutableStateOf(state.dnsConfig.primary) }
        var secondary by remember { mutableStateOf(state.dnsConfig.secondary) }
        AlertDialog(
            onDismissRequest = { showCustomDialog = false },
            containerColor = nc.cardElevatedColor,
            title = { Text("تعديل DNS يدوياً", color = nc.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = primary,
                        onValueChange = { primary = it },
                        label = { Text("DNS الأساسي (مثال 1.1.1.1)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = secondary,
                        onValueChange = { secondary = it },
                        label = { Text("DNS الثانوي (مثال 1.0.0.1)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (primary.isNotBlank()) {
                        onApplyDns(DnsConfig(primary.trim(), secondary.trim()))
                    }
                    showCustomDialog = false
                }) {
                    Text("تطبيق", color = NcColors.SkyBlue, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomDialog = false }) { Text("إلغاء", color = nc.textSecondary) }
            }
        )
    }
}

@Composable
private fun DnsValueRow(label: String, value: String, color: Color) {
    val nc = LocalNcColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(nc.cardElevatedColor)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = nc.textSecondary, fontSize = 12.sp)
        Text(value, color = color, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}
