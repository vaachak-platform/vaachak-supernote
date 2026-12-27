/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import org.vaachak.study.core.PageExcerptLocator
import org.vaachak.study.core.ReaderSourceAnchor

/** Validated destinations and labels; never infer missing text. */
internal object StudySourceNavigation {
    data class Choice(val label: String, val locator: String) {
        override fun toString() = "StudySourceChoice"
    }
    data class Destination(val label: String, val locator: String?, val choices: List<Choice>) {
        override fun toString() = "StudySourceDestination(choices=${choices.size})"
    }
    fun destination(source: ReaderSourceAnchor): Destination {
        val pdf = source is ReaderSourceAnchor.Pdf
        val locator = when (source) {
            is ReaderSourceAnchor.Pdf -> source.glyphRange ?: if (source.exact) "pdf-page:${source.page}" else null
            is ReaderSourceAnchor.Epub -> source.locator.takeUnless { it == "document" }
        }
        if (locator?.startsWith(PageExcerptLocator.PREFIX) == true) {
            val segments = PageExcerptLocator.decode(locator, pdf)
            return Destination("Open ${segments.size} selected excerpts", null, segments.map {
                Choice("Capture page ${it.page.toLong() + 1}: ${it.text.replace('\n', ' ').take(80)}", it.locator)
            } + if (pdf) listOf(Choice("Open all captured PDF pages", locator)) else emptyList())
        }
        val label = when {
            locator == null -> "Return to source publication"
            pdf && locator.startsWith("pdf-glyph-v1:") -> "Return to selected text"
            pdf -> "Return to source page"
            locator.startsWith("range:") -> "Return to selection start"
            else -> "Return to saved source position"
        }
        return Destination(label, locator, emptyList())
    }
}
