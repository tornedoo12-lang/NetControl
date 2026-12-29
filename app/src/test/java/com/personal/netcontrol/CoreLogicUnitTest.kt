package com.personal.netcontrol

import com.personal.netcontrol.data.driver.RouterAutoDetector
import com.personal.netcontrol.data.model.RouterModelType
import com.personal.netcontrol.tools.NetworkTools
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreLogicUnitTest {

    @Test
    fun cgnatAndPrivateIpDetection() {
        assertTrue(NetworkTools.isCgnatOrPrivateIp("100.64.0.1"))
        assertTrue(NetworkTools.isCgnatOrPrivateIp("100.127.255.254"))
        assertTrue(NetworkTools.isCgnatOrPrivateIp("192.168.1.1"))
        assertTrue(NetworkTools.isCgnatOrPrivateIp("10.0.0.5"))
        assertTrue(NetworkTools.isCgnatOrPrivateIp("172.16.4.2"))
        assertFalse(NetworkTools.isCgnatOrPrivateIp("100.63.255.255"))
        assertFalse(NetworkTools.isCgnatOrPrivateIp("100.128.0.1"))
        assertFalse(NetworkTools.isCgnatOrPrivateIp("8.8.8.8"))
        assertFalse(NetworkTools.isCgnatOrPrivateIp(""))
    }

    @Test
    fun wifiFrequencyToChannelMapping() {
        assertEquals(1, NetworkTools.frequencyToChannel(2412))
        assertEquals(6, NetworkTools.frequencyToChannel(2437))
        assertEquals(11, NetworkTools.frequencyToChannel(2462))
        assertEquals(13, NetworkTools.frequencyToChannel(2472))
        assertEquals(14, NetworkTools.frequencyToChannel(2484))
        assertEquals(36, NetworkTools.frequencyToChannel(5180))
        assertEquals(40, NetworkTools.frequencyToChannel(5200))
        assertEquals(149, NetworkTools.frequencyToChannel(5745))
    }

    @Test
    fun routerAutoDetectorConfidenceAndHostCleaning() {
        assertEquals(3, RouterAutoDetector.confidenceScore("API مباشر مؤكد"))
        assertEquals(2, RouterAutoDetector.confidenceScore("مكتشف بالتوقيع"))
        assertEquals(1, RouterAutoDetector.confidenceScore("مكتشف تلقائياً"))
        assertEquals(0, RouterAutoDetector.confidenceScore("unknown"))

        assertEquals("192.168.1.1", RouterAutoDetector.cleanHost("https://192.168.1.1/login"))
        assertEquals("router.local", RouterAutoDetector.cleanHost("http://router.local/"))
        assertEquals("192.168.100.1", RouterAutoDetector.cleanHost("  192.168.100.1  "))
    }

    @Test
    fun routerAutoDetectorModelExtraction() {
        assertEquals("VMG3625-T50B", RouterAutoDetector.extractModelCode("Zyxel VMG3625-T50B", ""))
        assertEquals("DG8045", RouterAutoDetector.extractModelCode("EchoLife DG8045", ""))
        assertEquals("HG8245H5", RouterAutoDetector.extractModelCode("", "<div>HG8245H5</div>"))
        assertNull(RouterAutoDetector.extractModelCode("Content Font Front", "<html><body>Hello</body></html>"))
    }

    @Test
    fun singleBandDg8045HasNo5GHzSupport() {
        assertFalse(RouterModelType.HUAWEI_DG8045.supports5GHz)
        assertTrue(RouterModelType.ZYXEL_VMG3625_T50B.supports5GHz)
    }

    @Test
    fun orgJsonFixtureParsingWorksOnJvm() {
        val sample = JSONObject("""{"result":"ZCFG_SUCCESS","ModelName":"VMG3625-T50B","SoftwareVersion":"V550ABTL0b2z"}""")
        assertEquals("ZCFG_SUCCESS", sample.getString("result"))
        assertEquals("VMG3625-T50B", sample.getString("ModelName"))
    }

    @Test
    fun publicHostRejectsCleartextInLocalNetworkClient() {
        val publicDefault = com.personal.netcontrol.data.driver.LocalNetworkClient.buildLanClient(
            targetHost = "example.com",
            allowCleartext = false
        )
        assertTrue(
            "Public host must not allow CLEARTEXT",
            publicDefault.connectionSpecs.all { it.isTls }
        )

        val publicForced = com.personal.netcontrol.data.driver.LocalNetworkClient.buildLanClient(
            targetHost = "example.com",
            allowCleartext = true
        )
        assertTrue(
            "Public host must reject CLEARTEXT even when allowCleartext=true",
            publicForced.connectionSpecs.all { it.isTls }
        )

        val lanAllowed = com.personal.netcontrol.data.driver.LocalNetworkClient.buildLanClient(
            targetHost = "192.168.1.1",
            allowCleartext = true
        )
        assertTrue(
            "Private LAN host should allow CLEARTEXT fallback when allowed",
            lanAllowed.connectionSpecs.any { !it.isTls }
        )

        val lanDenied = com.personal.netcontrol.data.driver.LocalNetworkClient.buildLanClient(
            targetHost = "192.168.1.1",
            allowCleartext = false
        )
        assertTrue(
            "Remote mode (allowCleartext=false) must reject CLEARTEXT even on private IP",
            lanDenied.connectionSpecs.all { it.isTls }
        )
    }

    @Test
    fun zyxelDriverUsesUnifiedSessionStorageKey() {
        val candidates = listOf(
            java.io.File("src/main/java/com/personal/netcontrol/data/driver/ZyxelVmg3625Driver.kt"),
            java.io.File("app/src/main/java/com/personal/netcontrol/data/driver/ZyxelVmg3625Driver.kt")
        )
        val driverFile = candidates.firstOrNull { it.exists() }
        assertTrue("ZyxelVmg3625Driver.kt must be accessible from unit test cwd", driverFile != null)
        val src = driverFile!!.readText()
        assertFalse(
            "saveZyxelSession must never use profile.id",
            Regex("""saveZyxelSession\(\s*profile\.id""").containsMatchIn(src)
        )
        assertFalse(
            "loadZyxelSession must never use profile.id",
            Regex("""loadZyxelSession\(\s*profile\.id""").containsMatchIn(src)
        )
        assertFalse(
            "clearZyxelSession must never use profile.id",
            Regex("""clearZyxelSession\(\s*profile\.id""").containsMatchIn(src)
        )
        assertTrue(src.contains("saveZyxelSession(sessionStorageKey"))
        assertTrue(src.contains("loadZyxelSession(sessionStorageKey"))
        assertTrue(src.contains("clearZyxelSession(sessionStorageKey"))
    }

    @Test
    fun ouiLookupNormalizationAndRandomizedDetection() {
        val oui = com.personal.netcontrol.data.driver.OuiLookup
        assertEquals("EC3EB31ED6D1", oui.normalizeMac("ec:3e:b3:1e:d6:d1"))
        assertEquals("EC3EB31ED6D1", oui.normalizeMac("ec-3e-b3-1e-d6-d1"))
        assertEquals("EC3EB31ED6D1", oui.normalizeMac("ec3e.b31e.d6d1"))
        assertEquals("", oui.normalizeMac("not-a-mac"))

        // Randomized (locally administered bit 0x02 set on first octet) across separators
        assertTrue(oui.isRandomizedMac("da:a1:19:00:11:22"))
        assertTrue(oui.isRandomizedMac("da-a1-19-00-11-22"))
        assertTrue(oui.isRandomizedMac("02:11:22:33:44:55"))
        assertFalse(oui.isRandomizedMac("ec:3e:b3:1e:d6:d1"))

        // Real OUI match vs unknown prefix vs randomized MAC
        assertEquals("Zyxel", oui.lookupVendor("ec:3e:b3:1e:d6:d1"))
        assertEquals("Apple", oui.lookupVendor("F0-18-98-11-22-33"))
        assertNull(oui.lookupVendor("00:00:01:22:33:44"))
        assertNull(oui.lookupVendor("da:a1:19:00:11:22"))
    }
}
