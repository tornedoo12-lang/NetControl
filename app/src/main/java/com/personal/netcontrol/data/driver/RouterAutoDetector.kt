package com.personal.netcontrol.data.driver

import com.personal.netcontrol.data.model.RouterModelType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class DetectedRouter(
    val host: String,
    val useHttps: Boolean,
    val modelType: RouterModelType,
    val detectedName: String,
    val firmwareVersion: String = "",
    val suggestedUsername: String = modelType.defaultUser,
    val confidenceLabel: String = "مؤكد"
)

object RouterAutoDetector {

    internal fun confidenceScore(label: String): Int = when {
        label.contains("API مباشر") -> 3
        label.contains("مكتشف بالتوقيع") -> 2
        label.contains("مكتشف تلقائياً") -> 1
        else -> 0
    }

    /**
     * Probes candidate gateways in parallel with a 15s total budget, returning the highest-confidence match.
     */
    suspend fun detectOnNetwork(
        preferredGateway: String,
        allowSelfSignedRemote: Boolean = false
    ): DetectedRouter? = withContext(Dispatchers.IO) {
        val candidates = linkedSetOf<String>()
        if (preferredGateway.isNotBlank()) candidates.add(cleanHost(preferredGateway))
        candidates.add("192.168.1.1")
        candidates.add("192.168.100.1")
        candidates.add("192.168.18.1")
        candidates.add("192.168.1.254")
        candidates.add("192.168.0.1")

        val probes = withTimeoutOrNull(15_000L) {
            coroutineScope {
                candidates.filter { it.isNotBlank() }.map { candidate ->
                    async {
                        runCatching { detectHost(candidate, allowSelfSignedRemote) }.getOrNull()
                    }
                }.awaitAll().filterNotNull()
            }
        }.orEmpty()

        probes.maxByOrNull { confidenceScore(it.confidenceLabel) }
    }

    suspend fun detectHost(
        rawHost: String,
        allowSelfSignedRemote: Boolean = false
    ): DetectedRouter? = withContext(Dispatchers.IO) {
        val host = cleanHost(rawHost)
        if (host.isBlank()) return@withContext null

        val isLan = LocalNetworkClient.isPrivateLanHost(host)
        val client = LocalNetworkClient.buildLanClient(
            targetHost = host,
            allowSelfSigned = allowSelfSignedRemote || isLan,
            allowCleartext = isLan
        ).newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .writeTimeout(5, TimeUnit.SECONDS)
            .build()

        // Try HTTPS first, then HTTP
        for (useHttps in listOf(true, false)) {
            val baseUrl = "${if (useHttps) "https" else "http"}://$host"

            // 1) Exact Zyxel API probe (/getBasicInformation)
            val zyxel = probeZyxel(client, baseUrl, host, useHttps)
            if (zyxel != null) return@withContext zyxel

            // 1b) Exact Huawei HomeGW API probe (/api/system/deviceinfo — DG8045, HG630V2, HG633, DN8245V-56)
            val huaweiHomeGw = probeHuaweiHomeGw(client, baseUrl, host, useHttps)
            if (huaweiHomeGw != null) return@withContext huaweiHomeGw

            // 2) Root HTML + Server header vendor detection
            val htmlDetected = probeHtmlSignature(client, baseUrl, host, useHttps)
            if (htmlDetected != null) return@withContext htmlDetected

            // 3) Huawei GPON quick endpoint signature (/asp/GetRandCount.asp)
            if (probeHuaweiRandToken(client, baseUrl)) {
                return@withContext DetectedRouter(
                    host = host,
                    useHttps = useHttps,
                    modelType = RouterModelType.HUAWEI_GPON_HG_EG,
                    detectedName = "Huawei GPON ONT",
                    suggestedUsername = "root",
                    confidenceLabel = "مكتشف بالتوقيع"
                )
            }
        }
        null
    }

    private fun probeHuaweiHomeGw(
        client: okhttp3.OkHttpClient,
        baseUrl: String,
        host: String,
        useHttps: Boolean
    ): DetectedRouter? = runCatching {
        val req = Request.Builder()
            .url("$baseUrl/api/system/deviceinfo")
            .get()
            .header("User-Agent", "NetControl/2.50")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val raw = resp.body?.string().orEmpty().trim()
            val cleaned = raw
                .removePrefix("while(1);")
                .trim()
                .removePrefix("/*")
                .removeSuffix("*/")
                .trim()
            if (!cleaned.startsWith("{")) return@runCatching null
            val json = JSONObject(cleaned)
            val modelName = json.optString("ModelName", json.optString("DeviceName", "")).trim()
            val fw = json.optString("SoftwareVersion", "").trim()
            if (modelName.isBlank()) return@runCatching null
            val upper = modelName.uppercase()
            val isHuaweiVdsl = upper.contains("DG8045") || upper.contains("HG630") || upper.contains("HG633") ||
                upper.contains("HG658") || upper.contains("DN8245") || upper.contains("HG659")
            if (!isHuaweiVdsl) return@runCatching null
            val mappedModel = if (upper.contains("DG8045")) {
                RouterModelType.HUAWEI_DG8045
            } else {
                RouterModelType.HUAWEI_HG630_DG8045
            }
            DetectedRouter(
                host = host,
                useHttps = useHttps,
                modelType = mappedModel,
                detectedName = "Huawei $modelName",
                firmwareVersion = fw,
                suggestedUsername = "admin",
                confidenceLabel = "API مباشر مؤكد"
            )
        }
    }.getOrNull()

    private fun probeZyxel(
        client: okhttp3.OkHttpClient,
        baseUrl: String,
        host: String,
        useHttps: Boolean
    ): DetectedRouter? = runCatching {
        val req = Request.Builder()
            .url("$baseUrl/getBasicInformation")
            .get()
            .header("User-Agent", "NetControl/2.50")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val body = resp.body?.string().orEmpty()
            if (!body.contains("ZCFG_SUCCESS") && !body.contains("ModelName")) return@runCatching null
            val json = JSONObject(body)
            val modelName = json.optString("ModelName").trim()
            val fw = json.optString("SoftwareVersion").trim()
            val upper = modelName.uppercase()
            val mapped = when {
                upper.contains("PMG") -> RouterModelType.ZYXEL_GPON_PMG
                upper.contains("PX") || upper.contains("DX") || upper.contains("AX") -> RouterModelType.ZYXEL_GPON_PX
                else -> RouterModelType.ZYXEL_VMG3625_T50B
            }
            DetectedRouter(
                host = host,
                useHttps = useHttps,
                modelType = mapped,
                detectedName = if (modelName.isNotBlank()) "Zyxel $modelName" else mapped.label,
                firmwareVersion = fw,
                suggestedUsername = "admin",
                confidenceLabel = "API مباشر مؤكد"
            )
        }
    }.getOrNull()

    private fun probeHtmlSignature(
        client: okhttp3.OkHttpClient,
        baseUrl: String,
        host: String,
        useHttps: Boolean
    ): DetectedRouter? = runCatching {
        val req = Request.Builder()
            .url("$baseUrl/")
            .get()
            .header("User-Agent", "NetControl/2.50")
            .build()
        client.newCall(req).execute().use { resp ->
            if (resp.code >= 500) return@runCatching null
            val server = resp.header("Server").orEmpty()
            val authHeader = resp.header("WWW-Authenticate").orEmpty()
            val body = resp.body?.string().orEmpty().take(24_000)
            val title = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(body)?.groupValues?.getOrNull(1)
                ?.replace(Regex("\\s+"), " ")
                ?.trim()
                .orEmpty()

            // Match only headers, <title>, and <input name="..."> fields — never raw HTML body prose ("Content"/"Font")
            val formFields = Regex("<input[^>]*name=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
                .findAll(body)
                .map { it.groupValues[1].lowercase() }
                .distinct()
                .joinToString(" ")

            val sig = "$server $authHeader $title $formFields".lowercase()
            val titleLower = title.lowercase()
            val exactModel = extractModelCode(title, body)
            val hasOntWord = Regex("\\bont\\b").containsMatchIn(sig)
            val hasGponWord = Regex("\\bgpon\\b").containsMatchIn(sig)

            val match: Pair<RouterModelType, String> = when {
                // Zyxel HTML fallback (in case /getBasicInformation is restricted)
                sig.contains("vmg3625") -> RouterModelType.ZYXEL_VMG3625_T50B to "Zyxel VMG3625-T50B"
                sig.contains("pmg5617") || sig.contains("pmg5622") || sig.contains("pmg5317") ->
                    RouterModelType.ZYXEL_GPON_PMG to (exactModel ?: "Zyxel PMG GPON")
                sig.contains("px5301") || sig.contains("px3301") || sig.contains("dx5401") ->
                    RouterModelType.ZYXEL_GPON_PX to (exactModel ?: "Zyxel PX GPON")

                // Huawei EchoLife DG8045 (single-band 2.4GHz VDSL2)
                sig.contains("dg8045") ->
                    RouterModelType.HUAWEI_DG8045 to (exactModel ?: "Huawei EchoLife DG8045")

                // Huawei GPON Wi-Fi 6 / HG / EG / VDSL
                sig.contains("eg8245h5") || sig.contains("eg8145x6") || sig.contains("eg8041x6") ->
                    RouterModelType.HUAWEI_GPON_WIFI6 to (exactModel ?: "Huawei GPON Wi-Fi 6")
                sig.contains("dn8245") || sig.contains("hg630") || sig.contains("hg633") || sig.contains("hg658") ->
                    RouterModelType.HUAWEI_HG630_DG8045 to (exactModel ?: "Huawei VDSL")
                sig.contains("hg8245") || sig.contains("eg8145") || sig.contains("hg8145") || sig.contains("hg8546") ||
                    sig.contains("eg8245") || (sig.contains("txt_username") && sig.contains("txt_password")) ->
                    RouterModelType.HUAWEI_GPON_HG_EG to (exactModel ?: "Huawei GPON ONT")

                // FiberHome before ZTE (distinct user_name/loginpp form)
                sig.contains("an5506") || sig.contains("hg6143") || sig.contains("hg6245") || sig.contains("hg6543") ||
                    sig.contains("sr1041") || sig.contains("fiberhome") || (sig.contains("user_name") && sig.contains("loginpp")) ->
                    RouterModelType.FIBERHOME_GPON to (exactModel ?: "FiberHome GPON ONT")

                // ZTE GPON / VDSL (specific models first)
                sig.contains("f673") || sig.contains("f6600") || sig.contains("h1600") ->
                    RouterModelType.ZTE_GPON_F673_H to (exactModel ?: "ZTE GPON Wi-Fi 6")
                sig.contains("f670") || sig.contains("f660") || sig.contains("f680") || sig.contains("f609") ||
                    sig.contains("f612") ->
                    RouterModelType.ZTE_GPON_F6XX to (exactModel ?: "ZTE GPON ONT")
                sig.contains("h168n") || sig.contains("h188a") || sig.contains("h198a") || sig.contains("h298a") ||
                    sig.contains("zxhn") ->
                    RouterModelType.ZTE_H168N_H188A to (exactModel ?: "ZTE ZXHN Router")

                // Nokia / Alcatel-Lucent GPON
                sig.contains("g-2425") || sig.contains("g-240w") || sig.contains("g-140w") || sig.contains("g-2426") ||
                    sig.contains("xs-2426") || sig.contains("alhn-") || sig.contains("nokia") || sig.contains("alcatel-lucent") ->
                    RouterModelType.NOKIA_GPON to (exactModel ?: "Nokia GPON ONT")

                // TP-Link GPON / XPON
                sig.contains("xx230") || sig.contains("xc220") || sig.contains("tx-6610") ||
                    sig.contains("xz000") || (sig.contains("tp-link") && (hasGponWord || sig.contains("xpon") || sig.contains("pc-login-user"))) ->
                    RouterModelType.TPLINK_GPON to (exactModel ?: "TP-Link GPON")

                // Generic ZTE frm_username fallback (only after FiberHome & specific models)
                sig.contains("frm_username") && sig.contains("f6") ->
                    RouterModelType.ZTE_GPON_F6XX to (exactModel ?: "ZTE GPON ONT")
                sig.contains("frm_username") ->
                    RouterModelType.ZTE_H168N_H188A to (exactModel ?: "ZTE ZXHN Router")

                // Generic GPON / Fiber using word boundaries or page title
                hasGponWord || hasOntWord || titleLower.contains("ont") || titleLower.contains("gpon") ->
                    RouterModelType.GENERIC_GPON_WEB to (title.ifBlank { "GPON ONT" })

                else -> null
            } ?: return@runCatching null
            val (detectedModel, detectedLabel) = match

            DetectedRouter(
                host = host,
                useHttps = useHttps,
                modelType = detectedModel,
                detectedName = detectedLabel,
                suggestedUsername = detectedModel.defaultUser,
                confidenceLabel = "مكتشف تلقائياً"
            )
        }
    }.getOrNull()

    private fun probeHuaweiRandToken(
        client: okhttp3.OkHttpClient,
        baseUrl: String
    ): Boolean = runCatching {
        val req = Request.Builder()
            .url("$baseUrl/asp/GetRandCount.asp")
            .get()
            .header("User-Agent", "NetControl/2.12")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching false
            val body = resp.body?.string().orEmpty().trim()
            body.length in 16..128 && body.all { it.isLetterOrDigit() || it == '\uFEFF' }
        }
    }.getOrDefault(false)

    internal fun extractModelCode(title: String, body: String): String? {
        val regex = Regex(
            "\\b(VMG\\d+-[A-Z0-9]+|PMG\\d+[A-Z0-9-]*|PX\\d+[A-Z0-9-]*|DX\\d+[A-Z0-9-]*|" +
                "HG\\d{3,4}[A-Z0-9-]*|EG\\d{4}[A-Z0-9-]*|DG\\d{4}[A-Z0-9-]*|DN\\d{4}[A-Z0-9-]*|" +
                "F\\d{3,4}[A-Z0-9]*|H\\d{3,4}[A-Z]|AN\\d{4}-[0-9A-Z-]+|SR\\d{4}[A-Z]?|" +
                "G-\\d{3,4}[A-Z]-[A-Z]|XS-\\d{4}[A-Z]-[A-Z]|XX\\d{3}[a-z]?|XC\\d{3}-[A-Z0-9]+|TX-\\d{4})\\b",
            RegexOption.IGNORE_CASE
        )
        return regex.find(title)?.value?.uppercase()
            ?: regex.find(body.take(8_000))?.value?.uppercase()
    }

    internal fun cleanHost(raw: String): String = raw.trim()
        .removePrefix("https://")
        .removePrefix("http://")
        .trimEnd('/')
        .substringBefore("/")
}
