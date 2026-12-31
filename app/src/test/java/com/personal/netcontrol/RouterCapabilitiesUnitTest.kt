package com.personal.netcontrol

import com.personal.netcontrol.data.model.RouterModelType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RouterCapabilitiesUnitTest {

    @Test
    fun singleBandModelsDisable5GHz() {
        val singleBand = listOf(
            RouterModelType.ZYXEL_PMG5317,
            RouterModelType.HUAWEI_HG8245H,
            RouterModelType.HUAWEI_EG8245H5,
            RouterModelType.HUAWEI_DG8045,
            RouterModelType.HUAWEI_HG630V2
        )
        singleBand.forEach { model ->
            assertFalse("Expected 5GHz disabled for ${model.name}", model.supports5GHz)
        }
    }

    @Test
    fun wiredOnlyOntDisablesWifiAnd5GHz() {
        assertFalse(RouterModelType.TPLINK_TX6610_XZ000.supportsWifi)
        assertFalse(RouterModelType.TPLINK_TX6610_XZ000.supports5GHz)
    }

    @Test
    fun vdsl2AndMeshModelsAreNotMarkedGpon() {
        assertFalse(RouterModelType.ZYXEL_DX5401.isGpon)
        assertFalse(RouterModelType.ZTE_H1600.isGpon)
        assertFalse(RouterModelType.ZTE_H198A.isGpon)
    }

    @Test
    fun hg630v2UsesUserAsDefaultUsername() {
        assertEquals("user", RouterModelType.HUAWEI_HG630V2.defaultUser)
    }

    @Test
    fun onlyVmg3625AndDemoAreNonExperimental() {
        RouterModelType.entries.forEach { model ->
            val expectedExperimental = model != RouterModelType.ZYXEL_VMG3625_T50B && model != RouterModelType.DEMO
            assertEquals("Experimental flag mismatch for ${model.name}", expectedExperimental, model.isExperimental)
        }
    }

    @Test
    fun unknownGenericModelDefaultsToUnsupported() {
        assertFalse(RouterModelType.GENERIC_GPON_WEB.supportsWifi)
        assertFalse(RouterModelType.GENERIC_GPON_WEB.supports5GHz)
        assertFalse(RouterModelType.FIBERHOME_GPON.supports5GHz)
        assertFalse(RouterModelType.FIBERHOME_GPON.supportsWifi)
    }
}
