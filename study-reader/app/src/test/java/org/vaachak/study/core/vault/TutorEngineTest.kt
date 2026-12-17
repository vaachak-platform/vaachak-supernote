package org.vaachak.study.core.vault

import java.nio.ByteBuffer
import java.time.LocalDate
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TutorEngineTest {
    @Test fun normalizedSubjectsAndTopicNames() {
        val ledger = TutorLedger(emptyList())
        val subject = ledger.subject("Café")
        val base = ledger.snapshot.entries
        assertThrows(IllegalArgumentException::class.java) { TutorLedger(base).subject(" CAFE\u0301 ") }
        ledger.topic(topic(subject, "Density"))
        assertThrows(IllegalArgumentException::class.java) {
            TutorLedger(ledger.snapshot.entries).topic(topic(subject, " density "))
        }
    }

    @Test fun rejectsMissingCrossSubjectSelfAndCycles() {
        val ledger = TutorLedger(emptyList())
        val subject = ledger.subject("Physics")
        val other = ledger.subject("Chemistry")
        val a = ledger.topic(topic(subject, "A"))
        val b = ledger.topic(topic(subject, "B", listOf(a.id)))
        val c = ledger.topic(topic(other, "C"))
        val base = ledger.snapshot.entries
        val bad = listOf(a.id, b.id, c.id, UUID.randomUUID())
        bad.forEach { dependency ->
            assertThrows(IllegalArgumentException::class.java) {
                TutorLedger(base).topic(topic(subject, "A", listOf(dependency)), a)
            }
        }
        assertEquals(3, TutorGraph(base).topics.size)
    }

    @Test fun removalRequiresUnlinkAndCurrentRevision() {
        val ledger = TutorLedger(emptyList())
        val subject = ledger.subject("Physics")
        val a = ledger.topic(topic(subject, "A"))
        val b = ledger.topic(topic(subject, "B", listOf(a.id)))
        val base = ledger.snapshot.entries
        assertThrows(IllegalArgumentException::class.java) { TutorLedger(base).remove(a) }
        assertThrows(IllegalArgumentException::class.java) { TutorLedger(base).remove(subject) }
        ledger.remove(b)
        val edited = ledger.topic(topic(subject, "A edited"), a)
        assertThrows(VaultConflict::class.java) { ledger.remove(a) }
        ledger.remove(edited)
        ledger.remove(subject)
        assertTrue(ledger.snapshot.entries.isEmpty())
    }

    @Test fun preferencesAreBoundedAndRoundTrip() {
        val ledger = TutorLedger(emptyList())
        val subject = ledger.subject("Subject")
        val prefs = TutorPreferences(subject.id, "Review", "English",
            TutorStudySettings(TutorLevel.BEGINNER, TutorPace.GENTLE, TutorDepth.DETAILED, 30, TutorHints.GUIDED),
            LocalDate.of(2027, 1, 1))
        val ref = ledger.preferences(prefs)
        val restored = roundTrip(ledger.snapshot.entries).single { ref.matches(it) }.content as TutorPreferences
        assertEquals(prefs.goal, restored.goal)
        assertEquals(prefs.goalDate, restored.goalDate)
        assertEquals(30, restored.minutes)
        assertThrows(IllegalArgumentException::class.java) { TutorLedger(ledger.snapshot.entries).preferences(prefs) }
        assertThrows(IllegalArgumentException::class.java) {
            TutorPreferences(null, "Goal", "English",
                TutorStudySettings(
                    TutorLevel.UNSET, TutorPace.STANDARD, TutorDepth.STANDARD, 181, TutorHints.ON_REQUEST,
                ))
        }
    }

    @Test fun lessonRequiresExplicitReviewAndResumesFrozenContent() {
        val f = Fixture()
        val lesson = f.lesson(listOf(TutorBlock(TutorBlockKind.SELF_REVIEW, f.objective,
            "Explain", listOf("Hint one", "Hint two"), "Authored answer")))
        val view = f.ledger.startLesson(lesson, false)
        assertNull(view.example)
        assertTrue(view.hints.isEmpty())
        assertThrows(IllegalArgumentException::class.java) {
            f.ledger.lessonAction(view.ref, TutorLessonAction.Acknowledge)
        }
        val hinted = f.ledger.lessonAction(view.ref, TutorLessonAction.Hint)
        val resumed = TutorLedger(roundTrip(f.ledger.snapshot.entries))
        assertEquals(listOf("Hint one"), resumed.lessonView(hinted.ref).hints)
        assertThrows(VaultConflict::class.java) { resumed.lessonAction(view.ref, TutorLessonAction.Reveal) }
        val revealed = resumed.lessonAction(hinted.ref, TutorLessonAction.Reveal)
        assertEquals("Authored answer", revealed.example)
        assertTrue(revealed.assisted)
        assertThrows(IllegalArgumentException::class.java) {
            resumed.lessonAction(revealed.ref, TutorLessonAction.Finish)
        }
        val reviewed = resumed.lessonAction(revealed.ref, TutorLessonAction.Acknowledge)
        assertTrue(resumed.lessonAction(reviewed.ref, TutorLessonAction.Finish).completed)
    }

    @Test fun lessonQuestionFreezesKeyAndRecordsAssistance() {
        val f = Fixture()
        val lesson = f.lesson(listOf(TutorBlock(TutorBlockKind.QUESTION, f.objective, "Check",
            hints = listOf("Hint"), question = f.question.ref())))
        val active = f.ledger.startLesson(lesson, false)
        assertNull(active.correctness)
        assertNull(active.explanation)
        assertTrue(active.correctChoices.isEmpty())
        val hint = f.ledger.lessonAction(active.ref, TutorLessonAction.Hint)
        val answer = f.ledger.lessonAction(hint.ref, TutorLessonAction.Select(setOf(0, 1)))
        val s04 = LearningLedger(f.ledger.snapshot.entries)
        s04.question(draft("Changed", setOf(1)), f.question)
        val resumed = TutorLedger(roundTrip(s04.snapshot.entries))
        val checked = resumed.lessonAction(answer.ref, TutorLessonAction.Check)
        assertEquals(true, checked.correctness)
        assertEquals(setOf(0, 1), checked.correctChoices)
        assertTrue(checked.assisted)
        assertThrows(IllegalArgumentException::class.java) {
            resumed.lessonAction(checked.ref, TutorLessonAction.Select(setOf(1)))
        }
    }

    @Test fun prerequisitesUseCurrentAcknowledgementAndOverrideDoesNotCompleteParent() {
        val f = Fixture()
        val childObjective = UUID.randomUUID()
        val child = f.ledger.topic(TutorTopic(f.subject.id, "Child", 1,
            TutorTopicLinks(listOf(f.topic.id), listOf(TutorObjective(childObjective, "Apply")), emptyList())))
        val childLesson = f.ledger.lesson(TutorLesson(child, listOf(
            TutorBlock(TutorBlockKind.EXPLANATION, childObjective, "Child material"))))
        assertEquals(listOf(f.topic.id), f.ledger.blockers(child))
        assertThrows(IllegalArgumentException::class.java) { f.ledger.startLesson(childLesson, false) }
        val override = f.ledger.startLesson(childLesson, true)
        f.ledger.discardLesson(override.ref)
        assertEquals(listOf(f.topic.id), f.ledger.blockers(child))
        val parent = f.ledger.startLesson(f.lesson(listOf(
            TutorBlock(TutorBlockKind.EXPLANATION, f.objective, "Parent material"))), false)
        val ack = f.ledger.lessonAction(parent.ref, TutorLessonAction.Acknowledge)
        f.ledger.lessonAction(ack.ref, TutorLessonAction.Finish)
        assertTrue(f.ledger.blockers(child).isEmpty())
        f.ledger.topic(topic(f.subject, "Parent revised", objective = f.objective), f.topic)
        assertEquals(listOf(f.topic.id), f.ledger.blockers(child))
    }

    @Test fun diagnosticRedactsBeforeSubmissionAndFreezesRevisions() {
        val f = Fixture()
        val view = f.ledger.startDiagnostic(f.topic)
        assertNull(view.score)
        assertTrue(view.correctChoices.isEmpty())
        assertTrue(view.explanations.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { f.ledger.startDiagnostic(f.topic) }
        val answered = f.ledger.diagnosticAnswer(view.ref, setOf(0, 1), 0)
        val s04 = LearningLedger(f.ledger.snapshot.entries)
        s04.question(draft("Changed", setOf(1)), f.question)
        val resumed = TutorLedger(roundTrip(s04.snapshot.entries))
        assertEquals(setOf(0, 1), resumed.diagnosticView(answered.ref).prompts.single().selected)
        assertThrows(VaultConflict::class.java) { resumed.submitDiagnostic(view.ref, 100) }
        val result = resumed.submitDiagnostic(answered.ref, 100)
        assertEquals(1, result.score?.correct)
        assertEquals(4, result.score?.quarters)
        assertEquals(listOf(setOf(0, 1)), result.correctChoices)
        assertEquals(result.ref.revision, resumed.submitDiagnostic(answered.ref, 200).ref.revision)
        assertThrows(IllegalArgumentException::class.java) {
            resumed.diagnosticAnswer(result.ref, setOf(1), 0)
        }
        assertThrows(VaultConflict::class.java) { resumed.startDiagnostic(f.topic) }
    }

    @Test fun unansweredAndWrongDiagnosticHaveNoPenalty() {
        val f = Fixture()
        val view = f.ledger.startDiagnostic(f.topic)
        val result = f.ledger.submitDiagnostic(view.ref, 100)
        assertEquals(1, result.score?.unanswered)
        assertEquals(0, result.score?.quarters)
        val next = f.ledger.startDiagnostic(f.topic)
        val answer = f.ledger.diagnosticAnswer(next.ref, setOf(1), 0)
        val wrong = f.ledger.submitDiagnostic(answer.ref, 101)
        assertEquals(1, wrong.score?.incorrect)
        assertEquals(0, wrong.score?.quarters)
    }

    @Test fun discardRemovesOnlyDraftAndKeepsS04Records() {
        val f = Fixture()
        val view = f.ledger.startDiagnostic(f.topic)
        f.ledger.discardDiagnostic(view.ref)
        assertTrue(f.ledger.snapshot.diagnosticItems(view.ref.id).isEmpty())
        assertEquals(1, f.ledger.snapshot.questions.size)
        assertTrue(f.ledger.snapshot.tutorEntries().none { it.content is TutorDiagnostic })
    }

    @Test fun activeExamBlocksTutorLedger() {
        val f = Fixture()
        val exam = ExamLedger(f.ledger.snapshot.entries)
        exam.start(null, ExamRules(1, 1, 0), ExamMoment(1, 1, 1))
        assertThrows(IllegalArgumentException::class.java) { TutorLedger(exam.snapshot.entries) }
    }

    @Test fun malformedWireFailsClosedAndS04TagsRetainFormat() {
        val f = Fixture()
        val view = f.ledger.startDiagnostic(f.topic)
        assertFalse(view.prompts.isEmpty())
        f.ledger.snapshot.entries.forEach { entry ->
            val bytes = LearningWire.encode(entry.content)
            val again = LearningWire.encode(LearningWire.decode(bytes))
            assertTrue(bytes.contentEquals(again))
            assertThrows(IllegalArgumentException::class.java) { LearningWire.decode(bytes + 0.toByte()) }
        }
        val unknown = ByteBuffer.allocate(12).putInt(1).putInt(TutorWire.TYPE).putInt(999).array()
        assertThrows(IllegalArgumentException::class.java) { LearningWire.decode(unknown) }
        val badMask = LearningWire.encode(f.ledger.snapshot.diagnosticItems(view.ref.id).single().content)
        ByteBuffer.wrap(badMask).putInt(badMask.size - Int.SIZE_BYTES, -1)
        assertThrows(IllegalArgumentException::class.java) { LearningWire.decode(badMask) }
        val old = LearningWire.encode(LearningDeck("Deck"))
        assertEquals(1, ByteBuffer.wrap(old).int)
        assertEquals(1, ByteBuffer.wrap(old).getInt(Int.SIZE_BYTES))
    }

    @Test fun boundsRejectExcessiveLessonPayloadBeforePersistence() {
        val f = Fixture()
        val blocks = List(TutorLimits.BLOCKS) { TutorBlock(TutorBlockKind.SELF_REVIEW, f.objective,
            "x".repeat(TutorLimits.BODY), listOf("y".repeat(TutorLimits.BODY)), "z".repeat(TutorLimits.BODY)) }
        assertThrows(IllegalArgumentException::class.java) { f.lesson(blocks) }
    }

    @Test fun workspaceDiscoversSavedSessionAndHidesAuthoringRecords() {
        val f = Fixture()
        val lesson = f.lesson(listOf(TutorBlock(TutorBlockKind.EXPLANATION, f.objective, "Read")))
        val active = f.ledger.startDiagnostic(f.topic)
        val resumed = TutorLedger(roundTrip(f.ledger.snapshot.entries))
        val workspace = resumed.workspace() as TutorWorkspace.Diagnostic
        assertEquals(active.ref.id, workspace.view.ref.id)
        assertTrue(workspace.view.correctChoices.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { resumed.startLesson(lesson, false) }
        resumed.discardDiagnostic(active.ref)
        val view = resumed.startLesson(lesson, false)
        val saved = TutorLedger(roundTrip(resumed.snapshot.entries))
        assertEquals(view.ref.id, (saved.workspace() as TutorWorkspace.Lesson).view.ref.id)
        saved.discardLesson(view.ref)
        assertEquals(1, (saved.workspace() as TutorWorkspace.Browse).subjects.size)
    }

    @Test fun selectedTopicBatchAndHistoricalDeletion() {
        val f = Fixture()
        val added = f.ledger.importTopics(listOf(topic(f.subject, "A"), topic(f.subject, "B")))
        assertEquals(2, added.size)
        val base = f.ledger.snapshot.entries
        assertThrows(IllegalArgumentException::class.java) {
            TutorLedger(base).importTopics(listOf(topic(f.subject, "C"), topic(f.subject, "A")))
        }
        assertEquals(3, TutorGraph(base).topics.size)
        val view = f.ledger.startDiagnostic(f.topic)
        assertThrows(IllegalArgumentException::class.java) { f.ledger.removeCompleted(view.ref) }
        val result = f.ledger.submitDiagnostic(view.ref, 100)
        f.ledger.removeCompleted(result.ref)
        assertTrue((f.ledger.workspace() as TutorWorkspace.Browse).completed.isEmpty())
    }

    private class Fixture {
        private val bank = LearningLedger(emptyList()).apply { question(draft("Frozen", setOf(0, 1))) }
        val question = bank.snapshot.questions.single()
        val ledger = TutorLedger(bank.snapshot.entries)
        val subject = ledger.subject("Physics")
        val objective = UUID.randomUUID()
        val topic = ledger.topic(topic(subject, "Parent", objective = objective, questions = listOf(question.ref())))
        fun lesson(blocks: List<TutorBlock>) = ledger.lesson(TutorLesson(topic, blocks))
    }

    private companion object {
        fun topic(subject: TutorRef, title: String, prerequisites: List<UUID> = emptyList(),
                  objective: UUID = UUID.randomUUID(), questions: List<TutorRef> = emptyList()) =
            TutorTopic(subject.id, title, 0,
                TutorTopicLinks(prerequisites, listOf(TutorObjective(objective, "Objective")), questions))
        fun draft(prompt: String, correct: Set<Int>) = QuestionDraft("Topic", QuestionType.MULTIPLE,
            prompt, QuestionChoices(listOf("A", "B", "C"), correct), "Explanation")
        fun roundTrip(entries: List<LearningEntry>) = entries.map {
            LearningEntry(it.id, it.revision, LearningWire.decode(LearningWire.encode(it.content)))
        }.also { validateTutor(LearningSnapshot(it)) }
    }
}
