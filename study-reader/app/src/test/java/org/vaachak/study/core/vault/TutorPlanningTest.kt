package org.vaachak.study.core.vault

import java.util.UUID
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class TutorPlanningTest {
    @Test fun recentLatestDistinctEvidenceReplacesEarlierCorrect() {
        val fixture = PlannerFixture(5)
        val initial = fixture.submit(setOf(0), NOW - 100)
        assertEquals(TutorAssessment.STRONG, fixture.evidence().understanding.assessment)
        fixture.submit(setOf(1), NOW)
        val result = fixture.evidence().understanding
        assertEquals(5, result.total)
        assertEquals(0, result.correct)
        assertEquals(5, result.duplicates)
        assertEquals(TutorAssessment.REVISIT, result.assessment)
        assertTrue(fixture.ledger.snapshot.diagnosticItems(initial.id).isNotEmpty())
    }

    @Test fun staleWindowResetAndEditedRevisionDoNotCount() {
        val fixture = PlannerFixture(1)
        fixture.submit(setOf(0), NOW - TUTOR_EVIDENCE_WINDOW - 1)
        assertEquals(0, fixture.evidence().understanding.total)
        fixture.submit(setOf(0), NOW)
        assertEquals(TutorAssessment.LIMITED, fixture.evidence().understanding.assessment)
        fixture.ledger.resetEvidence(fixture.topic, NOW)
        assertEquals(0, fixture.evidence().understanding.total)
        val question = fixture.ledger.snapshot.questions.single()
        val mutation = LearningLedger(fixture.ledger.snapshot.entries)
        mutation.question(fixture.draft("Edited"), question)
        val current = mutation.snapshot.tutorEntries().single(fixture.topic::matches)
        assertEquals(1, TutorEvidenceEngine(mutation.snapshot, NOW + 1).topic(current).staleMappings)
    }

    @Test fun practiceWithoutWitnessAndHistoricalRetryCannotInflateEvidence() {
        val fixture = PlannerFixture(1)
        val initial = fixture.ledger.snapshot.questions
        val ledger = LearningLedger(fixture.ledger.snapshot.entries)
        ledger.finish(UUID.randomUUID(), initial, listOf(setOf(0)), NOW, false)
        val topic = ledger.snapshot.tutorEntries().single(fixture.topic::matches)
        assertEquals(0, TutorEvidenceEngine(ledger.snapshot, NOW).topic(topic).understanding.total)
        val attempt = UUID.randomUUID()
        ledger.finish(attempt, initial, listOf(setOf(1)), NOW, true)
        val result = TutorEvidenceEngine(ledger.snapshot, NOW).topic(topic).understanding
        assertEquals(1, result.total)
        assertEquals(0, result.correct)
        ledger.deleteAttempt(attempt)
        validateTutor(ledger.snapshot)
        assertEquals(0, TutorEvidenceEngine(ledger.snapshot, NOW).topic(topic).understanding.total)
    }

    @Test fun previewIsDeterministicBoundedAndDoesNotWrite() {
        val fixture = PlannerFixture(8)
        val before = tutorInputDigest(fixture.ledger.snapshot)
        val preview = fixture.preview(5)
        val repeat = fixture.preview(5)
        assertEquals(preview.tasks.map(TutorPlanTask::key), repeat.tasks.map(TutorPlanTask::key))
        assertEquals(4, preview.tasks.sumOf { it.minutes })
        assertEquals(1, preview.unused)
        assertEquals(before, tutorInputDigest(fixture.ledger.snapshot))
        assertTrue(tutorPlans(fixture.ledger.snapshot).isEmpty())
    }

    @Test fun acceptRequiresFreshInputsAndExplicitReplacement() {
        val fixture = PlannerFixture(1)
        val first = fixture.preview(5)
        fixture.ledger.acceptPlan(first, first.tasks, NOW, emptySet(), false)
        assertThrows(IllegalArgumentException::class.java) {
            fixture.ledger.acceptPlan(first, first.tasks, NOW, emptySet(), true)
        }
        val fresh = fixture.preview(5)
        assertThrows(IllegalArgumentException::class.java) {
            fixture.ledger.acceptPlan(fresh, fresh.tasks, NOW, emptySet(), false)
        }
        fixture.ledger.acceptPlan(fresh, fresh.tasks, NOW, emptySet(), true)
        assertEquals(2, tutorPlans(fixture.ledger.snapshot).size)
    }

    @Test fun taskCompletionRequiresNewCommittedSubmission() {
        val fixture = PlannerFixture(1)
        val preview = fixture.preview(5)
        val ref = fixture.ledger.acceptPlan(preview, preview.tasks, NOW, emptySet(), false)
        assertThrows(IllegalArgumentException::class.java) {
            fixture.ledger.disposition(ref, 0, TutorTaskStatus.COMPLETED, null, NOW)
        }
        val task = fixture.ledger.planTask(ref, 0, NOW, emptySet())
        assertEquals(TutorTaskKind.DIAGNOSTIC, task.kind)
        val opened = fixture.ledger.startDiagnostic(fixture.topic, task.targets)
        val answered = fixture.ledger.diagnosticAnswer(opened.ref, setOf(0), 0)
        fixture.ledger.submitDiagnostic(answered.ref, NOW + 1)
        val entry = tutorPlans(fixture.ledger.snapshot).single()
        assertEquals(TutorTaskStatus.COMPLETED,
            TutorPlannerEngine(fixture.ledger.snapshot, NOW + 1, emptySet()).view(entry).tasks.single().status)
        fixture.ledger.savePlanProgress(NOW + 1)
        assertEquals(1, tutorPlans(fixture.ledger.snapshot).size)
        assertEquals(1L, entry.revision)
    }

    @Test fun planCannotDuplicateTargetsOrExceedBudget() {
        val fixture = PlannerFixture(5)
        val task = fixture.preview(10).tasks.single()
        assertThrows(IllegalArgumentException::class.java) { validatePlanTasks(5, listOf(task)) }
        assertThrows(IllegalArgumentException::class.java) { validatePlanTasks(20, listOf(task, task)) }
    }

    @Test fun blockedSourceAndPrerequisiteDoNotBecomePlanWork() {
        val fixture = PlannerFixture(1)
        val blocked = TutorPlannerEngine(fixture.ledger.snapshot, NOW, setOf(fixture.topic.id))
        val result = blocked.preview(tutorPlanDate(NOW, "UTC"), 10)
        assertTrue(result.tasks.isEmpty())
        assertEquals(1, result.blocked)
    }

    @Test fun dateZoneAndWirePreserveImmutablePlanAndDispositions() {
        val fixture = PlannerFixture(1)
        val preview = fixture.preview(5)
        val ref = fixture.ledger.acceptPlan(preview, preview.tasks, NOW, emptySet(), false)
        val day = preview.date.date.plusDays(2)
        fixture.ledger.disposition(ref, 0, TutorTaskStatus.DEFERRED, day, NOW)
        val entries = fixture.ledger.snapshot.entries.map { entry ->
            LearningEntry(entry.id, entry.revision, LearningWire.decode(LearningWire.encode(entry.content)))
        }
        val restored = LearningSnapshot(entries)
        validateTutor(restored)
        val plan = tutorPlans(restored).single()
        val view = TutorPlannerEngine(restored, NOW, emptySet()).view(plan)
        assertEquals(day, view.tasks.single().deferredTo)
        assertEquals(TutorTaskStatus.DEFERRED, view.tasks.single().status)
        assertEquals("UTC", view.date.zone)
        assertFalse(tutorPlanDate(0, "America/New_York").date == LocalDate.ofEpochDay(0))
    }
}

private const val NOW = 2_000_000_000_000L
private class PlannerFixture(count: Int) {
    private val base = LearningLedger(emptyList()).apply {
        repeat(count) { question(draft("Question $it")) }
    }
    val ledger = TutorLedger(base.snapshot.entries)
    private val subject = ledger.subject("Synthetic planning")
    val topic = ledger.topic(TutorTopic(subject.id, "Synthetic topic", 0,
        TutorTopicLinks(emptyList(), listOf(TutorObjective(UUID.randomUUID(), "Review")),
            base.snapshot.questions.map { it.ref() })))

    fun draft(prompt: String) = QuestionDraft("Synthetic", QuestionType.SINGLE, prompt,
        QuestionChoices(listOf("A", "B"), setOf(0)), "Synthetic explanation")
    fun evidence() = ledger.evidence(NOW).single()
    fun preview(minutes: Int) = TutorPlannerEngine(ledger.snapshot, NOW, emptySet())
        .preview(tutorPlanDate(NOW, "UTC"), minutes)
    fun submit(answer: Set<Int>, at: Long): TutorRef {
        var view = ledger.startDiagnostic(topic)
        repeat(view.prompts.size) { index ->
            view = ledger.diagnosticAnswer(view.ref, answer, minOf(index + 1, view.prompts.lastIndex))
        }
        return ledger.submitDiagnostic(view.ref, at).ref
    }
}

class TutorPlanContractTest {
    @Test fun individualTargetsCanBeSelectedAndResetPreservesLearning() {
        val fixture = PlannerFixture(3)
        val preview = fixture.preview(10)
        val target = preview.choices.first { it.targets.size == 1 }
        val plan = fixture.ledger.acceptPlan(preview, listOf(target), NOW, emptySet(), false)
        assertEquals(1, tutorPlans(fixture.ledger.snapshot).size)
        val questions = fixture.ledger.snapshot.questions.map { it.id }.toSet()
        assertThrows(IllegalArgumentException::class.java) { fixture.ledger.resetPlans(plan, 2) }
        fixture.ledger.resetPlans(plan, 1)
        assertTrue(tutorPlans(fixture.ledger.snapshot).isEmpty())
        assertEquals(questions, fixture.ledger.snapshot.questions.map { it.id }.toSet())
        assertEquals(1, fixture.ledger.evidence(NOW).size)
    }

    @Test fun omittedDeferralSurvivesReplacementAndResurfacesOnDate() {
        val fixture = PlannerFixture(3)
        val preview = fixture.preview(10)
        val selected = preview.choices.filter { it.targets.size == 1 }
        val plan = fixture.ledger.acceptPlan(preview, listOf(selected.first()), NOW, emptySet(), false)
        val later = preview.date.date.plusDays(2)
        fixture.ledger.disposition(plan, 0, TutorTaskStatus.DEFERRED, later, NOW)
        val replacement = fixture.preview(10)
        val deferred = selected.first().targets.single().id
        assertTrue(replacement.choices.none { it.targets.any { ref -> ref.id == deferred } })
        fixture.ledger.acceptPlan(replacement, replacement.tasks, NOW, emptySet(), true)
        val future = TutorPlannerEngine(fixture.ledger.snapshot, NOW + 172_800_000L, emptySet())
            .preview(TutorPlanDate(later, "UTC"), 10)
        assertTrue(future.tasks.any { it.targets.any { ref -> ref.id == deferred } })
    }

    @Test fun equalSequenceUsesGoalDateBeforeOpaqueIdentity() {
        val fixture = PlannerFixture(1)
        val ledger = fixture.ledger
        val first = ledger.snapshot.tutorEntries().single(fixture.topic::matches).content as TutorTopic
        val question = ledger.snapshot.questions.single()
        val subject = ledger.subject("Earlier deadline")
        val topic = ledger.topic(TutorTopic(subject.id, "Deadline topic", 0,
            TutorTopicLinks(emptyList(), listOf(TutorObjective(UUID.randomUUID(), "Review")), listOf(question.ref()))))
        val settings = TutorStudySettings(TutorLevel.BEGINNER, TutorPace.STANDARD, TutorDepth.STANDARD,
            30, TutorHints.ON_REQUEST)
        val date = tutorPlanDate(NOW, "UTC").date
        ledger.preferences(TutorPreferences(first.subject, "Review", "English", settings, date.plusDays(5)))
        ledger.preferences(TutorPreferences(subject.id, "Review", "English", settings, date.plusDays(1)))
        val preview = fixture.preview(5)
        assertEquals(topic.id, preview.tasks.single().topic?.id)
    }

    @Test fun backwardClockCannotReplaceAcceptedPlanOnSameDay() {
        val fixture = PlannerFixture(1)
        val preview = fixture.preview(5)
        fixture.ledger.acceptPlan(preview, preview.tasks, NOW, emptySet(), false)
        val earlier = NOW - 1
        val replacement = TutorPlannerEngine(fixture.ledger.snapshot, earlier, emptySet())
            .preview(tutorPlanDate(earlier, "UTC"), 5)
        assertThrows(IllegalArgumentException::class.java) {
            fixture.ledger.acceptPlan(replacement, replacement.tasks, earlier, emptySet(), true)
        }
    }
}
