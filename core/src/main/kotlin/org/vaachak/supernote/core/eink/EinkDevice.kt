package org.vaachak.supernote.core.eink

import android.os.Build
import java.util.Locale

/** What kind of e-ink device the app is running on, from the build fingerprint only. */
enum class EinkVendor { SUPERNOTE, BOOX, OTHER_EINK, NONE }

data class DeviceIdentity(
    val brand: String,
    val manufacturer: String,
    val model: String,
    val product: String,
    val hardware: String
) {
    companion object {
        fun current() = DeviceIdentity(
            Build.BRAND.orEmpty(), Build.MANUFACTURER.orEmpty(), Build.MODEL.orEmpty(),
            Build.PRODUCT.orEmpty(), Build.HARDWARE.orEmpty()
        )
    }
}

object EinkDevice {
    /**
     * Supernote devices are made by Ratta. Firmware has reported the maker as "ratta" or
     * "supernote" and the model as names such as "A5X", "A6X", "Nomad" or "Manta".
     */
    fun vendor(identity: DeviceIdentity = DeviceIdentity.current()): EinkVendor {
        val makers = listOf(identity.brand, identity.manufacturer).map { it.lowercase(Locale.ROOT) }
        val names = listOf(identity.model, identity.product).map { it.lowercase(Locale.ROOT) }
        val hardware = identity.hardware.lowercase(Locale.ROOT)
        return when {
            makers.any { "ratta" in it || "supernote" in it } || names.any { "supernote" in it } ->
                EinkVendor.SUPERNOTE
            makers.any { "onyx" in it } -> EinkVendor.BOOX
            makers.any { "boyue" in it || "hisense" in it || "meebook" in it } ||
                hardware.contains("freescale") || names.any { it.startsWith("ntx") } -> EinkVendor.OTHER_EINK
            else -> EinkVendor.NONE
        }
    }

    fun isEink(identity: DeviceIdentity = DeviceIdentity.current()): Boolean = vendor(identity) != EinkVendor.NONE
}
