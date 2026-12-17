package org.vaachak.supernote.nativebridge

import android.content.Context
import android.os.Build
import android.os.IBinder

/** Visibility is not authorization or proof of accelerated ink. No vendor command is sent. */
data class DeviceInventory(
    val model: String,
    val api: Int,
    val einkServiceVisible: Boolean,
    val candidateInkEndpointVisible: Boolean?
) {
    companion object {
        fun read(context: Context): DeviceInventory = DeviceInventory(
            model = Build.MODEL,
            api = Build.VERSION.SDK_INT,
            einkServiceVisible = runCatching { context.getSystemService("eink") != null }.getOrDefault(false),
            candidateInkEndpointVisible = probeCandidate()
        )

        // The names are interoperability facts recorded from the pinned InkRead reference.
        // ServiceManager is hidden; lookup can be denied. null means unknown, not absent.
        private fun probeCandidate(): Boolean? = runCatching {
            val registry = Class.forName("android.os.ServiceManager")
            val check = registry.getMethod("checkService", String::class.java)
            listOf("service_myservice", "service.myservice").any { name ->
                check.invoke(null, name) is IBinder
            }
        }.getOrNull()
    }
}
