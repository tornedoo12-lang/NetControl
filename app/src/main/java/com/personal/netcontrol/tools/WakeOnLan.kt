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
    const val DEFAULT_PORT = 9
    const val MAGIC_PACKET_SIZE = 102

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
     * Sends a Wake-on-LAN magic packet over UDP broadcast.
     * Should be called from a background IO dispatcher.
     */
    fun sendMagicPacket(
        rawMac: String,
        broadcastIp: String = DEFAULT_BROADCAST,
        port: Int = DEFAULT_PORT
    ): Result<Unit> = runCatching {
        val bytes = buildMagicPacket(rawMac)
            ?: throw IllegalArgumentException("عنوان MAC غير صالح: $rawMac")
        val target = InetAddress.getByName(broadcastIp)
        DatagramSocket().use { socket ->
            socket.broadcast = true
            socket.send(DatagramPacket(bytes, bytes.size, target, port))
        }
    }
}
