package com.personal.netcontrol.data.driver

import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure JVM helper for parsing router Traffic_Status WAN byte counters and
 * computing usage deltas safely across router reboots (counter resets).
 */
object TrafficUsageLogic {

    data class TrafficCounters(
        val bytesReceived: Long,
        val bytesSent: Long,
        val ifaceName: String = ""
    ) {
        val totalBytes: Long get() = bytesReceived + bytesSent
    }

    data class TrafficDelta(
        val deltaRx: Long,
        val deltaTx: Long,
        val rebootDetected: Boolean
    ) {
        val totalDelta: Long get() = deltaRx + deltaTx
    }

    private val RX_KEYS = listOf("BytesReceived", "bytesReceived", "RxBytes", "rxBytes", "X_ZYXEL_BytesReceived")
    private val TX_KEYS = listOf("BytesSent", "bytesSent", "TxBytes", "txBytes", "X_ZYXEL_BytesSent")

    private fun readLongAny(obj: JSONObject, keys: List<String>): Long? {
        for (k in keys) {
            if (obj.has(k) && !obj.isNull(k)) {
                val v = obj.optString(k, "").trim().toLongOrNull()
                    ?: runCatching { obj.optLong(k, -1L) }.getOrNull()
                if (v != null && v >= 0L) return v
            }
        }
        return null
    }

    private fun extractFromArray(arr: JSONArray?): TrafficCounters? {
        if (arr == null) return null
        var best: TrafficCounters? = null
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val rx = readLongAny(item, RX_KEYS)
            val tx = readLongAny(item, TX_KEYS)
            if (rx == null && tx == null) continue
            val candidate = TrafficCounters(
                bytesReceived = rx ?: 0L,
                bytesSent = tx ?: 0L,
                ifaceName = item.optString("Name", item.optString("IfName", "")).trim()
            )
            if (best == null || candidate.totalBytes > best.totalBytes) {
                best = candidate
            }
        }
        return best
    }

    /**
     * Parses WAN byte counters from a Zyxel DAL `Traffic_Status` JSON payload.
     * Prefers `pppIface`, then `ipIface`, then root object keys.
     * Returns null when no valid byte counter fields are present.
     */
    fun parseTrafficCounters(rawJson: JSONObject?): TrafficCounters? {
        if (rawJson == null) return null
        val rootObj = rawJson.optJSONArray("Object")?.optJSONObject(0) ?: rawJson

        extractFromArray(rootObj.optJSONArray("pppIface"))?.let { return it }
        extractFromArray(rootObj.optJSONArray("ipIface"))?.let { return it }

        val rx = readLongAny(rootObj, RX_KEYS)
        val tx = readLongAny(rootObj, TX_KEYS)
        if (rx == null && tx == null) return null
        return TrafficCounters(
            bytesReceived = rx ?: 0L,
            bytesSent = tx ?: 0L,
            ifaceName = rootObj.optString("Name", rootObj.optString("IfName", "")).trim()
        )
    }

    /**
     * Computes non-negative usage delta between previous and current router counters.
     * If either counter decreases (router reboot / rollover), flags rebootDetected=true
     * and treats the current counter value as the new delta.
     */
    fun computeDelta(prevRx: Long, prevTx: Long, currRx: Long, currTx: Long): TrafficDelta {
        val safePrevRx = prevRx.coerceAtLeast(0L)
        val safePrevTx = prevTx.coerceAtLeast(0L)
        val safeCurrRx = currRx.coerceAtLeast(0L)
        val safeCurrTx = currTx.coerceAtLeast(0L)
        val rebooted = safeCurrRx < safePrevRx || safeCurrTx < safePrevTx
        return if (rebooted) {
            TrafficDelta(deltaRx = safeCurrRx, deltaTx = safeCurrTx, rebootDetected = true)
        } else {
            TrafficDelta(
                deltaRx = safeCurrRx - safePrevRx,
                deltaTx = safeCurrTx - safePrevTx,
                rebootDetected = false
            )
        }
    }
}
