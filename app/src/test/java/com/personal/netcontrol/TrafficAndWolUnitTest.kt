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
    fun trafficStatusPrefersActiveWanNameOverLargestInterface() {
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
        // Matching active WAN name wins over larger interface
        val matched = TrafficUsageLogic.parseTrafficCounters(pppPayload, preferredIfaceName = "ppp0")
        assertNotNull(matched)
        assertEquals("ppp0", matched!!.ifaceName)
        assertEquals(1000L, matched.bytesReceived)

        // Without matching name, falls back to largest
        val fallback = TrafficUsageLogic.parseTrafficCounters(pppPayload)
        assertNotNull(fallback)
        assertEquals("ppp1", fallback!!.ifaceName)
        assertEquals(5_000_000L, fallback.bytesReceived)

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
    fun trafficDeltaDetectsNormalWrapAndRebootSeparately() {
        val normal = TrafficUsageLogic.computeDelta(1000L, 500L, 2500L, 800L)
        assertFalse(normal.rebootDetected)
        assertFalse(normal.wrapDetected)
        assertEquals(1500L, normal.deltaRx)
        assertEquals(300L, normal.deltaTx)

        // Likely 32-bit counter rollover: prev close to 4 GiB -> small curr
        val prevNearMax = 0xFFFF_F000L // 4 GiB - 4096
        val wrap = TrafficUsageLogic.computeDelta(prevNearMax, 100L, 1024L, 200L)
        assertTrue(wrap.wrapDetected)
        assertFalse(wrap.rebootDetected)
        assertEquals(4096L + 1024L, wrap.deltaRx)
        assertEquals(100L, wrap.deltaTx)

        // Small prev -> smaller curr = genuine reboot reset
        val rebooted = TrafficUsageLogic.computeDelta(50_000L, 10_000L, 1200L, 400L)
        assertTrue(rebooted.rebootDetected)
        assertFalse(rebooted.wrapDetected)
        assertEquals(1200L, rebooted.deltaRx)
        assertEquals(400L, rebooted.deltaTx)

        // Uptime dropped MUST be treated as reboot even if prev counter was >= 2 GiB
        val uptimeReboot = TrafficUsageLogic.computeDelta(
            prevRx = prevNearMax,
            prevTx = 5000L,
            currRx = 1024L,
            currTx = 200L,
            prevUptimeSec = 86_400L,
            currUptimeSec = 120L
        )
        assertTrue(uptimeReboot.rebootDetected)
        assertFalse(uptimeReboot.wrapDetected)
        assertEquals(1024L, uptimeReboot.deltaRx)
        assertEquals(200L, uptimeReboot.deltaTx)
    }

    @Test
    fun wakeOnLanBuildsValid102ByteMagicPacketAndDirectedBroadcast() {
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
        assertNotNull(WakeOnLan.buildMagicPacket("ec-3e-b3-1e-d6-d1"))
        assertNotNull(WakeOnLan.buildMagicPacket("ec3e.b31e.d6d1"))
        assertNull(WakeOnLan.buildMagicPacket("invalid-mac"))

        assertEquals("192.168.1.255", WakeOnLan.deriveDirectedBroadcast("192.168.1.1"))
        assertEquals("10.0.0.255", WakeOnLan.deriveDirectedBroadcast("10.0.0.42"))
        assertNull(WakeOnLan.deriveDirectedBroadcast("not-an-ip"))
        assertNull(WakeOnLan.deriveDirectedBroadcast(null))
    }
}
