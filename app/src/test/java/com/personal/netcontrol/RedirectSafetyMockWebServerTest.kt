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

        var threw = false
        try {
            client.newCall(req).execute().use { }
        } catch (_: IOException) {
            threw = true
        }
        assertTrue("Expected redirect to WlWpsPBC to be blocked", threw)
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

        var threw = false
        try {
            client.newCall(req).execute().use { }
        } catch (_: IOException) {
            threw = true
        }
        assertTrue("Expected direct WlWpsStaPin request to be blocked", threw)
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
