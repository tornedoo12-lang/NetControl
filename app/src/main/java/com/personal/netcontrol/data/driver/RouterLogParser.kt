package com.personal.netcontrol.data.driver

import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure JVM parser for Zyxel router logs (handles nested `result` arrays,
 * JSON-encoded string entries, multi-line syslog blobs, and level classification).
 */
object RouterLogParser {

    data class LogLine(
        val levelTag: String, // خطأ / تحذير / معلومات
        val timestamp: String,
        val source: String,
        val message: String
    ) {
        fun toDisplayString(): String = buildString {
            if (timestamp.isNotBlank()) append("[$timestamp] ")
            append("[$levelTag] ")
            if (source.isNotBlank()) append("$source: ")
            append(message)
        }.trim()
    }

    private val SYSLOG_REGEX = Regex(
        """^([A-Z][a-z]{2}\s+\d{1,2}\s+\d{2}:\d{2}:\d{2}|\d{4}-\d{2}-\d{2}[T ]\d{2}:\d{2}:\d{2})\s+(?:[A-Za-z0-9._-]+\s+)?([a-zA-Z0-9._-]+(?:\[[0-9]+])?:)\s*(.+)$"""
    )

    private fun classifyLevel(raw: String, explicitLevel: String = ""): String {
        val hay = "$explicitLevel $raw".lowercase()
        return when {
            hay.contains(".err") || hay.contains(".crit") || hay.contains(".emerg") ||
                hay.contains(".alert") || hay.contains("error") || hay.contains("fail") ||
                hay.contains("fatal") || hay.contains("critical") -> "خطأ"
            hay.contains(".warn") || hay.contains("warn") || hay.contains("drop") ||
                hay.contains("denied") || hay.contains("timeout") -> "تحذير"
            else -> "معلومات"
        }
    }

    private fun parseSingleString(rawLine: String): List<String> {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty() || trimmed == "{}" || trimmed.contains("ZCFG_INVALID_OBJECT")) {
            return emptyList()
        }
        // Unwrap JSON-encoded string entry if present
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            val nested = runCatching { JSONObject(trimmed) }.getOrNull()
            if (nested != null) return parseJsonObject(nested)
        }
        if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            val nestedArr = runCatching { JSONArray(trimmed) }.getOrNull()
            if (nestedArr != null) return parseJsonArray(nestedArr)
        }
        return trimmed.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.contains("ZCFG_INVALID_OBJECT") }
            .map { line ->
                val m = SYSLOG_REGEX.matchEntire(line)
                if (m != null) {
                    val ts = m.groupValues[1].trim()
                    val src = m.groupValues[2].removeSuffix(":").trim()
                    val msg = m.groupValues[3].trim()
                    LogLine(classifyLevel(line), ts, src, msg).toDisplayString()
                } else {
                    "[${classifyLevel(line)}] $line"
                }
            }
            .toList()
    }

    private fun readFirst(obj: JSONObject, vararg keys: String): String {
        for (k in keys) {
            if (obj.has(k) && !obj.isNull(k)) {
                val v = obj.optString(k, "").trim()
                if (v.isNotEmpty()) return v
            }
        }
        return ""
    }

    private fun parseJsonObject(obj: JSONObject): List<String> {
        // 1) Unwrap nested Object / result arrays (Zyxel Log?action=GET_LOG wrapper)
        val objArr = obj.optJSONArray("Object")
        if (objArr != null) return parseJsonArray(objArr)

        val resVal = obj.opt("result")
        if (resVal is JSONArray) return parseJsonArray(resVal)
        if (resVal is String && !resVal.startsWith("ZCFG_", ignoreCase = true) && resVal.isNotBlank()) {
            val parsed = parseSingleString(resVal)
            if (parsed.isNotEmpty()) return parsed
        }

        // 2) Structured log object fields
        val time = readFirst(obj, "Time", "Date", "Timestamp", "time", "date")
        val explicitLevel = readFirst(obj, "Level", "Severity", "Type", "level", "severity")
        val cat = readFirst(obj, "Category", "Module", "Facility", "category", "module")
        val msg = readFirst(obj, "Message", "Log", "Content", "Desc", "msg", "log", "description")
        if (msg.isNotBlank()) {
            return listOf(
                LogLine(
                    levelTag = classifyLevel("$cat $msg", explicitLevel),
                    timestamp = time,
                    source = cat,
                    message = msg
                ).toDisplayString()
            )
        }

        // Skip empty wrapper objects containing only Ret/Oid/Iid metadata
        val keys = obj.keys().asSequence().toSet()
        val onlyMeta = keys.all { it in setOf("Ret", "Oid", "Iid", "result", "ReplyMsg", "ReplyMsgMultiLang") }
        if (onlyMeta) return emptyList()

        return listOf("[معلومات] ${obj.toString()}")
    }

    private fun parseJsonArray(arr: JSONArray): List<String> {
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val item = arr.opt(i) ?: continue
            when (item) {
                is String -> out.addAll(parseSingleString(item))
                is JSONObject -> out.addAll(parseJsonObject(item))
                is JSONArray -> out.addAll(parseJsonArray(item))
                else -> out.addAll(parseSingleString(item.toString()))
            }
        }
        return out
    }

    /**
     * Parses a router log JSON response into classified, human-readable lines.
     */
    fun parseLogs(root: JSONObject): List<String> = parseJsonObject(root)
}
