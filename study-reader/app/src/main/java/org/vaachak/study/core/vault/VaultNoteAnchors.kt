/* SPDX-License-Identifier: AGPL-3.0-only */
package org.vaachak.study.core.vault
import org.vaachak.study.core.ReaderEdition
import org.vaachak.study.core.PdfGlyphLocator
import org.vaachak.study.core.PageExcerptLocator
import org.vaachak.study.core.ReaderSourceAnchor

/** D03 wire format is isolated from the Android vault format. No legacy import. */
internal object VaultNoteAnchors {
    fun encode(value: ReaderSourceAnchor): String = when (value) {
        is ReaderSourceAnchor.Pdf -> value.glyphRange ?: if (value.exact) "pdf-page:${value.page}" else "pdf:${value.page}"
        is ReaderSourceAnchor.Epub -> value.locator
    }
    fun decode(edition: ReaderEdition, value: String): ReaderSourceAnchor =
        if (edition.documentId.endsWith(".pdf")) {
            if (value.startsWith(PageExcerptLocator.PREFIX)) {
                ReaderSourceAnchor.Pdf(edition, PageExcerptLocator.decode(value, true).first().page, true, value)
            } else if (value.startsWith("pdf-glyph-v1:")) {
                ReaderSourceAnchor.Pdf(edition, PdfGlyphLocator.page(value), true, value)
            } else {
                val exact = value.startsWith("pdf-page:")
                require(exact || value.startsWith("pdf:"))
                ReaderSourceAnchor.Pdf(edition, value.substringAfter(':').toInt(), exact)
            }
        } else ReaderSourceAnchor.Epub(edition, value)
}
