package com.personal.netcontrol.tools

import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Process
import android.text.format.Formatter
import androidx.core.content.ContextCompat
import com.personal.netcontrol.data.model.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Calendar
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

object NetworkTools {

    private val speedClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    fun detectGatewayIp(context: Context): String? {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val network = cm?.activeNetwork
        val lp = network?.let { cm.getLinkProperties(it) }
        val fromRoute = lp?.routes?.firstOrNull { it.isDefaultRoute && it.gateway != null }?.gateway?.hostAddress
        if (!fromRoute.isNullOrBlank()) return fromRoute
        val dhcpGateway = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            lp?.dhcpServerAddress?.hostAddress
        } else null
        if (!dhcpGateway.isNullOrBlank()) return dhcpGateway
        @Suppress("DEPRECATION")
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        @Suppress("DEPRECATION")
        val dhcp = wm?.dhcpInfo
        @Suppress("DEPRECATION")
        if (dhcp != null && dhcp.gateway != 0) {
            return Formatter.formatIpAddress(dhcp.gateway)
        }
        return null
    }

    fun isCgnatOrPrivateIp(ip: String): Boolean {
        val clean = ip.trim()
        if (clean.isBlank()) return false
        val parts = clean.split(".").mapNotNull { it.toIntOrNull() }
        if (parts.size != 4) return false
        val a = parts[0]
        val b = parts[1]
        return (a == 100 && b in 64..127) || // RFC 6598 CGNAT
            a == 10 ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168) ||
            (a == 127)
    }

    suspend fun fetchPublicIp(): String? = withContext(Dispatchers.IO) {
        val endpoints = listOf("https://api.ipify.org", "https://ifconfig.me/ip", "https://icanhazip.com")
        for (url in endpoints) {
            val found = runCatching {
                val req = Request.Builder().url(url).get().build()
                speedClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) null
                    else resp.body?.string()?.trim()?.takeIf { Regex("^\\d{1,3}(\\.\\d{1,3}){3}$").matches(it) }
                }
            }.getOrNull()
            if (!found.isNullOrBlank()) return@withContext found
        }
        null
    }

    @Suppress("DEPRECATION")
    fun getWifiSignalInfo(context: Context): WifiSignalInfo {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val info = wm?.connectionInfo
        val rssi = info?.rssi ?: -127
        val quality = ((rssi + 100).coerceIn(0, 70) * 100 / 70).coerceIn(0, 100)
        val rawSsid = info?.ssid?.removeSurrounding("\"") ?: "غير متصل"
        val ssid = if (rawSsid == "<unknown ssid>") "متصل بواي فاي (فعّل الموقع لعرض الاسم)" else rawSsid
        val localIp = info?.ipAddress?.takeIf { it != 0 }?.let { Formatter.formatIpAddress(it) } ?: "-"
        val label = when {
            rssi >= -55 -> "ممتازة"
            rssi >= -67 -> "جيدة جداً"
            rssi >= -78 -> "متوسطة"
            rssi > -100 -> "ضعيفة"
            else -> "لا توجد إشارة"
        }
        return WifiSignalInfo(
            ssid = ssid,
            rssiDbm = rssi,
            qualityPercent = quality,
            linkSpeedMbps = info?.linkSpeed ?: 0,
            frequencyMhz = info?.frequency ?: 0,
            localIp = localIp,
            gatewayIp = detectGatewayIp(context).orEmpty(),
            qualityLabel = label
        )
    }

    fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun getPhoneMonthlyUsage(context: Context): PhoneUsageStats {
        if (!hasUsageStatsPermission(context)) {
            return PhoneUsageStats(permissionGranted = false)
        }
        val nsm = context.getSystemService(Context.NETWORK_STATS_SERVICE) as? NetworkStatsManager
            ?: return PhoneUsageStats(permissionGranted = true)

        val cal = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val start = cal.timeInMillis
        val end = System.currentTimeMillis()

        var wifiRx = 0L
        var wifiTx = 0L
        var mobileRx = 0L
        var mobileTx = 0L

        runCatching {
            val bucket = nsm.querySummaryForDevice(NetworkCapabilities.TRANSPORT_WIFI, null, start, end)
            wifiRx = bucket.rxBytes
            wifiTx = bucket.txBytes
        }
        runCatching {
            val bucket = nsm.querySummaryForDevice(NetworkCapabilities.TRANSPORT_CELLULAR, null, start, end)
            mobileRx = bucket.rxBytes
            mobileTx = bucket.txBytes
        }

        // Note: on newer Android versions querySummaryForDevice(TRANSPORT_WIFI) expects ConnectivityManager.TYPE_WIFI
        if (wifiRx == 0L && wifiTx == 0L) {
            @Suppress("DEPRECATION")
            runCatching {
                val bucket = nsm.querySummaryForDevice(ConnectivityManager.TYPE_WIFI, "", start, end)
                wifiRx = bucket.rxBytes
                wifiTx = bucket.txBytes
            }
        }
        if (mobileRx == 0L && mobileTx == 0L) {
            @Suppress("DEPRECATION")
            runCatching {
                val bucket = nsm.querySummaryForDevice(ConnectivityManager.TYPE_MOBILE, null, start, end)
                mobileRx = bucket.rxBytes
                mobileTx = bucket.txBytes
            }
        }

        return PhoneUsageStats(
            wifiDownloadBytes = wifiRx,
            wifiUploadBytes = wifiTx,
            mobileDownloadBytes = mobileRx,
            mobileUploadBytes = mobileTx,
            permissionGranted = true
        )
    }

    suspend fun runPing(host: String, count: Int = 5): PingResult = withContext(Dispatchers.IO) {
        val cleanHost = host.trim().ifBlank { "1.1.1.1" }
        val rtts = mutableListOf<Double>()
        val samples = mutableListOf<String>()

        // Use system ping command (works on Android without root)
        runCatching {
            val proc = ProcessBuilder("/system/bin/ping", "-c", count.toString(), "-W", "2", cleanHost)
                .redirectErrorStream(true)
                .start()
            BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                val regex = Regex("time=([0-9.]+)\\s*ms")
                reader.lineSequence().forEach { line ->
                    val match = regex.find(line)
                    if (match != null) {
                        val ms = match.groupValues[1].toDoubleOrNull()
                        if (ms != null) {
                            rtts.add(ms)
                            samples.add("${"%.1f".format(ms)} ms")
                        }
                    }
                }
            }
            proc.waitFor()
        }

        if (rtts.isEmpty()) {
            // Fallback TCP connect latency check
            repeat(count) {
                val t0 = System.nanoTime()
                val ok = runCatching {
                    Socket().use { s ->
                        s.connect(InetSocketAddress(cleanHost, 443), 1500)
                        true
                    }
                }.getOrDefault(false)
                if (ok) {
                    val ms = (System.nanoTime() - t0) / 1_000_000.0
                    rtts.add(ms)
                    samples.add("${"%.1f".format(ms)} ms")
                } else {
                    samples.add("انتهت المهلة")
                }
            }
        }

        val loss = (((count - rtts.size).coerceAtLeast(0)) * 100.0 / count).roundToInt()
        PingResult(
            host = cleanHost,
            sent = count,
            received = rtts.size,
            minMs = rtts.minOrNull() ?: 0.0,
            avgMs = if (rtts.isNotEmpty()) rtts.average() else 0.0,
            maxMs = rtts.maxOrNull() ?: 0.0,
            packetLossPercent = loss,
            samples = samples
        )
    }

    suspend fun benchmarkDnsServers(): List<DnsBenchmarkItem> = withContext(Dispatchers.IO) {
        val targets = listOf(
            "Cloudflare" to "1.1.1.1",
            "Google" to "8.8.8.8",
            "Quad9" to "9.9.9.9",
            "AdGuard" to "94.140.14.14",
            "OpenDNS" to "208.67.222.222",
            "Cloudflare Family" to "1.1.1.3",
            "NextDNS" to "45.90.28.0"
        )
        coroutineScope {
            targets.map { (name, server) ->
                async {
                    val t0 = System.nanoTime()
                    val ok = runCatching {
                        Socket().use { s ->
                            s.connect(InetSocketAddress(server, 53), 1200)
                            true
                        }
                    }.getOrDefault(false)
                    val ms = if (ok) (System.nanoTime() - t0) / 1_000_000L else null
                    DnsBenchmarkItem(name, server, ms)
                }
            }.awaitAll().sortedBy { it.latencyMs ?: Long.MAX_VALUE }
        }
    }

    private fun probeTcpAnyPort(ip: String, ports: List<Int>, budgetMs: Int): Boolean {
        val deadline = System.currentTimeMillis() + budgetMs
        for (port in ports) {
            val left = (deadline - System.currentTimeMillis()).toInt()
            if (left <= 0) return false
            val open = runCatching {
                Socket().use { s ->
                    s.connect(InetSocketAddress(ip, port), left)
                    true
                }
            }.getOrDefault(false)
            if (open) return true
        }
        return false
    }

    suspend fun scanLan(gatewayIp: String): List<LanScanHost> = withContext(Dispatchers.IO) {
        val parts = gatewayIp.split(".")
        if (parts.size != 4) return@withContext emptyList()
        val prefix = "${parts[0]}.${parts[1]}.${parts[2]}"
        val ports = listOf(80, 443, 22, 53, 62078, 8080)

        // Probe all 254 addresses in parallel with a 300ms TCP budget per host
        val found = coroutineScope {
            (1..254).map { octet ->
                async {
                    val ip = "$prefix.$octet"
                    val t0 = System.nanoTime()
                    val open = probeTcpAnyPort(ip, ports, 300)
                    if (open) {
                        val ms = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
                        LanScanHost(
                            ip = ip,
                            hostName = if (ip == gatewayIp) "الراوتر الرئيسي" else "جهاز متصل",
                            isRouter = ip == gatewayIp,
                            latencyMs = ms
                        )
                    } else null
                }
            }.awaitAll().filterNotNull()
        }
        found.sortedBy { it.ip.substringAfterLast(".").toIntOrNull() ?: 999 }
    }

    private const val FAST_FALLBACK_TOKEN = "YXNkZmFzZGxmbnNkYWZoYXNkZmhrYWxm"
    private const val BROWSER_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private data class FastTargets(
        val urls: List<String>,
        val serverLabel: String
    )

    private fun fetchFastComTargets(): FastTargets {
        // 1. Dynamically discover fresh Fast.com client token from JS bundle
        val token = runCatching {
            val htmlReq = Request.Builder()
                .url("https://fast.com/")
                .header("User-Agent", BROWSER_UA)
                .get()
                .build()
            val html = speedClient.newCall(htmlReq).execute().use { r ->
                if (!r.isSuccessful) "" else r.body?.string().orEmpty()
            }
            val scriptPath = Regex("""src=["'](/app-[A-Za-z0-9_-]+\.js|/assets/[^"']+\.js)["']""")
                .find(html)?.groupValues?.get(1)
                ?: return@runCatching FAST_FALLBACK_TOKEN
            val jsUrl = if (scriptPath.startsWith("http")) scriptPath else "https://fast.com$scriptPath"
            val jsReq = Request.Builder()
                .url(jsUrl)
                .header("User-Agent", BROWSER_UA)
                .get()
                .build()
            val js = speedClient.newCall(jsReq).execute().use { r ->
                if (!r.isSuccessful) "" else r.body?.string().orEmpty()
            }
            Regex("""token\s*:\s*["']([A-Za-z0-9+/=_-]{16,})["']""")
                .find(js)?.groupValues?.get(1)
                ?: FAST_FALLBACK_TOKEN
        }.getOrDefault(FAST_FALLBACK_TOKEN)

        // 2. Fetch real Netflix Open Connect targets from api.fast.com
        val tokensToTry = listOf(token, FAST_FALLBACK_TOKEN).distinct()
        var lastErr = "تعذر الاتصال بخوادم Fast.com"
        for (tk in tokensToTry) {
            val apiUrl = "https://api.fast.com/netflix/speedtest/v2?https=true&token=$tk&urlCount=5"
            val apiReq = Request.Builder()
                .url(apiUrl)
                .header("User-Agent", BROWSER_UA)
                .header("Origin", "https://fast.com")
                .header("Referer", "https://fast.com/")
                .get()
                .build()
            val res = runCatching {
                speedClient.newCall(apiReq).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val body = resp.body?.string().orEmpty()
                    val json = org.json.JSONObject(body)
                    val targetsArr = json.optJSONArray("targets") ?: error("لا توجد خوادم متاحة")
                    val urls = mutableListOf<String>()
                    var serverLabel = "Fast.com (Netflix)"
                    for (i in 0 until targetsArr.length()) {
                        val t = targetsArr.optJSONObject(i) ?: continue
                        val u = t.optString("url", "").trim()
                        if (u.isNotBlank()) urls.add(u)
                        if (i == 0) {
                            val loc = t.optJSONObject("location")
                            val city = loc?.optString("city", "").orEmpty().trim()
                            val country = loc?.optString("country", "").orEmpty().trim()
                            val combined = listOf(city, country).filter { it.isNotBlank() }.joinToString(", ")
                            if (combined.isNotBlank()) serverLabel = "Netflix OCA • $combined"
                        }
                    }
                    if (urls.isEmpty()) error("قائمة الخوادم فارغة")
                    FastTargets(urls, serverLabel)
                }
            }
            if (res.isSuccess) return res.getOrThrow()
            lastErr = res.exceptionOrNull()?.message ?: lastErr
        }
        error(lastErr)
    }

    suspend fun runSpeedTest(onProgress: (SpeedTestState) -> Unit): SpeedTestState = withContext(Dispatchers.IO) {
        var state = SpeedTestState(isRunning = true, stage = "جاري الاتصال بخوادم Fast.com...", progress = 0.05f)
        onProgress(state)

        val fast = runCatching { fetchFastComTargets() }.getOrElse { e ->
            val errState = SpeedTestState(
                isRunning = false,
                stage = "تعذر الاتصال بـ Fast.com",
                progress = 0f,
                error = "تعذر الوصول إلى خوادم Netflix/Fast.com (${e.message ?: "خطأ شبكة"})."
            )
            onProgress(errState)
            return@withContext errState
        }

        state = state.copy(serverInfo = fast.serverLabel, stage = "جاري قياس البنج...", progress = 0.12f)
        onProgress(state)

        // 1. Measure latency (Ping) to primary Netflix OCA host
        val primaryHost = runCatching { java.net.URI(fast.urls.first()).host }.getOrNull().orEmpty()
        var pingMs = 0.0
        if (primaryHost.isNotBlank()) {
            val rtts = mutableListOf<Double>()
            repeat(3) {
                val t0 = System.nanoTime()
                val ok = runCatching {
                    Socket().use { s ->
                        s.connect(InetSocketAddress(primaryHost, 443), 2500)
                        true
                    }
                }.getOrDefault(false)
                if (ok) rtts.add((System.nanoTime() - t0) / 1_000_000.0)
            }
            pingMs = if (rtts.isNotEmpty()) rtts.minOrNull() ?: rtts.average() else 0.0
        }

        state = state.copy(pingMs = pingMs, stage = "جاري قياس سرعة التحميل...", progress = 0.20f)
        onProgress(state)

        // 2. Parallel Download from Netflix OCA servers (~6.5 seconds max)
        var downMbps = 0.0
        val downError = runCatching {
            val totalBytes = java.util.concurrent.atomic.AtomicLong(0L)
            val doneFlag = java.util.concurrent.atomic.AtomicBoolean(false)
            val startNs = System.nanoTime()
            val maxDurationNs = 6_500_000_000L
            val dlUrls = fast.urls.take(3)

            coroutineScope {
                val workers = dlUrls.map { targetUrl ->
                    async {
                        val req = Request.Builder()
                            .url(targetUrl)
                            .header("User-Agent", BROWSER_UA)
                            .header("Origin", "https://fast.com")
                            .header("Referer", "https://fast.com/")
                            .get()
                            .build()
                        runCatching {
                            speedClient.newCall(req).execute().use { resp ->
                                if (!resp.isSuccessful) return@use
                                val stream = resp.body?.byteStream() ?: return@use
                                val buf = ByteArray(32768)
                                while (System.nanoTime() - startNs < maxDurationNs) {
                                    val read = stream.read(buf)
                                    if (read == -1) break
                                    totalBytes.addAndGet(read.toLong())
                                }
                            }
                        }
                    }
                }
                val reporter = async {
                    while (!doneFlag.get()) {
                        kotlinx.coroutines.delay(180)
                        val elapsedNs = (System.nanoTime() - startNs).coerceAtLeast(50_000_000L)
                        val bytes = totalBytes.get()
                        if (bytes > 0) {
                            downMbps = (bytes * 8.0) / (elapsedNs / 1_000_000_000.0) / 1_000_000.0
                            val timeProg = (elapsedNs.toFloat() / maxDurationNs.toFloat()).coerceIn(0f, 1f)
                            onProgress(state.copy(downloadMbps = downMbps, progress = 0.20f + timeProg * 0.48f))
                        }
                        if (elapsedNs >= maxDurationNs) break
                    }
                }
                workers.awaitAll()
                doneFlag.set(true)
                reporter.await()
            }
            val finalElapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
            val finalBytes = totalBytes.get()
            if (finalBytes <= 0L) error("لم تصل بيانات من خادم Netflix")
            downMbps = (finalBytes * 8.0) / finalElapsedSec / 1_000_000.0
            null
        }.getOrElse { it.message }

        state = state.copy(downloadMbps = downMbps, stage = "جاري قياس سرعة الرفع...", progress = 0.72f)
        onProgress(state)

        // 3. Parallel Upload test (3 streams, 256KB chunks, 6s budget)
        var upMbps = 0.0
        val upError = runCatching {
            val uploadUrl = fast.urls.first()
            val totalUpBytes = java.util.concurrent.atomic.AtomicLong(0L)
            val upStart = System.nanoTime()
            val upBudgetNs = 6_000_000_000L
            val chunk = ByteArray(256_000)
            val chunkBody = chunk.toRequestBody("application/octet-stream".toMediaType())

            coroutineScope {
                (1..3).map { _ ->
                    async {
                        while (System.nanoTime() - upStart < upBudgetNs) {
                            val sent = runCatching {
                                val req = Request.Builder()
                                    .url(uploadUrl)
                                    .header("User-Agent", BROWSER_UA)
                                    .header("Origin", "https://fast.com")
                                    .header("Referer", "https://fast.com/")
                                    .post(chunkBody)
                                    .build()
                                speedClient.newCall(req).execute().use { resp ->
                                    resp.body?.byteStream()?.use { it.readBytes() }
                                    resp.isSuccessful
                                }
                            }.getOrDefault(false)
                            totalUpBytes.addAndGet(chunk.size.toLong())
                            if (!sent) break
                        }
                    }
                }.awaitAll()
            }
            val elapsedSec = ((System.nanoTime() - upStart) / 1_000_000_000.0).coerceAtLeast(0.5)
            val bytes = totalUpBytes.get()
            if (bytes <= 0L) error("لم يتم قياس سرعة الرفع")
            upMbps = (bytes * 8.0) / elapsedSec / 1_000_000.0
            onProgress(state.copy(uploadMbps = upMbps, progress = 0.96f))
            null
        }.getOrElse { it.message }

        val finalState = SpeedTestState(
            isRunning = false,
            stage = if (downError != null && upError != null) "تعذر إتمام القياس عبر Fast.com" else "اكتمل القياس عبر Fast.com",
            progress = 1f,
            pingMs = pingMs,
            downloadMbps = downMbps,
            uploadMbps = upMbps,
            serverInfo = fast.serverLabel,
            error = if (downError != null && upError != null) (downError ?: upError) else null
        )
        onProgress(finalState)
        finalState
    }

    data class ScannedAp(
        val channel: Int,
        val frequencyMhz: Int = 0,
        val rssiDbm: Int = -75,
        val bandwidthMhz: Int = 20,
        val ssid: String = "",
        val bssid: String = "",
        val centerFreq0Mhz: Int = 0,
        val centerFreq1Mhz: Int = 0
    )

    fun frequencyToChannel(freqMhz: Int): Int = when (freqMhz) {
        in 2412..2472 -> (freqMhz - 2407) / 5
        2484 -> 14
        in 5170..5825 -> (freqMhz - 5000) / 5
        else -> 0
    }

    fun channelToFrequencyMhz(ch: Int): Int = when {
        ch in 1..13 -> 2407 + ch * 5
        ch == 14 -> 2484
        ch in 32..177 -> 5000 + ch * 5
        else -> 0
    }

    private fun occupiedRangesMhz(ap: ScannedAp, is5GHz: Boolean): List<Pair<Double, Double>> {
        val primaryFreq = if (ap.frequencyMhz > 0) ap.frequencyMhz else channelToFrequencyMhz(ap.channel)
        if (primaryFreq <= 0) return emptyList()
        val bw = when {
            ap.bandwidthMhz >= 160 -> 160
            ap.bandwidthMhz >= 80 -> 80
            ap.bandwidthMhz >= 40 -> 40
            else -> 20
        }
        val halfPrimary = if (!is5GHz && bw == 20) 11.0 else (bw / 2.0)
        val c0 = if (ap.centerFreq0Mhz > 0 && abs(ap.centerFreq0Mhz - primaryFreq) <= 90) ap.centerFreq0Mhz else primaryFreq
        val ranges = mutableListOf(Pair(c0 - halfPrimary, c0 + halfPrimary))
        // Handle 80+80MHz dual segment on 5GHz
        if (is5GHz && ap.centerFreq1Mhz > 0 && abs(ap.centerFreq1Mhz - c0) >= 80) {
            ranges.add(Pair(ap.centerFreq1Mhz - 40.0, ap.centerFreq1Mhz + 40.0))
        }
        return ranges
    }

    private fun spectralOverlapFactor(candFreqMhz: Int, ap: ScannedAp, is5GHz: Boolean): Double {
        val candStart = candFreqMhz - 10.0
        val candEnd = candFreqMhz + 10.0
        val ranges = occupiedRangesMhz(ap, is5GHz)
        if (ranges.isEmpty()) return 0.0
        var maxOverlap = 0.0
        for ((apStart, apEnd) in ranges) {
            val overlapMhz = min(candEnd, apEnd) - max(candStart, apStart)
            if (overlapMhz > 0.0) {
                val ratio = (overlapMhz / 20.0).coerceIn(0.0, 1.0)
                if (ratio > maxOverlap) maxOverlap = ratio
            } else if (!is5GHz) {
                // Gentle adjacent-channel skirt interference on 2.4GHz within 5MHz of mask edge
                val gap = max(candStart - apEnd, apStart - candEnd)
                if (gap in 0.0..5.0) {
                    val skirt = 0.14 * (1.0 - gap / 5.0)
                    if (skirt > maxOverlap) maxOverlap = skirt
                }
            }
        }
        return maxOverlap
    }

    fun scoreChannelsFromAps(
        is5GHz: Boolean,
        allowedChannels: List<Int>,
        aps: List<ScannedAp>,
        ownSsid: String = "",
        ownBssid: String = "",
        sourceLabel: String = "الموبايل",
        sourceDetail: String = "",
        usedCachedResults: Boolean = false
    ): ChannelScanReport {
        val bandLabel = if (is5GHz) "5GHz" else "2.4GHz"
        val defaultChannels = if (is5GHz) {
            listOf(36, 40, 44, 48, 149, 153, 157, 161)
        } else {
            (1..13).toList()
        }
        val channels = allowedChannels
            .filter { if (is5GHz) it in 36..165 else it in 1..13 }
            .ifEmpty { defaultChannels }
            .distinct()
            .sorted()

        val ownClean = ownSsid.trim()
        val ownMacClean = ownBssid.trim().lowercase().replace("-", ":")

        // Filter to target band, exclude own router, and dedup by BSSID keeping strongest reading
        val filteredRaw = aps.mapNotNull { ap ->
            val ch = if (ap.channel > 0) ap.channel else frequencyToChannel(ap.frequencyMhz)
            val freq = if (ap.frequencyMhz > 0) ap.frequencyMhz else channelToFrequencyMhz(ch)
            val inBand = if (is5GHz) ch in 36..165 else ch in 1..13
            if (!inBand || freq <= 0) return@mapNotNull null
            val ssid = ap.ssid.trim()
            val bssid = ap.bssid.trim().lowercase().replace("-", ":")
            if (ownClean.isNotBlank() && ssid.equals(ownClean, ignoreCase = true)) return@mapNotNull null
            if (ownMacClean.isNotBlank() && bssid.isNotBlank() && bssid == ownMacClean) return@mapNotNull null
            ap.copy(channel = ch, frequencyMhz = freq, bssid = bssid)
        }
        val bandAps = filteredRaw
            .groupBy { it.bssid.ifBlank { "${it.ssid}|${it.channel}|${it.frequencyMhz}" } }
            .values
            .mapNotNull { group -> group.maxByOrNull { it.rssiDbm } }

        val wideBandCount = bandAps.count { it.bandwidthMhz >= 40 }

        val rawScores = channels.map { ch ->
            val candFreq = channelToFrequencyMhz(ch)
            var load = 0.0
            var exactCount = 0
            for (ap in bandAps) {
                val overlap = spectralOverlapFactor(candFreq, ap, is5GHz)
                if (overlap <= 0.0) continue
                // Smooth calibrated RF power curve: -45 dBm hits significantly harder than -88 dBm
                val rssiClamped = ap.rssiDbm.coerceIn(-95, -35)
                val powerWeight = (10.0.pow((rssiClamped + 95) / 28.0) / 10.0.pow(60.0 / 28.0) * 1.45).coerceIn(0.08, 1.55)
                if (ap.channel == ch || overlap >= 0.85) exactCount++
                load += powerWeight * overlap
            }

            // Slight preference for non-overlapping 2.4GHz (1, 6, 11) and non-DFS 5GHz channels on ties
            val bonus = if (!is5GHz && ch in setOf(1, 6, 11)) {
                -0.08
            } else if (is5GHz && ch in setOf(36, 40, 44, 48, 149, 153, 157, 161)) {
                -0.04
            } else {
                0.0
            }
            val effectiveLoad = (load + bonus).coerceAtLeast(0.0)
            val scoreInt = (100.0 / (1.0 + load * 0.65)).roundToInt().coerceIn(5, 100)
            Triple(ch, ChannelScore(ch, scoreInt, exactCount, load), effectiveLoad)
        }

        val best = rawScores.minByOrNull { it.third }?.first ?: channels.first()
        val finalScores = rawScores.map { (_, cs, _) ->
            cs.copy(isRecommended = cs.channel == best)
        }

        return ChannelScanReport(
            band = bandLabel,
            bestChannel = best,
            totalNetworksScanned = bandAps.size,
            scores = finalScores,
            usedCachedResults = usedCachedResults,
            sourceLabel = sourceLabel,
            sourceDetail = sourceDetail,
            wideBandNeighborsCount = wideBandCount
        )
    }

    @Suppress("DEPRECATION")
    private suspend fun awaitFreshWifiScan(
        context: Context,
        wm: WifiManager,
        timeoutMs: Long = 4500L
    ): Boolean {
        val appCtx = context.applicationContext
        val done = CompletableDeferred<Boolean>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == WifiManager.SCAN_RESULTS_AVAILABLE_ACTION) {
                    val updated = intent.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false)
                    if (!done.isCompleted) done.complete(updated)
                }
            }
        }
        val filter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
        return try {
            ContextCompat.registerReceiver(appCtx, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            val started = runCatching { wm.startScan() }.getOrDefault(false)
            if (!started) return false
            withTimeoutOrNull(timeoutMs) { done.await() } ?: false
        } catch (_: Throwable) {
            false
        } finally {
            runCatching { appCtx.unregisterReceiver(receiver) }
        }
    }

    @Suppress("DEPRECATION")
    @android.annotation.SuppressLint("MissingPermission")
    suspend fun scanBestWifiChannel(
        context: Context,
        is5GHz: Boolean,
        allowedChannels: List<Int>,
        ownSsid: String = "",
        ownBssid: String = "",
        fallbackNote: String = ""
    ): ChannelScanReport = withContext(Dispatchers.IO) {
        val bandLabel = if (is5GHz) "5GHz" else "2.4GHz"
        val defaultChannels = if (is5GHz) {
            listOf(36, 40, 44, 48, 149, 153, 157, 161)
        } else {
            (1..13).toList()
        }
        val channels = allowedChannels
            .filter { if (is5GHz) it in 36..165 else it in 1..13 }
            .ifEmpty { defaultChannels }
            .distinct()
            .sorted()

        val hasFine = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.ACCESS_FINE_LOCATION
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!hasFine) {
            return@withContext ChannelScanReport(
                band = bandLabel,
                bestChannel = if (is5GHz) channels.first() else 1,
                totalNetworksScanned = 0,
                scores = channels.map { ChannelScore(it, 100, 0, 0.0) },
                sourceLabel = "الموبايل",
                errorMessage = "يرجى منح صلاحية الموقع (Location) لفحص الشبكات القريبة واختيار أفضل قناة."
            )
        }

        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: return@withContext ChannelScanReport(
                band = bandLabel,
                bestChannel = channels.first(),
                totalNetworksScanned = 0,
                scores = channels.map { ChannelScore(it, 100, 0, 0.0) },
                sourceLabel = "الموبايل",
                errorMessage = "خدمة الواي فاي غير متوفرة على هذا الجهاز."
            )

        if (!wm.isWifiEnabled) {
            return@withContext ChannelScanReport(
                band = bandLabel,
                bestChannel = channels.first(),
                totalNetworksScanned = 0,
                scores = channels.map { ChannelScore(it, 100, 0, 0.0) },
                sourceLabel = "الموبايل",
                errorMessage = "فعّل الواي فاي على الموبايل أولاً لفحص القنوات القريبة."
            )
        }

        val lm = context.applicationContext.getSystemService(Context.LOCATION_SERVICE) as? android.location.LocationManager
        val isLocationOn = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            lm?.isLocationEnabled != false
        } else {
            true
        }
        if (!isLocationOn) {
            return@withContext ChannelScanReport(
                band = bandLabel,
                bestChannel = if (is5GHz) channels.first() else 1,
                totalNetworksScanned = 0,
                scores = emptyList(),
                sourceLabel = "الموبايل",
                errorMessage = "فعّل خدمة الموقع (GPS/Location) على الهاتف حتى يسمح أندرويد بفحص شبكات الواي فاي."
            )
        }

        val freshUpdated = awaitFreshWifiScan(context, wm)
        val rawResults = runCatching { wm.scanResults.orEmpty() }.getOrDefault(emptyList())
        val aps = rawResults.map { ap ->
            val bwMhz = when (ap.channelWidth) {
                ScanResult.CHANNEL_WIDTH_40MHZ -> 40
                ScanResult.CHANNEL_WIDTH_80MHZ -> 80
                ScanResult.CHANNEL_WIDTH_160MHZ -> 160
                ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> 160
                else -> 20
            }
            ScannedAp(
                channel = frequencyToChannel(ap.frequency),
                frequencyMhz = ap.frequency,
                rssiDbm = ap.level,
                bandwidthMhz = bwMhz,
                ssid = ap.SSID.orEmpty(),
                bssid = ap.BSSID.orEmpty(),
                centerFreq0Mhz = ap.centerFreq0,
                centerFreq1Mhz = ap.centerFreq1
            )
        }

        val detail = if (fallbackNote.isNotBlank()) {
            fallbackNote
        } else {
            "تحليل هوائي الموبايل مع حساب عرض القناة الفعلي (20/40/80/160MHz)"
        }

        val scored = scoreChannelsFromAps(
            is5GHz = is5GHz,
            allowedChannels = channels,
            aps = aps,
            ownSsid = ownSsid,
            ownBssid = ownBssid,
            sourceLabel = "الموبايل",
            sourceDetail = detail,
            usedCachedResults = !freshUpdated
        )
        if (scored.totalNetworksScanned == 0) {
            return@withContext scored.copy(
                scores = emptyList(),
                errorMessage = "لم يجد الموبايل أي شبكات في نطاق $bandLabel (تأكد من تفعيل الواي فاي والموقع GPS على الهاتف، أو استخدم Channel Status داخل الراوتر)."
            )
        }
        scored
    }
}
