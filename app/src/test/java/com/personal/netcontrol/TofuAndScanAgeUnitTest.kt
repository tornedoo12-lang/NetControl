package com.personal.netcontrol

import com.personal.netcontrol.data.driver.ZyxelVmg3625Driver
import com.personal.netcontrol.data.storage.SecureStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TofuAndScanAgeUnitTest {

    @Test
    fun formatsRsaFingerprintInUppercase4CharGroups() {
        val sample = "a1b2c3d4e5f60718"
        assertEquals("A1B2 C3D4 E5F6 0718", ZyxelVmg3625Driver.formatRsaFingerprintGrouped(sample))
    }

    @Test
    fun formatsScanAgeInArabicMinutesHoursAndSeconds() {
        val baseMs = 1_700_000_000_000L
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
        val thirtySecAgo = fmt.format(java.util.Date(baseMs - 30_000L))
        val fiveMinAgo = fmt.format(java.util.Date(baseMs - 300_000L))
        val twoHoursAgo = fmt.format(java.util.Date(baseMs - 7_200_000L))

        assertEquals("منذ 30 ثانية", ZyxelVmg3625Driver.formatScanAgeLabel(thirtySecAgo, baseMs))
        assertEquals("منذ 5 دقيقة", ZyxelVmg3625Driver.formatScanAgeLabel(fiveMinAgo, baseMs))
        assertEquals("منذ 2 ساعة", ZyxelVmg3625Driver.formatScanAgeLabel(twoHoursAgo, baseMs))
        assertEquals("raw-value", ZyxelVmg3625Driver.formatScanAgeLabel("raw-value", baseMs))
    }

    @Test
    fun trustedDeviceRecordSeparatesIsTrustedAndAlert() {
        val alertOnly = SecureStore.TrustedDeviceRecord(
            key = "phone-a",
            label = "Phone A",
            macs = listOf("02:11:22:33:44:55"),
            isTrusted = false,
            alert = true
        )
        assertFalse(alertOnly.isTrusted)
        assertTrue(alertOnly.alert)

        val trustedSilent = SecureStore.TrustedDeviceRecord(
            key = "phone-b",
            label = "Phone B",
            macs = listOf("02:aa:bb:cc:dd:ee"),
            isTrusted = true,
            alert = false
        )
        assertTrue(trustedSilent.isTrusted)
        assertFalse(trustedSilent.alert)
    }
}
