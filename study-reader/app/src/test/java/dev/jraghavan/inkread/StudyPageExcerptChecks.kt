/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import org.vaachak.study.core.PageExcerptLocator
import org.vaachak.study.core.ReaderSourceAnchor
import org.vaachak.study.core.vault.*

/** Shared executable fixtures: plain JVM smoke and Gradle use the same assertions. */
internal object StudyPageExcerptChecks {
    private val id = "a".repeat(64) + ".pdf"
    private val target = StudySelectionTarget(1, 3, 0, 600, 800, 1f, 0f, 0f, "DEFINE", 5)
    private fun pdf(page: Int, text: String) = "pdf-glyph-v1:$page:0:3:$text"
    private fun segments() = listOf(PageExcerptLocator.Segment(0, pdf(0, "Alpha: β"), "Alpha: β"),
        PageExcerptLocator.Segment(1, pdf(1, "Second"), "Second"))
    private fun refused(block: () -> Unit) { check(runCatching(block).isFailure) }

    fun roundTrip() {
        val rows = segments()
        val value = PageExcerptLocator.encode(rows, true)
        check(PageExcerptLocator.decode(value, true) == rows)
        val excerpt = StudyExcerpt.create("Alpha: β\nSecond", id, value)
        check((excerpt.source as ReaderSourceAnchor.Pdf).page == 0)
        check(VaultNoteAnchors.decode(excerpt.source.edition, VaultNoteAnchors.encode(excerpt.source)) == excerpt.source)
        refused { StudyExcerpt.create("wrong", id, value) }
    }
    fun malformed() {
        val rows = segments()
        val value = PageExcerptLocator.encode(rows, true)
        refused { PageExcerptLocator.decode(value + "=", true) }
        refused { PageExcerptLocator.decode(value.dropLast(4), true) }
        refused { PageExcerptLocator.decode(value, false) }
        refused { PageExcerptLocator.encode(rows.reversed(), true) }
        refused { PageExcerptLocator.encode(listOf(rows[0], rows[1].copy(page = 2)), true) }
        refused { PageExcerptLocator.encode(listOf(rows[0], rows[1].copy(text = "Different")), true) }
        refused { PageExcerptLocator.encode(listOf(rows[0], rows[1].copy(locator = "pdf-page:1")), true) }
        refused { PageExcerptLocator.encode(listOf(rows[0], rows[1].copy(text = "x".repeat(4097))), true) }
    }
    fun draftLifecycle() {
        val draft = StudyPageExcerptDraft()
        draft.add(target, id, "Alpha", pdf(0, "Alpha"))
        refused { draft.add(target.copy(page = 2), id, "Skip", pdf(2, "Skip")) }
        refused { draft.add(target.copy(page = 1, generation = 4), id, "Other", pdf(1, "Other")) }
        refused { draft.add(target.copy(page = 1, width = 601), id, "Other", pdf(1, "Other")) }
        refused { draft.add(target.copy(page = 1), "b".repeat(64)+".pdf", "Other", pdf(1, "Other")) }
        refused { draft.add(target.copy(page = 1), id, "Other", pdf(0, "Other")) }
        check(draft.size == 1)
        val (text, locator) = draft.finish(target.copy(page = 1), id, "Beta", pdf(1, "Beta"))
        check(text == "Alpha\nBeta" && PageExcerptLocator.decode(locator, true).size == 2)
        check(draft.size == 1)
        draft.clear(); check(draft.size == 0)
    }
    fun epubRoundTrip() {
        val edition = "b".repeat(64) + ".epub"
        val start = """{"chapter_index":0,"chapter_id":"chapter","chapter_start":0,"chapter_end":2147483647,"node_position":0,"text_offset":3,"xpath":[1]}"""
        fun range(a: Int, b: Int) = "range:{\"start\":${start.replace("\"text_offset\":3", "\"text_offset\":$a")},\"end\":${start.replace("\"text_offset\":3", "\"text_offset\":$b")}}"
        val rows = listOf(PageExcerptLocator.Segment(0, range(3, 8), "First"), PageExcerptLocator.Segment(1, range(9, 14), "Other"))
        val value = PageExcerptLocator.encode(rows, false)
        check(PageExcerptLocator.decode(value, false) == rows)
        val excerpt = StudyExcerpt.create("First\nOther", edition, value)
        check(VaultNoteAnchors.decode(excerpt.source.edition, VaultNoteAnchors.encode(excerpt.source)) == excerpt.source)
        refused { PageExcerptLocator.encode(listOf(rows[0], rows[1].copy(locator = rows[0].locator)), false) }
    }
    fun persistence() {
        val dir = java.nio.file.Files.createTempDirectory("study-pages").toFile()
        try {
            val rows = segments()
            val excerpt = StudyExcerpt.create(PageExcerptLocator.excerpt(rows), id, PageExcerptLocator.encode(rows, true))
            val file = java.io.File(dir, "learning.bin")
            val store = LocalLearningStore(file)
            store.learning { deck("Selected pages") }
            val deck = store.read().decks.single().id
            store.learning { card(deck, CardDraft("Question", excerpt.text, excerpt.source), 100L) }
            val saved = LocalLearningStore(file).read().cards.single().content as LearningCard
            check(saved.draft.source == excerpt.source && saved.draft.back == excerpt.text)
        } finally { dir.deleteRecursively() }
    }
    fun renderBuffer() {
        val buffer = java.nio.ByteBuffer.allocateDirect(64)
        StudyRenderBuffer.requireWritable(buffer)
        refused { StudyRenderBuffer.requireWritable(buffer.asReadOnlyBuffer()) }
        refused { StudyRenderBuffer.requireWritable(java.nio.ByteBuffer.allocate(64)) }
        refused { StudyRenderBuffer.requireWritable(java.nio.ByteBuffer.allocateDirect(0)) }
        buffer.position(1)
        refused { StudyRenderBuffer.requireWritable(buffer) }
        buffer.clear(); buffer.limit(63)
        refused { StudyRenderBuffer.requireWritable(buffer) }
    }
    @JvmStatic fun main(args: Array<String>) {
        listOf(::roundTrip, ::malformed, ::draftLifecycle, ::epubRoundTrip, ::persistence, ::renderBuffer).forEach {
            it(); println("PASS: ${it.name}")
        }
    }
}
