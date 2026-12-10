package org.vaachak.supernote.core.eink

import android.content.Context
import android.util.Log
import java.lang.reflect.Method

/**
 * Supernote firmware has a hidden system service named "eink" (class android.os.EinkManager).
 * Its no-argument `sendOneFullFrame()` pushes the current window to the panel with a full,
 * ghost-clearing update, which sideloaded apps are allowed to call. It is not a public API, so
 * it is looked up by reflection and every failure falls back to the black-frame flash.
 *
 * Confirmed on RK3566 models (Nomad, Manta) by other open-source readers; on the A5X/A6X (PX30,
 * Android 8.1) it may not exist, in which case [requestFullRefresh] returns false.
 */
object SupernotePanel {
    private const val TAG = "SupernotePanel"
    private const val SERVICE = "eink"

    @Volatile private var method: Method? = null
    @Volatile private var unavailable = false

    /** Forget a cached lookup; only tests need this, since the firmware cannot change at runtime. */
    internal fun resetForTests() {
        method = null
        unavailable = false
    }

    /** True when the firmware accepted a full refresh; false means draw the fallback flash. */
    fun requestFullRefresh(context: Context): Boolean {
        if (unavailable) return false
        return try {
            val service = context.getSystemService(SERVICE)
            if (service == null) {
                unavailable = true
                return false
            }
            val call = method ?: service.javaClass.methods
                .firstOrNull { it.name == "sendOneFullFrame" && it.parameterCount == 0 }
                ?.also { method = it }
            if (call == null) {
                unavailable = true
                return false
            }
            call.invoke(service)
            true
        } catch (e: ReflectiveOperationException) {
            Log.w(TAG, "Full refresh unavailable", e)
            unavailable = true
            false
        } catch (e: SecurityException) {
            Log.w(TAG, "Full refresh not permitted", e)
            unavailable = true
            false
        }
    }
}
