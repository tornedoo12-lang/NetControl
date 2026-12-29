package com.personal.netcontrol.data.driver

/**
 * Normalizes MAC addresses (colon, dash, dot, or raw hex), detects locally
 * administered (randomized) MAC addresses, and maps verified OUI prefixes to
 * vendor names. Unknown prefixes strictly return null.
 */
object OuiLookup {

    private val OUI_VENDORS: Map<String, String> = mapOf(
        // Zyxel
        "EC3EB3" to "Zyxel",
        "B8EC98" to "Zyxel",
        "C86C87" to "Zyxel",
        "E8377A" to "Zyxel",
        "0019CB" to "Zyxel",
        // Apple
        "000393" to "Apple",
        "0017F2" to "Apple",
        "001B63" to "Apple",
        "002500" to "Apple",
        "040CCE" to "Apple",
        "109ADD" to "Apple",
        "28CFE9" to "Apple",
        "3C0754" to "Apple",
        "5855CA" to "Apple",
        "68AB1E" to "Apple",
        "787B8A" to "Apple",
        "8C8590" to "Apple",
        "A45E60" to "Apple",
        "ACBC32" to "Apple",
        "B8E856" to "Apple",
        "C82A14" to "Apple",
        "D0034B" to "Apple",
        "F01898" to "Apple",
        "F81EDF" to "Apple",
        // Samsung
        "0007AB" to "Samsung",
        "0012FB" to "Samsung",
        "001632" to "Samsung",
        "002637" to "Samsung",
        "183A2D" to "Samsung",
        "3423BA" to "Samsung",
        "5001BB" to "Samsung",
        "5C0A5B" to "Samsung",
        "78471D" to "Samsung",
        "8C7712" to "Samsung",
        "A80600" to "Samsung",
        "C4576E" to "Samsung",
        "D022BE" to "Samsung",
        "E47CF9" to "Samsung",
        "F409D8" to "Samsung",
        // Xiaomi / Redmi / Poco
        "009EC8" to "Xiaomi",
        "04CF8C" to "Xiaomi",
        "102AB3" to "Xiaomi",
        "286C07" to "Xiaomi",
        "34CE00" to "Xiaomi",
        "508F4C" to "Xiaomi",
        "640980" to "Xiaomi",
        "742344" to "Xiaomi",
        "8CBEBE" to "Xiaomi",
        "9C99A0" to "Xiaomi",
        "AC233F" to "Xiaomi",
        "B0E235" to "Xiaomi",
        "C40BCB" to "Xiaomi",
        "D4970B" to "Xiaomi",
        "F8A45F" to "Xiaomi",
        // Huawei / Honor
        "001882" to "Huawei",
        "00259E" to "Huawei",
        "04F938" to "Huawei",
        "104780" to "Huawei",
        "20F3A3" to "Huawei",
        "346BD3" to "Huawei",
        "4846FB" to "Huawei",
        "5C7D5E" to "Huawei",
        "70723C" to "Huawei",
        "8828B3" to "Huawei",
        "A4DCBE" to "Huawei",
        "C8D15E" to "Huawei",
        "E0247F" to "Huawei",
        "F4C714" to "Huawei",
        // TP-Link / Mercusys
        "14CC20" to "TP-Link",
        "18A6F7" to "TP-Link",
        "30B5C2" to "TP-Link",
        "50C7BF" to "TP-Link",
        "60E327" to "TP-Link",
        "704F57" to "TP-Link",
        "90F652" to "TP-Link",
        "A0F3C1" to "TP-Link",
        "B04E26" to "TP-Link",
        "C025E9" to "TP-Link",
        "D80D17" to "TP-Link",
        "EC086B" to "TP-Link",
        "F4F26D" to "TP-Link",
        // Intel
        "001302" to "Intel",
        "001E65" to "Intel",
        "00215C" to "Intel",
        "0C8BFD" to "Intel",
        "3C970E" to "Intel",
        "5C514F" to "Intel",
        "681729" to "Intel",
        "8086F2" to "Intel",
        "A08869" to "Intel",
        "B46D83" to "Intel",
        "D85DE2" to "Intel",
        "E4A471" to "Intel",
        // Realtek
        "00E04C" to "Realtek",
        "525400" to "QEMU/Realtek",
        // Espressif (ESP8266/ESP32 IoT)
        "18FE34" to "Espressif",
        "240AC4" to "Espressif",
        "246F28" to "Espressif",
        "30AEA4" to "Espressif",
        "3C71BF" to "Espressif",
        "5CCF7F" to "Espressif",
        "84CCA8" to "Espressif",
        "A020A6" to "Espressif",
        "B4E62D" to "Espressif",
        "C8C9A3" to "Espressif",
        "DC4F22" to "Espressif",
        "ECFAB4" to "Espressif",
        // Google / Chromecast / Nest
        "001A11" to "Google",
        "1C53F9" to "Google",
        "3C5AB4" to "Google",
        "546009" to "Google",
        "A47733" to "Google",
        "F4F5D8" to "Google",
        // Amazon / Echo / FireTV
        "0C47C9" to "Amazon",
        "18742E" to "Amazon",
        "34D270" to "Amazon",
        "44650D" to "Amazon",
        "6837E9" to "Amazon",
        "74C246" to "Amazon",
        "84D6D0" to "Amazon",
        "A002DC" to "Amazon",
        "F0272D" to "Amazon",
        // Sony / PlayStation
        "00041F" to "Sony",
        "0015C1" to "Sony",
        "00248D" to "Sony",
        "280DFC" to "Sony",
        "709E29" to "Sony",
        "A8E3EE" to "Sony",
        "F8461C" to "Sony",
        // LG
        "001C62" to "LG",
        "0022A9" to "LG",
        "10683F" to "LG",
        "388C50" to "LG",
        "64995D" to "LG",
        "A816B2" to "LG",
        "C4366C" to "LG",
        // Dell / HP / Lenovo / Microsoft
        "001422" to "Dell",
        "1866DA" to "Dell",
        "F8B156" to "Dell",
        "001E0B" to "HP",
        "3C4A92" to "HP",
        "9C8E99" to "HP",
        "002186" to "Lenovo",
        "507B9D" to "Lenovo",
        "C85B76" to "Lenovo",
        "00155D" to "Microsoft",
        "281878" to "Microsoft",
        "7C1E52" to "Microsoft",
        // Networking / Cameras
        "000C42" to "MikroTik",
        "4C5E0C" to "MikroTik",
        "6C3B6B" to "MikroTik",
        "18E829" to "Ubiquiti",
        "24A43C" to "Ubiquiti",
        "788A20" to "Ubiquiti",
        "001794" to "Cisco",
        "002699" to "Cisco",
        "44A642" to "Hikvision",
        "54C415" to "Hikvision",
        "C056E3" to "Hikvision",
        "3C EF8C".replace(" ", "") to "Dahua",
        "E0508B" to "Dahua",
        "10D561" to "Tuya",
        "D8F15B" to "Tuya"
    )

    /**
     * Returns uppercase 12-character hex MAC without separators, or "" if invalid.
     */
    fun normalizeMac(rawMac: String): String {
        val hex = rawMac.trim().uppercase().filter { it in '0'..'9' || it in 'A'..'F' }
        return if (hex.length == 12) hex else ""
    }

    /**
     * Checks IEEE 802 locally administered bit (0x02 of first octet) after normalization.
     * Supports colon (:), dash (-), dot (.), or plain hex MAC strings.
     */
    fun isRandomizedMac(rawMac: String): Boolean {
        val hex = normalizeMac(rawMac)
        if (hex.length < 2) return false
        val firstOctet = hex.substring(0, 2).toIntOrNull(16) ?: return false
        return (firstOctet and 0x02) != 0
    }

    /**
     * Looks up a verified vendor name by the 6-hex-char OUI prefix.
     * Returns null when the MAC is invalid, randomized, or not present in the local table.
     */
    fun lookupVendor(rawMac: String): String? {
        val hex = normalizeMac(rawMac)
        if (hex.length < 6) return null
        if (isRandomizedMac(hex)) return null
        return OUI_VENDORS[hex.substring(0, 6)]
    }
}
