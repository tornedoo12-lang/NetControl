package com.personal.netcontrol

import com.personal.netcontrol.data.storage.FixtureSanitizer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FixtureSanitizerUnitTest {

    private fun isAllowedSanitizedMac(mac: String): Boolean =
        mac.uppercase().matches(Regex("^AA:BB:CC:00:00:[0-9A-F]{2}$"))

    private fun isAllowedIpv4(ip: String): Boolean {
        if (ip == "0.0.0.0" || ip == "127.0.0.1" || ip == "255.255.255.255") return true
        val p = ip.split(".").mapNotNull { it.toIntOrNull() }
        if (p.size != 4) return false
        return (p[0] == 192 && p[1] == 168) || p[0] == 10 || (p[0] == 172 && p[1] in 16..31)
    }

    @Test
    fun sanitizerNeverLeaksSecretsMacsOrPublicIps() {
        val realMac1Colon = "DC:A6:32:9F:44:1A"
        val realMac1Dash = "dc-a6-32-9f-44-1a"
        val realMac1Bare = "DCA6329F441A"
        val realMac2Dot = "14cc.20aa.88bb"

        val sensitivePayload = JSONObject().apply {
            put("SSID", "MyPrivateHomeWiFi")
            put("BSSID", realMac1Colon)
            put("PskDisplay", "SuperSecretWifiPass99!")
            put("KeyPassphrase", "LegacyPassphrase42!")
            put("WEPKey", "AABBCCDDEE")
            put("WpaPSK", "WpaSecretToken!")
            put("DefaultKey", "FactoryDefaultKey123")
            put("pppUsername", "20255512345@tedata.net.eg")
            put("pppPassword", "PppSecretPass!")
            put("PPPoE_ServiceName", "EG-CAI-ISP-001")
            put("ACS-URL", "https://acs.isp-example.net:7547/tr069")
            put("ACS-Username", "acs-admin")
            put("ACS-Password", "acs-secret-pass")
            put("dnsv4Server", "62.240.110.198,8.8.8.8")
            put("IMEI", "356938035643809")
            put("IMSI", "602011234567890")
            put("ICCID", "89200100123456789012")
            put("APN", "internet.isp.eg")
            put("SerialNumber", "S210Z99999999")
            put("ddnsHost", "myhome.ddnsfree.com")
            put("wanIp", "41.44.123.77")
            put("cgnatIp", "100.64.25.10")
            put("lanhosts", JSONArray().apply {
                put(JSONObject().apply {
                    put("HostName", "Ahmed-iPhone-15")
                    put("PhysAddress", realMac1Colon)
                    put("IPAddress", "192.168.1.42")
                    put("X_ZYXEL_SignalStrength", 4)
                })
                put(JSONObject().apply {
                    put("HostName", "LivingRoom-TV")
                    put("PhysAddress", realMac2Dot)
                    put("IPAddress", "192.168.1.55")
                    put("X_ZYXEL_RSSI", -62)
                })
            })
            put("wlanTable", JSONArray().apply {
                put(JSONObject().apply {
                    put("MACAddress", realMac1Dash)
                    put("RSSI", -58)
                    put("SNR", 28)
                    put("note", "assoc $realMac1Bare from 41.44.123.77")
                })
            })
        }

        val bundle = FixtureSanitizer.buildFixtureBundle(
            modelName = "VMG3625-T50B",
            firmwareVersion = "V550ABTL0b2z",
            sections = mapOf("snapshot" to sensitivePayload),
            rawLogs = listOf(
                "PPP auth failed for user=20255512345@tedata.net.eg mac=$realMac1Bare",
                "DHCP lease ip=41.44.123.77",
                "TR-069 inform ACS-URL https://acs.isp-example.net",
                "System heartbeat OK"
            ),
            includeSanitizedLogs = true
        )

        val forbiddenSecrets = listOf(
            "MyPrivateHomeWiFi", "SuperSecretWifiPass99!", "LegacyPassphrase42!",
            "AABBCCDDEE", "WpaSecretToken!", "FactoryDefaultKey123",
            "20255512345@tedata.net.eg", "PppSecretPass!", "EG-CAI-ISP-001",
            "acs.isp-example.net", "acs-admin", "acs-secret-pass",
            "62.240.110.198", "8.8.8.8", "356938035643809", "602011234567890",
            "89200100123456789012", "internet.isp.eg", "S210Z99999999",
            "myhome.ddnsfree.com", "41.44.123.77", "100.64.25.10",
            "Ahmed-iPhone-15", "LivingRoom-TV",
            realMac1Colon, realMac1Dash, realMac1Bare, realMac2Dot
        )
        forbiddenSecrets.forEach { secret ->
            assertFalse("SECRET LEAKED: $secret", bundle.contains(secret, ignoreCase = true))
        }

        // Assert EVERY MAC-like token in output uses the allowed AA:BB:CC:00:00:xx prefix
        Regex("\\b([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}\\b").findAll(bundle).forEach { m ->
            assertTrue("UNEXPECTED MAC LEAKED: ${m.value}", isAllowedSanitizedMac(m.value))
        }
        Regex("\\b[0-9A-Fa-f]{4}\\.[0-9A-Fa-f]{4}\\.[0-9A-Fa-f]{4}\\b").findAll(bundle).forEach { m ->
            throw AssertionError("DOT MAC LEAKED: ${m.value}")
        }

        // Assert EVERY IPv4 in output is strictly private LAN or structural
        Regex("\\b\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\b").findAll(bundle).forEach { m ->
            assertTrue("PUBLIC/CGNAT IP LEAKED: ${m.value}", isAllowedIpv4(m.value))
        }

        // Verify consistent MAC replacement between lanhosts and wlanTable
        val root = JSONObject(bundle)
        val snap = root.getJSONObject("sections").getJSONObject("snapshot")
        val lanMac = snap.getJSONArray("lanhosts").getJSONObject(0).getString("PhysAddress")
        val wlanMac = snap.getJSONArray("wlanTable").getJSONObject(0).getString("MACAddress")
        assertEquals("MAC mapping must stay consistent across sections", lanMac, wlanMac)
        assertTrue(isAllowedSanitizedMac(lanMac))

        // Verify unstructured sensitive log lines were dropped and clean heartbeat kept
        val safeLogs = root.getJSONArray("sanitizedLogs")
        assertEquals(1, safeLogs.length())
        assertEquals("System heartbeat OK", safeLogs.getString(0))
    }

    @Test
    fun logsAreExcludedByDefault() {
        val bundle = FixtureSanitizer.buildFixtureBundle(
            modelName = "VMG3625-T50B",
            firmwareVersion = "V550ABTL0b2z",
            sections = mapOf("dsl" to JSONObject().put("snrDown", 18.2)),
            rawLogs = listOf("System heartbeat OK")
        )
        assertFalse(JSONObject(bundle).has("sanitizedLogs"))
    }

    @Test
    fun sessionKeyAndCsrfJsonFieldsAreRedacted() {
        val raw = JSONObject()
            .put("sessionkey", "zNy4c0BnRz2v4727L30SuZ5Vl2uKSKdh")
            .put("SessionKey", "AbCdEfGhIjKlMnOpQrStUvWxYz012345")
            .put("CSRFToken", "csrf_secret_987654")
            .put("authUrl", "https://192.168.1.1/cgi-bin/DAL?oid=status&sessionkey=SECRET_SK_999")
            .put("modelName", "VMG3625-T50B")
        val clean = FixtureSanitizer.sanitizeJson(raw).toString()
        assertFalse(clean.contains("zNy4c0BnRz2v4727L30SuZ5Vl2uKSKdh"))
        assertFalse(clean.contains("AbCdEfGhIjKlMnOpQrStUvWxYz012345"))
        assertFalse(clean.contains("csrf_secret_987654"))
        assertFalse(clean.contains("SECRET_SK_999"))
        assertTrue(clean.contains("VMG3625-T50B"))
    }

    @Test
    fun ipv6AddressesAreCompletelyScrubbed() {
        val raw = JSONObject()
            .put("ipv6Global", "2001:db8:85a3:0000:0000:8a2e:0370:7334")
            .put("ipv6LinkLocal", "fe80::1a2b:3c4d:5e6f")
            .put("note", "peer=2a00:1450:4001:812::200e connected")
        val clean = FixtureSanitizer.sanitizeJson(raw).toString()
        assertFalse(clean.contains("2001:db8"))
        assertFalse(clean.contains("fe80::"))
        assertFalse(clean.contains("2a00:1450"))
        assertTrue(clean.contains("<IPV6>"))
    }

    @Test
    fun pureDigitBareMacInsideMacKeyIsReplaced() {
        val raw = JSONObject().put("macAddress", "001122334455")
        val clean = FixtureSanitizer.sanitizeJson(raw).getString("macAddress")
        assertFalse(clean.contains("001122334455"))
        assertTrue(isAllowedSanitizedMac(clean))
    }

    @Test
    fun privateLanIpsStayPrivateWhilePublicAndCgnatAreRedacted() {
        val raw = JSONObject()
            .put("gw", "192.168.1.1")
            .put("client10", "10.0.0.42")
            .put("client172", "172.16.5.9")
            .put("boundary172Public", "172.32.0.1")
            .put("cgnatLow", "100.64.0.1")
            .put("cgnatHigh", "100.127.255.254")
            .put("publicIp", "41.33.88.12")
        val clean = FixtureSanitizer.sanitizeJson(raw)
        assertEquals("192.168.1.1", clean.getString("gw"))
        assertTrue(isAllowedIpv4(clean.getString("client10")))
        assertTrue(isAllowedIpv4(clean.getString("client172")))
        assertEquals("<PUBLIC_IP>", clean.getString("boundary172Public"))
        assertEquals("<PUBLIC_IP>", clean.getString("cgnatLow"))
        assertEquals("<PUBLIC_IP>", clean.getString("cgnatHigh"))
        assertEquals("<PUBLIC_IP>", clean.getString("publicIp"))
    }

    @Test
    fun unstructuredLogSanitizerDropsAllSensitiveKeywords() {
        val lines = listOf(
            "login success user=admin",
            "password mismatch",
            "sessionkey=abc123 rotated",
            "sta mac=AA11BB22CC33 joined",
            "dns server changed to 1.1.1.1",
            "Link up 40957 kbps"
        )
        val out = FixtureSanitizer.sanitizeLogLines(lines)
        assertEquals(1, out.size)
        assertEquals("Link up 40957 kbps", out[0])
    }

    @Test
    fun diagnosticLogRedactionStripsSessionKeyAndTokens() {
        val sampleLines = listOf(
            "POST /UserLogin -> HTTP 200 (enc=true) {\"sessionkey\":\"SECRET_SK_12345\",\"loginLevel\":\"medium\"}",
            "GET /cgi-bin/DAL?oid=status&sessionkey=URL_SK_999&CSRFToken=CSRF_888",
            "Cookie: session=COOKIE_VAL_777; password=PASS_666"
        )
        val joined = FixtureSanitizer.sanitizeLogLines(sampleLines).joinToString("\n")
        assertFalse(joined.contains("SECRET_SK_12345"))
        assertFalse(joined.contains("URL_SK_999"))
        assertFalse(joined.contains("CSRF_888"))
        assertFalse(joined.contains("COOKIE_VAL_777"))
        assertFalse(joined.contains("PASS_666"))
    }
}
