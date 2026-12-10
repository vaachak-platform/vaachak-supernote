package org.vaachak.supernote.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.vaachak.supernote.core.eink.DeviceIdentity
import org.vaachak.supernote.core.eink.EinkDevice
import org.vaachak.supernote.core.eink.EinkVendor

@RunWith(RobolectricTestRunner::class)
class EinkDeviceTest {
    private fun id(brand: String = "", maker: String = "", model: String = "", product: String = "", hw: String = "") =
        DeviceIdentity(brand, maker, model, product, hw)

    @Test fun rattaMakerIsSupernote() =
        assertEquals(EinkVendor.SUPERNOTE, EinkDevice.vendor(id(brand = "ratta", maker = "Ratta", model = "A5X")))

    @Test fun supernoteBrandIsSupernote() =
        assertEquals(EinkVendor.SUPERNOTE, EinkDevice.vendor(id(brand = "Supernote", model = "Nomad")))

    @Test fun supernoteProductNameIsSupernote() =
        assertEquals(EinkVendor.SUPERNOTE, EinkDevice.vendor(id(brand = "rockchip", product = "supernote_a6x")))

    @Test fun onyxIsBoox() = assertEquals(EinkVendor.BOOX, EinkDevice.vendor(id(brand = "Onyx", model = "Leaf3C")))

    @Test fun phoneIsNotEink() {
        assertEquals(EinkVendor.NONE, EinkDevice.vendor(id(brand = "samsung", maker = "samsung", model = "SM-S938B")))
        assertFalse(EinkDevice.isEink(id(brand = "google", model = "Pixel 9")))
    }

    @Test fun freescaleHardwareIsEink() = assertTrue(EinkDevice.isEink(id(hw = "freescale")))

    @Test fun otherEinkMakersAndBoardNamesAreEink() {
        for (identity in listOf(
            id(maker = "BOYUE"), id(brand = "Hisense"), id(maker = "Meebook"),
            id(model = "ntx_6sl"), id(product = "NTX-board")
        )) {
            assertEquals(identity.toString(), EinkVendor.OTHER_EINK, EinkDevice.vendor(identity))
        }
    }

    @Test fun supernoteIsRecognisedFromAnySingleField() {
        for (identity in listOf(id(maker = "Supernote"), id(brand = "RATTA"), id(model = "Supernote A5 X"))) {
            assertEquals(EinkVendor.SUPERNOTE, EinkDevice.vendor(identity))
        }
    }

    @Test fun onyxManufacturerIsBoox() = assertEquals(EinkVendor.BOOX, EinkDevice.vendor(id(maker = "ONYX International")))

    @Test fun currentDeviceIdentityReadsBuildFields() {
        val current = DeviceIdentity.current()
        assertEquals(android.os.Build.MODEL.orEmpty(), current.model)
    }
}
