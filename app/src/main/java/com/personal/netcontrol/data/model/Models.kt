package com.personal.netcontrol.data.model

enum class RouterModelType(
    val label: String,
    val brand: String,
    val isGpon: Boolean = false,
    val isFullZyxelApi: Boolean = false,
    val defaultHost: String = "192.168.1.1",
    val defaultHttps: Boolean = true,
    val defaultUser: String = "admin",
    val supports5GHz: Boolean = false,
    val supportsWifi: Boolean = false,
    val isExperimental: Boolean = true
) {
    // Zyxel — Full native DAL/API support (only VMG3625-T50B is live-verified)
    ZYXEL_VMG3625_T50B(
        label = "VMG3625-T50B (VDSL / WE V550)",
        brand = "Zyxel",
        isGpon = false,
        isFullZyxelApi = true,
        defaultHost = "192.168.1.1",
        defaultHttps = true,
        defaultUser = "admin",
        supports5GHz = true,
        supportsWifi = true,
        isExperimental = false
    ),
    ZYXEL_GPON_PMG(
        label = "PMG5617GA / PMG5622GA (GPON) (تجريبي)",
        brand = "Zyxel",
        isGpon = true,
        isFullZyxelApi = true,
        defaultHost = "192.168.1.1",
        defaultHttps = true,
        defaultUser = "admin",
        supports5GHz = true,
        supportsWifi = true
    ),
    ZYXEL_PMG5317(
        label = "PMG5317 (GPON • 2.4GHz فقط) (تجريبي)",
        brand = "Zyxel",
        isGpon = true,
        isFullZyxelApi = true,
        defaultHost = "192.168.1.1",
        defaultHttps = true,
        defaultUser = "admin",
        supports5GHz = false,
        supportsWifi = true
    ),
    ZYXEL_GPON_PX(
        label = "PX5301 / PX3301 (GPON) (تجريبي)",
        brand = "Zyxel",
        isGpon = true,
        isFullZyxelApi = true,
        defaultHost = "192.168.1.1",
        defaultHttps = true,
        defaultUser = "admin",
        supports5GHz = true,
        supportsWifi = true
    ),
    ZYXEL_DX5401(
        label = "DX5401 (VDSL2) (تجريبي)",
        brand = "Zyxel",
        isGpon = false,
        isFullZyxelApi = true,
        defaultHost = "192.168.1.1",
        defaultHttps = true,
        defaultUser = "admin",
        supports5GHz = true,
        supportsWifi = true
    ),

    // Huawei — GPON ONT & VDSL
    HUAWEI_GPON_HG_EG(
        label = "HG8245W5 / EG8145V5 (GPON) (تجريبي)",
        brand = "Huawei",
        isGpon = true,
        isFullZyxelApi = false,
        defaultHost = "192.168.100.1",
        defaultHttps = false,
        defaultUser = "root",
        supports5GHz = true,
        supportsWifi = true
    ),
    HUAWEI_HG8245H(
        label = "HG8245H (GPON • 2.4GHz فقط) (تجريبي)",
        brand = "Huawei",
        isGpon = true,
        isFullZyxelApi = false,
        defaultHost = "192.168.100.1",
        defaultHttps = false,
        defaultUser = "root",
        supports5GHz = false,
        supportsWifi = true
    ),
    HUAWEI_GPON_WIFI6(
        label = "EG8145X6 / EG8041X6 (GPON Wi-Fi 6) (تجريبي)",
        brand = "Huawei",
        isGpon = true,
        isFullZyxelApi = false,
        defaultHost = "192.168.100.1",
        defaultHttps = false,
        defaultUser = "root",
        supports5GHz = true,
        supportsWifi = true
    ),
    HUAWEI_EG8245H5(
        label = "EG8245H5 (GPON • 2.4GHz فقط) (تجريبي)",
        brand = "Huawei",
        isGpon = true,
        isFullZyxelApi = false,
        defaultHost = "192.168.100.1",
        defaultHttps = false,
        defaultUser = "root",
        supports5GHz = false,
        supportsWifi = true
    ),
    HUAWEI_DG8045(
        label = "EchoLife DG8045 (VDSL • 2.4GHz فقط) (تجريبي)",
        brand = "Huawei",
        isGpon = false,
        isFullZyxelApi = false,
        defaultHost = "192.168.1.1",
        defaultHttps = true,
        defaultUser = "admin",
        supports5GHz = false,
        supportsWifi = true
    ),
    HUAWEI_HG630_DG8045(
        label = "DN8245V-56 / HG633 (VDSL) (تجريبي)",
        brand = "Huawei",
        isGpon = false,
        isFullZyxelApi = false,
        defaultHost = "192.168.1.1",
        defaultHttps = true,
        defaultUser = "admin",
        supports5GHz = true,
        supportsWifi = true
    ),
    HUAWEI_HG630V2(
        label = "HG630V2 (VDSL • user افتراضي) (تجريبي)",
        brand = "Huawei",
        isGpon = false,
        isFullZyxelApi = false,
        defaultHost = "192.168.1.1",
        defaultHttps = true,
        defaultUser = "user",
        supports5GHz = false,
        supportsWifi = true
    ),

    // ZTE — GPON ONT & VDSL
    ZTE_GPON_F6XX(
        label = "ZXHN F670L / F660 / F680 / F609 (تجريبي)",
        brand = "ZTE",
        isGpon = true,
        isFullZyxelApi = false,
        defaultHost = "192.168.1.1",
        defaultHttps = false,
        defaultUser = "admin",
        supportsWifi = true
    ),
    ZTE_GPON_F673_H(
        label = "ZXHN F673AV9 / F6600P (GPON Wi-Fi 6) (تجريبي)",
        brand = "ZTE",
        isGpon = true,
        isFullZyxelApi = false,
        defaultHost = "192.168.1.1",
        defaultHttps = true,
        defaultUser = "admin",
        supports5GHz = true,
        supportsWifi = true
    ),
    ZTE_H1600(
        label = "ZXHN H1600 (VDSL2) (تجريبي)",
        brand = "ZTE",
        isGpon = false,
        isFullZyxelApi = false,
        defaultHost = "192.168.1.1",
        defaultHttps = true,
        defaultUser = "admin",
        supports5GHz = true,
        supportsWifi = true
    ),
    ZTE_H168N_H188A(
        label = "ZXHN H168N / H188A (VDSL) (تجريبي)",
        brand = "ZTE",
        isGpon = false,
        isFullZyxelApi = false,
        defaultHost = "192.168.1.1",
        defaultHttps = false,
        defaultUser = "admin",
        supportsWifi = true
    ),
    ZTE_H198A(
        label = "ZXHN H198A (Mesh AP) (تجريبي)",
        brand = "ZTE",
        isGpon = false,
        isFullZyxelApi = false,
        defaultHost = "192.168.1.1",
        defaultHttps = false,
        defaultUser = "admin",
        supports5GHz = true,
        supportsWifi = true
    ),

    // FiberHome — GPON ONT (unverified hardware flags stay conservative false by default)
    FIBERHOME_GPON(
        label = "AN5506-04 / HG6143D / HG6245D / HG6543C (تجريبي)",
        brand = "FiberHome",
        isGpon = true,
        isFullZyxelApi = false,
        defaultHost = "192.168.1.1",
        defaultHttps = false,
        defaultUser = "admin"
    ),

    // Nokia / Alcatel-Lucent — GPON / XGS-PON ONT
    NOKIA_GPON(
        label = "G-2425G-A / G-240W-C / G-140W-F (GPON) (تجريبي)",
        brand = "Nokia",
        isGpon = true,
        isFullZyxelApi = false,
        defaultHost = "192.168.1.254",
        defaultHttps = true,
        defaultUser = "userAdmin",
        supportsWifi = true
    ),
    NOKIA_XS_2426G(
        label = "XS-2426G (XGS-PON) (تجريبي)",
        brand = "Nokia",
        isGpon = true,
        isFullZyxelApi = false,
        defaultHost = "192.168.1.254",
        defaultHttps = true,
        defaultUser = "userAdmin",
        supports5GHz = true,
        supportsWifi = true
    ),

    // TP-Link — GPON / XPON Fiber
    TPLINK_GPON(
        label = "XX230v (GPON Wi-Fi) (تجريبي)",
        brand = "TP-Link",
        isGpon = true,
        isFullZyxelApi = false,
        defaultHost = "192.168.1.1",
        defaultHttps = true,
        defaultUser = "admin",
        supportsWifi = true
    ),
    TPLINK_XC220_G3V(
        label = "XC220-G3v (XPON) (تجريبي)",
        brand = "TP-Link",
        isGpon = true,
        isFullZyxelApi = false,
        defaultHost = "192.168.1.1",
        defaultHttps = true,
        defaultUser = "admin",
        supports5GHz = true,
        supportsWifi = true
    ),
    TPLINK_TX6610_XZ000(
        label = "TX-6610 / XZ000-G3 (GPON ONT • بلا Wi-Fi) (تجريبي)",
        brand = "TP-Link",
        isGpon = true,
        isFullZyxelApi = false,
        defaultHost = "192.168.1.1",
        defaultHttps = true,
        defaultUser = "admin",
        supports5GHz = false,
        supportsWifi = false
    ),

    // Generic GPON / ONT
    GENERIC_GPON_WEB(
        label = "راوتر GPON عام (أي موديل فايبر آخر) (تجريبي)",
        brand = "GPON",
        isGpon = true,
        isFullZyxelApi = false,
        defaultHost = "192.168.1.1",
        defaultHttps = false,
        defaultUser = "admin"
    ),

    // Demo simulator
    DEMO(
        label = "محاكاة تجريبية (VMG3625)",
        brand = "Demo",
        isGpon = false,
        isFullZyxelApi = false,
        defaultHost = "192.168.1.1",
        defaultHttps = true,
        defaultUser = "admin",
        supports5GHz = true,
        supportsWifi = true,
        isExperimental = false
    )
}

fun RouterModelType.menuGuideFor(section: String): String {
    val cleanSection = section.substringBefore("?").lowercase()
    if (this == RouterModelType.HUAWEI_DG8045) {
        return when (cleanSection) {
            "wifi", "wifi_power" -> "DG8045: Home Network ← WLAN Settings (تردد 2.4GHz فقط • 300Mbps)"
            "guest_wifi" -> "DG8045: Home Network ← WLAN Settings ← Multiple SSIDs (2.4GHz)"
            "devices" -> "DG8045: Home Network ← LAN Devices"
            "access_control" -> "DG8045: Home Network ← WLAN Access ← WLAN Access Rules"
            "ddns" -> "DG8045: Internet ← Internet Services ← DDNS"
            "dns", "dhcp_lan" -> "DG8045: Home Network ← LAN Interface ← DHCP Server"
            "nat" -> "DG8045: Internet ← Forwarding (Port Mapping / DMZ)"
            "firewall" -> "DG8045: Internet ← Network Security"
            "parental" -> "DG8045: Internet ← Parental Control"
            "pppoe" -> "DG8045: Internet ← Internet Settings (WAN / PPPoE)"
            "dsl" -> "DG8045: Maintain ← System Information ← DSL Information"
            "system_time" -> "DG8045: Internet ← Internet Services ← SNTP"
            "system_services" -> "DG8045: Maintain ← Account Management / Internet ← Network Security"
            "router_logs" -> "DG8045: Maintain ← System Logs"
            "advanced" -> "DG8045: Maintain ← Device Management (Reboot / Reset)"
            else -> "DG8045: لوحة التحكم الرسمية (https://192.168.1.1)"
        }
    }
    return when (brand) {
        "Huawei" -> when (cleanSection) {
            "wifi", "wifi_power" -> "Huawei: Home Network ← WLAN Settings (أو Advanced ← WLAN)"
            "guest_wifi" -> "Huawei: Home Network ← WLAN Settings ← Guest Wi-Fi / SSID"
            "devices", "access_control" -> "Huawei: Home Network ← WLAN Access (أو Security ← MAC Filter)"
            "ddns" -> "Huawei: Internet ← Network Services ← DDNS"
            "dns", "dhcp_lan" -> "Huawei: Home Network ← LAN Interface ← DHCP Server"
            "nat" -> "Huawei: Internet ← Forwarding ← Port Mapping"
            "firewall" -> "Huawei: Internet ← Network Security ← Firewall"
            "parental" -> "Huawei: Internet ← Parental Control"
            "pppoe" -> "Huawei: Internet ← Internet Settings (WAN / PPPoE)"
            "dsl" -> "Huawei: Maintain ← Device Information ← DSL / Optical"
            "system_time" -> "Huawei: Maintain ← Device Management ← Time Setting"
            "system_services" -> "Huawei: Internet ← Network Security ← Access Control"
            "router_logs" -> "Huawei: Maintain ← System Log"
            "advanced" -> "Huawei: Maintain ← Device Management ← Reboot / Reset"
            else -> "Huawei: لوحة التحكم الرسمية (https://192.168.1.1)"
        }
        "ZTE" -> when (cleanSection) {
            "wifi", "wifi_power" -> "ZTE: Local Network ← WLAN ← WLAN Basic"
            "guest_wifi" -> "ZTE: Local Network ← WLAN ← WLAN SSID"
            "devices", "access_control" -> "ZTE: Local Network ← WLAN ← Access Control"
            "ddns" -> "ZTE: Internet ← DDNS"
            "dns", "dhcp_lan" -> "ZTE: Local Network ← LAN ← DHCP Server"
            "nat" -> "ZTE: Internet ← Security ← Port Forwarding"
            "firewall" -> "ZTE: Internet ← Security ← Firewall"
            "parental" -> "ZTE: Internet ← Parental Controls"
            "pppoe" -> "ZTE: Internet ← WAN"
            "dsl" -> "ZTE: Internet ← Status ← PON / DSL"
            "system_time" -> "ZTE: Management & Diagnosis ← Time"
            "system_services" -> "ZTE: Internet ← Security ← Service Control"
            "router_logs" -> "ZTE: Management & Diagnosis ← Log"
            "advanced" -> "ZTE: Management & Diagnosis ← System Management"
            else -> "ZTE: لوحة التحكم الرسمية"
        }
        "FiberHome" -> when (cleanSection) {
            "wifi", "wifi_power" -> "FiberHome: Network ← WLAN Settings"
            "guest_wifi" -> "FiberHome: Network ← WLAN ← Multiple SSID"
            "devices", "access_control" -> "FiberHome: Security ← MAC Filtering"
            "ddns" -> "FiberHome: Application ← DDNS"
            "dns", "dhcp_lan" -> "FiberHome: Network ← LAN Settings"
            "nat" -> "FiberHome: Application ← Port Forwarding"
            "firewall" -> "FiberHome: Security ← Firewall"
            "parental" -> "FiberHome: Security ← URL / Time Filter"
            "pppoe" -> "FiberHome: Network ← Broadband / WAN"
            "dsl" -> "FiberHome: Status ← Optical Power / PON"
            "system_time" -> "FiberHome: Management ← Time Settings"
            "system_services" -> "FiberHome: Security ← Service Control"
            "router_logs" -> "FiberHome: Management ← Log"
            "advanced" -> "FiberHome: Management ← Device Reboot"
            else -> "FiberHome: لوحة التحكم الرسمية"
        }
        "Nokia" -> when (cleanSection) {
            "wifi", "wifi_power" -> "Nokia: Network ← Wireless (2.4GHz / 5GHz)"
            "guest_wifi" -> "Nokia: Network ← Wireless ← Guest SSID"
            "devices", "access_control" -> "Nokia: Security ← MAC Filter"
            "ddns" -> "Nokia: Application ← DDNS"
            "dns", "dhcp_lan" -> "Nokia: Network ← LAN ← DHCP"
            "nat" -> "Nokia: Application ← Port Forwarding"
            "firewall" -> "Nokia: Security ← Firewall"
            "parental" -> "Nokia: Security ← Parental Control"
            "pppoe" -> "Nokia: Network ← WAN"
            "dsl" -> "Nokia: Status ← Optics / GPON"
            "system_time" -> "Nokia: Maintenance ← Time"
            "system_services" -> "Nokia: Security ← Access Control"
            "router_logs" -> "Nokia: Maintenance ← Logs"
            "advanced" -> "Nokia: Maintenance ← Reboot"
            else -> "Nokia: لوحة التحكم الرسمية"
        }
        "TP-Link" -> when (cleanSection) {
            "wifi", "wifi_power" -> "TP-Link: Advanced ← Wireless ← Wireless Settings"
            "guest_wifi" -> "TP-Link: Advanced ← Guest Network"
            "devices", "access_control" -> "TP-Link: Advanced ← Security ← Access Control"
            "ddns" -> "TP-Link: Advanced ← Network ← Dynamic DNS"
            "dns", "dhcp_lan" -> "TP-Link: Advanced ← Network ← DHCP Server"
            "nat" -> "TP-Link: Advanced ← NAT Forwarding ← Port Forwarding"
            "firewall" -> "TP-Link: Advanced ← Security ← Firewall"
            "parental" -> "TP-Link: Advanced ← Parental Controls"
            "pppoe" -> "TP-Link: Advanced ← Network ← Internet"
            "dsl" -> "TP-Link: Status ← Fiber / GPON"
            "system_time" -> "TP-Link: Advanced ← System Tools ← Time Settings"
            "system_services" -> "TP-Link: Advanced ← System Tools ← Administration"
            "router_logs" -> "TP-Link: Advanced ← System Tools ← System Log"
            "advanced" -> "TP-Link: Advanced ← System Tools ← Reboot"
            else -> "TP-Link: لوحة التحكم الرسمية"
        }
        else -> when (cleanSection) {
            "wifi", "wifi_power" -> "المسار داخل صفحة الراوتر: WLAN / Wireless"
            "guest_wifi" -> "المسار داخل صفحة الراوتر: Guest Wi-Fi / Multi-SSID"
            "devices", "access_control" -> "المسار داخل صفحة الراوتر: Connected Devices / MAC Filter"
            "ddns" -> "المسار داخل صفحة الراوتر: Application / DDNS"
            "nat" -> "المسار داخل صفحة الراوتر: NAT / Port Forwarding"
            "firewall" -> "المسار داخل صفحة الراوتر: Security / Firewall"
            "dsl" -> "المسار داخل صفحة الراوتر: Status / Optical Power"
            else -> "لوحة التحكم الرسمية للراوتر"
        }
    }
}

data class RouterProfile(
    val id: String,
    val name: String,
    val modelType: RouterModelType,
    val host: String = "192.168.1.1",
    val useHttps: Boolean = true,
    val username: String = "admin",
    val password: String = "",
    val lastConnectedMillis: Long = System.currentTimeMillis(),
    val firmwareVersion: String = "V550ABTL0b2z",
    val remoteHost: String = "",
    val trustSelfSignedRemote: Boolean = false,
    val preferRemote: Boolean = false
) {
    fun activeHost(): String {
        val raw = if (preferRemote && remoteHost.isNotBlank()) remoteHost else host
        return raw.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .trimEnd('/')
            .substringBefore("/")
            .ifBlank { "192.168.1.1" }
    }

    fun isUsingRemote(): Boolean = preferRemote && remoteHost.isNotBlank()
}

data class RouterOverview(
    val modelName: String,
    val firmwareVersion: String,
    val host: String,
    val isConnected: Boolean,
    val uptimeText: String,
    val connectedCount: Int,
    val connectionQuality: String,
    val lanMac: String = "",
    val wanStatus: String = "متصل",
    val wanRxKbps: Int = 0,
    val wanTxKbps: Int = 0,
    val dhcpStart: String = "192.168.1.100",
    val dhcpEnd: String = "192.168.1.190",
    val guestSsid: String = ""
)

enum class DeviceConnectionType(val label: String) {
    WIFI_24("واي فاي 2.4G"),
    WIFI_5("واي فاي 5G"),
    LAN("كابل LAN"),
    UNKNOWN("شبكة")
}

data class ConnectedDevice(
    val id: String,
    val hostName: String,
    val ipAddress: String,
    val macAddress: String,
    val connectionType: DeviceConnectionType = DeviceConnectionType.WIFI_24,
    val isActive: Boolean = true,
    val isBlocked: Boolean = false,
    val signalDbm: Int? = null,
    val deviceTypeLabel: String = "",
    val vendorClassId: String = "",
    val signalBars: Int? = null,
    val snrDb: Int? = null,
    val phyRateMbps: Int? = null,
    val bytesRx: Long = 0L,
    val bytesTx: Long = 0L,
    val leaseRemainingSec: Int? = null,
    val addressSource: String = "",
    val isGuestWifi: Boolean = false,
    val lastSeenMillis: Long = 0L,
    val identitySource: String = "",
    val confidence: Int = 0
)

data class WifiBandConfig(
    val band: String, // "2.4GHz" or "5GHz"
    val enabled: Boolean = true,
    val ssid: String = "",
    val password: String = "",
    val isHidden: Boolean = false,
    val wpsEnabled: Boolean = false,
    val maxClients: Int = 32,
    val channel: String = "Auto",
    val standard: String = "802.11b/g/n",
    val txPowerPercent: Int = 100,
    val possibleChannels: List<Int> = emptyList(),
    val securityMode: String = "",
    val bandwidth: String = "",
    val supportedSecurityModes: List<String> = emptyList(),
    val supportedBandwidths: List<String> = emptyList()
)

data class ChannelScore(
    val channel: Int,
    val score: Int, // 0..100 (100 = cleanest)
    val nearbyCount: Int,
    val overlappingLoad: Double,
    val isRecommended: Boolean = false
)

data class ChannelScanReport(
    val band: String,
    val bestChannel: Int,
    val totalNetworksScanned: Int,
    val scores: List<ChannelScore>,
    val usedCachedResults: Boolean = false,
    val sourceLabel: String = "الموبايل",
    val sourceDetail: String = "",
    val wideBandNeighborsCount: Int = 0,
    val errorMessage: String? = null
)

data class DslLineInfo(
    val status: String = "متصل",
    val modulation: String = "ITU G.993.2 (VDSL2)",
    val uptime: String = "-",
    val qualityPercent: Int = 100,
    val qualityLabel: String = "ممتاز",
    val downRateMbps: Double = 0.0,
    val upRateMbps: Double = 0.0,
    val maxDownMbps: Double = 0.0,
    val maxUpMbps: Double = 0.0,
    val snrDownDb: Double = 0.0,
    val snrUpDb: Double = 0.0,
    val attnDownDb: Double = 0.0,
    val attnUpDb: Double = 0.0,
    val crcDown: Int = 0,
    val crcUp: Int = 0,
    val fecDown: Int = 0,
    val fecUp: Int = 0,
    val channelType: String = "Fast/Fast",
    val hecDown: Int = 0,
    val hecUp: Int = 0,
    val outputPowerDownDbm: Double = 0.0,
    val outputPowerUpDbm: Double = 0.0,
    val capacityPercentDown: Int = 0,
    val capacityPercentUp: Int = 0,
    val annexMode: String = "",
    val rateUnitNote: String = ""
)

data class DnsConfig(
    val primary: String,
    val secondary: String
)

enum class DnsCategory(val title: String) {
    FAMILY("حظر المواقع الإباحية"),
    FAST("أسرع تصفح"),
    GAMING("للألعاب وتقليل البنج"),
    SECURITY("حماية وأمان وإعلانات")
}

data class DnsPreset(
    val name: String,
    val primary: String,
    val secondary: String,
    val category: DnsCategory,
    val note: String
)

object DnsCatalog {
    val presets = listOf(
        // Family
        DnsPreset("CleanBrowsing Family", "185.228.168.168", "185.228.169.168", DnsCategory.FAMILY, "حظر إباحية ومحتوى ضار"),
        DnsPreset("OpenDNS Family Shield", "208.67.222.123", "208.67.220.123", DnsCategory.FAMILY, "حماية عائلية قوية"),
        DnsPreset("Cloudflare Family", "1.1.1.3", "1.0.0.3", DnsCategory.FAMILY, "سريع مع حظر إباحية"),
        DnsPreset("AdGuard Family", "94.140.14.15", "94.140.15.16", DnsCategory.FAMILY, "حظر إعلانات وإباحية"),
        DnsPreset("Yandex Family", "77.88.8.7", "77.88.8.3", DnsCategory.FAMILY, "تصفية عائلية"),
        // Fast
        DnsPreset("Cloudflare", "1.1.1.1", "1.0.0.1", DnsCategory.FAST, "الأسرع عالمياً"),
        DnsPreset("Google DNS", "8.8.8.8", "8.8.4.4", DnsCategory.FAST, "استقرار عالي"),
        DnsPreset("NextDNS", "45.90.28.0", "45.90.30.0", DnsCategory.FAST, "تخصيص وحماية"),
        // Gaming
        DnsPreset("Cloudflare Gaming", "1.1.1.1", "1.0.0.1", DnsCategory.GAMING, "أقل تأخير"),
        DnsPreset("Google Gaming", "8.8.8.8", "8.8.4.4", DnsCategory.GAMING, "ثبات في السيرفرات"),
        DnsPreset("Level3", "4.2.2.1", "4.2.2.2", DnsCategory.GAMING, "مسار تقليدي سريع"),
        DnsPreset("OpenDNS", "208.67.222.222", "208.67.220.220", DnsCategory.GAMING, "استجابة جيدة"),
        // Security
        DnsPreset("Quad9", "9.9.9.9", "149.112.112.112", DnsCategory.SECURITY, "حظر مواقع التصيد والفيروسات"),
        DnsPreset("AdGuard DNS", "94.140.14.14", "94.140.15.15", DnsCategory.SECURITY, "حظر الإعلانات والمتتبعين"),
        DnsPreset("Comodo Secure", "8.26.56.26", "8.20.247.20", DnsCategory.SECURITY, "أمان إضافي")
    )
}

data class PppoeConfig(
    val username: String = "",
    val password: String = "",
    val serviceName: String = "WE",
    val vlanId: String = "10",
    val status: String = "متصل",
    val externalIp: String = ""
)

data class PingResult(
    val host: String,
    val sent: Int,
    val received: Int,
    val minMs: Double,
    val avgMs: Double,
    val maxMs: Double,
    val packetLossPercent: Int,
    val samples: List<String>
)

data class DnsBenchmarkItem(
    val name: String,
    val server: String,
    val latencyMs: Long?
)

data class WifiSignalInfo(
    val ssid: String,
    val rssiDbm: Int,
    val qualityPercent: Int,
    val linkSpeedMbps: Int,
    val frequencyMhz: Int,
    val localIp: String,
    val gatewayIp: String,
    val qualityLabel: String
)

data class LanScanHost(
    val ip: String,
    val hostName: String,
    val isRouter: Boolean,
    val latencyMs: Long,
    val macAddress: String = "",
    val connectionType: String = "",
    val isThisPhone: Boolean = false
)

data class SpeedTestState(
    val isRunning: Boolean = false,
    val stage: String = "جاهز للقياس",
    val progress: Float = 0f,
    val pingMs: Double = 0.0,
    val downloadMbps: Double = 0.0,
    val uploadMbps: Double = 0.0,
    val error: String? = null,
    val serverInfo: String = ""
)

data class DdnsConfig(
    val enabled: Boolean = false,
    val provider: String = "DynDNS",
    val hostname: String = "",
    val username: String = "",
    val password: String = "",
    val status: String = "غير مفعّل",
    val wildcard: Boolean = false,
    val updateUrl: String = ""
)

object DdnsProviders {
    val list = listOf(
        "DynDNS",
        "No-IP",
        "DuckDNS",
        "ZoneEdit",
        "FreeDNS",
        "Cloudflare (Custom)",
        "Custom"
    )
}

data class PortForwardRule(
    val index: Int = 0,
    val name: String,
    val protocol: String = "TCP", // TCP, UDP, ALL
    val externalPortStart: String,
    val externalPortEnd: String = externalPortStart,
    val internalIp: String,
    val internalPortStart: String = externalPortStart,
    val internalPortEnd: String = externalPortEnd,
    val enabled: Boolean = true
)

data class StaticDhcpLease(
    val index: Int = 0,
    val macAddress: String,
    val ipAddress: String,
    val hostName: String = "",
    val enabled: Boolean = true
)

data class LanDhcpConfig(
    val routerIp: String = "192.168.1.1",
    val subnetMask: String = "255.255.255.0",
    val dhcpEnabled: Boolean = true,
    val poolStart: String = "192.168.1.100",
    val poolEnd: String = "192.168.1.190",
    val leaseTimeMinutes: Int = 1440
)

data class FirewallConfig(
    val enabled: Boolean = true,
    val level: String = "Medium", // Low, Medium, High, Off
    val dosProtection: Boolean = true,
    val denyPingWan: Boolean = true,
    val ipv6Firewall: Boolean = true,
    val qosEnabled: Boolean = false
)

data class ParentalRule(
    val index: Int = 0,
    val name: String,
    val macAddress: String,
    val days: String = "كل الأيام",
    val startTime: String = "22:00",
    val endTime: String = "07:00",
    val enabled: Boolean = true
)

data class GuestWifiConfig(
    val index: Int,
    val band: String, // "2.4GHz" or "5GHz"
    val enabled: Boolean = false,
    val ssid: String = "",
    val password: String = "",
    val isHidden: Boolean = false,
    val isolation: Boolean = true,
    val maxClients: Int = 8
)

data class LocalDnsEntry(
    val index: Int = 0,
    val hostName: String,
    val ipAddress: String
)

data class SystemTimeConfig(
    val ntpServer1: String = "pool.ntp.org",
    val ntpServer2: String = "time.google.com",
    val timezone: String = "UTC+02:00 (Cairo)",
    val currentTime: String = "-"
)

data class ManagementServiceStatus(
    val httpLan: Boolean = true,
    val httpsLan: Boolean = true,
    val httpsWan: Boolean = false,
    val sshLan: Boolean = false,
    val telnetLan: Boolean = false,
    val pingWan: Boolean = false,
    val httpsPort: Int = 443
)

data class CgnatCheckResult(
    val wanIp: String = "",
    val publicIp: String = "",
    val isCgnat: Boolean = false,
    val summary: String = ""
)

sealed class DriverResult<out T> {
    data class Success<T>(val data: T) : DriverResult<T>()
    data class Error(
        val message: String,
        val detail: String = "",
        val httpCode: Int? = null
    ) : DriverResult<Nothing>()
}
