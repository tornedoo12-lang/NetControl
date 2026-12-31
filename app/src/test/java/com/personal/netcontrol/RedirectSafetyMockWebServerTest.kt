package com.personal.netcontrol

import com.personal.netcontrol.data.driver.LocalNetworkClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

class RedirectSafetyMockWebServerTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun blocksRedirectToUnsafeWpsPathWithoutRequestingTarget() {
        server.enqueue(
            MockResponse()
                .setResponseCode(302)
                .addHeader("Location", "/cgi-bin/Wireless?action=WlWpsPBC")
        )
        val client = LocalNetworkClient.buildLanClient(
            targetHost = server.hostName,
            allowCleartext = true
        )
        val req = Request.Builder()
            .url(server.url("/cgi-bin/DAL?oid=status"))
            .get()
            .build()

        var blocked = false
        try {
            client.newCall(req).execute().use { }
        } catch (_: LocalNetworkClient.BlockedRouterPathException) {
            blocked = true
        }
        assertTrue("Expected BlockedRouterPathException for redirect to WlWpsPBC", blocked)
        assertEquals("Blocked target must never be requested", 1, server.requestCount)
    }

    @Test
    fun blocksDirectUnsafeWpsStaPinRequestBeforeWire() {
        val client = LocalNetworkClient.buildLanClient(
            targetHost = server.hostName,
            allowCleartext = true
        )
        val req = Request.Builder()
            .url(server.url("/cgi-bin/Wireless?action=WlWpsStaPin"))
            .get()
            .build()

        var blocked = false
        try {
            client.newCall(req).execute().use { }
        } catch (_: LocalNetworkClient.BlockedRouterPathException) {
            blocked = true
        }
        assertTrue("Expected BlockedRouterPathException for direct WlWpsStaPin", blocked)
        assertEquals("Server must receive zero requests", 0, server.requestCount)
    }

    @Test
    fun blocksDoubleEncodedWpsPathBeforeWire() {
        val client = LocalNetworkClient.buildLanClient(
            targetHost = server.hostName,
            allowCleartext = true
        )
        val req = Request.Builder()
            .url(server.url("/cgi-bin/%2577ps_handle"))
            .get()
            .build()

        var blocked = false
        try {
            client.newCall(req).execute().use { }
        } catch (_: LocalNetworkClient.BlockedRouterPathException) {
            blocked = true
        }
        assertTrue("Expected BlockedRouterPathException for double-encoded %2577ps_handle", blocked)
        assertEquals("Server must receive zero requests", 0, server.requestCount)
    }

    @Test
    fun blocksEncodedWpsWithMalformedTrailingPercentBeforeWire() {
        val client = LocalNetworkClient.buildLanClient(
            targetHost = server.hostName,
            allowCleartext = true
        )
        val req = Request.Builder()
            .url(server.url("/cgi-bin/%77ps_handle?a=100%"))
            .get()
            .build()

        var blocked = false
        try {
            client.newCall(req).execute().use { }
        } catch (_: LocalNetworkClient.BlockedRouterPathException) {
            blocked = true
        }
        assertTrue("Expected BlockedRouterPathException for %77ps_handle?a=100%", blocked)
        assertEquals("Server must receive zero requests", 0, server.requestCount)
    }

    @Test
    fun blocksSixLayerEncodedWpsBeforeWire() {
        val client = LocalNetworkClient.buildLanClient(
            targetHost = server.hostName,
            allowCleartext = true
        )
        val req = Request.Builder()
            .url(server.url("/cgi-bin/%252525252577ps_handle"))
            .get()
            .build()

        var blocked = false
        try {
            client.newCall(req).execute().use { }
        } catch (_: LocalNetworkClient.BlockedRouterPathException) {
            blocked = true
        }
        assertTrue("Expected BlockedRouterPathException for 6-layer encoded WPS path", blocked)
        assertEquals("Server must receive zero requests", 0, server.requestCount)
    }

    @Test
    fun allowsSafePingRedirectAndStatusRequest() {
        server.enqueue(
            MockResponse()
                .setResponseCode(302)
                .addHeader("Location", "/cgi-bin/ping_handle")
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody("{\"ok\":true}"))
        val client = LocalNetworkClient.buildLanClient(
            targetHost = server.hostName,
            allowCleartext = true
        )
        val req = Request.Builder()
            .url(server.url("/cgi-bin/DAL?oid=status"))
            .get()
            .build()

        client.newCall(req).execute().use { resp ->
            assertEquals(200, resp.code)
        }
        assertEquals(2, server.requestCount)
    }
}
