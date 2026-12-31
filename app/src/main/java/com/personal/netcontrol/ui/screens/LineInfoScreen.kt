package com.personal.netcontrol.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.netcontrol.ui.components.*
import com.personal.netcontrol.ui.theme.LocalNcColors
import com.personal.netcontrol.ui.theme.NcColors
import com.personal.netcontrol.viewmodel.AppUiState

@Composable
fun LineInfoScreen(
    state: AppUiState,
    onRefresh: () -> Unit,
    onBack: () -> Unit
) {
    val nc = LocalNcColors.current
    val dsl = state.dslInfo
    androidx.compose.runtime.LaunchedEffect(Unit) { onRefresh() }
    val stars = (dsl.qualityPercent / 20).coerceIn(1, 5)
    val qColor = when {
        dsl.qualityPercent >= 85 -> NcColors.SuccessGreen
        dsl.qualityPercent >= 60 -> NcColors.WarningAmber
        else -> NcColors.DangerRose
    }

    val advisorText = when {
        dsl.snrDownDb >= 15.0 && dsl.crcDown < 50 -> "الخط مستقر وممتاز جداً! هامش الضوضاء (SNR) مرتفع وأخطاء CRC شبه معدومة."
        dsl.snrDownDb >= 10.0 -> "الخط جيد، لكن إن لاحظت تقطيعاً بسيطاً تأكد من جودة سلك التليفون والسبليتر."
        dsl.snrDownDb > 0.0 -> "هامش الضوضاء منخفض — يفضّل فحص وصلة السلك الأرضي أو التواصل مع مزود الخدمة."
        dsl.downRateMbps > 0.0 -> "الخط متصل ومستقر بسرعة ${"%.1f".format(dsl.downRateMbps)} / ${"%.1f".format(dsl.upRateMbps)} Mbps."
        else -> "اضغط تحديث لقراءة بيانات خط VDSL من الراوتر."
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenTopBar(
                title = "معلومات الخط (VDSL2)",
                onBack = onBack,
                actions = { RoundIconButton(Icons.Rounded.Refresh, onRefresh) }
            )
        }

        // Quality hero card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = Color.Transparent
            ) {
                Column(
                    modifier = Modifier
                        .background(
                            Brush.linearGradient(
                                listOf(qColor.copy(alpha = 0.25f), NcColors.MidnightCard)
                            )
                        )
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("جودة الخط", color = nc.textSecondary, fontSize = 12.sp)
                            Text(dsl.qualityLabel, color = nc.textPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                repeat(5) { i ->
                                    Icon(
                                        Icons.Rounded.Star,
                                        null,
                                        tint = if (i < stars) qColor else nc.textSecondary.copy(alpha = 0.3f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        Text("${dsl.qualityPercent}%", color = qColor, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    }
                    LinearProgressIndicator(
                        progress = { (dsl.qualityPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(50)),
                        color = qColor,
                        trackColor = Color.White.copy(alpha = 0.1f)
                    )
                    Text(advisorText, color = nc.textPrimary.copy(alpha = 0.88f), fontSize = 12.sp)
                }
            }
        }

        // Status card (clean stacked lines so modulation & uptime never clip or scramble)
        item {
            GlassCard(cornerRadius = 20.dp, contentPadding = 14.dp) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    IconBadge(Icons.Rounded.CheckCircle, NcColors.SuccessGreen)
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("حالة الخط: ${dsl.status}", color = nc.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(dsl.modulation, color = nc.textSecondary, fontSize = 11.5.sp)
                        }
                        Text("مدة التشغيل: ${dsl.uptime}", color = NcColors.CyanGlow, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        item { SectionTitle("سرعة الخط (Mbps)") }
        item {
            GlassCard(cornerRadius = 22.dp, contentPadding = 14.dp) {
                LineMetricRow("التحميل الحالي (Download)", "${"%.1f".format(dsl.downRateMbps)} Mbps", Icons.Rounded.ArrowDownward, NcColors.CyanGlow)
                Spacer(Modifier.height(10.dp))
                LineMetricRow("الرفع الحالي (Upload)", "${"%.1f".format(dsl.upRateMbps)} Mbps", Icons.Rounded.ArrowUpward, NcColors.SoftViolet)
                Spacer(Modifier.height(10.dp))
                if (dsl.maxDownMbps > 0.0 || dsl.maxUpMbps > 0.0) {
                    LineMetricRow(
                        "أقصى سرعة يتحملها الخط",
                        "${"%.1f".format(dsl.maxDownMbps)} / ${"%.1f".format(dsl.maxUpMbps)} Mbps",
                        Icons.Rounded.Speed,
                        NcColors.SkyBlue
                    )
                } else {
                    LineMetricRow(
                        "أقصى سرعة يتحملها الخط",
                        "غير متاح بالفيرموير",
                        Icons.Rounded.Speed,
                        nc.textSecondary,
                        isArabicValue = true
                    )
                }
            }
        }

        item { SectionTitle("SNR / الضوضاء والأخطاء (Down / Up)") }
        item {
            GlassCard(cornerRadius = 22.dp, contentPadding = 14.dp) {
                LineMetricRow("هامش الضوضاء (SNR Margin)", "${dsl.snrDownDb} / ${dsl.snrUpDb} dB", Icons.Rounded.GraphicEq, NcColors.WarningAmber)
                Spacer(Modifier.height(10.dp))
                LineMetricRow("التوهين (Attenuation)", "${dsl.attnDownDb} / ${dsl.attnUpDb} dB", Icons.Rounded.SignalCellularAlt, NcColors.SkyBlue)
                Spacer(Modifier.height(10.dp))
                LineMetricRow("أخطاء CRC", "${dsl.crcDown} / ${dsl.crcUp}", Icons.Rounded.ErrorOutline, NcColors.DangerRose)
                Spacer(Modifier.height(10.dp))
                LineMetricRow("أخطاء FEC", "${dsl.fecDown} / ${dsl.fecUp}", Icons.Rounded.WarningAmber, NcColors.WarningAmber)
                Spacer(Modifier.height(10.dp))
                LineMetricRow("أخطاء HEC", "${dsl.hecDown} / ${dsl.hecUp}", Icons.Rounded.BugReport, NcColors.SoftViolet)
            }
        }

        item { SectionTitle("تفاصيل إضافية (Down / Up)") }
        item {
            GlassCard(cornerRadius = 20.dp, contentPadding = 14.dp) {
                LineMetricRow("نوع القناة (Data Path)", dsl.channelType, Icons.Rounded.LinearScale, NcColors.SoftViolet)
                if (dsl.outputPowerDownDbm > 0.0 || dsl.outputPowerUpDbm > 0.0) {
                    Spacer(Modifier.height(10.dp))
                    LineMetricRow(
                        "طاقة الإرسال (Output Power)",
                        "${dsl.outputPowerDownDbm} / ${dsl.outputPowerUpDbm} dBm",
                        Icons.Rounded.Bolt,
                        NcColors.CyanGlow
                    )
                }
                if (dsl.capacityPercentDown > 0 || dsl.capacityPercentUp > 0) {
                    Spacer(Modifier.height(10.dp))
                    LineMetricRow(
                        "نسبة استغلال الخط (Capacity)",
                        "${dsl.capacityPercentDown}% / ${dsl.capacityPercentUp}%",
                        Icons.Rounded.PieChart,
                        NcColors.SuccessGreen
                    )
                }
                if (dsl.annexMode.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    LineMetricRow("نظام Annex", dsl.annexMode, Icons.Rounded.Tune, NcColors.SkyBlue)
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
                                    "غير متصل بالراوتر"
                                } else {
                                    "عدادات خط WAN${if (wanUsage?.ifaceName.orEmpty().isNotBlank()) " • ${wanUsage?.ifaceName}" else ""}"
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
                                Text(formatWanBytes(wanUsage.rxBytes), color = NcColors.CyanGlow, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("رفع (TX)", color = nc.textSecondary, fontSize = 11.sp)
                                Text(formatWanBytes(wanUsage.txBytes), color = NcColors.RoyalViolet, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                        }
                        if (wanUsage.deltaRxBytes > 0L || wanUsage.deltaTxBytes > 0L) {
                            Text(
                                "منذ آخر قراءة: ↓ ${formatWanBytes(wanUsage.deltaRxBytes)} • ↑ ${formatWanBytes(wanUsage.deltaTxBytes)}",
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
}

private fun formatWanBytes(bytes: Long): String {
    val b = bytes.coerceAtLeast(0L).toDouble()
    return when {
        b >= 1_073_741_824.0 -> "${"%.2f".format(b / 1_073_741_824.0)} GB"
        b >= 1_048_576.0 -> "${"%.1f".format(b / 1_048_576.0)} MB"
        b >= 1_024.0 -> "${"%.0f".format(b / 1_024.0)} KB"
        else -> "${bytes.coerceAtLeast(0L)} B"
    }
}

@Composable
private fun LineMetricRow(
    label: String,
    value: String,
    icon: ImageVector,
    tint: Color,
    isArabicValue: Boolean = false
) {
    val nc = LocalNcColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconBadge(icon, tint, size = 36.dp, cornerRadius = 11.dp)
        Spacer(Modifier.width(10.dp))
        Text(label, color = nc.textSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
        if (isArabicValue) {
            Text(value, color = tint, fontWeight = FontWeight.Medium, fontSize = 12.sp)
        } else {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(value, color = nc.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
    }
}
