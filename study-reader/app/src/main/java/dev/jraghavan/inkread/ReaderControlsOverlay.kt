/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout

/** Modal reader controls in the existing window. The reader layer is never removed. */
internal class ReaderControlsOverlay(
    private val host: FrameLayout,
    private val changed: (Boolean) -> Unit
) {
    private var overlay: FrameLayout? = null
    private var backgroundImportance = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
    val isShowing: Boolean get() = overlay != null

    fun show(content: View) {
        if (isShowing) return
        val reader = checkNotNull(host.getChildAt(0))
        backgroundImportance = reader.importantForAccessibility
        val layer = FrameLayout(host.context).apply {
            // Consume outside taps rather than passing them to the page or palette.
            isClickable = true
            setOnClickListener { dismiss() }
            addView(content, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
            // Blank space inside the panel must not dismiss the controls.
            content.isClickable = true
            content.tag = "study-reader-controls-panel"
        }
        reader.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        host.addView(layer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        overlay = layer
        changed(true)
        layer.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
    }

    fun dismiss(): Boolean {
        val layer = overlay ?: return false
        overlay = null
        host.removeView(layer)
        host.getChildAt(0).importantForAccessibility = backgroundImportance
        changed(false)
        host.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
        return true
    }
}
