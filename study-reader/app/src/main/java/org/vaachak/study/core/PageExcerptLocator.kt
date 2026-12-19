/* SPDX-License-Identifier: AGPL-3.0-only */
package org.vaachak.study.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.Base64

/** A deliberately selected series of adjacent pages. Never infer intervening text or ink. */
object PageExcerptLocator {
    const val PREFIX = "pages-v1:"
    const val MAX_PAGES = 8
    private const val MAX_LOCATOR = 8192
    private const val MAX_TEXT = 4096
    data class Segment(val page: Int, val locator: String, val text: String) {
        override fun toString(): String = "PageExcerptSegment(page=$page)"
    }

    fun excerpt(segments: List<Segment>): String = segments.joinToString("\n") { it.text }

    private fun validate(segments: List<Segment>, pdf: Boolean) {
        require(segments.size in 2..MAX_PAGES)
        require(segments.all { it.page >= 0 && it.text.isNotBlank() && it.text == it.text.trim() &&
            '\u0000' !in it.text && Charsets.UTF_8.newEncoder().canEncode(it.text) })
        require(segments.zipWithNext().all { (a, b) -> b.page.toLong() == a.page.toLong() + 1 })
        require(excerpt(segments).toByteArray(Charsets.UTF_8).size <= MAX_TEXT)
        require(segments.map { it.locator }.distinct().size == segments.size)
        for (segment in segments) {
            require(segment.locator.toByteArray(Charsets.UTF_8).size <= MAX_LOCATOR)
            require(Charsets.UTF_8.newEncoder().canEncode(segment.locator) && '\u0000' !in segment.locator)
            if (pdf) {
                require(segment.locator.startsWith("pdf-glyph-v1:"))
                require(PdfGlyphLocator.page(segment.locator) == segment.page)
                require(segment.locator.split(':', limit = 5).last() == segment.text)
            } else require(segment.locator.startsWith("range:") && segment.locator.length > 6)
        }
    }

    fun encode(segments: List<Segment>, pdf: Boolean): String {
        validate(segments, pdf)
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeByte(segments.size)
            for (segment in segments) {
                out.writeInt(segment.page)
                out.writeUTF(segment.locator)
                // PDF locators already include the exact text. Do not duplicate it.
                if (!pdf) out.writeUTF(segment.text)
            }
        }
        return (PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray())).also {
            require(it.length <= MAX_LOCATOR)
        }
    }

    fun decode(value: String, pdf: Boolean): List<Segment> {
        require(value.startsWith(PREFIX) && value.length <= MAX_LOCATOR)
        val bytes = Base64.getUrlDecoder().decode(value.removePrefix(PREFIX))
        val segments = DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            val count = input.readUnsignedByte()
            require(count in 2..MAX_PAGES)
            List(count) {
                val page = input.readInt()
                val locator = input.readUTF()
                Segment(page, locator, if (pdf) locator.split(':', limit = 5).last() else input.readUTF())
            }.also { require(input.read() == -1) }
        }
        require(encode(segments, pdf) == value) // Reject noncanonical or trailing data.
        return segments
    }
}
