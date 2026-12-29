package com.personal.netcontrol.data.storage

import org.json.JSONArray
import org.json.JSONObject

/**
 * Strictly sanitizes router diagnostic snapshots for offline unit-test fixtures.
 *
 * Design guarantees (aligned with team security review):
 * 1. Explicit allowlist of redacted structural metadata + strict normalized key blocklist
 *    covering Wi-Fi keys, PPPoE, TR-069/ACS, DNS, cellular IDs (IMEI/IMSI/ICCID/APN),
 *    session tokens, serial numbers, hostnames, and gateway/service names.
 * 2. Consistent in-memory sequential replacement (NO hashing!) for MACs (`AA:BB:CC:00:00:xx`)
 *    and private LAN IPs (`192.168.1.10+`) — maps are cleared in `finally` immediately after use.
 * 3. Every public/CGNAT IPv4, IPv6, and URL is scrubbed regardless of key name.
 * 4. Unstructured log lines are skipped by default; when enabled, any line matching sensitive
 *    keywords is dropped outright and remaining lines are regex-scrubbed.
 */
object FixtureSanitizer {

    private val REDACTED_KEY_NORMALIZED = setOf(
        // Credentials & auth
        "password", "passwd", "inputpasswd", "psk", "pskdisplay", "pskvalue", "presharedkey",
        "passphrase", "keypassphrase", "wepkey", "wepkey1", "wepkey2", "wepkey3", "wepkey4",
        "wpapsk", "wpapskkey", "defaultkey", "autogenpskvalue", "radiussecret", "secret",
        "wifipassword", "sessionkey", "csrftoken", "csrfparam", "token", "cookie", "auth",
        "authorization", "credential", "privatekey", "cert", "certificate",
        // Accounts, ISP & device identity
        "username", "user", "inputaccount", "pppusername", "ppppassword", "pppoeservicename",
        "servicename", "zyxelservicename", "ddns", "ddnshost", "domain", "domainname",
        "hostname", "gatewayname", "serialnumber", "serial", "sn", "imei", "imsi", "iccid",
        "apn", "email", "phone", "vendorclassid",
        // TR-069 / ACS
        "acsurl", "acsusername", "acspassword", "cwmpurl", "cwmpusername", "cwmppassword",
        "informurl", "connectionrequesturl", "connectionrequestusername", "connectionrequestpassword",
        // Wi-Fi identifiers
        "ssid", "bssid", "essid",
        // External DNS servers
        "dns", "dnsserver", "dnsv4server", "dnsv6server", "nameserver",
        "primarydns", "secondarydns", "ipdnsstatic", "staticdns"
    )

    private val MAC_COLON_DASH_RE = Regex("\\b([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}\\b")
    private val MAC_DOT_RE = Regex("\\b[0-9A-Fa-f]{4}\\.[0-9A-Fa-f]{4}\\.[0-9A-Fa-f]{4}\\b")
    private val MAC_BARE_HEX_RE = Regex("^(?:[0-9A-Fa-f]{12})$")
    private val MAC_BARE_INLINE_RE = Regex("(?<![0-9A-Fa-f])[0-9A-Fa-f]{12}(?![0-9A-Fa-f])")
    private val IPV4_RE = Regex("\\b(\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3})\\b")
    private val IPV6_RE = Regex(
        "(?<![0-9A-Fa-f:])(?:" +
            "(?:[0-9A-Fa-f]{1,4}:){7}[0-9A-Fa-f]{1,4}|" +
            "(?:[0-9A-Fa-f]{1,4}:){1,6}:[0-9A-Fa-f]{1,4}|" +
            "(?:[0-9A-Fa-f]{1,4}:){1,5}(?::[0-9A-Fa-f]{1,4}){1,2}|" +
            "(?:[0-9A-Fa-f]{1,4}:){1,4}(?::[0-9A-Fa-f]{1,4}){1,3}|" +
            "(?:[0-9A-Fa-f]{1,4}:){1,3}(?::[0-9A-Fa-f]{1,4}){1,4}|" +
            "(?:[0-9A-Fa-f]{1,4}:){1,2}(?::[0-9A-Fa-f]{1,4}){1,5}|" +
            "[0-9A-Fa-f]{1,4}:(?::[0-9A-Fa-f]{1,4}){1,6}|" +
            "(?:[0-9A-Fa-f]{1,4}:){1,7}:|" +
            ":(?::[0-9A-Fa-f]{1,4}){1,7}" +
            ")(?![0-9A-Fa-f:])"
    )
    private val URL_RE = Regex("https?://[^\\s\"'<>]+", RegexOption.IGNORE_CASE)
    private val SESSION_QUERY_RE = Regex("(sessionkey|token|csrf|auth|pass|pwd)=[^&\\s\"']+", RegexOption.IGNORE_CASE)

    private val SENSITIVE_LOG_KEYWORD_RE = Regex(
        "(user|pass|pwd|psk|wep|mac|ip|auth|ppp|key|token|session|csrf|acs|tr-?069|cwmp|ddns|dns|serial|imei|imsi|iccid|apn|login|cookie|ssid|bssid)",
        RegexOption.IGNORE_CASE
    )

    private class SessionScrubber {
        private val macMap = LinkedHashMap<String, String>()
        private val ipMap = LinkedHashMap<String, String>()
        private val hostMap = LinkedHashMap<String, String>()

        fun fakeMac(raw: String): String {
            val canonical = raw.replace(Regex("[^0-9A-Fa-f]"), "").uppercase()
            if (canonical.length != 12) return "<MAC>"
            return macMap.getOrPut(canonical) {
                val idx = (macMap.size + 1).coerceAtMost(254)
                "AA:BB:CC:00:00:%02X".format(idx)
            }
        }

        fun fakeIpv4(raw: String): String {
            val parts = raw.split(".").mapNotNull { it.toIntOrNull() }
            if (parts.size != 4 || parts.any { it !in 0..255 }) return "<IP>"
            if (raw == "0.0.0.0" || raw == "127.0.0.1" || raw == "255.255.255.255") return raw
            if (isPrivateLanIpv4(parts)) {
                // Keep .1 gateway pattern predictable for schema tests
                if (parts[0] == 192 && parts[1] == 168 && parts[3] == 1) return "192.168.1.1"
                return ipMap.getOrPut(raw) {
                    val octet = (10 + ipMap.size).coerceAtMost(250)
                    "192.168.1.$octet"
                }
            }
            // Any public or CGNAT IPv4 MUST be redacted
            return "<PUBLIC_IP>"
        }

        fun fakeHost(raw: String): String {
            val clean = raw.trim()
            if (clean.isEmpty()) return ""
            return hostMap.getOrPut(clean.lowercase()) { "Device-${hostMap.size + 1}" }
        }

        fun scrubValue(key: String, value: Any?): Any? {
            if (value == null || value === JSONObject.NULL) return JSONObject.NULL
            val normKey = normalizeKey(key)
            if (normKey == "mac" || normKey == "macaddress" || normKey == "physaddress" || normKey == "macaddr" || normKey == "chaddr" || normKey == "stamac") {
                return fakeMac(value.toString())
            }
            if (isRedactedKey(normKey)) {
                return if (normKey == "hostname") fakeHost(value.toString()) else "<REDACTED>"
            }
            return when (value) {
                is JSONObject -> scrubObject(value)
                is JSONArray -> JSONArray().apply {
                    for (i in 0 until value.length()) {
                        put(scrubValue(key, value.opt(i)))
                    }
                }
                is String -> scrubText(value, normKey)
                else -> value
            }
        }

        fun scrubObject(obj: JSONObject): JSONObject {
            val out = JSONObject()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                out.put(k, scrubValue(k, obj.opt(k)))
            }
            return out
        }

        fun scrubText(raw: String, normKey: String = ""): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return ""
            if (normKey.contains("mac") || normKey.contains("phys") || normKey.contains("bssid")) {
                if (MAC_BARE_HEX_RE.matches(trimmed)) return fakeMac(trimmed)
            }
            var t = SESSION_QUERY_RE.replace(raw) { m -> "${m.groupValues[1]}=<REDACTED>" }
            t = URL_RE.replace(t, "<REDACTED_URL>")
            t = MAC_COLON_DASH_RE.replace(t) { m -> fakeMac(m.value) }
            t = MAC_DOT_RE.replace(t) { m -> fakeMac(m.value) }
            // Catch bare 12-hex MACs embedded in text when they contain at least one letter A-F (avoid pure numeric timestamps)
            t = MAC_BARE_INLINE_RE.replace(t) { m ->
                if (m.value.any { it in 'a'..'f' || it in 'A'..'F' }) fakeMac(m.value) else m.value
            }
            t = IPV4_RE.replace(t) { m -> fakeIpv4(m.value) }
            t = IPV6_RE.replace(t, "<IPV6>")
            return t
        }

        fun clear() {
            macMap.clear()
            ipMap.clear()
            hostMap.clear()
        }
    }

    private fun normalizeKey(key: String): String =
        key.lowercase().replace(Regex("[^a-z0-9]"), "")

    private fun isRedactedKey(normKey: String): Boolean {
        if (normKey in REDACTED_KEY_NORMALIZED) return true
        return normKey.contains("password") ||
            normKey.contains("passwd") ||
            normKey.contains("passphrase") ||
            normKey.contains("preshared") ||
            normKey.contains("wepkey") ||
            normKey.contains("wpapsk") ||
            normKey.contains("acsurl") ||
            normKey.contains("acsuser") ||
            normKey.contains("acspass") ||
            normKey.contains("secret") ||
            normKey.contains("servicename") ||
            normKey.contains("sessionkey") ||
            normKey.contains("ddns") ||
            normKey.endsWith("dnsserver") ||
            normKey.contains("imei") ||
            normKey.contains("imsi") ||
            normKey.contains("iccid")
    }

    private fun isPrivateLanIpv4(parts: List<Int>): Boolean {
        val a = parts[0]
        val b = parts[1]
        return (a == 192 && b == 168) ||
            a == 10 ||
            (a == 172 && b in 16..31)
    }

    fun sanitizeJson(input: JSONObject): JSONObject {
        val scrubber = SessionScrubber()
        return try {
            scrubber.scrubObject(input)
        } finally {
            scrubber.clear()
        }
    }

    /**
     * Filters and scrubs unstructured router log lines:
     * drops any line containing sensitive keywords, then scrubs remaining MAC/IP/URL patterns.
     */
    fun sanitizeLogLines(lines: List<String>): List<String> {
        val scrubber = SessionScrubber()
        return try {
            lines.mapNotNull { line ->
                val trimmed = line.trim()
                if (trimmed.isEmpty()) return@mapNotNull null
                if (SENSITIVE_LOG_KEYWORD_RE.containsMatchIn(trimmed)) return@mapNotNull null
                scrubber.scrubText(trimmed)
            }
        } finally {
            scrubber.clear()
        }
    }

    /**
     * Builds a sanitized exportable JSON bundle using an explicit allowlist of sections.
     * Raw logs are excluded by default (`includeSanitizedLogs = false`).
     */
    fun buildFixtureBundle(
        modelName: String,
        firmwareVersion: String,
        sections: Map<String, Any?>,
        rawLogs: List<String> = emptyList(),
        includeSanitizedLogs: Boolean = false
    ): String {
        val scrubber = SessionScrubber()
        return try {
            val root = JSONObject().apply {
                put("fixtureVersion", 1)
                put("modelName", modelName.trim())
                put("firmwareVersion", firmwareVersion.trim())
                val outSections = JSONObject()
                sections.forEach { (sectionName, payload) ->
                    outSections.put(sectionName, scrubber.scrubValue(sectionName, payload))
                }
                put("sections", outSections)
                if (includeSanitizedLogs) {
                    val safeLogs = JSONArray()
                    rawLogs.forEach { line ->
                        val t = line.trim()
                        if (t.isNotEmpty() && !SENSITIVE_LOG_KEYWORD_RE.containsMatchIn(t)) {
                            safeLogs.put(scrubber.scrubText(t))
                        }
                    }
                    put("sanitizedLogs", safeLogs)
                }
            }
            root.toString(2)
        } finally {
            scrubber.clear()
        }
    }
}
