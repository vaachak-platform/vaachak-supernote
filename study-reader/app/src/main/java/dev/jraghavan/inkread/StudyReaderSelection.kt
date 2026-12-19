/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import org.vaachak.study.core.ReaderEdition
import org.vaachak.study.core.PdfGlyphLocator
import org.vaachak.study.core.PageExcerptLocator
import org.vaachak.study.core.ReaderSourceAnchor

/** Captured page and viewport identity. Never reuse a queued selection on another view. */
internal data class StudySelectionTarget(
    val handle: Long, val generation: Long, val page: Int, val width: Int, val height: Int,
    val zoom: Float, val panX: Float, val panY: Float, val tool: String, val epoch: Long,
) {
    fun matches(current: StudySelectionTarget): Boolean = handle != 0L && page >= 0 &&
        width > 0 && height > 0 && zoom.isFinite() && zoom > 0f && panX.isFinite() &&
        panY.isFinite() && this == current
}

/** Transient reader-to-shell draft. No deliberate disk persistence, clipboard or automatic save. */
internal data class StudyExcerpt(val text: String, val source: ReaderSourceAnchor) {
    companion object {
        const val MAX_TEXT = 4096
        const val TEXT = "study_excerpt_text"
        const val EDITION = "study_excerpt_edition"
        const val LOCATION = "study_excerpt_location"

        fun validText(text: String): Boolean = runCatching {
            org.vaachak.study.core.vault.LearningRules.text(text, MAX_TEXT)
        }.isSuccess

        fun create(text: String, id: String, location: String): StudyExcerpt {
            val value = text.trim()
            require(validText(value))
            val edition = ReaderEdition("local", id, id.substringBeforeLast('.'))
            val source = if (id.endsWith(".pdf")) {
                if (location.startsWith(PageExcerptLocator.PREFIX)) {
                    val segments = PageExcerptLocator.decode(location, true)
                    require(PageExcerptLocator.excerpt(segments) == value)
                    ReaderSourceAnchor.Pdf(edition, segments.first().page, true, location)
                } else if (location.startsWith("pdf-glyph-v1:")) {
                    require(location.split(':', limit = 5).last() == value)
                    ReaderSourceAnchor.Pdf(edition, PdfGlyphLocator.page(location), true, location)
                } else {
                    require(location.startsWith("pdf-page:"))
                    ReaderSourceAnchor.Pdf(edition, location.removePrefix("pdf-page:").toInt(), true)
                }
            } else {
                if (location.startsWith(PageExcerptLocator.PREFIX)) {
                    require(PageExcerptLocator.excerpt(PageExcerptLocator.decode(location, false)) == value)
                } else require(location.startsWith("pin:") || location.startsWith("range:"))
                ReaderSourceAnchor.Epub(edition, location)
            }
            return StudyExcerpt(value, source)
        }
    }
}

/** Stable, bounded library window after search, sorting, and dataset changes. */
internal object StudyLibraryWindow {
    const val SIZE = 12
    fun offset(requested: Int, count: Int): Int {
        require(count >= 0)
        if (count == 0) return 0
        return (requested.coerceAtLeast(0) / SIZE * SIZE).coerceAtMost((count - 1) / SIZE * SIZE)
    }
}
