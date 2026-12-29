package com.personal.netcontrol.data.driver

import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure JVM helper for parsing router Traffic_Status WAN byte counters and
 * computing usage deltas safely across both 32-bit counter wraps and router reboots.
 */
object TrafficUsageLogic {

    private const val UINT32_MAX_PLUS_ONE = 0x1_0000_0000L // 4,294,967,296 bytes (4 GiB)
    private const val UINT32_WRAP_THRESHOLD = 0x8000_0000L // 2 GiB (high half of uint32)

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
        val rebootDetected: Boolean,
        val wrapDetected: Boolean = false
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

    private fun extractFromArray(arr: JSONArray?, preferredIfaceName: String?): TrafficCounters? {
        if (arr == null) return null
        val target = preferredIfaceName?.trim().orEmpty()
        var bestFallback: TrafficCounters? = null
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val rx = readLongAny(item, RX_KEYS)
            val tx = readLongAny(item, TX_KEYS)
            if (rx == null && tx == null) continue
            val name = item.optString("Name", item.optString("IfName", "")).trim()
            val candidate = TrafficCounters(
                bytesReceived = rx ?: 0L,
                bytesSent = tx ?: 0L,
                ifaceName = name
            )
            if (target.isNotEmpty() && name.equals(target, ignoreCase = true)) {
                return candidate
            }
            if (bestFallback == null || candidate.totalBytes > bestFallback.totalBytes) {
                bestFallback = candidate
            }
        }
        return bestFallback
    }

    /**
     * Parses WAN byte counters from a Zyxel DAL `Traffic_Status` JSON payload.
     * Matches [preferredIfaceName] (e.g. active WAN name) first; falls back to
     * the highest-traffic interface in `pppIface`, then `ipIface`, then root keys.
     * Returns null when no valid byte counter fields are present.
     */
    fun parseTrafficCounters(rawJson: JSONObject?, preferredIfaceName: String? = null): TrafficCounters? {
        if (rawJson == null) return null
        val rootObj = rawJson.optJSONArray("Object")?.optJSONObject(0) ?: rawJson

        extractFromArray(rootObj.optJSONArray("pppIface"), preferredIfaceName)?.let { return it }
        extractFromArray(rootObj.optJSONArray("ipIface"), preferredIfaceName)?.let { return it }

        val rx = readLongAny(rootObj, RX_KEYS)
        val tx = readLongAny(rootObj, TX_KEYS)
        if (rx == null && tx == null) return null
        return TrafficCounters(
            bytesReceived = rx ?: 0L,
            bytesSent = tx ?: 0L,
            ifaceName = rootObj.optString("Name", rootObj.optString("IfName", "")).trim()
        )
    }

    private fun isLikelyUint32Wrap(prev: Long, curr: Long): Boolean {
        return prev in UINT32_WRAP_THRESHOLD until UINT32_MAX_PLUS_ONE &&
            curr < prev &&
            curr < UINT32_WRAP_THRESHOLD
    }

    /**
     * Computes non-negative usage delta between previous and current router counters.
     * Distinguishes likely 32-bit counter rollover (prev in [2GiB, 4GiB) -> small curr)
     * from a router reboot reset.
     */
    fun computeDelta(prevRx: Long, prevTx: Long, currRx: Long, currTx: Long): TrafficDelta {
        val safePrevRx = prevRx.coerceAtLeast(0L)
        val safePrevTx = prevTx.coerceAtLeast(0L)
        val safeCurrRx = currRx.coerceAtLeast(0L)
        val safeCurrTx = currTx.coerceAtLeast(0L)

        val rxWrap = isLikelyUint32Wrap(safePrevRx, safeCurrRx)
        val txWrap = isLikelyUint32Wrap(safePrevTx, safeCurrTx)
        val rxReboot = !rxWrap && safeCurrRx < safePrevRx
        val txReboot = !txWrap && safeCurrTx < safePrevTx

        val dRx = when {
            rxWrap -> (UINT32_MAX_PLUS_ONE - safePrevRx) + safeCurrRx
            rxReboot -> safeCurrRx
            else -> safeCurrRx - safePrevRx
        }
        val dTx = when {
            txWrap -> (UINT32_MAX_PLUS_ONE - safePrevTx) + safeCurrTx
            txReboot -> safeCurrTx
            else -> safeCurrTx - safePrevTx
        }

        return TrafficDelta(
            deltaRx = dRx,
            deltaTx = dTx,
            rebootDetected = rxReboot || txReboot,
            wrapDetected = rxWrap || txWrap
        )
    }
}
