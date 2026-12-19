/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import org.vaachak.study.core.PageExcerptLocator

internal object StudyContinuousPdfChecks {
    private val id = "a".repeat(64) + ".pdf"
    private val target = StudySelectionTarget(1, 3, 0, 600, 800, 1f, 0f, 0f, "DEFINE", 5)
    private fun locator(page: Int, first: Int, last: Int, text: String) = "pdf-glyph-v1:$page:$first:$last:$text"
    private fun full(page: Int) = locator(page, 0, 9, "0123456789")
    private fun refuse(block: () -> Unit) { check(runCatching(block).isFailure) }
    private val start = StudyContinuousPdfDraft.Step.START
    private val middle = StudyContinuousPdfDraft.Step.INTERVENING
    private val finish = StudyContinuousPdfDraft.Step.FINISH

    fun exactEdges() {
        val d = StudyContinuousPdfDraft()
        d.accept(start, target, id, locator(0, 5, 9, "56789"), full(0))
        d.accept(middle, target.copy(page = 1), id, locator(1, 2, 3, "23"), full(1))
        val result = requireNotNull(d.accept(finish, target.copy(page = 2), id, locator(2, 0, 3, "0123"), full(2)))
        check(result.first == "56789\n0123456789\n0123")
        check(PageExcerptLocator.decode(result.second, true).map { it.locator } ==
            listOf(locator(0, 5, 9, "56789"), full(1), locator(2, 0, 3, "0123")))
        check(d.size == 2)
    }
    fun rejectGapsAndWrongEdges() {
        val d = StudyContinuousPdfDraft()
        refuse { d.accept(start, target, id, locator(0, 4, 8, "45678"), full(0)) }
        refuse { d.accept(start, target, id, locator(0, 5, 9, "wrong"), full(0)) }
        check(d.size == 0)
        d.accept(start, target, id, full(0), full(0))
        refuse { d.accept(finish, target.copy(page = 1), id, locator(1, 1, 4, "1234"), full(1)) }
        refuse { d.accept(finish, target.copy(page = 1), id, locator(1, 0, 4, "wrong"), full(1)) }
        refuse { d.accept(middle, target.copy(page = 2), id, full(2), full(2)) }
        refuse { d.accept(start, target, id, full(0), full(0)) }
        check(d.size == 1)
        check(d.accept(finish, target.copy(page = 1), id, full(1), full(1)) != null)
    }
    fun rejectForeignViewport() {
        val d = StudyContinuousPdfDraft()
        for (t in listOf(target.copy(zoom = 1.01f), target.copy(panX = 1f), target.copy(panY = -1f))) {
            refuse { d.accept(start, t, id, full(0), full(0)) }
        }
        refuse { d.accept(start, target, id, full(1), full(0)) }
        refuse { d.accept(start, target, id, full(0), "") }
        refuse { d.accept(start, target, id.replace("pdf", "epub"), full(0), full(0)) }
        d.accept(start, target, id, full(0), full(0))
        refuse { d.accept(finish, target.copy(page = 1, generation = 4), id, full(1), full(1)) }
        refuse { d.accept(finish, target.copy(page = 1, width = 700), id, full(1), full(1)) }
        refuse { d.accept(finish, target.copy(page = 1), "b".repeat(64) + ".pdf", full(1), full(1)) }
        check(d.size == 1)
        d.clear(); check(d.size == 0)
    }
    fun boundedAndTransactional() {
        val d = StudyContinuousPdfDraft()
        d.accept(start, target, id, full(0), full(0))
        for (p in 1..6) d.accept(middle, target.copy(page = p), id, full(p), full(p))
        refuse { d.accept(middle, target.copy(page = 7), id, full(7), full(7)) }
        check(d.size == 7)
        val result = requireNotNull(d.accept(finish, target.copy(page = 7), id, full(7), full(7)))
        check(PageExcerptLocator.decode(result.second, true).size == 8)
        d.clear()
        val big = locator(0, 0, 2048, "a".repeat(2049))
        d.accept(start, target, id, big, big)
        val big2 = locator(1, 0, 2048, "b".repeat(2049))
        refuse { d.accept(finish, target.copy(page = 1), id, big2, big2) }
        check(d.size == 1)
    }
    @JvmStatic fun main(args: Array<String>) {
        listOf(::exactEdges, ::rejectGapsAndWrongEdges, ::rejectForeignViewport, ::boundedAndTransactional).forEach {
            it(); println("PASS: ${it.name}")
        }
    }
}
