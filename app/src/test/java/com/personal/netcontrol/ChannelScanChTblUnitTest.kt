package com.personal.netcontrol

import com.personal.netcontrol.data.driver.ZyxelVmg3625Driver
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelScanChTblUnitTest {

    @Test
    fun parseChTblMetricsReadsLiveZyxel5GHzPayloadDirectly() {
        val payload = JSONArray(
            """
            [
              {
                "chTbl": [
                  {"ch": 40, "va": 12},
                  {"ch": 48, "va": 25},
                  {"ch": 56, "va": 4},
                  {"ch": 64, "va": 18}
                ]
              }
            ]
            """.trimIndent()
        )
        val report = ZyxelVmg3625Driver.parseChTblMetrics(
            arr = payload,
            is5GHz = true,
            allowedChannels = listOf(36, 40, 44, 48, 56, 64),
            sourceTag = "WlChScan (r=2)"
        )
        assertNotNull("Expected production parseChTblMetrics to parse chTbl/va payload", report)
        assertEquals("5GHz", report!!.band)
        assertEquals("Lowest utilization channel (va=4) should be recommended", 56, report.bestChannel)
        val ch56 = report.scores.first { it.channel == 56 }
        assertTrue(ch56.isRecommended)
        assertEquals(96, ch56.score)
        assertEquals(4.0, ch56.overlappingLoad, 0.001)
    }
}
