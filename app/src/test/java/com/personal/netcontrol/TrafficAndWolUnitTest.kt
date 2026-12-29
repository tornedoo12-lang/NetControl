package com.personal.netcontrol

import com.personal.netcontrol.data.driver.TrafficUsageLogic
import com.personal.netcontrol.tools.WakeOnLan
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrafficAndWolUnitTest {

    @Test
    fun trafficStatusParsesPppIfaceAndIpIfaceCounters() {
        val pppPayload = JSONObject(
            """
            {
              "result": "ZCFG_SUCCESS",
              "Object": [{
                "pppIface": [
                  {"Name": "ppp0", "BytesReceived": "1000", "BytesSent": "250"},
                  {"Name": "ppp1", "BytesReceived": "5000000", "BytesSent": "1200000"}
                ]
              }]
            }
            """.trimIndent()
        )
        val ppp = TrafficUsageLogic.parseTrafficCounters(pppPayload)
        assertNotNull(ppp)
        assertEquals("ppp1", ppp!!.ifaceName)
        assertEquals(5_000_000L, ppp.bytesReceived)
        assertEquals(1_200_000L, ppp.bytesSent)

        val ipPayload = JSONObject(
            """{"Object":[{"ipIface":[{"Name":"br0","RxBytes":4096,"TxBytes":2048}]}]}"""
        )
        val ip = TrafficUsageLogic.parseTrafficCounters(ipPayload)
        assertNotNull(ip)
        assertEquals(4096L, ip!!.bytesReceived)
        assertEquals(2048L, ip.bytesSent)

        // Missing counters must return null (never fake zero)
        assertNull(TrafficUsageLogic.parseTrafficCounters(JSONObject("""{"Object":[{"pppIface":[{"Name":"ppp0"}]}]}""")))
        assertNull(TrafficUsageLogic.parseTrafficCounters(null))
    }

    @Test
    fun trafficDeltaDetectsNormalIncrementAndRouterReboot() {
        val normal = TrafficUsageLogic.computeDelta(1000L, 500L, 2500L, 800L)
        assertFalse(normal.rebootDetected)
        assertEquals(1500L, normal.deltaRx)
        assertEquals(300L, normal.deltaTx)

        val rebooted = TrafficUsageLogic.computeDelta(50_000L, 10_000L, 1200L, 400L)
        assertTrue(rebooted.rebootDetected)
        assertEquals(1200L, rebooted.deltaRx)
        assertEquals(400L, rebooted.deltaTx)
    }

    @Test
    fun wakeOnLanBuildsValid102ByteMagicPacket() {
        val pkt = WakeOnLan.buildMagicPacket("ec:3e:b3:1e:d6:d1")
        assertNotNull(pkt)
        assertEquals(WakeOnLan.MAGIC_PACKET_SIZE, pkt!!.size)
        for (i in 0 until 6) assertEquals(0xFF.toByte(), pkt[i])
        val expectedMac = byteArrayOf(0xEC.toByte(), 0x3E, 0xB3.toByte(), 0x1E, 0xD6.toByte(), 0xD1.toByte())
        for (rep in 0 until 16) {
            for (b in 0 until 6) {
                assertEquals(expectedMac[b], pkt[6 + rep * 6 + b])
            }
        }
        // Accepts dash and dot separators as well
        assertNotNull(WakeOnLan.buildMagicPacket("ec-3e-b3-1e-d6-d1"))
        assertNotNull(WakeOnLan.buildMagicPacket("ec3e.b31e.d6d1"))
        // Rejects invalid MAC
        assertNull(WakeOnLan.buildMagicPacket("invalid-mac"))
    }
}
