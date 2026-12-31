package com.personal.netcontrol

import com.personal.netcontrol.data.driver.ZyxelVmg3625Driver
import org.json.JSONObject
import org.junit.Assert.assertEquals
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
    fun `bandwidth returns 20 40 80 on 5GHz and 20 40 on 2_4GHz when key exists`() {
        val obj5 = JSONObject().put("bandwidth", "40MHz")
        assertEquals(listOf("40MHz", "20MHz", "80MHz"), ZyxelVmg3625Driver.resolveSupportedBandwidths(obj5, want5G = true))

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
}
