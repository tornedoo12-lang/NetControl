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
        val publicClient = com.personal.netcontrol.data.driver.LocalNetworkClient.buildLanClient("example.com")
        assertTrue(
            "Public host must not allow CLEARTEXT",
            publicClient.connectionSpecs.all { it.isTls }
        )

        val lanClient = com.personal.netcontrol.data.driver.LocalNetworkClient.buildLanClient("192.168.1.1")
        assertTrue(
            "Private LAN host should allow CLEARTEXT fallback",
            lanClient.connectionSpecs.any { !it.isTls }
        )
    }
}
