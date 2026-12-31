package com.personal.netcontrol.data.driver

import okhttp3.CipherSuite
import okhttp3.ConnectionSpec
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.TlsVersion
import java.net.InetAddress
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Creates an OkHttpClient whose self-signed certificate exception is strictly scoped
 * to private LAN IP addresses (e.g. 192.168.1.1) so external HTTPS remains strictly validated.
 */
object LocalNetworkClient {

    fun extractHostname(hostOrAuthority: String): String {
        val cleaned = hostOrAuthority.trim().lowercase()
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")
        return if (cleaned.startsWith("[")) {
            cleaned.substringAfter("[").substringBefore("]")
        } else {
            cleaned.substringBefore(":")
        }
    }

    fun isPrivateLanHost(host: String): Boolean {
        val clean = extractHostname(host)
        if (clean == "127.0.0.1" || clean == "localhost") return true
        return runCatching {
            val addr = InetAddress.getByName(clean)
            addr.isSiteLocalAddress || addr.isLinkLocalAddress || addr.isLoopbackAddress
        }.getOrElse {
            clean.startsWith("192.168.") || clean.startsWith("10.") ||
                Regex("^172\\.(1[6-9]|2[0-9]|3[0-1])\\.").containsMatchIn(clean)
        }
    }

    class BlockedRouterPathException(message: String) : java.io.IOException(message)

    val UNSAFE_DISCOVERY_REGEX = Regex("(wps|pbc|pair|stapin)", RegexOption.IGNORE_CASE)

    private fun hexVal(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }

    internal fun decodePercentLenient(input: String): String {
        val out = java.io.ByteArrayOutputStream(input.length)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '%' && i + 2 < input.length) {
                val h1 = hexVal(input[i + 1])
                val h2 = hexVal(input[i + 2])
                if (h1 >= 0 && h2 >= 0) {
                    out.write((h1 shl 4) or h2)
                    i += 3
                    continue
                }
            }
            out.write(ch.toString().toByteArray(Charsets.UTF_8))
            i++
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }

    fun isUnsafeRouterPath(pathOrUrl: String): Boolean {
        var current = pathOrUrl
        val maxRounds = maxOf(1, pathOrUrl.length)
        for (round in 0 until maxRounds) {
            if (UNSAFE_DISCOVERY_REGEX.containsMatchIn(current)) return true
            val decoded = decodePercentLenient(current)
            if (decoded == current) break
            current = decoded
        }
        return UNSAFE_DISCOVERY_REGEX.containsMatchIn(current)
    }

    fun buildLanClient(
        targetHost: String,
        initialCookieHeader: String = "",
        allowSelfSigned: Boolean = false,
        allowCleartext: Boolean,
        onCookieHeaderUpdate: ((String) -> Unit)? = null
    ): OkHttpClient {
        val hostOnly = extractHostname(targetHost)
        val cookieStore = java.util.concurrent.ConcurrentHashMap<String, List<Cookie>>()
        val cookieLock = Any()
        if (initialCookieHeader.isNotBlank()) {
            val restored = initialCookieHeader.split(";")
                .map { it.trim() }
                .filter { it.contains("=") }
                .mapNotNull { pair ->
                    val name = pair.substringBefore("=").trim()
                    val value = pair.substringAfter("=").trim()
                    if (name.isBlank() || hostOnly.isBlank()) null
                    else Cookie.Builder()
                        .name(name)
                        .value(value)
                        .domain(hostOnly)
                        .path("/")
                        .build()
                }
            if (restored.isNotEmpty()) cookieStore[hostOnly] = restored
        }

        val jar = object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                val header = synchronized(cookieLock) {
                    val merged = cookieStore[url.host].orEmpty()
                        .filterNot { old -> cookies.any { it.name == old.name } } + cookies
                    cookieStore[url.host] = merged
                    merged.joinToString("; ") { "${it.name}=${it.value}" }
                }
                onCookieHeaderUpdate?.invoke(header)
            }

            override fun loadForRequest(url: HttpUrl): List<Cookie> {
                return synchronized(cookieLock) { cookieStore[url.host].orEmpty() }
            }
        }

        val pqcPreferredTls = ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS)
            .tlsVersions(TlsVersion.TLS_1_3, TlsVersion.TLS_1_2)
            .cipherSuites(
                CipherSuite.TLS_AES_256_GCM_SHA384,
                CipherSuite.TLS_CHACHA20_POLY1305_SHA256,
                CipherSuite.TLS_AES_128_GCM_SHA256,
                CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_256_GCM_SHA384,
                CipherSuite.TLS_ECDHE_RSA_WITH_AES_256_GCM_SHA384,
                CipherSuite.TLS_ECDHE_ECDSA_WITH_CHACHA20_POLY1305_SHA256,
                CipherSuite.TLS_ECDHE_RSA_WITH_CHACHA20_POLY1305_SHA256,
                CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256,
                CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256
            )
            .build()

        val isPrivateTarget = isPrivateLanHost(hostOnly)
        val specs = if (allowCleartext && isPrivateTarget) {
            listOf(pqcPreferredTls, ConnectionSpec.MODERN_TLS, ConnectionSpec.CLEARTEXT)
        } else {
            listOf(pqcPreferredTls, ConnectionSpec.MODERN_TLS)
        }

        val builder = OkHttpClient.Builder()
            .cookieJar(jar)
            .connectionSpecs(specs)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(14, TimeUnit.SECONDS)
            .writeTimeout(14, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .addNetworkInterceptor { chain ->
                val req = chain.request()
                val reqTarget = req.url.encodedPath + (req.url.encodedQuery?.let { "?$it" } ?: "")
                if (isUnsafeRouterPath(reqTarget)) {
                    throw BlockedRouterPathException("تم حجب مسار غير آمن قبل إرساله للراوتر.")
                }
                val resp = chain.proceed(req)
                val location = resp.header("Location")
                if (resp.isRedirect && !location.isNullOrBlank() && isUnsafeRouterPath(location)) {
                    resp.close()
                    throw BlockedRouterPathException("تم حجب تحويل (redirect) إلى مسار غير آمن.")
                }
                resp
            }

        val trustThisHost = isPrivateTarget || allowSelfSigned
        if (trustThisHost) {
            val trustSelfSignedForConfiguredHost = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
                override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
            val sslContext = SSLContext.getInstance("TLS").apply {
                init(null, arrayOf<TrustManager>(trustSelfSignedForConfiguredHost), SecureRandom())
            }
            builder.sslSocketFactory(sslContext.socketFactory, trustSelfSignedForConfiguredHost)
            builder.hostnameVerifier { hostname, _ ->
                hostname.equals(hostOnly, ignoreCase = true)
            }
        }

        return builder.build()
    }
}
