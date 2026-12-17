package org.vaachak.study.core.vault

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ExamEngineTest {
    private val start = ExamMoment(100_000, 200_000, 1)
    private val rules = ExamRules(3, 1, 1)

    @Test fun deadlineEqualityAndWallJump() {
        val timing = ExamTiming(start)
        assertEquals(1L, timing.remaining(rules, ExamMoment(159_999, 259_999, 1)))
        assertEquals(ExamEnd.ACTIVE, timing.end(rules, ExamMoment(159_999, 259_999, 1)))
        assertEquals(ExamEnd.EXPIRED, timing.end(rules, ExamMoment(159_999, 260_000, 1)))
        assertEquals(ExamEnd.EXPIRED, timing.end(rules, ExamMoment(160_000, 200_001, 1)))
    }

    @Test fun rebootRollbackAndUnknownBootFailClosed() {
        val timing = ExamTiming(start, ExamMoment(101_000, 201_000, 1))
        listOf(ExamMoment(102_000, 10, 2), ExamMoment(102_000, 202_000, -1),
            ExamMoment(100_999, 202_000, 1), ExamMoment(102_000, 200_999, 1)).forEach {
            assertEquals(ExamEnd.CLOCK_UNAVAILABLE, timing.end(rules, it))
        }
        assertEquals(ExamEnd.ACTIVE, timing.end(rules, ExamMoment(101_000, 201_000, 1)))
    }

    @Test fun rulesValidateBoundariesAndPenalties() {
        assertEquals(180 * 60_000L, ExamRules(100, 180, 4).duration)
        assertThrows(IllegalArgumentException::class.java) { ExamRules(0, 1, 0) }
        assertThrows(IllegalArgumentException::class.java) { ExamRules(101, 1, 0) }
        assertThrows(IllegalArgumentException::class.java) { ExamRules(1, 181, 0) }
        assertThrows(IllegalArgumentException::class.java) { ExamRules(1, 0, 0) }
        assertThrows(IllegalArgumentException::class.java) { ExamRules(1, 1, 3) }
    }

    @Test fun exactSetAndNegativeQuarterPoints() {
        val id = UUID.randomUUID()
        val question = questions().first()
        val items = listOf(ExamItem(id, 0, question, setOf(0, 2)), ExamItem(id, 1, question, setOf(0)),
            ExamItem(id, 2, question))
        val score = ExamScore.calculate(items, rules)
        assertEquals(1, score.correct)
        assertEquals(1, score.incorrect)
        assertEquals(1, score.unanswered)
        assertEquals(3, score.quarters)
        val wrong = items.map { ExamItem(id, it.position, question, setOf(1)) }
        assertEquals(-12, ExamScore.calculate(wrong, ExamRules(3, 1, 4)).quarters)
    }

    @Test fun oneActiveExamAndUnknownClockRejected() {
        val ledger = ExamLedger(questions())
        assertThrows(IllegalArgumentException::class.java) { ledger.start(null, rules, ExamMoment(0, 0, -1)) }
        assertThrows(IllegalArgumentException::class.java) { ledger.start("Missing", rules, start) }
        assertTrue(ledger.snapshot.examHeaders().isEmpty())
        ledger.start(null, rules, start)
        assertThrows(IllegalArgumentException::class.java) { ledger.start(null, rules, start) }
    }

    @Test fun answerFlagNavigationAndStaleRevision() {
        val ledger = ExamLedger(questions())
        val first = active(ledger.start(null, rules, start))
        val selected = active(ledger.apply(first.id, first.revision, ExamAction.Select(setOf(0, 2)), start))
        assertThrows(VaultConflict::class.java) { ledger.apply(first.id, first.revision, ExamAction.Flag, start) }
        val flagged = active(ledger.apply(selected.id, selected.revision, ExamAction.Flag, start))
        val next = active(ledger.apply(flagged.id, flagged.revision, ExamAction.Navigate(1), start))
        assertEquals(1, next.position)
        assertTrue(next.questions[0].flagged)
        assertEquals(setOf(0, 2), next.questions[0].selected)
        assertThrows(IllegalArgumentException::class.java) {
            ledger.apply(next.id, next.revision, ExamAction.Select(setOf(9)), start)
        }
        val cleared = active(ledger.apply(next.id, next.revision, ExamAction.Select(emptySet()), start))
        assertTrue(cleared.questions[1].selected.isEmpty())
    }

    @Test fun expiryRejectsLateAnswerAndSubmissionIsIdempotent() {
        val ledger = ExamLedger(questions())
        val first = active(ledger.start(null, rules, start))
        val saved = active(ledger.apply(first.id, first.revision, ExamAction.Select(setOf(0)), start))
        val expired = ledger.apply(saved.id, saved.revision, ExamAction.Select(setOf(0, 2)),
            ExamMoment(160_000, 260_000, 1)) as ExamWorkspace.Ready
        val header = expired.snapshot.examHeaders().single()
        assertEquals(ExamEnd.EXPIRED, (header.content as ExamHeader).end)
        assertEquals(setOf(0), (expired.snapshot.examItems(first.id).first().content as ExamItem).selected)
        val duplicate = ledger.apply(saved.id, saved.revision, ExamAction.Submit, start) as ExamWorkspace.Ready
        assertEquals(header.revision, duplicate.snapshot.examHeaders().single().revision)
        assertEquals(first.id, duplicate.submitted)
    }

    @Test fun snapshotWireRoundTripPreservesFrozenQuestions() {
        val ledger = ExamLedger(questions())
        val view = active(ledger.start(null, rules, start))
        val saved = active(ledger.apply(view.id, view.revision, ExamAction.Select(setOf(0, 2)), start))
        val restored = ledger.snapshot.entries.map {
            val bytes = LearningWire.encode(it.content)
            val decoded = LearningWire.decode(bytes)
            assertTrue(bytes.contentEquals(LearningWire.encode(decoded)))
            assertThrows(IllegalArgumentException::class.java) { LearningWire.decode(bytes + byteArrayOf(0)) }
            LearningEntry(it.id, it.revision, decoded)
        }
        validateExams(LearningSnapshot(restored))
        val reopened = ExamLedger(restored)
        val resumed = active(reopened.workspace(ExamMoment(101_000, 201_000, 1)))
        assertEquals(saved.id, resumed.id)
        assertEquals(saved.questions[0].selected, resumed.questions[0].selected)
        assertEquals(view.elapsedDeadline, resumed.elapsedDeadline)
    }

    @Test fun completedHistoryCannotLeakWhileAnotherExamActive() {
        val ledger = ExamLedger(questions())
        val first = active(ledger.start(null, rules, start))
        ledger.apply(first.id, first.revision, ExamAction.Submit, start)
        val next = active(ledger.start(null, rules, start))
        assertThrows(IllegalArgumentException::class.java) {
            ledger.apply(first.id, first.revision, ExamAction.Refresh, start)
        }
        assertThrows(IllegalArgumentException::class.java) { ledger.removeCompleted(first.id, 2) }
        assertEquals(next.id, ledger.snapshot.activeExam()?.id)
    }

    @Test fun invalidCollectionAndDeletion() {
        val ledger = ExamLedger(questions())
        val view = active(ledger.start(null, rules, start))
        val incomplete = ledger.snapshot.entries.filterNot { (it.content as? ExamItem)?.position == 0 }
        assertThrows(IllegalArgumentException::class.java) { validateExams(LearningSnapshot(incomplete)) }
        ledger.apply(view.id, view.revision, ExamAction.Submit, start)
        val header = ledger.snapshot.examHeaders().single()
        assertFalse((header.content as ExamHeader).active())
        val result = ledger.removeCompleted(header.id, header.revision)
        assertTrue(result.snapshot.examHeaders().isEmpty())
        assertEquals(questions().size, result.snapshot.questions.size)
    }

    private fun active(result: ExamWorkspace) = (result as ExamWorkspace.Active).view
    private fun questions() = (1..3).map { index ->
        LearningEntry(UUID(0, index.toLong()), 1, QuestionDraft("Topic", QuestionType.MULTIPLE, "Prompt $index",
            QuestionChoices(listOf("A", "B", "C"), setOf(0, 2)), "Explanation $index"))
    }
}
