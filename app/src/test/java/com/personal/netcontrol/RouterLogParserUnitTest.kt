package com.personal.netcontrol

import com.personal.netcontrol.data.driver.RouterLogParser
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RouterLogParserUnitTest {

    @Test
    fun unwrapsZyxelNestedResultArrayAndClassifiesLevels() {
        val raw = JSONObject(
            """
            {
              "Object": [{
                "Ret": "ZCFG_SUCCESS",
                "Oid": "RDM_OID_LOG_CLASSIFY",
                "Iid": [1,0,0,0,0,0],
                "result": [
                  "Dec 29 10:00:01 router daemon.info pppd[123]: Connection established",
                  "Dec 29 10:00:05 router daemon.warn dnsmasq[45]: query timeout",
                  "Dec 29 10:00:10 router daemon.err kernel: link error detected"
                ]
              }]
            }
            """.trimIndent()
        )
        val lines = RouterLogParser.parseLogs(raw)
        assertEquals(3, lines.size)
        assertTrue(lines[0].contains("[معلومات]"))
        assertTrue(lines[1].contains("[تحذير]"))
        assertTrue(lines[2].contains("[خطأ]"))
        assertFalse(lines.any { it.contains("RDM_OID_LOG_CLASSIFY") })
    }

    @Test
    fun skipsEmptyWrapperMetadataOnlyObjects() {
        val emptyMeta = JSONObject("""{"Object":[{"Ret":"ZCFG_SUCCESS","Oid":"RDM_OID_LOG_CLASSIFY","Iid":[1,0,0,0,0,0],"result":"ZCFG_SUCCESS"}]}""")
        assertTrue(RouterLogParser.parseLogs(emptyMeta).isEmpty())
    }
}
