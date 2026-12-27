/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import org.vaachak.study.core.PageExcerptLocator

/** Visited visible EPUB pages only; do not infer hidden or unanchored content. */
internal class StudyContinuousEpubDraft {
    private val draft = StudyPageExcerptDraft()
    private var previous: String? = null
    private var layout: Any? = null
    val size get() = draft.size

    fun clear() { draft.clear(); previous = null; layout = null }

    fun accept(step: StudyContinuousPdfDraft.Step, target: StudySelectionTarget, edition: String,
               selected: String, selectedText: String, whole: String, wholeText: String,
               layoutKey: Any): Pair<String, String>? {
        require(edition.endsWith(".epub") && target.zoom == 1f && target.panX == 0f && target.panY == 0f)
        require(layout == null || layout == layoutKey)
        val evidence = StudyEpubRange.accept(step.name, selected, selectedText, whole, wholeText)
        previous?.let { StudyEpubRange.next(it, whole) }
        return when (step) {
            StudyContinuousPdfDraft.Step.START -> {
                require(size == 0)
                draft.add(target, edition, evidence.text, evidence.locator)
                layout = layoutKey; previous = whole
                null
            }
            StudyContinuousPdfDraft.Step.INTERVENING -> {
                require(size in 1 until PageExcerptLocator.MAX_PAGES - 1)
                draft.add(target, edition, evidence.text, evidence.locator)
                previous = whole
                null
            }
            StudyContinuousPdfDraft.Step.FINISH -> {
                require(size > 0)
                draft.finish(target, edition, evidence.text, evidence.locator)
            }
        }
    }
}
