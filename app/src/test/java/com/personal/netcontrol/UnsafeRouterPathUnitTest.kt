package com.personal.netcontrol

import com.personal.netcontrol.data.driver.LocalNetworkClient
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnsafeRouterPathUnitTest {

    @Test
    fun blocksUnsafeWpsPbcPairAndStapinPaths() {
        val blocked = listOf(
            "/cgi-bin/Wireless?action=WlWpsPBC",
            "/cgi-bin/Wireless?action=WlWpsStaPin",
            "/cgi-bin/wps_handle",
            "/cgi-bin/Wireless?action=pairing",
            "/cgi-bin/WPS",
            "/cgi-bin/wps",
            "/cgi-bin/DAL?oid=wps",
            "/cgi-bin/Wireless?action=WlWpsEnable",
            "/cgi-bin/Wireless?action=pair_device",
            "/cgi-bin/%77ps_handle",
            "/cgi-bin/%2577ps_handle",
            "/cgi-bin/Wireless?action=Wl%57psPBC",
            "/cgi-bin/Wireless?action=%2570airing",
            "/cgi-bin/%252525252577ps_handle",
            "/cgi-bin/%77ps_handle?a=100%",
            "/cgi-bin/%2577ps_handle?a=100%ZZ"
        )
        blocked.forEach { path ->
            assertTrue("Expected path to be blocked: $path", LocalNetworkClient.isUnsafeRouterPath(path))
        }
    }

    @Test
    fun allowsSafeDriverAndPingPaths() {
        val allowed = listOf(
            "/cgi-bin/ping_handle",
            "/cgi-bin/DAL?oid=status",
            "/cgi-bin/DAL?oid=wlan",
            "/cgi-bin/DAL?oid=macfilter",
            "/cgi-bin/Wireless?action=WlChScan&radioIdx=0",
            "/cgi-bin/Wireless?action=WlGetScanTime&radioIdx=0",
            "/cgi-bin/Wireless?action=WlCheck",
            "/cgi-bin/WLANTable_handle",
            "/getBasicInformation",
            "/getRSAPublickKey"
        )
        allowed.forEach { path ->
            assertFalse("Expected path to be allowed: $path", LocalNetworkClient.isUnsafeRouterPath(path))
        }
    }
}
