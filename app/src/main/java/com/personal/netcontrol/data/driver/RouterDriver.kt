package com.personal.netcontrol.data.driver

import com.personal.netcontrol.data.model.*

data class DriverCapabilities(
    val supportsFullApi: Boolean = false,
    val supportsChannelScan: Boolean = false,
    val supportsWifiWrite: Boolean = false,
    val isExperimental: Boolean = true
)

interface RouterDriver {
    val diagnosticLog: List<String>
    val capabilities: DriverCapabilities get() = DriverCapabilities()

    suspend fun connectAndLogin(): DriverResult<RouterOverview>
    suspend fun getOverview(): DriverResult<RouterOverview>
    suspend fun getConnectedDevices(): DriverResult<List<ConnectedDevice>>
    suspend fun getBlockedMacs(): DriverResult<List<String>>
    suspend fun blockMac(mac: String): DriverResult<Unit>
    suspend fun unblockMac(mac: String): DriverResult<Unit>
    suspend fun getWifiConfig(band: String): DriverResult<WifiBandConfig>
    suspend fun updateWifiConfig(config: WifiBandConfig): DriverResult<Unit>
    suspend fun scanWifiChannels(band: String): DriverResult<ChannelScanReport> =
        DriverResult.Error("فحص القنوات المباشر غير مدعوم لهذا الراوتر")
    suspend fun getGuestWifiConfigs(): DriverResult<List<GuestWifiConfig>>
    suspend fun updateGuestWifiConfig(config: GuestWifiConfig): DriverResult<Unit>
    suspend fun getDslLineInfo(): DriverResult<DslLineInfo>
    suspend fun getDnsConfig(): DriverResult<DnsConfig>
    suspend fun updateDnsConfig(config: DnsConfig): DriverResult<Unit>
    suspend fun getPppoeConfig(): DriverResult<PppoeConfig>
    suspend fun updatePppoeConfig(config: PppoeConfig): DriverResult<Unit>
    suspend fun getWanTrafficCounters(): DriverResult<TrafficUsageLogic.TrafficCounters?> =
        DriverResult.Error("عدادات استهلاك خط الراوتر (WAN) غير مدعومة لهذا الراوتر")

    // Extended full router features
    suspend fun getDdnsConfig(): DriverResult<DdnsConfig>
    suspend fun updateDdnsConfig(config: DdnsConfig): DriverResult<Unit>
    suspend fun getPortForwardRules(): DriverResult<List<PortForwardRule>>
    suspend fun addPortForwardRule(rule: PortForwardRule): DriverResult<Unit>
    suspend fun deletePortForwardRule(index: Int): DriverResult<Unit>
    suspend fun getLanDhcpConfig(): DriverResult<LanDhcpConfig>
    suspend fun updateLanDhcpConfig(config: LanDhcpConfig): DriverResult<Unit>
    suspend fun getStaticDhcpLeases(): DriverResult<List<StaticDhcpLease>>
    suspend fun addStaticDhcpLease(lease: StaticDhcpLease): DriverResult<Unit>
    suspend fun deleteStaticDhcpLease(index: Int): DriverResult<Unit>
    suspend fun getFirewallConfig(): DriverResult<FirewallConfig>
    suspend fun updateFirewallConfig(config: FirewallConfig): DriverResult<Unit>
    suspend fun getParentalRules(): DriverResult<List<ParentalRule>>
    suspend fun addParentalRule(rule: ParentalRule): DriverResult<Unit>
    suspend fun deleteParentalRule(index: Int): DriverResult<Unit>
    suspend fun getLocalDnsEntries(): DriverResult<List<LocalDnsEntry>>
    suspend fun addLocalDnsEntry(entry: LocalDnsEntry): DriverResult<Unit>
    suspend fun deleteLocalDnsEntry(index: Int): DriverResult<Unit>
    suspend fun getSystemTimeConfig(): DriverResult<SystemTimeConfig>
    suspend fun updateSystemTimeConfig(config: SystemTimeConfig): DriverResult<Unit>
    suspend fun getManagementServices(): DriverResult<ManagementServiceStatus>
    suspend fun updateHttpsRemoteAccess(enabled: Boolean, port: Int): DriverResult<Unit>
    suspend fun getRouterLogs(): DriverResult<List<String>>

    suspend fun reboot(): DriverResult<Unit>
    suspend fun factoryReset(): DriverResult<Unit>
    suspend fun logout()
}
