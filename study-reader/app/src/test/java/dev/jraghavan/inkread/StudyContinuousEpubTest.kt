/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import org.junit.Test
import org.vaachak.study.core.PageExcerptLocator

class StudyContinuousEpubTest {
    private val edition = "a".repeat(64) + ".epub"
    private val initial = StudySelectionTarget(1, 4, 0, 600, 800, 1f, 0f, 0f, "DEFINE", 5)
    private val start = StudyContinuousPdfDraft.Step.START
    private val middle = StudyContinuousPdfDraft.Step.INTERVENING
    private val finish = StudyContinuousPdfDraft.Step.FINISH
    private fun pin(offset: Int) = """{"chapter_index":0,"chapter_id":"ch","chapter_start":0,"chapter_end":2147483647,"node_position":0,"text_offset":$offset,"xpath":[0]}"""
    private fun range(a: Int, b: Int) = """range:{"start":${pin(a)},"end":${pin(b)}}"""
    private fun full(page: Int) = range(page * 10, page * 10 + 9)
    private fun refuse(block: () -> Unit) { check(runCatching(block).isFailure) }
    private fun accept(d: StudyContinuousEpubDraft, step: StudyContinuousPdfDraft.Step, page: Int,
                       locator: String = full(page), text: String = "0123456789",
                       target: StudySelectionTarget = initial.copy(page = page), layout: String = "layout",
                       id: String = edition) = d.accept(step, target, id, locator, text,
        full(page), "0123456789", layout)

    @Test fun adjacentVisiblePages() {
        val d = StudyContinuousEpubDraft()
        check(accept(d, start, 0, range(5,9), "56789") == null)
        check(accept(d, middle, 1) == null)
        val result = requireNotNull(accept(d, finish, 2, range(20,23), "0123"))
        check(result.first == "56789\n0123456789\n0123")
        check(PageExcerptLocator.decode(result.second, false).map { it.page } == listOf(0,1,2))
        check(d.size == 2)
    }
    @Test fun rejectedEdgesAndGapsAreTransactional() {
        val d = StudyContinuousEpubDraft()
        refuse { accept(d, start, 0, range(2,8), "2345678") }
        check(d.size == 0)
        accept(d, start, 0)
        refuse { accept(d, finish, 2) }
        refuse { accept(d, finish, 1, range(11,14), "1234") }
        refuse { accept(d, start, 1) }
        check(d.size == 1)
        check(accept(d, finish, 1) != null)
    }
    @Test fun refusesForeignView() {
        val d = StudyContinuousEpubDraft()
        refuse { accept(d, start, 0, target = initial.copy(zoom = 1.5f)) }
        refuse { accept(d, start, 0, id = edition.replace("epub","pdf")) }
        accept(d, start, 0)
        refuse { accept(d, finish, 1, layout = "changed") }
        refuse { accept(d, finish, 1, target = initial.copy(page = 1, width = 800)) }
        refuse { accept(d, finish, 1, target = initial.copy(page = 1, generation = 5)) }
        refuse { accept(d, finish, 1, id = "b".repeat(64) + ".epub") }
        check(d.size == 1)
        check(accept(d, finish, 1) != null)
    }
    @Test fun boundedAndClear() {
        val d = StudyContinuousEpubDraft()
        accept(d, start, 0)
        for (i in 1..6) accept(d, middle, i)
        refuse { accept(d, middle, 7) }
        check(PageExcerptLocator.decode(requireNotNull(accept(d, finish, 7)).second, false).size == 8)
        d.clear()
        check(d.size == 0)
        refuse { accept(d, finish, 0) }
        check(accept(d, start, 0, layout = "new") == null)
    }
}
