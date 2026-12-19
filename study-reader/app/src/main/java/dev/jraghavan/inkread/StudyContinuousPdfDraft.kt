/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import org.vaachak.study.core.PageExcerptLocator
import org.vaachak.study.core.PdfGlyphLocator

/** A continuous *visible PDF glyph-stream* range. Whole-page evidence must come from the
 * same fitted, uncropped native viewport as the selection. No text or pages are inferred. */
internal class StudyContinuousPdfDraft {
    enum class Step { START, INTERVENING, FINISH }
    private data class Bounds(val page: Int, val first: Int, val last: Int, val text: String)
    private fun bounds(locator: String): Bounds {
        val page = PdfGlyphLocator.page(locator)
        val parts = locator.split(':', limit = 5)
        return Bounds(page, parts[2].toInt(), parts[3].toInt(), parts[4])
    }
    private var draft = StudyPageExcerptDraft()
    val size: Int get() = draft.size
    fun clear() { draft.clear() }

    /** On rejection the previous draft remains unchanged, including a rejected restart. */
    fun accept(step: Step, target: StudySelectionTarget, edition: String, selected: String,
               whole: String): Pair<String, String>? {
        require(edition.endsWith(".pdf") && target.zoom == 1f && target.panX == 0f && target.panY == 0f)
        val full = bounds(whole)
        val part = bounds(selected)
        require(full.page == target.page && part.page == target.page)
        require(part.first >= full.first && part.last <= full.last)
        return when (step) {
            Step.START -> {
                require(size == 0 && part.last == full.last && full.text.endsWith(part.text))
                val replacement = StudyPageExcerptDraft()
                replacement.add(target, edition, part.text, selected)
                draft = replacement
                null
            }
            Step.INTERVENING -> {
                require(size in 1 until PageExcerptLocator.MAX_PAGES - 1)
                draft.add(target, edition, full.text, whole)
                null
            }
            Step.FINISH -> {
                require(size > 0 && part.first == full.first && full.text.startsWith(part.text))
                draft.finish(target, edition, part.text, selected)
            }
        }
    }
}
