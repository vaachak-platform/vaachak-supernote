/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import org.vaachak.study.core.PageExcerptLocator

/** UI-thread-only transient draft. Each segment is explicitly chosen by the reader. */
internal class StudyPageExcerptDraft {
    private var identity: Pair<Long, Long>? = null
    private var geometry: Pair<Int, Int>? = null
    private var edition: String? = null
    private var segments = emptyList<PageExcerptLocator.Segment>()
    val size get() = segments.size

    fun clear() { identity = null; geometry = null; edition = null; segments = emptyList() }

    private fun candidate(target: StudySelectionTarget, id: String, text: String, locator: String): List<PageExcerptLocator.Segment> {
        require(target.matches(target) && target.zoom <= 1.001f)
        require(identity == null || (identity == (target.handle to target.generation) && edition == id &&
            geometry == (target.width to target.height)))
        val excerpt = StudyExcerpt.create(text, id, locator)
        require(if (id.endsWith(".pdf")) locator.startsWith("pdf-glyph-v1:") else locator.startsWith("range:"))
        if (id.endsWith(".pdf")) require(org.vaachak.study.core.PdfGlyphLocator.page(locator) == target.page)
        val next = segments + PageExcerptLocator.Segment(target.page, locator, excerpt.text)
        if (next.size > 1) PageExcerptLocator.encode(next, id.endsWith(".pdf"))
        return next
    }

    fun add(target: StudySelectionTarget, id: String, text: String, locator: String) {
        val next = candidate(target, id, text, locator)
        identity = target.handle to target.generation
        geometry = target.width to target.height
        edition = id
        segments = next
    }

    fun finish(target: StudySelectionTarget, id: String, text: String, locator: String): Pair<String, String> {
        val next = candidate(target, id, text, locator)
        val value = PageExcerptLocator.encode(next, id.endsWith(".pdf"))
        return PageExcerptLocator.excerpt(next) to value
    }
}
