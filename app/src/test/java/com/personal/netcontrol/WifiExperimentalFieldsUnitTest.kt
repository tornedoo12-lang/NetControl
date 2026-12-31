package com.personal.netcontrol

import com.personal.netcontrol.data.driver.GenericGponDriver
import com.personal.netcontrol.data.driver.ZyxelVmg3625Driver
import com.personal.netcontrol.data.model.DriverResult
import com.personal.netcontrol.data.model.FirewallConfig
import com.personal.netcontrol.data.model.PppoeConfig
import com.personal.netcontrol.data.model.RouterModelType
import com.personal.netcontrol.data.model.RouterProfile
import com.personal.netcontrol.data.model.WifiBandConfig
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiExperimentalFieldsUnitTest {

    @Test
    fun `bandwidth returns empty when router json omits bandwidth key`() {
        val obj = JSONObject().put("SSID", "TestNet")
        assertTrue(ZyxelVmg3625Driver.resolveSupportedBandwidths(obj, want5G = true).isEmpty())
        assertTrue(ZyxelVmg3625Driver.resolveSupportedBandwidths(obj, want5G = false).isEmpty())
    }

    @Test
    fun `bandwidth omits 80MHz on 5GHz when X_ZYXEL_AC80_Channels is absent`() {
        val obj = JSONObject().put("bandwidth", "40MHz")
        assertEquals(listOf("40MHz", "20MHz"), ZyxelVmg3625Driver.resolveSupportedBandwidths(obj, want5G = true))
    }

    @Test
    fun `bandwidth includes 80MHz on 5GHz when X_ZYXEL_AC80_Channels is present`() {
        val obj = JSONObject()
            .put("bandwidth", "40MHz")
            .put("X_ZYXEL_AC80_Channels", "36,40,44,48")
        assertEquals(listOf("40MHz", "20MHz", "80MHz"), ZyxelVmg3625Driver.resolveSupportedBandwidths(obj, want5G = true))

        val obj2 = JSONObject().put("bandwidth", "20MHz")
        assertEquals(listOf("20MHz", "40MHz"), ZyxelVmg3625Driver.resolveSupportedBandwidths(obj2, want5G = false))
    }

    @Test
    fun `security mode returns empty when router json omits SecurityMode key`() {
        val obj = JSONObject().put("SSID", "TestNet")
        assertTrue(ZyxelVmg3625Driver.resolveSupportedSecurityModes(obj).isEmpty())
    }

    @Test
    fun `security mode uses explicit router supported list when provided`() {
        val obj = JSONObject()
            .put("SecurityMode", "WPA2-PSK")
            .put("SecurityModeSupported", "WPA2-PSK,WPA3-SAE")
        assertEquals(listOf("WPA2-PSK", "WPA3-SAE"), ZyxelVmg3625Driver.resolveSupportedSecurityModes(obj))
    }

    @Test
    fun `security mode falls back to current plus experimental candidates when key exists without explicit list`() {
        val obj = JSONObject().put("SecurityMode", "WPA2-PSK")
        assertEquals(
            listOf("WPA2-PSK", "WPA2WPA3-PSK", "WPA3-SAE"),
            ZyxelVmg3625Driver.resolveSupportedSecurityModes(obj)
        )
    }

    @Test
    fun `changedOnly payload includes bandwidth and SecurityMode when changed`() {
        val matched = JSONObject()
            .put("SSID", "Home5G")
            .put("wlEnable", true)
            .put("wlHide", false)
            .put("MaxAssociatedDevices", 32)
            .put("WPSEnable", false)
            .put("AutoChannelEnable", false)
            .put("channel", 36)
            .put("bandwidth", "40MHz")
            .put("SecurityMode", "WPA2-PSK")
            .put("X_ZYXEL_Wireless_Mode", "11anac")

        val cfgBw = WifiBandConfig(
            band = "5GHz",
            ssid = "Home5G",
            channel = "36",
            bandwidth = "80MHz",
            securityMode = "WPA2-PSK"
        )
        val payloadBw = ZyxelVmg3625Driver.buildWifiChangedOnlyPayload(
            targetIndex = 5,
            config = cfgBw,
            matched = matched,
            zyxelMode = "11anac",
            existingMode = "11anac",
            isAutoChannel = false,
            explicitChannel = 36,
            passChanged = false,
            bandwidthChanged = true,
            securityModeChanged = false
        )
        assertEquals(5, payloadBw.getInt("Index"))
        assertEquals("80MHz", payloadBw.getString("bandwidth"))
        assertFalse(payloadBw.has("SecurityMode"))

        val cfgSec = cfgBw.copy(bandwidth = "40MHz", securityMode = "WPA3-SAE")
        val payloadSec = ZyxelVmg3625Driver.buildWifiChangedOnlyPayload(
            targetIndex = 5,
            config = cfgSec,
            matched = matched,
            zyxelMode = "11anac",
            existingMode = "11anac",
            isAutoChannel = false,
            explicitChannel = 36,
            passChanged = false,
            bandwidthChanged = false,
            securityModeChanged = true
        )
        assertEquals("WPA3-SAE", payloadSec.getString("SecurityMode"))
        assertFalse(payloadSec.has("bandwidth"))

        // No-change payload only contains Index (caller blocks sending it)
        val payloadEmpty = ZyxelVmg3625Driver.buildWifiChangedOnlyPayload(
            targetIndex = 5,
            config = cfgBw.copy(bandwidth = "40MHz", securityMode = "WPA2-PSK"),
            matched = matched,
            zyxelMode = "11anac",
            existingMode = "11anac",
            isAutoChannel = false,
            explicitChannel = 36,
            passChanged = false,
            bandwidthChanged = false,
            securityModeChanged = false
        )
        assertEquals(1, payloadEmpty.length())
    }

    @Test
    fun `formatNonSensitivePayloadLog redacts SSID and passwords`() {
        val payload = JSONObject()
            .put("Index", 5)
            .put("SSID", "SecretHome")
            .put("PskDisplay", "SuperSecret123")
            .put("bandwidth", "80MHz")
        val logged = ZyxelVmg3625Driver.formatNonSensitivePayloadLog(payload)
        assertTrue(logged.contains("bandwidth=80MHz"))
        assertTrue(logged.contains("SSID=<redacted>"))
        assertTrue(logged.contains("PskDisplay=<redacted>"))
        assertFalse(logged.contains("SecretHome"))
        assertFalse(logged.contains("SuperSecret123"))
    }

    @Test
    fun `verifyWifiFields fails explicitly when bandwidth or SecurityMode is missing from post-save json`() {
        val cfg = WifiBandConfig(
            band = "5GHz",
            ssid = "Home5G",
            channel = "36",
            bandwidth = "80MHz",
            securityMode = "WPA3-SAE"
        )
        val afterMissing = JSONObject()
            .put("SSID", "Home5G")
            .put("AutoChannelEnable", false)
            .put("channel", "36")
        val diffs = ZyxelVmg3625Driver.verifyWifiFields(cfg, afterMissing)
        assertTrue(diffs.any { it.contains("bandwidth") })
        assertTrue(diffs.any { it.contains("SecurityMode") })
    }

    @Test
    fun `default PppoeConfig and FirewallConfig never claim connected or enabled`() {
        val ppp = PppoeConfig()
        assertEquals("", ppp.status)
        assertEquals("", ppp.serviceName)
        assertEquals("", ppp.vlanId)

        val fw = FirewallConfig()
        assertFalse(fw.enabled)
        assertEquals("", fw.level)
    }

    @Test
    fun `GenericGponDriver returns explicit Error instead of fake default objects`() = runBlocking {
        val driver = GenericGponDriver(
            RouterProfile(
                id = "test-gpon",
                name = "Test GPON",
                host = "192.168.100.1",
                username = "admin",
                modelType = RouterModelType.HUAWEI_HG8245H
            )
        )
        assertTrue(driver.getDnsConfig() is DriverResult.Error)
        assertTrue(driver.getPppoeConfig() is DriverResult.Error)
        assertTrue(driver.getDdnsConfig() is DriverResult.Error)
        assertTrue(driver.getLanDhcpConfig() is DriverResult.Error)
        assertTrue(driver.getFirewallConfig() is DriverResult.Error)
        assertTrue(driver.getSystemTimeConfig() is DriverResult.Error)
        assertTrue(driver.getManagementServices() is DriverResult.Error)
    }

    @Test
    fun `changedOnly payload never leaks AutoChannelEnable during SecurityMode or bandwidth change`() {
        val matched = JSONObject()
            .put("SSID", "Home5G")
            .put("AutoChannelEnable", false)
            .put("channel", 48)
            .put("bandwidth", "40MHz")
            .put("SecurityMode", "WPA2-Personal")
            .put("X_ZYXEL_Wireless_Mode", "11anac")

        val cfgSec = WifiBandConfig(
            band = "5GHz",
            ssid = "Home5G",
            channel = "Auto",
            bandwidth = "40MHz",
            securityMode = "WPA3-SAE"
        )
        val payloadSec = ZyxelVmg3625Driver.buildWifiChangedOnlyPayload(
            targetIndex = 1,
            config = cfgSec,
            matched = matched,
            zyxelMode = "11anac",
            existingMode = "11anac",
            isAutoChannel = true, // Simulate stale Auto from UI
            explicitChannel = null,
            passChanged = false,
            bandwidthChanged = false,
            securityModeChanged = true
        )
        assertEquals(2, payloadSec.length())
        assertEquals(1, payloadSec.getInt("Index"))
        assertEquals("WPA3-SAE", payloadSec.getString("SecurityMode"))
        assertFalse(payloadSec.has("AutoChannelEnable"))
        assertFalse(payloadSec.has("channel"))

        val payloadBw = ZyxelVmg3625Driver.buildWifiChangedOnlyPayload(
            targetIndex = 5,
            config = cfgSec.copy(bandwidth = "80MHz", securityMode = "WPA2-Personal"),
            matched = matched,
            zyxelMode = "11anac",
            existingMode = "11anac",
            isAutoChannel = true,
            explicitChannel = null,
            passChanged = false,
            bandwidthChanged = true,
            securityModeChanged = false
        )
        assertEquals(2, payloadBw.length())
        assertEquals("80MHz", payloadBw.getString("bandwidth"))
        assertFalse(payloadBw.has("AutoChannelEnable"))
        assertFalse(payloadBw.has("channel"))
    }
}
