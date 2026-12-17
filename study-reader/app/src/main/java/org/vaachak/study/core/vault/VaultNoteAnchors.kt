/* SPDX-License-Identifier: AGPL-3.0-only */
package org.vaachak.study.core.vault
import org.vaachak.study.core.ReaderEdition
import org.vaachak.study.core.ReaderSourceAnchor

/** D03 wire format is isolated from the Android vault format. No legacy import. */
internal object VaultNoteAnchors {
    fun encode(value: ReaderSourceAnchor): String = when (value) {
        is ReaderSourceAnchor.Pdf -> "pdf:${value.page}"
        is ReaderSourceAnchor.Epub -> "document"
    }
    fun decode(edition: ReaderEdition, value: String): ReaderSourceAnchor =
        if (edition.documentId.endsWith(".pdf")) {
            require(value.startsWith("pdf:"))
            ReaderSourceAnchor.Pdf(edition, value.removePrefix("pdf:").toInt())
        } else ReaderSourceAnchor.Epub(edition, value)
}
