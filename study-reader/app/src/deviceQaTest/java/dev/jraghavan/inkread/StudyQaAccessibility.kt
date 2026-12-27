/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import android.app.Instrumentation
import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

/** Test-only API 27 accessibility transport. No production window or security changes. */
internal object StudyQaAccessibility {
    fun initialize(i: Instrumentation) {
        val automation = i.uiAutomation
        val info = automation.serviceInfo
        info.flags = info.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        automation.serviceInfo = info
    }

    fun windowSummary(i: Instrumentation): String {
        val windows=i.uiAutomation.windows.orEmpty()
        try {
            return windows.joinToString(prefix="windows=[",postfix="]") {
                "id=${it.id},type=${it.type},active=${it.isActive},focused=${it.isFocused}"
            }
        } finally { windows.forEach { it.recycle() } }
    }

    fun activeRoot(i: Instrumentation): AccessibilityNodeInfo? {
        val automation = i.uiAutomation
        val target = i.targetContext.packageName
        val primary = automation.rootInActiveWindow
        if (primary != null) {
            if (primary.packageName?.toString() != target) {
                primary.recycle()
                return null
            }
            if (primary.refresh()) return primary
            primary.recycle()
        }
        // Only a unique actually active application window is eligible. Never substitute
        // a background Activity, IME, system surface or foreign application.
        val windows = automation.windows.orEmpty()
        try {
            val active = windows.filter { it.isActive }
            if (active.size != 1 || active[0].type != AccessibilityWindowInfo.TYPE_APPLICATION) return null
            val root = active[0].root ?: return null
            if (root.packageName?.toString() == target && root.refresh()) return root
            root.recycle()
            return null
        } finally { windows.forEach { it.recycle() } }
    }
}
