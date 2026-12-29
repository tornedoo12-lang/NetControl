package com.personal.netcontrol.tools

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

object QrCodeGenerator {
    fun generateWifiQr(ssid: String, password: String, hidden: Boolean = false, sizePx: Int = 512): Bitmap {
        val escSsid = escapeWifiField(ssid)
        val escPass = escapeWifiField(password)
        val auth = if (password.isBlank()) "nopass" else "WPA"
        val content = "WIFI:T:$auth;S:$escSsid;P:$escPass;H:${if (hidden) "true" else "false"};;"

        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.MARGIN to 1
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bitmap.setPixel(x, y, if (matrix[x, y]) Color.parseColor("#0B1020") else Color.WHITE)
            }
        }
        return bitmap
    }

    private fun escapeWifiField(value: String): String {
        return value
            .replace("\\", "\\\\")
            .replace(";", "\\;")
            .replace(",", "\\,")
            .replace(":", "\\:")
    }
}
