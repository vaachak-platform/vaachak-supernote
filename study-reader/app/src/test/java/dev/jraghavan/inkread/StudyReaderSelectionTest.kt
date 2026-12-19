/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import org.junit.Assert.*
import org.junit.Test
import org.vaachak.study.core.ReaderSourceAnchor

class StudyReaderSelectionTest {
    private val target = StudySelectionTarget(2, 3, 4, 600, 800, 1f, 0f, 0f, "DEFINE", 5)
    @Test fun currentTargetAccepted() { assertTrue(target.matches(target.copy())) }
    @Test fun stalePageOrHandleRejected() {
        assertFalse(target.matches(target.copy(page = 6)))
        assertFalse(target.matches(target.copy(handle = 7)))
        assertFalse(target.matches(target.copy(generation = 8)))
    }
    @Test fun changedGeometryOrToolRejected() {
        assertFalse(target.matches(target.copy(width = 601)))
        assertFalse(target.matches(target.copy(zoom = 1.5f)))
        assertFalse(target.matches(target.copy(panX = 1f)))
        assertFalse(target.matches(target.copy(tool = "PEN")))
        assertFalse(target.matches(target.copy(epoch = 6)))
    }
    @Test fun invalidTargetsRejected() {
        listOf(target.copy(handle = 0), target.copy(page = -1), target.copy(height = 0),
            target.copy(zoom = Float.NaN), target.copy(panY = Float.POSITIVE_INFINITY)).forEach { assertFalse(it.matches(it)) }
    }
    @Test fun excerptPreservesImmutablePdfEdition() {
        val id = "a".repeat(64) + ".pdf"
        val value = StudyExcerpt.create(" quoted text ", id, "pdf-page:3")
        assertEquals("quoted text", value.text)
        assertEquals(id, value.source.edition.documentId)
        assertEquals(3, (value.source as ReaderSourceAnchor.Pdf).page)
    }
    @Test fun excerptPreservesNativeEpubLocator() {
        val id = "b".repeat(64) + ".epub"
        val pin = "pin:" + """{"chapter_index":0,"chapter_id":"chapter","chapter_start":0,"chapter_end":2147483647,"node_position":0,"text_offset":3,"xpath":[1]}"""
        val value = StudyExcerpt.create("Excerpt", id, pin)
        assertEquals(pin, (value.source as ReaderSourceAnchor.Epub).locator)
    }
    @Test fun invalidExcerptRejected() {
        val id = "c".repeat(64) + ".pdf"
        listOf(Triple("", id, "pdf-page:1"), Triple("x".repeat(4097), id, "pdf-page:1"), Triple("é".repeat(2049), id, "pdf-page:1"),
            Triple("Text", "other.pdf", "pdf-page:1"), Triple("Text", id, "pdf-page:-1"),
            Triple("Text", id, "pin:123"), Triple("Text", "d".repeat(64)+".epub", "document")).forEach { (text, edition, location) ->
            assertTrue(runCatching { StudyExcerpt.create(text, edition, location) }.isFailure)
        }
    }
    @Test fun rangeSourcePersistsInLearningStore() {
        val id = "d".repeat(64) + ".epub"
        val start = """{"chapter_index":0,"chapter_id":"chapter","chapter_start":0,"chapter_end":2147483647,"node_position":0,"text_offset":3,"xpath":[1]}"""
        val end = start.replace("\"text_offset\":3", "\"text_offset\":8")
        val locator = "range:{\"start\":$start,\"end\":$end}"
        val value = StudyExcerpt.create("Excerpt", id, locator)
        val dir = java.nio.file.Files.createTempDirectory("study-selection").toFile()
        try {
            val store = org.vaachak.study.core.vault.LocalLearningStore(java.io.File(dir, "learning.bin"))
            store.learning { deck("Selection deck") }
            val deck = store.read().decks.single().id
            store.learning { card(deck, org.vaachak.study.core.vault.CardDraft("Question", value.text, value.source), 100L) }
            val saved = store.read().cards.single().content as org.vaachak.study.core.vault.LearningCard
            assertEquals(value.source, saved.draft.source)
            assertEquals(value.text, saved.draft.back)
        } finally { dir.deleteRecursively() }
    }
    @Test fun pdfGlyphRangePersistsAndRejectsWrongText() {
        val id = "e".repeat(64) + ".pdf"
        val locator = "pdf-glyph-v1:3:1:4:Text: with colon"
        val value = StudyExcerpt.create("Text: with colon", id, locator)
        assertEquals(locator, (value.source as ReaderSourceAnchor.Pdf).glyphRange)
        val encoded = org.vaachak.study.core.vault.VaultNoteAnchors.encode(value.source)
        assertEquals(value.source, org.vaachak.study.core.vault.VaultNoteAnchors.decode(value.source.edition, encoded))
        val dir = java.nio.file.Files.createTempDirectory("study-pdf-range").toFile()
        try {
            val store = org.vaachak.study.core.vault.LocalLearningStore(java.io.File(dir, "learning.bin"))
            store.learning { deck("PDF selection") }
            val deck = store.read().decks.single().id
            store.learning { card(deck, org.vaachak.study.core.vault.CardDraft("Question", value.text, value.source), 100L) }
            val saved = store.read().cards.single().content as org.vaachak.study.core.vault.LearningCard
            assertEquals(value.source, saved.draft.source)
        } finally { dir.deleteRecursively() }
        assertTrue(runCatching { StudyExcerpt.create("Different text", id, locator) }.isFailure)
        assertTrue(runCatching { StudyExcerpt.create("Text: with colon", id, locator.replace(":1:4:", ":4:1:")) }.isFailure)
        assertTrue(runCatching { StudyExcerpt.create("Text: with colon", id, locator.replace(":1:4:", ":1:65536:")) }.isFailure)
    }
    @Test fun libraryWindowClampsAfterFiltering() {
        assertEquals(0, StudyLibraryWindow.offset(24, 0))
        assertEquals(0, StudyLibraryWindow.offset(24, 12))
        assertEquals(12, StudyLibraryWindow.offset(24, 13))
        assertEquals(12, StudyLibraryWindow.offset(17, 80))
        assertEquals(0, StudyLibraryWindow.offset(-1, 80))
    }
}
