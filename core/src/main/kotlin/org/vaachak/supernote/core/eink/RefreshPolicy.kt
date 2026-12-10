package org.vaachak.supernote.core.eink

/**
 * Decides when to clear e-ink ghosting with a full-screen flash.
 *
 * Supernote has no public refresh API for sideloaded apps, so the app clears ghosting the
 * portable way: draw one black frame over the page, then the page again. That forces the panel
 * to drive every pixel. [interval] counts page turns; 0 turns the flash off.
 */
class RefreshPolicy(interval: Int) {
    var interval: Int = interval.coerceAtLeast(0)
        private set
    private var turnsSinceFlash = 0

    fun setInterval(value: Int) {
        interval = value.coerceAtLeast(0)
        turnsSinceFlash = 0
    }

    /** Call once per page turn; true means flash now. */
    fun onPageTurn(): Boolean {
        if (interval == 0) return false
        turnsSinceFlash++
        if (turnsSinceFlash >= interval) {
            turnsSinceFlash = 0
            return true
        }
        return false
    }
}
