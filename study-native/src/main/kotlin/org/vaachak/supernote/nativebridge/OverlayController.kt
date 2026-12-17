package org.vaachak.supernote.nativebridge

/** Main-thread lifecycle boundary. Never invoked per point; no firmware transport is qualified in D01. */
class OverlayController(private val transport: LiveInkTransport?) {
    var state = if (transport == null) OverlayState.UNAVAILABLE else OverlayState.READY
        private set

    fun enter(): Boolean {
        if (state == OverlayState.ACTIVE) return true
        val device = transport ?: return false
        if (state != OverlayState.READY) return false
        val claimed = runCatching { device.claim() }.getOrDefault(false)
        state = if (claimed) OverlayState.ACTIVE else OverlayState.BLOCKED
        if (!claimed) cleanup(device)
        return claimed
    }

    /** Call on focus loss, navigation, cancellation, pause or detach. A failed cleanup is terminal. */
    fun leave(): Boolean {
        if (state != OverlayState.ACTIVE || transport == null) return state != OverlayState.BLOCKED
        state = if (cleanup(transport)) OverlayState.READY else OverlayState.BLOCKED
        return state == OverlayState.READY
    }

    private fun cleanup(device: LiveInkTransport): Boolean {
        val released = runCatching { device.release() }.getOrDefault(false)
        val cleared = runCatching { device.clear() }.getOrDefault(false)
        return released && cleared
    }
}
