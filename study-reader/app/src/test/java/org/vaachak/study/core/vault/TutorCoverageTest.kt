package org.vaachak.study.core.vault

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vaachak.study.core.ReaderEdition
import org.vaachak.study.core.ReaderSourceAnchor

class TutorCoverageTest {
    @Test fun partialReviewCreditsOnlyCommittedMatchingRevision() {
        val bank = cards(3)
        val ledger = TutorLedger(bank.snapshot.entries)
        val preview = engine(ledger.snapshot).preview(date(), 5)
        val task = preview.tasks.single()
        assertEquals(TutorTaskKind.REVIEW, task.kind)
        val ref = ledger.acceptPlan(preview, preview.tasks, NOW, emptySet(), false)
        val first = task.targets.first()
        ledger.rate(first.id, first.revision, CardRating.GOOD, NOW + 1)
        val changed = ledger.snapshot
        val plan = tutorPlans(changed).single()
        val planner = engine(changed, NOW + 1)
        assertEquals(TutorTaskStatus.PENDING, planner.view(plan).tasks.single().status)
        val remaining = TutorLedger(changed.entries).planTask(ref, 0, NOW + 1, emptySet())
        assertEquals(task.targets.drop(1).map { it.id }, remaining.targets.map { it.id })
        assertEquals(2, remaining.minutes)
        val carry = planner.preview(date(), 5)
        assertEquals(1, carry.retained)
        assertEquals(remaining.targets.map { it.id }, carry.tasks.single().targets.map { it.id })
        task.targets.drop(1).forEach { ledger.rate(it.id, it.revision, CardRating.GOOD, NOW + 2) }
        val completed = ledger.snapshot
        assertEquals(TutorTaskStatus.COMPLETED, engine(completed, NOW + 2).view(plan).tasks.single().status)
    }

    @Test fun mappedRecallDistinguishesDueAndReviewedCards() {
        val bank = cards(2)
        val fixture = Curriculum(bank.snapshot.entries)
        val topic = fixture.topic()
        val entries = bank.snapshot.cards
        fixture.ledger.mapCards(topic, entries.map { it.id })
        val initial = fixture.ledger.evidence(NOW).single().recall
        assertTrue(initial.all { it.due && it.rating == null })
        val first = entries.first()
        val updated = LearningLedger(fixture.ledger.snapshot.entries)
        updated.rate(first.id, first.revision, CardRating.HARD, NOW)
        val recall = TutorLedger(updated.snapshot.entries).evidence(NOW).single().recall
        assertEquals(CardRating.HARD, recall.single { it.card == first.id }.rating)
        assertFalse(recall.single { it.card == first.id }.due)
        assertTrue(recall.single { it.card != first.id }.due)
    }

    @Test fun practiceRequiresFreshIndependentExactTargetSet() {
        val fixture = Curriculum(questions(2))
        val topic = fixture.topic()
        val original = fixture.ledger.snapshot.questions
        val observed = LearningLedger(fixture.ledger.snapshot.entries)
        observed.finish(UUID.randomUUID(), original, listOf(setOf(1), setOf(1)), NOW - 1, true)
        val ledger = TutorLedger(observed.snapshot.entries)
        val preview = engine(ledger.snapshot).preview(date(), 5)
        val task = preview.tasks.single()
        assertEquals(TutorTaskKind.PRACTICE, task.kind)
        assertEquals(topic.id, task.topic?.id)
        ledger.acceptPlan(preview, listOf(task), NOW, emptySet(), false)
        val entry = tutorPlans(ledger.snapshot).single()
        val mutation = LearningLedger(ledger.snapshot.entries)
        assertPending(mutation, entry)
        mutation.finish(UUID.randomUUID(), original, listOf(setOf(0), setOf(0)), NOW + 1, false)
        assertPending(mutation, entry)
        mutation.finish(UUID.randomUUID(), original.take(1), listOf(setOf(0)), NOW + 2, true)
        assertPending(mutation, entry)
        mutation.finish(UUID.randomUUID(), original, listOf(setOf(0), setOf(0)), NOW + 3, true)
        assertEquals(TutorTaskStatus.COMPLETED, engine(mutation.snapshot, NOW + 3).view(entry).tasks.single().status)
    }

    @Test fun readingRequiresExplicitDispositionAndUnavailableSourceBlocksTask() {
        val fixture = Curriculum(emptyList())
        val anchor = ReaderSourceAnchor.Epub(
            ReaderEdition("local", "a".repeat(64) + ".epub", "a".repeat(64)), "document")
        val topic = fixture.topic(anchor)
        val ledger = fixture.ledger
        val preview = engine(ledger.snapshot).preview(date(), 10)
        assertTrue(preview.tasks.isEmpty())
        val reading = preview.choices.single()
        assertEquals(TutorTaskKind.READING, reading.kind)
        assertEquals(topic.id, reading.topic?.id)
        val ref = ledger.acceptPlan(preview, listOf(reading), NOW, emptySet(), false)
        val plan = tutorPlans(ledger.snapshot).single()
        assertEquals(TutorTaskStatus.PENDING, engine(ledger.snapshot).view(plan).tasks.single().status)
        assertEquals(TutorTaskStatus.BLOCKED,
            TutorPlannerEngine(ledger.snapshot, NOW, setOf(topic.id)).view(plan).tasks.single().status)
        ledger.disposition(ref, 0, TutorTaskStatus.COMPLETED, null, NOW)
        assertEquals(TutorTaskStatus.COMPLETED, engine(ledger.snapshot).view(plan).tasks.single().status)
    }

    @Test fun lessonCompletionCreditsCurrentAuthoredObjectivesAndRemovesChoice() {
        val fixture = Curriculum(emptyList())
        val topic = fixture.topic()
        val ledger = fixture.ledger
        val lesson = ledger.lesson(TutorLesson(topic, listOf(
            TutorBlock(TutorBlockKind.EXPLANATION, fixture.objective, "Synthetic explanation"))))
        val preview = engine(ledger.snapshot).preview(date(), 15)
        val task = preview.tasks.single()
        assertEquals(TutorTaskKind.LESSON, task.kind)
        assertEquals(10, task.minutes)
        ledger.acceptPlan(preview, preview.tasks, NOW, emptySet(), false)
        val plan = tutorPlans(ledger.snapshot).single()
        val active = ledger.startLesson(lesson, false)
        assertEquals(TutorTaskStatus.PENDING, engine(ledger.snapshot).view(plan).tasks.single().status)
        val acknowledged = ledger.lessonAction(active.ref, TutorLessonAction.Acknowledge)
        ledger.lessonAction(acknowledged.ref, TutorLessonAction.Finish)
        assertEquals(TutorTaskStatus.COMPLETED, engine(ledger.snapshot).view(plan).tasks.single().status)
        assertEquals(1, ledger.evidence(NOW).single().acknowledged)
        assertTrue(engine(ledger.snapshot).preview(date(), 15).choices.none { it.kind == TutorTaskKind.LESSON })
    }

    @Test fun preferencesChangeLessonEstimateAndRespectBudget() {
        val fixture = Curriculum(emptyList())
        val topic = fixture.topic()
        val ledger = fixture.ledger
        ledger.lesson(TutorLesson(topic, listOf(
            TutorBlock(TutorBlockKind.EXPLANATION, fixture.objective, "Synthetic explanation"))))
        val gentle = ledger.preferences(preferences(fixture.subject.id, TutorPace.GENTLE))
        val preview = engine(ledger.snapshot).preview(date(), 10)
        assertTrue(preview.tasks.isEmpty())
        assertEquals(15, preview.choices.single().minutes)
        ledger.remove(gentle)
        ledger.preferences(preferences(null, TutorPace.INTENSIVE))
        assertEquals(5, engine(ledger.snapshot).preview(date(), 5).tasks.single().minutes)
    }

    @Test fun taskValidityRejectsStaleUnavailableAndUnmappedQuestions() {
        val fixture = Curriculum(questions(2))
        val topic = fixture.topic()
        val data = fixture.ledger.snapshot
        val planner = engine(data)
        val task = planner.preview(date(), 5).tasks.single()
        val target = task.targets.first()
        assertTrue(planner.valid(task))
        assertFalse(TutorPlannerEngine(data, NOW, setOf(target.id)).valid(task))
        val stale = TutorRef(target.id, target.revision + 1)
        assertFalse(planner.valid(TutorPlanTask(TutorTaskKind.DIAGNOSTIC, topic, listOf(stale), 2)))
        val staleTopic = TutorRef(topic.id, topic.revision + 1)
        assertFalse(planner.valid(TutorPlanTask(TutorTaskKind.DIAGNOSTIC, staleTopic, listOf(target), 2)))
        val other = Curriculum(data.questions)
        val unmapped = other.topic(mapQuestions = false)
        assertFalse(engine(other.ledger.snapshot).valid(
            TutorPlanTask(TutorTaskKind.PRACTICE, unmapped, listOf(target), 2)))
        assertEquals(1, engine(other.ledger.snapshot).preview(date(), 5).withoutMaterial)
    }

    @Test fun malformedTaskShapesAreRejected() {
        val topic = TutorRef(UUID.randomUUID(), 1)
        val target = TutorRef(UUID.randomUUID(), 1)
        assertThrows(IllegalArgumentException::class.java) {
            TutorPlanTask(TutorTaskKind.REVIEW, topic, listOf(target), 1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TutorPlanTask(TutorTaskKind.REVIEW, null, listOf(target), 2)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TutorPlanTask(TutorTaskKind.PRACTICE, null, listOf(target), 2)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TutorPlanTask(TutorTaskKind.PRACTICE, topic, listOf(target), 1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TutorPlanTask(TutorTaskKind.LESSON, topic, listOf(target, target), 10)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TutorPlanTask(TutorTaskKind.READING, null, listOf(target), 10)
        }
    }

    private class Curriculum(entries: List<LearningEntry>) {
        val ledger = TutorLedger(entries)
        val subject = ledger.subject("Synthetic curriculum")
        val objective = UUID.randomUUID()
        fun topic(source: ReaderSourceAnchor? = null, mapQuestions: Boolean = true) = ledger.topic(
            TutorTopic(subject.id, "Synthetic topic", 0, TutorTopicLinks(emptyList(),
                listOf(TutorObjective(objective, "Explain")),
                if (mapQuestions) ledger.snapshot.questions.map { it.ref() } else emptyList()), source))
    }

    private companion object {
        const val NOW = 2_000_000_000_000L
        fun date() = tutorPlanDate(NOW, "UTC")
        fun engine(snapshot: LearningSnapshot, now: Long = NOW) = TutorPlannerEngine(snapshot, now, emptySet())
        fun cards(count: Int) = LearningLedger(emptyList()).apply {
            deck("Synthetic deck")
            val id = snapshot.decks.single().id
            repeat(count) { card(id, CardDraft("Front $it", "Back $it"), NOW) }
        }
        fun questions(count: Int) = LearningLedger(emptyList()).apply {
            repeat(count) { question(QuestionDraft("Synthetic", QuestionType.SINGLE, "Prompt $it",
                QuestionChoices(listOf("A", "B"), setOf(0)), "Explanation")) }
        }.snapshot.entries
        fun preferences(subject: UUID?, pace: TutorPace) = TutorPreferences(subject, "Review", "English",
            TutorStudySettings(TutorLevel.BEGINNER, pace, TutorDepth.STANDARD, 15, TutorHints.ON_REQUEST))
        fun assertPending(ledger: LearningLedger, entry: LearningEntry) {
            assertEquals(TutorTaskStatus.PENDING, engine(ledger.snapshot, NOW + 3).view(entry).tasks.single().status)
        }
    }
}

class TutorCoverageValidationTest {
    @Test fun acceptedPlanAndDispositionRejectInvalidBoundaries() {
        val date = tutorPlanDate(100, "UTC")
        val basis = TutorPlanBasis("a".repeat(64), emptySet())
        val ref = TutorRef(UUID.randomUUID(), 1)
        val task = TutorPlanTask(TutorTaskKind.REVIEW, null, listOf(ref), 1)
        assertThrows(IllegalArgumentException::class.java) {
            TutorAcceptedPlan(0, date, 5, 100, basis, listOf(task))
        }
        assertThrows(IllegalArgumentException::class.java) {
            TutorAcceptedPlan(1, date, 5, -1, basis, listOf(task))
        }
        assertThrows(IllegalArgumentException::class.java) {
            TutorAcceptedPlan(1, date, 5, 100, TutorPlanBasis("invalid", emptySet()), listOf(task))
        }
        assertThrows(IllegalArgumentException::class.java) {
            TutorAcceptedPlan(1, date, 4, 100, basis, listOf(task))
        }
        assertThrows(IllegalArgumentException::class.java) {
            TutorPlanDisposition(ref.id, -1, TutorTaskStatus.SKIPPED)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TutorPlanDisposition(ref.id, 0, TutorTaskStatus.PENDING)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TutorPlanDisposition(ref.id, 0, TutorTaskStatus.DEFERRED)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TutorPlanDisposition(ref.id, 0, TutorTaskStatus.COMPLETED, date.date)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TutorCardMapping(ref, listOf(ref.id, ref.id))
        }
        assertThrows(IllegalArgumentException::class.java) { TutorEvidenceReset(ref, -1) }
    }

    @Test fun planningValidationRejectsOrphanAndDuplicateRecords() {
        val ref = TutorRef(UUID.randomUUID(), 1)
        val date = tutorPlanDate(100, "UTC")
        val task = TutorPlanTask(TutorTaskKind.REVIEW, null, listOf(ref), 1)
        val plan = TutorAcceptedPlan(1, date, 5, 100, TutorPlanBasis("a".repeat(64), emptySet()), listOf(task))
        val entry = record(plan)
        val status = TutorPlanDisposition(entry.id, 0, TutorTaskStatus.SKIPPED)
        validatePlanning(LearningSnapshot(listOf(entry, record(status))))
        rejectRecords(record(TutorPracticeWitness(UUID.randomUUID())))
        rejectRecords(record(TutorCardMapping(ref, emptyList())), record(TutorCardMapping(ref, emptyList())))
        rejectRecords(record(TutorEvidenceReset(ref, 1)), record(TutorEvidenceReset(ref, 2)))
        rejectRecords(entry, record(plan))
        rejectRecords(entry, record(status), record(status))
        rejectRecords(record(status))
        rejectRecords(entry, record(TutorPlanDisposition(entry.id, 1, TutorTaskStatus.SKIPPED)))
    }

    @Test fun reviewPlanAndEvidencePayloadsRoundTripWithoutMutation() {
        val ref = TutorRef(UUID.randomUUID(), 1)
        val date = tutorPlanDate(100, "UTC")
        val task = TutorPlanTask(TutorTaskKind.REVIEW, null, listOf(ref), 1)
        val plan = TutorAcceptedPlan(1, date, 5, 100,
            TutorPlanBasis("a".repeat(64), setOf(UUID.randomUUID())), listOf(task))
        val payloads = listOf(plan, TutorCardMapping(ref, listOf(ref.id)), TutorEvidenceReset(ref, 100),
            TutorPracticeWitness(UUID.randomUUID()), TutorPlanDisposition(ref.id, 0, TutorTaskStatus.SKIPPED))
        payloads.forEach { payload ->
            val bytes = LearningWire.encode(payload)
            assertTrue(bytes.contentEquals(LearningWire.encode(LearningWire.decode(bytes))))
            assertThrows(IllegalArgumentException::class.java) { LearningWire.decode(bytes + 0.toByte()) }
        }
        val restored = LearningWire.decode(LearningWire.encode(plan)) as TutorAcceptedPlan
        assertEquals(plan.baselineEvents, restored.baselineEvents)
        assertEquals(task.key(), restored.tasks.single().key())
    }

    private companion object {
        fun record(value: TutorRecord) = LearningEntry(UUID.randomUUID(), 1, value)
        fun rejectRecords(vararg entries: LearningEntry) {
            assertThrows(IllegalArgumentException::class.java) { validatePlanning(LearningSnapshot(entries.toList())) }
        }
    }
}
