package com.personal.netcontrol.data.storage

import android.content.Context
import android.os.Build
import com.personal.netcontrol.BuildConfig
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Privacy-safe in-app crash capture so unexpected failures on non-debuggable phones
 * surface a copyable stack trace instead of silently exiting to the launcher.
 */
object CrashGuard {
    private const val PREF_NAME = "netcontrol_crash_guard"
    private const val KEY_LAST_CRASH = "last_crash_report"

    @Volatile
    private var installed = false

    private val REDACT_PARAM_RE = Regex(
        "(sessionkey|token|csrf|password|passwd|psk|secret|auth)=[^&\\s\"']+",
        RegexOption.IGNORE_CASE
    )
    private val REDACT_JSON_RE = Regex(
        "\"(wifiPassword|PreSharedKey|Password|Input_Passwd|KeyPassphrase|PSK|psk_value|PskDisplay|pppPassword|pppUsername|sessionkey|secret)\"\\s*:\\s*\"[^\"]*\"",
        RegexOption.IGNORE_CASE
    )

    fun install(context: Context) {
        if (installed) return
        installed = true
        val appCtx = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                saveReport(appCtx, "UNCAUGHT(${thread.name})", throwable)
            } catch (_: Throwable) {
                // Never mask original exception if persistence fails
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun recordCaught(context: Context, tag: String, throwable: Throwable) {
        runCatching { saveReport(context.applicationContext, tag, throwable) }
    }

    fun loadLastCrash(context: Context): String? =
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_CRASH, null)
            ?.takeIf { it.isNotBlank() }

    fun clearLastCrash(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_LAST_CRASH)
            .commit()
    }

    private fun redact(text: String): String = text
        .let { REDACT_PARAM_RE.replace(it) { m -> "${m.groupValues[1]}=***" } }
        .let { REDACT_JSON_RE.replace(it) { m -> "\"${m.groupValues[1]}\":\"***\"" } }

    private fun saveReport(context: Context, tag: String, throwable: Throwable) {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val raw = buildString {
            appendLine("NetControl v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} / Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Time: $ts")
            appendLine("Source: $tag")
            appendLine("Exception: ${throwable::class.java.name}: ${throwable.message.orEmpty()}")
            appendLine("---")
            append(sw.toString())
        }
        val clean = redact(raw).take(7000)
        // Use synchronous commit() so the report survives immediate process death
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_CRASH, clean)
            .commit()
    }
}
