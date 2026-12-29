package com.personal.netcontrol.data.driver

import com.personal.netcontrol.data.model.*
import kotlinx.coroutines.delay

/**
 * High-fidelity simulator mirroring Zyxel VMG3625-T50B (V550ABTL0b2z) including all
 * extended features: DDNS, NAT/Port Forwarding, Static DHCP, Guest Wi-Fi, Firewall,
 * Parental Control, Local DNS, NTP Time, Services, and Router Logs.
 */
class DemoRouterDriver : RouterDriver {

    override val diagnosticLog: List<String> = listOf(
        "Demo mode active — mirroring Zyxel VMG3625-T50B (V550ABTL0b2z)",
        "All extended modules ready: DDNS, NAT, Static DHCP, Guest Wi-Fi, Firewall, Parental, Local DNS"
    )

    private var wifi24 = WifiBandConfig(
        band = "2.4GHz",
        enabled = true,
        ssid = "WE_Home_2.4G",
        password = "DemoPassword123",
        isHidden = false,
        wpsEnabled = false,
        maxClients = 32,
        channel = "Auto (6)",
        standard = "802.11b/g/n",
        txPowerPercent = 100,
        possibleChannels = (1..13).toList()
    )

    private var wifi5 = WifiBandConfig(
        band = "5GHz",
        enabled = true,
        ssid = "WE_Home_5G",
        password = "DemoPassword123",
        isHidden = false,
        wpsEnabled = false,
        maxClients = 32,
        channel = "Auto (36)",
        standard = "802.11a/n/ac",
        txPowerPercent = 100,
        possibleChannels = listOf(36, 40, 44, 48, 149, 153, 157, 161)
    )

    private val guestWifis = mutableListOf(
        GuestWifiConfig(2, "2.4GHz", false, "WE_Guest_2.4G", "Guest1234", false, true, 8),
        GuestWifiConfig(6, "5GHz", false, "WE_Guest_5G", "Guest1234", false, true, 8)
    )

    private val devices = mutableListOf(
        ConnectedDevice("aa:bb:cc:11:22:01", "Galaxy-S24-Ultra", "192.168.1.101", "aa:bb:cc:11:22:01", DeviceConnectionType.WIFI_5),
        ConnectedDevice("aa:bb:cc:11:22:02", "ASUS_991B", "192.168.1.105", "14:da:e9:59:99:1b", DeviceConnectionType.WIFI_24),
        ConnectedDevice("aa:bb:cc:11:22:03", "Smart-TV-LG", "192.168.1.112", "cc:2d:8c:44:77:09", DeviceConnectionType.LAN),
        ConnectedDevice("aa:bb:cc:11:22:04", "iPhone-15", "192.168.1.118", "f0:99:bf:12:48:7a", DeviceConnectionType.WIFI_5)
    )

    private val blocked = mutableListOf("de:ad:be:ef:00:99")
    private var dns = DnsConfig("45.90.28.110", "45.90.30.110")
    private var pppoe = PppoeConfig(
        username = "user@example.com",
        password = "",
        serviceName = "VDSL",
        vlanId = "10",
        status = "متصل",
        externalIp = "203.0.113.10"
    )
    private var ddns = DdnsConfig(
        enabled = true,
        provider = "No-IP",
        hostname = "myhome.ddns.net",
        username = "user@example.com",
        password = "",
        status = "محدّث بنجاح (Simulated)",
        wildcard = false
    )
    private val natRules = mutableListOf(
        PortForwardRule(1, "Home Server HTTP", "TCP", "8080", "8080", "192.168.1.105", "80", "80", true),
        PortForwardRule(2, "PlayStation Remote", "UDP", "9295", "9297", "192.168.1.112", "9295", "9297", true)
    )
    private var lanDhcp = LanDhcpConfig(
        routerIp = "192.168.1.1",
        subnetMask = "255.255.255.0",
        dhcpEnabled = true,
        poolStart = "192.168.1.100",
        poolEnd = "192.168.1.190",
        leaseTimeMinutes = 1440
    )
    private val staticLeases = mutableListOf(
        StaticDhcpLease(1, "cc:2d:8c:44:77:09", "192.168.1.112", "Smart-TV-LG", true)
    )
    private var firewall = FirewallConfig(true, "Medium", true, true, true, false)
    private val parentalRules = mutableListOf(
        ParentalRule(1, "وقت نوم الأطفال", "f0:99:bf:12:48:7a", "الأحد - الخميس", "22:30", "07:00", true)
    )
    private val localDns = mutableListOf(
        LocalDnsEntry(1, "nas.home", "192.168.1.105"),
        LocalDnsEntry(2, "tv.home", "192.168.1.112")
    )
    private var sysTime = SystemTimeConfig(
        ntpServer1 = "pool.ntp.org",
        ntpServer2 = "time.google.com",
        timezone = "UTC+02:00 (Cairo)",
        currentTime = "2026-12-24 02:10:00"
    )

    override suspend fun connectAndLogin(): DriverResult<RouterOverview> {
        delay(450)
        return getOverview()
    }

    override suspend fun getOverview(): DriverResult<RouterOverview> = DriverResult.Success(
        RouterOverview(
            modelName = "VMG3625-T50B",
            firmwareVersion = "V550ABTL0b2z",
            host = "192.168.1.1",
            isConnected = true,
            uptimeText = "0ي 8س 22د",
            connectedCount = devices.size,
            connectionQuality = "ممتاز",
            lanMac = "AA:BB:CC:DD:EE:01",
            wanStatus = "متصل",
            wanRxKbps = 40957,
            wanTxKbps = 5119,
            dhcpStart = lanDhcp.poolStart,
            dhcpEnd = lanDhcp.poolEnd,
            guestSsid = guestWifis.firstOrNull()?.ssid.orEmpty()
        )
    )

    override suspend fun getConnectedDevices(): DriverResult<List<ConnectedDevice>> = DriverResult.Success(devices.toList())
    override suspend fun getBlockedMacs(): DriverResult<List<String>> = DriverResult.Success(blocked.toList())

    override suspend fun blockMac(mac: String): DriverResult<Unit> {
        val clean = mac.trim().lowercase()
        if (clean !in blocked) blocked.add(clean)
        devices.removeAll { it.macAddress.equals(clean, ignoreCase = true) }
        return DriverResult.Success(Unit)
    }

    override suspend fun unblockMac(mac: String): DriverResult<Unit> {
        blocked.removeAll { it.equals(mac.trim(), ignoreCase = true) }
        return DriverResult.Success(Unit)
    }

    override suspend fun getWifiConfig(band: String): DriverResult<WifiBandConfig> =
        DriverResult.Success(if (band.startsWith("5")) wifi5 else wifi24)

    override suspend fun updateWifiConfig(config: WifiBandConfig): DriverResult<Unit> {
        if (config.band.startsWith("5")) wifi5 = config else wifi24 = config
        return DriverResult.Success(Unit)
    }

    override suspend fun scanWifiChannels(band: String): DriverResult<ChannelScanReport> {
        val is5G = band.startsWith("5")
        val channels = if (is5G) listOf(36, 40, 44, 48, 149, 153, 157, 161) else (1..13).toList()
        val mockAps = if (is5G) {
            listOf(
                com.personal.netcontrol.tools.NetworkTools.ScannedAp(channel = 36, rssiDbm = -58, bandwidthMhz = 80),
                com.personal.netcontrol.tools.NetworkTools.ScannedAp(channel = 44, rssiDbm = -68, bandwidthMhz = 40),
                com.personal.netcontrol.tools.NetworkTools.ScannedAp(channel = 149, rssiDbm = -79, bandwidthMhz = 20)
            )
        } else {
            listOf(
                com.personal.netcontrol.tools.NetworkTools.ScannedAp(channel = 1, rssiDbm = -52, bandwidthMhz = 20),
                com.personal.netcontrol.tools.NetworkTools.ScannedAp(channel = 1, rssiDbm = -66, bandwidthMhz = 20),
                com.personal.netcontrol.tools.NetworkTools.ScannedAp(channel = 6, rssiDbm = -55, bandwidthMhz = 40),
                com.personal.netcontrol.tools.NetworkTools.ScannedAp(channel = 11, rssiDbm = -82, bandwidthMhz = 20)
            )
        }
        return DriverResult.Success(
            com.personal.netcontrol.tools.NetworkTools.scoreChannelsFromAps(
                is5GHz = is5G,
                allowedChannels = channels,
                aps = mockAps,
                sourceLabel = "الراوتر",
                sourceDetail = "بيانات تجريبية لمسح الراوتر الداخلي"
            )
        )
    }

    override suspend fun getGuestWifiConfigs(): DriverResult<List<GuestWifiConfig>> =
        DriverResult.Success(guestWifis.toList())

    override suspend fun updateGuestWifiConfig(config: GuestWifiConfig): DriverResult<Unit> {
        val idx = guestWifis.indexOfFirst { it.index == config.index }
        if (idx >= 0) guestWifis[idx] = config else guestWifis.add(config)
        return DriverResult.Success(Unit)
    }

    override suspend fun getDslLineInfo(): DriverResult<DslLineInfo> = DriverResult.Success(
        DslLineInfo(
            status = "Up",
            modulation = "ITU G.993.2 (VDSL2)",
            uptime = "8س 22د 15ث",
            qualityPercent = 100,
            qualityLabel = "ممتاز",
            downRateMbps = 40.9,
            upRateMbps = 5.1,
            maxDownMbps = 68.4,
            maxUpMbps = 14.2,
            snrDownDb = 25.6,
            snrUpDb = 19.3,
            attnDownDb = 8.4,
            attnUpDb = 4.2,
            crcDown = 0,
            crcUp = 0,
            fecDown = 0,
            fecUp = 0,
            channelType = "Fast/Fast"
        )
    )

    override suspend fun getDnsConfig(): DriverResult<DnsConfig> = DriverResult.Success(dns)
    override suspend fun updateDnsConfig(config: DnsConfig): DriverResult<Unit> {
        dns = config
        return DriverResult.Success(Unit)
    }

    override suspend fun getPppoeConfig(): DriverResult<PppoeConfig> = DriverResult.Success(pppoe)
    override suspend fun updatePppoeConfig(config: PppoeConfig): DriverResult<Unit> {
        pppoe = config
        return DriverResult.Success(Unit)
    }

    override suspend fun getDdnsConfig(): DriverResult<DdnsConfig> = DriverResult.Success(ddns)
    override suspend fun updateDdnsConfig(config: DdnsConfig): DriverResult<Unit> {
        ddns = config.copy(status = if (config.enabled) "مفعّل ومحدّث (Demo)" else "غير مفعّل")
        return DriverResult.Success(Unit)
    }

    override suspend fun getPortForwardRules(): DriverResult<List<PortForwardRule>> = DriverResult.Success(natRules.toList())
    override suspend fun addPortForwardRule(rule: PortForwardRule): DriverResult<Unit> {
        val nextIdx = (natRules.maxOfOrNull { it.index } ?: 0) + 1
        natRules.add(rule.copy(index = nextIdx))
        return DriverResult.Success(Unit)
    }
    override suspend fun deletePortForwardRule(index: Int): DriverResult<Unit> {
        natRules.removeAll { it.index == index }
        return DriverResult.Success(Unit)
    }

    override suspend fun getLanDhcpConfig(): DriverResult<LanDhcpConfig> = DriverResult.Success(lanDhcp)
    override suspend fun updateLanDhcpConfig(config: LanDhcpConfig): DriverResult<Unit> {
        lanDhcp = config
        return DriverResult.Success(Unit)
    }

    override suspend fun getStaticDhcpLeases(): DriverResult<List<StaticDhcpLease>> = DriverResult.Success(staticLeases.toList())
    override suspend fun addStaticDhcpLease(lease: StaticDhcpLease): DriverResult<Unit> {
        val nextIdx = (staticLeases.maxOfOrNull { it.index } ?: 0) + 1
        staticLeases.add(lease.copy(index = nextIdx))
        return DriverResult.Success(Unit)
    }
    override suspend fun deleteStaticDhcpLease(index: Int): DriverResult<Unit> {
        staticLeases.removeAll { it.index == index }
        return DriverResult.Success(Unit)
    }

    override suspend fun getFirewallConfig(): DriverResult<FirewallConfig> = DriverResult.Success(firewall)
    override suspend fun updateFirewallConfig(config: FirewallConfig): DriverResult<Unit> {
        firewall = config
        return DriverResult.Success(Unit)
    }

    override suspend fun getParentalRules(): DriverResult<List<ParentalRule>> = DriverResult.Success(parentalRules.toList())
    override suspend fun addParentalRule(rule: ParentalRule): DriverResult<Unit> {
        val nextIdx = (parentalRules.maxOfOrNull { it.index } ?: 0) + 1
        parentalRules.add(rule.copy(index = nextIdx))
        return DriverResult.Success(Unit)
    }
    override suspend fun deleteParentalRule(index: Int): DriverResult<Unit> {
        parentalRules.removeAll { it.index == index }
        return DriverResult.Success(Unit)
    }

    override suspend fun getLocalDnsEntries(): DriverResult<List<LocalDnsEntry>> = DriverResult.Success(localDns.toList())
    override suspend fun addLocalDnsEntry(entry: LocalDnsEntry): DriverResult<Unit> {
        val nextIdx = (localDns.maxOfOrNull { it.index } ?: 0) + 1
        localDns.add(entry.copy(index = nextIdx))
        return DriverResult.Success(Unit)
    }
    override suspend fun deleteLocalDnsEntry(index: Int): DriverResult<Unit> {
        localDns.removeAll { it.index == index }
        return DriverResult.Success(Unit)
    }

    override suspend fun getSystemTimeConfig(): DriverResult<SystemTimeConfig> = DriverResult.Success(sysTime)
    override suspend fun updateSystemTimeConfig(config: SystemTimeConfig): DriverResult<Unit> {
        sysTime = config
        return DriverResult.Success(Unit)
    }

    private var demoMgmt = ManagementServiceStatus(
        httpLan = true, httpsLan = true, httpsWan = false, sshLan = false, telnetLan = false, pingWan = false, httpsPort = 8443
    )

    override suspend fun getManagementServices(): DriverResult<ManagementServiceStatus> =
        DriverResult.Success(demoMgmt)

    override suspend fun updateHttpsRemoteAccess(enabled: Boolean, port: Int): DriverResult<Unit> {
        demoMgmt = demoMgmt.copy(httpsWan = enabled, httpsPort = port.coerceIn(1, 65535))
        return DriverResult.Success(Unit)
    }

    override suspend fun getRouterLogs(): DriverResult<List<String>> = DriverResult.Success(
        listOf(
            "02:01:12 [WAN] VDSL2 link is Up (40957/5119 Kbps)",
            "02:02:04 [DDNS] Updated myhome.ddns.net -> 41.44.120.85",
            "02:04:19 [DHCP] Lease assigned 192.168.1.101 to Galaxy-S24-Ultra",
            "02:05:44 [FIREWALL] DoS protection active (Level: Medium)"
        )
    )

    override suspend fun reboot(): DriverResult<Unit> {
        delay(500)
        return DriverResult.Success(Unit)
    }

    override suspend fun factoryReset(): DriverResult<Unit> {
        delay(500)
        return DriverResult.Success(Unit)
    }

    override suspend fun logout() {}
}
