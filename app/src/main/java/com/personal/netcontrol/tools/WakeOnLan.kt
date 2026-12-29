package com.personal.netcontrol.tools

import com.personal.netcontrol.data.driver.OuiLookup
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/**
 * Local Wake-on-LAN (WoL) UDP magic packet builder and sender.
 * Works directly on the LAN for wired devices without requiring router credentials.
 */
object WakeOnLan {

    const val DEFAULT_BROADCAST = "255.255.255.255"
    val DEFAULT_PORTS = listOf(9, 7)
    const val MAGIC_PACKET_SIZE = 102
    const val DEFAULT_REPEAT_COUNT = 3
    const val DEFAULT_REPEAT_DELAY_MS = 100L

    /**
     * Derives a /24 directed broadcast address from a LAN IPv4 address or gateway
     * (e.g. "192.168.1.1" -> "192.168.1.255"). Returns null if not a valid IPv4 string.
     */
    fun deriveDirectedBroadcast(ipv4: String?): String? {
        val parts = ipv4?.trim()?.split(".") ?: return null
        if (parts.size != 4) return null
        val nums = parts.map { it.toIntOrNull() ?: return null }
        if (nums.any { it !in 0..255 }) return null
        return "${nums[0]}.${nums[1]}.${nums[2]}.255"
    }

    /**
     * Builds the IEEE 102-byte Wake-on-LAN magic packet:
     * 6 bytes of 0xFF followed by the 6-byte target MAC repeated 16 times.
     * Accepts colon (:), dash (-), dot (.), or plain hex MAC strings.
     * Returns null if the MAC address is invalid.
     */
    fun buildMagicPacket(rawMac: String): ByteArray? {
        val hex = OuiLookup.normalizeMac(rawMac)
        if (hex.length != 12) return null
        val macBytes = ByteArray(6) { i ->
            hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        val packet = ByteArray(MAGIC_PACKET_SIZE)
        for (i in 0 until 6) packet[i] = 0xFF.toByte()
        for (rep in 0 until 16) {
            System.arraycopy(macBytes, 0, packet, 6 + rep * 6, 6)
        }
        return packet
    }

    /**
     * Sends a Wake-on-LAN magic packet over UDP broadcast to both global broadcast
     * (255.255.255.255) and optional /24 directed broadcast derived from [hintIpv4],
     * across ports 9 and 7, repeated [repeatCount] times with [repeatDelayMs] spacing.
     * Should be called from a background IO dispatcher.
     */
    fun sendMagicPacket(
        rawMac: String,
        hintIpv4: String? = null,
        ports: List<Int> = DEFAULT_PORTS,
        repeatCount: Int = DEFAULT_REPEAT_COUNT,
        repeatDelayMs: Long = DEFAULT_REPEAT_DELAY_MS
    ): Result<Unit> = runCatching {
        val bytes = buildMagicPacket(rawMac)
            ?: throw IllegalArgumentException("عنوان MAC غير صالح: $rawMac")
        val targets = buildSet {
            add(DEFAULT_BROADCAST)
            deriveDirectedBroadcast(hintIpv4)?.let { add(it) }
        }.map { InetAddress.getByName(it) }

        DatagramSocket().use { socket ->
            socket.broadcast = true
            repeat(repeatCount.coerceAtLeast(1)) { attempt ->
                for (target in targets) {
                    for (port in ports) {
                        runCatching {
                            socket.send(DatagramPacket(bytes, bytes.size, target, port))
                        }
                    }
                }
                if (attempt < repeatCount - 1 && repeatDelayMs > 0L) {
                    Thread.sleep(repeatDelayMs)
                }
            }
        }
    }
}
