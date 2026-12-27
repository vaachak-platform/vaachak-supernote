/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import android.app.AlertDialog
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.TextView

/** Apply the approved target and text preset to the actual active dialog actions.
 * Show first: the framework materializes the buttons when the dialog opens.
 * Never replace a callback, a listener, window flags or input fields. */
internal fun AlertDialog.showStudy(scale: Float): AlertDialog {
    show()
    val density = context.resources.displayMetrics.density
    val height = StudyR4Presentation.minimumTargetPx(60, density)
    val width = StudyR4Presentation.minimumTargetPx(56, density)
    for (which in listOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL)) {
        val action = getButton(which)
        if (action == null || action.visibility != View.VISIBLE) continue
        action.minHeight = height
        action.minimumHeight = height
        action.minWidth = width
        action.minimumWidth = width
        action.textSize = 20f * scale
        action.setAllCaps(false)
        // Platform XML/OEM button bars may otherwise fix the button's height.
        action.layoutParams = action.layoutParams.apply { this.height = ViewGroup.LayoutParams.WRAP_CONTENT }
        action.requestLayout()
    }
    return this
}

/** Explicit row minimum: an OEM alert-list style may otherwise force 48dp. */
internal fun studyChoiceAdapter(context: Context, labels: Array<String>, scale: Float = 1f): ArrayAdapter<String> =
    object : ArrayAdapter<String>(context, android.R.layout.simple_list_item_1, labels) {
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = super.getView(position, convertView, parent) as TextView
            val height = StudyR4Presentation.minimumTargetPx(60, context.resources.displayMetrics.density)
            row.minimumHeight = height
            row.minHeight = height
            row.textSize = 20f * scale
            row.setTextColor(android.graphics.Color.BLACK)
            return row
        }
    }
