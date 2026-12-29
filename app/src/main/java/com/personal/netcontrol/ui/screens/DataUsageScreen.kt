package com.personal.netcontrol.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.netcontrol.ui.components.*
import com.personal.netcontrol.ui.theme.LocalNcColors
import com.personal.netcontrol.ui.theme.NcColors
import com.personal.netcontrol.viewmodel.AppUiState

@Composable
fun DataUsageScreen(
    state: AppUiState,
    onRefresh: () -> Unit,
    onSetQuota: (Double) -> Unit,
    onBack: () -> Unit
) {
    val nc = LocalNcColors.current
    val context = LocalContext.current
    val usage = state.phoneUsage
    var showQuotaDialog by remember { mutableStateOf(false) }

    val totalGb = usage.grandTotalBytes / 1_073_741_824.0
    val ratio = (totalGb / state.quotaGb.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)

    LaunchedEffect(Unit) { onRefresh() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenTopBar(
                title = "استهلاك هذا الهاتف",
                onBack = onBack,
                actions = { RoundIconButton(Icons.Rounded.Refresh, onRefresh) }
            )
        }

        if (!usage.permissionGranted) {
            item {
                GlassCard(cornerRadius = 22.dp, contentPadding = 18.dp) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        IconBadge(Icons.Rounded.DataUsage, NcColors.WarningAmber, size = 48.dp)
                        Text("مطلوب صلاحية عرض الاستهلاك", color = nc.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text(
                            "لعرض استهلاك هذا الهاتف من الواي فاي وبيانات الموبايل خلال الشهر، فعّل صلاحية \"إمكانية الوصول للاستخدام\".",
                            color = nc.textSecondary,
                            fontSize = 12.sp
                        )
                        GradientButton(
                            text = "فتح إعدادات الصلاحية",
                            icon = Icons.Rounded.Settings,
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        item {
            GlassCard(cornerRadius = 24.dp, contentPadding = 22.dp) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(180.dp)) {
                        Canvas(modifier = Modifier.size(168.dp)) {
                            drawArc(
                                color = Color.White.copy(alpha = 0.08f),
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                style = Stroke(width = 18.dp.toPx(), cap = StrokeCap.Round)
                            )
                            drawArc(
                                brush = Brush.sweepGradient(listOf(NcColors.ElectricBlue, NcColors.RoyalViolet, NcColors.CyanGlow)),
                                startAngle = -90f,
                                sweepAngle = (ratio * 360f).coerceAtLeast(6f),
                                useCenter = false,
                                style = Stroke(width = 18.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("${"%.2f".format(totalGb)} GB", color = nc.textPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                            Text("من ${state.quotaGb.toInt()} GB", color = nc.textSecondary, fontSize = 12.sp)
                        }
                    }

                    OutlinedButton(
                        onClick = { showQuotaDialog = true },
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.Tune, null, tint = NcColors.SkyBlue, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("تحديد حجم الباقة", color = NcColors.SkyBlue, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item {
            GlassCard(cornerRadius = 20.dp, contentPadding = 16.dp) {
                Text("تفصيل استهلاك الشهر الحالي", color = nc.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(Modifier.height(12.dp))
                UsageRow("واي فاي", usage.wifiTotalBytes, usage.wifiDownloadBytes, usage.wifiUploadBytes, NcColors.ElectricBlue)
                Spacer(Modifier.height(10.dp))
                UsageRow("بيانات الموبايل", usage.mobileTotalBytes, usage.mobileDownloadBytes, usage.mobileUploadBytes, NcColors.SoftViolet)
            }
        }

        item {
            GlassCard(cornerRadius = 18.dp, contentPadding = 14.dp) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    IconBadge(Icons.Rounded.Info, NcColors.CyanGlow, size = 36.dp)
                    Text(
                        "ملاحظة واضحة: هذه الأرقام تقيس استهلاك هاتفك فقط عبر نظام أندرويد، وليس استهلاك بقية أجهزة المنزل.",
                        color = nc.textSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        }

        val wanUsage = state.routerWanUsage
        item {
            GlassCard(cornerRadius = 22.dp, contentPadding = 18.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        IconBadge(
                            Icons.Rounded.Router,
                            if (state.isConnected) NcColors.CyanGlow else nc.textSecondary,
                            size = 40.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "استهلاك خط الراوتر (WAN)",
                                color = nc.textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.5.sp
                            )
                            Text(
                                if (!state.isConnected) {
                                    "غير متصل بالراوتر — منفصل عن استهلاك الهاتف"
                                } else {
                                    "منفصل عن استهلاك الهاتف${if (wanUsage?.ifaceName.orEmpty().isNotBlank()) " • ${wanUsage?.ifaceName}" else ""}"
                                },
                                color = nc.textSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                    if (!state.isConnected) {
                        Text(
                            "اتصل بالراوتر لقراءة عدادات خط WAN الحالية.",
                            color = nc.textSecondary,
                            fontSize = 12.sp
                        )
                    } else if (wanUsage != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("تنزيل (RX)", color = nc.textSecondary, fontSize = 11.sp)
                                Text(formatBytes(wanUsage.rxBytes), color = NcColors.CyanGlow, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("رفع (TX)", color = nc.textSecondary, fontSize = 11.sp)
                                Text(formatBytes(wanUsage.txBytes), color = NcColors.RoyalViolet, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                        }
                        if (wanUsage.deltaRxBytes > 0L || wanUsage.deltaTxBytes > 0L) {
                            val ageLabel = wanUsage.prevUpdatedAtMs?.let { ts ->
                                val diffSec = ((wanUsage.updatedAtMs - ts) / 1000L).coerceAtLeast(0L)
                                when {
                                    diffSec < 60 -> " (قبل ${diffSec} ث)"
                                    diffSec < 3600 -> " (قبل ${diffSec / 60} د)"
                                    diffSec < 86400 -> " (قبل ${diffSec / 3600} س)"
                                    else -> " (قبل ${diffSec / 86400} ي)"
                                }
                            }.orEmpty()
                            Text(
                                "منذ آخر قراءة$ageLabel: ↓ ${formatBytes(wanUsage.deltaRxBytes)} • ↑ ${formatBytes(wanUsage.deltaTxBytes)}",
                                color = nc.textSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                        when {
                            wanUsage.rebootDetected -> Text(
                                "↻ تم رصد إعادة تشغيل الراوتر (تصفير العدادات).",
                                color = NcColors.WarningAmber,
                                fontSize = 11.sp
                            )
                            wanUsage.wrapDetected -> Text(
                                "↻ تم احتساب التفاف عداد 32-bit تلقائياً.",
                                color = NcColors.SkyBlue,
                                fontSize = 11.sp
                            )
                        }
                    } else {
                        Text(
                            "عدادات خط WAN غير متاحة من هذا الراوتر حالياً.",
                            color = nc.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }

    if (showQuotaDialog) {
        var input by remember { mutableStateOf(state.quotaGb.toInt().toString()) }
        AlertDialog(
            onDismissRequest = { showQuotaDialog = false },
            containerColor = nc.cardElevatedColor,
            title = { Text("حجم الباقة الشهرية (GB)", color = nc.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.filter { c -> c.isDigit() } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val v = input.toDoubleOrNull()
                    if (v != null && v > 0) onSetQuota(v)
                    showQuotaDialog = false
                }) {
                    Text("حفظ", color = NcColors.SkyBlue, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showQuotaDialog = false }) { Text("إلغاء", color = nc.textSecondary) }
            }
        )
    }
}

@Composable
private fun UsageRow(title: String, total: Long, down: Long, up: Long, color: Color) {
    val nc = LocalNcColors.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        IconBadge(if (title == "واي فاي") Icons.Rounded.Wifi else Icons.Rounded.CellTower, color, size = 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = nc.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text("تحميل: ${formatBytes(down)} • رفع: ${formatBytes(up)}", color = nc.textSecondary, fontSize = 11.sp)
        }
        Text(formatBytes(total), color = color, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

private fun formatBytes(bytes: Long): String {
    return when {
        bytes >= 1_073_741_824L -> "${"%.2f".format(bytes / 1_073_741_824.0)} GB"
        bytes >= 1_048_576L -> "${"%.1f".format(bytes / 1_048_576.0)} MB"
        bytes >= 1024L -> "${"%.1f".format(bytes / 1024.0)} KB"
        else -> "$bytes B"
    }
}
