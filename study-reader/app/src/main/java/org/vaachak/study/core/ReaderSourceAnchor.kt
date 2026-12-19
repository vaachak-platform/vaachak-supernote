/* SPDX-License-Identifier: AGPL-3.0-only */
package org.vaachak.study.core

/** Single local library. An edition is identified by the immutable SHA-256 filename. */
data class ReaderEdition(val profileId: String, val documentId: String, val sha256: String) {
    init {
        require(profileId == "local")
        require(sha256.matches(Regex("[0-9a-f]{64}")))
        require(documentId == "$sha256.pdf" || documentId == "$sha256.epub")
    }
}
sealed interface ReaderSourceAnchor {
    val edition: ReaderEdition
    data class Pdf(override val edition: ReaderEdition, val page: Int, val exact: Boolean = false,
                   val glyphRange: String? = null) : ReaderSourceAnchor {
        init {
            require(page >= 0 && edition.documentId.endsWith(".pdf"))
            require(glyphRange == null || (exact && if (glyphRange.startsWith(PageExcerptLocator.PREFIX))
                PageExcerptLocator.decode(glyphRange, true).first().page == page else PdfGlyphLocator.page(glyphRange) == page))
        }
    }
    data class Epub(override val edition: ReaderEdition, val locator: String) : ReaderSourceAnchor {
        init { require(edition.documentId.endsWith(".epub"))
            if (locator.startsWith(PageExcerptLocator.PREFIX)) PageExcerptLocator.decode(locator, false)
            else require(locator == "document" || ((locator.startsWith("pin:") && locator.length in 5..8192) ||
                (locator.startsWith("range:") && locator.length in 7..8192))) }
    }
}

/** Versioned fixed-PDF locator; the trailing exact excerpt can itself contain colons. */
object PdfGlyphLocator {
    fun page(locator: String): Int {
        require(locator.toByteArray(Charsets.UTF_8).size <= 8192)
        val parts = locator.split(':', limit = 5)
        require(parts.size == 5 && parts[0] == "pdf-glyph-v1")
        val page = parts[1].toInt(); val first = parts[2].toInt(); val last = parts[3].toInt()
        require(page >= 0 && first in 0..65535 && last in first..65535)
        require(parts[4].isNotBlank() && parts[4].toByteArray(Charsets.UTF_8).size <= 4096 && '\u0000' !in parts[4])
        return page
    }
}
