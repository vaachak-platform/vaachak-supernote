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
    data class Pdf(override val edition: ReaderEdition, val page: Int, val exact: Boolean = false) : ReaderSourceAnchor {
        init { require(page >= 0 && edition.documentId.endsWith(".pdf")) }
    }
    data class Epub(override val edition: ReaderEdition, val locator: String) : ReaderSourceAnchor {
        init { require(edition.documentId.endsWith(".epub"))
            require(locator == "document" || ((locator.startsWith("pin:") && locator.length in 5..8192) ||
                (locator.startsWith("range:") && locator.length in 7..8192))) }
    }
}
