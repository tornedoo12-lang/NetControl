package com.personal.netcontrol

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ChannelScanChTblUnitTest {

    @Test
    fun parsesChTblAndVaMetricsFromLiveZyxelShape() {
        val sample = """
            {
              "chTbl": [
                {"ch": 40, "va": 12},
                {"ch": 48, "va": 25},
                {"ch": 56, "va": 4},
                {"ch": 64, "va": 18}
              ]
            }
        """.trimIndent()
        val obj = JSONObject(sample)
        val arr = obj.optJSONArray("chTbl")
        assertNotNull(arr)
        assertEquals(4, arr!!.length())
        assertEquals(40, arr.getJSONObject(0).getInt("ch"))
        assertEquals(12.0, arr.getJSONObject(0).getDouble("va"), 0.001)
        assertEquals(56, arr.getJSONObject(2).getInt("ch"))
        assertEquals(4.0, arr.getJSONObject(2).getDouble("va"), 0.001)
    }
}
