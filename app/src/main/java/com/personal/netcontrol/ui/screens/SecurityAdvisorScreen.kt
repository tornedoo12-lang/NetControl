package com.personal.netcontrol.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.netcontrol.ui.components.*
import com.personal.netcontrol.ui.theme.LocalNcColors
import com.personal.netcontrol.ui.theme.NcColors
import com.personal.netcontrol.viewmodel.AppUiState

internal enum class AdviceCategory(val label: String) {
    SPEED("جودة الإنترنت"),
    SECURITY("أمان الراوتر")
}

internal enum class AdviceSeverity(val label: String, val sortOrder: Int) {
    CRITICAL("عاجل", 0),
    IMPROVE("تحسين", 1),
    TIP("نصيحة", 2),
    GOOD("سليم", 3)
}

internal data class AdvisorItem(
    val id: String,
    val title: String,
    val detail: String,
    val category: AdviceCategory,
    val severity: AdviceSeverity,
    val icon: ImageVector,
    val actionLabel: String? = null,
    val actionRoute: String? = null
)

internal data class AdvisorReport(
    val overallScore: Int,
    val speedScore: Int,
    val securityScore: Int,
    val items: List<AdvisorItem>,
    val actionCount: Int
)

internal fun computeRouterAdvice(state: AppUiState): AdvisorReport = buildAdvisorReport(state)

private fun buildAdvisorReport(state: AppUiState): AdvisorReport {
    val items = mutableListOf<AdvisorItem>()
    var speedScore = 100
    var securityScore = 100

    val fw = state.firewallConfig
    val mgmt = state.mgmtServices
    val dsl = state.dslInfo
    val w24 = state.wifi24
    val w5 = state.wifi5
    val dns = state.dnsConfig
    val router = state.activeRouter

    // ─── SECURITY CHECKS ──────────────────────────────────────────────────

    if (!fw.enabled || fw.level.equals("Off", ignoreCase = true)) {
        securityScore -= 28
        items += AdvisorItem(
            id = "fw_off",
            title = "الجدار الناري (Firewall) معطّل",
            detail = "تفعيل الجدار الناري على مستوى Medium أو High يحمي شبكتك من محاولات المسح والهجمات الخارجية.",
            category = AdviceCategory.SECURITY,
            severity = AdviceSeverity.CRITICAL,
            icon = Icons.Rounded.Shield,
            actionLabel = "تفعيل الحماية",
            actionRoute = "firewall"
        )
    } else if (fw.level.equals("Low", ignoreCase = true)) {
        securityScore -= 8
        items += AdvisorItem(
            id = "fw_low",
            title = "مستوى الجدار الناري منخفض (Low)",
            detail = "يُنصح برفعه إلى Medium أو High لتوازن ممتاز بين الأمان وعدم التأثير على الألعاب أو التصفح.",
            category = AdviceCategory.SECURITY,
            severity = AdviceSeverity.IMPROVE,
            icon = Icons.Rounded.Shield,
            actionLabel = "فتح الجدار الناري",
            actionRoute = "firewall"
        )
    } else {
        items += AdvisorItem(
            id = "fw_ok",
            title = "الجدار الناري مفعّل (${fw.level})",
            detail = "مستوى الحماية الحالي مناسب لحماية الشبكة من التهديدات الشائعة.",
            category = AdviceCategory.SECURITY,
            severity = AdviceSeverity.GOOD,
            icon = Icons.Rounded.VerifiedUser
        )
    }

    if (!fw.dosProtection) {
        securityScore -= 12
        items += AdvisorItem(
            id = "dos_off",
            title = "حماية DoS غير مفعّلة",
            detail = "فعّل الحماية ضد هجمات حجب الخدمة (DoS) لمنع بطء أو سقوط الراوتر عند الضغط الخارجي.",
            category = AdviceCategory.SECURITY,
            severity = AdviceSeverity.IMPROVE,
            icon = Icons.Rounded.Security,
            actionLabel = "تفعيل DoS",
            actionRoute = "firewall"
        )
    }

    if (!fw.denyPingWan || mgmt.pingWan) {
        securityScore -= 7
        items += AdvisorItem(
            id = "ping_wan",
            title = "الرد على Ping من الإنترنت مفتوح",
            detail = "منع استجابة Ping من WAN يخفي عنوانك عن برامج الفحص التلقائي على الإنترنت.",
            category = AdviceCategory.SECURITY,
            severity = AdviceSeverity.IMPROVE,
            icon = Icons.Rounded.VisibilityOff,
            actionLabel = "إغلاق Ping",
            actionRoute = "firewall"
        )
    }

    if (!fw.ipv6Firewall) {
        securityScore -= 8
        items += AdvisorItem(
            id = "ipv6_fw_off",
            title = "جدار الحماية لـ IPv6 معطّل",
            detail = "في حال توفر IPv6 من مزود الخدمة، يُنصح بتفعيل جدار الحماية الخاص به لحماية أجهزتك.",
            category = AdviceCategory.SECURITY,
            severity = AdviceSeverity.IMPROVE,
            icon = Icons.Rounded.Shield,
            actionLabel = "إعدادات الحماية",
            actionRoute = "firewall"
        )
    }

    if (w24.wpsEnabled || w5.wpsEnabled) {
        securityScore -= 18
        val bands = buildList {
            if (w24.wpsEnabled) add("2.4GHz")
            if (w5.wpsEnabled) add("5GHz")
        }.joinToString(" و ")
        items += AdvisorItem(
            id = "wps_on",
            title = "ثغرة WPS مفعّلة ($bands)",
            detail = "ميزة WPS قابلة للاختراق بتجربة أرقام PIN. إيقافها يرفع أمان الواي فاي بشكل كبير.",
            category = AdviceCategory.SECURITY,
            severity = AdviceSeverity.CRITICAL,
            icon = Icons.Rounded.Warning,
            actionLabel = "إيقاف WPS",
            actionRoute = "wifi"
        )
    } else {
        items += AdvisorItem(
            id = "wps_off",
            title = "ميزة WPS معطّلة",
            detail = "إعداد ممتاز يمنع محاولات الاتصال العشوائي بشبكة الواي فاي.",
            category = AdviceCategory.SECURITY,
            severity = AdviceSeverity.GOOD,
            icon = Icons.Rounded.CheckCircle
        )
    }

    val minWifiPassLen = listOfNotNull(
        w24.password.takeIf { it.isNotBlank() && w24.enabled }?.length,
        w5.password.takeIf { it.isNotBlank() && w5.enabled }?.length
    ).minOrNull()
    if (minWifiPassLen != null && minWifiPassLen < 10) {
        securityScore -= 14
        items += AdvisorItem(
            id = "wifi_pw_weak",
            title = "كلمة مرور الواي فاي قصيرة ($minWifiPassLen أحرف)",
            detail = "استخدم كلمة مرور 12 حرفاً على الأقل تضم حروفاً كبيرة وصغيرة وأرقاماً ورموزاً.",
            category = AdviceCategory.SECURITY,
            severity = AdviceSeverity.CRITICAL,
            icon = Icons.Rounded.Key,
            actionLabel = "تغيير كلمة المرور",
            actionRoute = "wifi"
        )
    } else if (minWifiPassLen != null) {
        items += AdvisorItem(
            id = "wifi_pw_ok",
            title = "طول كلمة مرور الواي فاي جيد ($minWifiPassLen+ أحرف)",
            detail = "الاستمرار بتحديثها دورياً يبقي شبكتك محمية.",
            category = AdviceCategory.SECURITY,
            severity = AdviceSeverity.GOOD,
            icon = Icons.Rounded.Lock
        )
    }

    if (router != null && router.password.isNotEmpty() && router.password.length < 10) {
        securityScore -= 10
        items += AdvisorItem(
            id = "admin_pw_short",
            title = "كلمة مرور لوحة الراوتر قصيرة",
            detail = "يفضّل أن تكون كلمة مرور إدارة الراوتر طويلة وفريدة (12 حرفاً فأكثر) خصوصاً مع الوصول عن بُعد.",
            category = AdviceCategory.SECURITY,
            severity = AdviceSeverity.IMPROVE,
            icon = Icons.Rounded.AdminPanelSettings,
            actionLabel = "فتح صفحة الراوتر",
            actionRoute = "web"
        )
    }

    if (mgmt.telnetLan || mgmt.sshLan) {
        val svcs = buildList {
            if (mgmt.telnetLan) add("Telnet")
            if (mgmt.sshLan) add("SSH")
        }.joinToString(" / ")
        securityScore -= if (mgmt.telnetLan) 14 else 6
        items += AdvisorItem(
            id = "remote_cli",
            title = "خدمات إدارة مفتوحة ($svcs)",
            detail = "Telnet غير مشفّر ويُنصح بإيقافه دائماً، وكذلك إيقاف SSH إن لم تكن تستخدمه فعلياً.",
            category = AdviceCategory.SECURITY,
            severity = if (mgmt.telnetLan) AdviceSeverity.CRITICAL else AdviceSeverity.TIP,
            icon = Icons.Rounded.Terminal,
            actionLabel = "إدارة الخدمات",
            actionRoute = "system_services"
        )
    }

    if (mgmt.httpsWan && (mgmt.httpsPort == 443 || mgmt.httpsPort == 80)) {
        securityScore -= 8
        items += AdvisorItem(
            id = "wan_default_port",
            title = "الوصول عن بُعد يعمل على منفذ افتراضي (${mgmt.httpsPort})",
            detail = "نقل منفذ HTTPS الخارجي إلى رقم غير شائع (مثل 8443 أو رقم عشوائي فوق 10000) يقلل محاولات الفحص العشوائي.",
            category = AdviceCategory.SECURITY,
            severity = AdviceSeverity.IMPROVE,
            icon = Icons.Rounded.Public,
            actionLabel = "تغيير المنفذ",
            actionRoute = "system_services"
        )
    } else if (mgmt.httpsWan) {
        items += AdvisorItem(
            id = "wan_trust_domain",
            title = "توصية Zyxel للوصول عن بُعد (Trust Domain)",
            detail = "حسب دليل Zyxel الرسمي (قسم 37.3): إذا كانت قائمة Trust Domain فارغة مع تفعيل HTTPS من WAN، يمكن لأي IP عام الوصول لصفحة الدخول — يُفضّل حصرها أو إغلاق الوصول عند عدم الحاجة.",
            category = AdviceCategory.SECURITY,
            severity = AdviceSeverity.TIP,
            icon = Icons.Rounded.AdminPanelSettings,
            actionLabel = "إدارة الخدمات",
            actionRoute = "system_services"
        )
        items += AdvisorItem(
            id = "wan_custom_port",
            title = "الوصول عن بُعد عبر HTTPS مخصّص (${mgmt.httpsPort})",
            detail = "استخدام HTTPS مع منفذ غير افتراضي خطوة ممتازة.",
            category = AdviceCategory.SECURITY,
            severity = AdviceSeverity.GOOD,
            icon = Icons.Rounded.Https
        )
    }

    if (router != null && !router.useHttps) {
        securityScore -= 12
        items += AdvisorItem(
            id = "app_http",
            title = "الاتصال بالراوتر يتم عبر HTTP غير مشفّر",
            detail = "فعّل HTTPS من إعدادات اتصال الراوتر لتشفير الجلسة وكلمة المرور أثناء الإرسال.",
            category = AdviceCategory.SECURITY,
            severity = AdviceSeverity.CRITICAL,
            icon = Icons.Rounded.NoEncryption
        )
    }

    val unisolatedGuests = state.guestWifis.filter { it.enabled && !it.isolation }
    if (unisolatedGuests.isNotEmpty()) {
        securityScore -= 10
        items += AdvisorItem(
            id = "guest_unisolated",
            title = "شبكة ضيوف بدون عزل (Isolation)",
            detail = "يوجد ${unisolatedGuests.size} شبكة ضيوف تسمح برؤية أجهزة الشبكة الرئيسية. فعّل العزل لحماية خصوصيتك.",
            category = AdviceCategory.SECURITY,
            severity = AdviceSeverity.IMPROVE,
            icon = Icons.Rounded.WifiTethering,
            actionLabel = "إعداد شبكة الضيوف",
            actionRoute = "guest_wifi"
        )
    }

    val activeNatCount = state.natRules.count { it.enabled }
    if (activeNatCount > 0) {
        items += AdvisorItem(
            id = "nat_open",
            title = "يوجد $activeNatCount منفذ مفتوح (Port Forwarding)",
            detail = "راجع المنافذ المفتوحة بانتظام وأغلق أي قاعدة لا تحتاجها لتقليل مساحة الهجوم.",
            category = AdviceCategory.SECURITY,
            severity = AdviceSeverity.TIP,
            icon = Icons.Rounded.SwapHoriz,
            actionLabel = "مراجعة المنافذ",
            actionRoute = "nat"
        )
    }

    if (state.devices.size > 0 && state.blockedMacs.isEmpty() && state.alertMacs.isEmpty()) {
        items += AdvisorItem(
            id = "device_alerts",
            title = "راقب الأجهزة الجديدة على شبكتك",
            detail = "فعّل تنبيهات الأجهزة أو استخدم أسماء مخصصة لتمييز أي جهاز غريب بسرعة.",
            category = AdviceCategory.SECURITY,
            severity = AdviceSeverity.TIP,
            icon = Icons.Rounded.Devices,
            actionLabel = "مراجعة الأجهزة",
            actionRoute = "devices"
        )
    }

    // ─── INTERNET QUALITY & SPEED CHECKS ──────────────────────────────────

    val snrDown = dsl.snrDownDb
    if (snrDown > 0.0) {
        when {
            snrDown < 8.0 -> {
                speedScore -= 25
                items += AdvisorItem(
                    id = "snr_low",
                    title = "هامش الضوضاء (SNR) منخفض (${"%.1f".format(snrDown)} dB)",
                    detail = "الخط معرّض لتقطيع. تأكد من سلامة الفلتر (Splitter)، تقصير سلك الهاتف، وتفادي الوصلات اليدوية.",
                    category = AdviceCategory.SPEED,
                    severity = AdviceSeverity.CRITICAL,
                    icon = Icons.AutoMirrored.Rounded.ShowChart,
                    actionLabel = "تفاصيل الخط",
                    actionRoute = "line_info"
                )
            }
            snrDown < 12.0 -> {
                speedScore -= 10
                items += AdvisorItem(
                    id = "snr_mid",
                    title = "هامش الضوضاء (SNR) مقبول (${"%.1f".format(snrDown)} dB)",
                    detail = "مناسب للتصفح، لكن فحص السلك الداخلي والفيشة قد يرفع الاستقرار والسرعة.",
                    category = AdviceCategory.SPEED,
                    severity = AdviceSeverity.IMPROVE,
                    icon = Icons.AutoMirrored.Rounded.ShowChart,
                    actionLabel = "تفاصيل الخط",
                    actionRoute = "line_info"
                )
            }
            else -> {
                items += AdvisorItem(
                    id = "snr_good",
                    title = "ثبات خط VDSL ممتاز (SNR ${"%.1f".format(snrDown)} dB)",
                    detail = "إشارة الخط قوية ونظيفة ومناسبة للسرعات العالية والألعاب.",
                    category = AdviceCategory.SPEED,
                    severity = AdviceSeverity.GOOD,
                    icon = Icons.Rounded.SignalCellularAlt
                )
            }
        }
    }

    val totalErrors = dsl.crcDown + dsl.crcUp + dsl.hecDown + dsl.hecUp
    if (totalErrors > 100) {
        speedScore -= 18
        items += AdvisorItem(
            id = "dsl_errors",
            title = "أخطاء مرتفعة في الخط (CRC/HEC: $totalErrors)",
            detail = "وجود أخطاء كثيرة يسبب بطئاً وإعادة إرسال للحزم. يُنصح بإعادة تشغيل الراوتر أو فحص كابل الهاتف.",
            category = AdviceCategory.SPEED,
            severity = AdviceSeverity.IMPROVE,
            icon = Icons.Rounded.ErrorOutline,
            actionLabel = "فحص الخط",
            actionRoute = "line_info"
        )
    } else if (dsl.downRateMbps > 0.0) {
        items += AdvisorItem(
            id = "dsl_clean",
            title = "أخطاء الخط شبه معدومة (CRC/HEC: $totalErrors)",
            detail = "جودة نقل البيانات على السلك مستقرة جداً.",
            category = AdviceCategory.SPEED,
            severity = AdviceSeverity.GOOD,
            icon = Icons.Rounded.Verified
        )
    }

    val knownGoodDns = setOf(
        "1.1.1.1", "1.0.0.1", "1.1.1.2", "1.1.1.3",
        "8.8.8.8", "8.8.4.4", "9.9.9.9", "149.112.112.112",
        "94.140.14.14", "94.140.15.15", "94.140.14.15",
        "208.67.222.222", "208.67.220.220", "208.67.222.123",
        "185.228.168.168", "45.90.28.0"
    )
    val usingCustomFastDns = dns.primary.trim() in knownGoodDns
    if (!usingCustomFastDns) {
        speedScore -= 10
        items += AdvisorItem(
            id = "dns_isp",
            title = "DNS الحالي افتراضي أو غير معروف (${dns.primary.ifBlank { "تلقائي" }})",
            detail = "اختيار Cloudflare (1.1.1.1) يسرّع التصفح، أو Quad9 (9.9.9.9) يحظر المواقع الضارة والتصيد.",
            category = AdviceCategory.SPEED,
            severity = AdviceSeverity.IMPROVE,
            icon = Icons.Rounded.Dns,
            actionLabel = "تغيير DNS",
            actionRoute = "dns"
        )
    } else {
        items += AdvisorItem(
            id = "dns_good",
            title = "DNS سريع وآمن مفعّل (${dns.primary})",
            detail = "يمكنك قياس سرعة الاستجابة ومقارنة الخوادم في أي وقت.",
            category = AdviceCategory.SPEED,
            severity = AdviceSeverity.GOOD,
            icon = Icons.Rounded.Dns,
            actionLabel = "اختبار DNS",
            actionRoute = "tools_standalone?tool=dns_bench"
        )
    }

    if (!w5.enabled) {
        speedScore -= 12
        items += AdvisorItem(
            id = "wifi5_off",
            title = "شبكة 5GHz غير مفعّلة",
            detail = "تفعيل تردد 5GHz يمنح سرعة أعلى بكثير وتداخلاً أقل للأجهزة القريبة والألعاب.",
            category = AdviceCategory.SPEED,
            severity = AdviceSeverity.IMPROVE,
            icon = Icons.Rounded.Wifi,
            actionLabel = "إعدادات الواي فاي",
            actionRoute = "wifi"
        )
    }

    if (w24.enabled && w24.txPowerPercent in 1..79) {
        speedScore -= 8
        items += AdvisorItem(
            id = "tx_power_low",
            title = "قوة إرسال الواي فاي منخفضة (${w24.txPowerPercent}%)",
            detail = "رفع قوة الإرسال إلى 100% يحسّن التغطية في الغرف البعيدة.",
            category = AdviceCategory.SPEED,
            severity = AdviceSeverity.IMPROVE,
            icon = Icons.Rounded.NetworkCheck,
            actionLabel = "ضبط القوة",
            actionRoute = "wifi_power"
        )
    }

    if (w24.enabled && w24.channel.equals("Auto", ignoreCase = true)) {
        items += AdvisorItem(
            id = "wifi_ch_scan",
            title = "فحص أفضل قناة واي فاي",
            detail = "القناة مضبوطة تلقائياً (Auto). يمكنك فحص القنوات المزدحمة واختيار الأنقى (خصوصاً 1 أو 6 أو 11 لـ 2.4GHz).",
            category = AdviceCategory.SPEED,
            severity = AdviceSeverity.TIP,
            icon = Icons.Rounded.Radar,
            actionLabel = "فحص القنوات",
            actionRoute = "wifi"
        )
    }

    if (state.devices.size >= 8 && !fw.qosEnabled) {
        speedScore -= 6
        items += AdvisorItem(
            id = "qos_suggest",
            title = "عدد الأجهزة المتصلة مرتفع (${state.devices.size} جهاز)",
            detail = "فعّل QoS لتوزيع السرعة بعدالة وتقليل ارتفاع البنج عند تحميل الملفات.",
            category = AdviceCategory.SPEED,
            severity = AdviceSeverity.TIP,
            icon = Icons.Rounded.Speed,
            actionLabel = "فتح QoS",
            actionRoute = "firewall"
        )
    }

    items += AdvisorItem(
        id = "tip_placement",
        title = "موقع الراوتر وجودة البث",
        detail = "ضع الراوتر في مكان مرتفع ومركزي بعيداً عن الميكروويف والأجسام المعدنية والجدران السميكة.",
        category = AdviceCategory.SPEED,
        severity = AdviceSeverity.TIP,
        icon = Icons.Rounded.LocationOn
    )

    items += AdvisorItem(
        id = "tip_speedtest",
        title = "قياس دوري للسرعة والبنج",
        detail = "تحقق من السرعة الفعلية والبنج مقارنة بباقة اشتراكك لمعرفة أي هبوط مبكراً.",
        category = AdviceCategory.SPEED,
        severity = AdviceSeverity.TIP,
        icon = Icons.Rounded.Speed,
        actionLabel = "اختبار السرعة",
        actionRoute = "tools_standalone?tool=speed"
    )

    items += AdvisorItem(
        id = "tip_firmware",
        title = "التحقق من تحديثات السوفتوير",
        detail = "تأكد دورياً من وجود تحديثات أمان لراوترك من مزود الخدمة لإغلاق الثغرات المعروفة.",
        category = AdviceCategory.SECURITY,
        severity = AdviceSeverity.TIP,
        icon = Icons.Rounded.SystemUpdate
    )

    val finalSpeed = speedScore.coerceIn(10, 100)
    val finalSec = securityScore.coerceIn(10, 100)
    val overall = ((finalSpeed * 0.45) + (finalSec * 0.55)).toInt().coerceIn(10, 100)
    val actionCount = items.count { it.severity == AdviceSeverity.CRITICAL || it.severity == AdviceSeverity.IMPROVE }
    val sorted = items.sortedWith(compareBy<AdvisorItem> { it.severity.sortOrder }.thenBy { it.category.ordinal })

    return AdvisorReport(
        overallScore = overall,
        speedScore = finalSpeed,
        securityScore = finalSec,
        items = sorted,
        actionCount = actionCount
    )
}

@Composable
fun SecurityAdvisorScreen(
    state: AppUiState,
    onRefresh: () -> Unit,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit
) {
    val nc = LocalNcColors.current
    var filterTab by remember { mutableIntStateOf(0) } // 0=All, 1=Speed, 2=Security
    val report = remember(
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
        buildAdvisorReport(state)
    }

    val visibleItems = remember(report, filterTab) {
        when (filterTab) {
            1 -> report.items.filter { it.category == AdviceCategory.SPEED }
            2 -> report.items.filter { it.category == AdviceCategory.SECURITY }
            else -> report.items
        }
    }

    val scoreColor = when {
        report.overallScore >= 85 -> NcColors.SuccessGreen
        report.overallScore >= 65 -> NcColors.CyanGlow
        report.overallScore >= 45 -> NcColors.WarningAmber
        else -> NcColors.DangerRose
    }
    val scoreLabel = when {
        report.overallScore >= 85 -> "ممتاز"
        report.overallScore >= 65 -> "جيد جداً"
        report.overallScore >= 45 -> "يحتاج تحسين"
        else -> "تحذير أمني"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        ScreenTopBar(
            title = "تحسين الجودة والأمان",
            onBack = onBack,
            actions = {
                RoundIconButton(
                    icon = Icons.Rounded.Refresh,
                    onClick = onRefresh,
                    tint = NcColors.CyanGlow
                )
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Score hero card
            item {
                GlassCard(cornerRadius = 24.dp, contentPadding = 18.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Box(
                            modifier = Modifier.size(86.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val sw = 9.dp.toPx()
                                val inset = sw / 2f
                                val arcSize = Size(size.width - sw, size.height - sw)
                                drawArc(
                                    color = Color.White.copy(alpha = 0.12f),
                                    startAngle = -90f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = arcSize,
                                    style = Stroke(width = sw, cap = StrokeCap.Round)
                                )
                                drawArc(
                                    brush = Brush.sweepGradient(listOf(scoreColor, NcColors.SkyBlue, scoreColor)),
                                    startAngle = -90f,
                                    sweepAngle = 360f * (report.overallScore / 100f),
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = arcSize,
                                    style = Stroke(width = sw, cap = StrokeCap.Round)
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "${report.overallScore}",
                                    color = nc.textPrimary,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Black
                                )
                                Text(
                                    text = "من 100",
                                    color = nc.textSecondary,
                                    fontSize = 9.5.sp
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "حالة الراوتر",
                                    color = nc.textPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                )
                                StatusPill(scoreLabel, scoreColor)
                            }
                            Text(
                                text = if (report.actionCount == 0) {
                                    "إعداداتك ممتازة! لا توجد ملاحظات عاجلة حالياً."
                                } else {
                                    "تم رصد ${report.actionCount} توصيات لتحسين السرعة أو رفع الأمان."
                                },
                                color = nc.textSecondary,
                                fontSize = 12.sp
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatusPill("الأمان ${report.securityScore}%", NcColors.SoftViolet)
                                StatusPill("الجودة ${report.speedScore}%", NcColors.CyanGlow)
                            }
                        }
                    }
                }
            }

            // Filter tabs
            item {
                PillSegmentedControl(
                    options = listOf("الكل", "الإنترنت", "الأمان"),
                    selectedIndex = filterTab,
                    onSelect = { filterTab = it }
                )
            }

            // Advisor items
            items(visibleItems, key = { it.id }) { item ->
                val accent = when (item.severity) {
                    AdviceSeverity.CRITICAL -> NcColors.DangerRose
                    AdviceSeverity.IMPROVE -> NcColors.WarningAmber
                    AdviceSeverity.TIP -> NcColors.SkyBlue
                    AdviceSeverity.GOOD -> NcColors.SuccessGreen
                }
                GlassCard(cornerRadius = 18.dp, contentPadding = 14.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            IconBadge(icon = item.icon, tint = accent, size = 40.dp, cornerRadius = 12.dp)
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    StatusPill(item.severity.label, accent)
                                    Text(
                                        text = item.category.label,
                                        color = nc.textSecondary,
                                        fontSize = 10.5.sp
                                    )
                                }
                                Text(
                                    text = item.title,
                                    color = nc.textPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp
                                )
                            }
                        }
                        Text(
                            text = item.detail,
                            color = nc.textSecondary,
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        )
                        if (item.actionLabel != null && item.actionRoute != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                OutlinedButton(
                                    onClick = { onNavigate(item.actionRoute) },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    modifier = Modifier.height(36.dp)
                                ) {
                                    Text(
                                        text = item.actionLabel,
                                        color = accent,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Icon(
                                        Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
