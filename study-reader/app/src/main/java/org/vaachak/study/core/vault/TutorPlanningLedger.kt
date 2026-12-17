package org.vaachak.study.core.vault

import java.time.LocalDate
import java.util.UUID

internal abstract class TutorPlanningLedger(initial: List<LearningEntry>) : TutorLessonLedger(initial) {
    private fun requireIdle() { require(activeTutor(snapshot) == null) { "Resume active Tutor work first" } }

    fun mapCards(topic: TutorRef, ids: List<UUID>): TutorRef {
        requireIdle()
        existing<TutorTopic>(topic)
        require(ids.all { records[it]?.content is LearningCard })
        val old = snapshot.tutorEntries().singleOrNull { (it.content as? TutorCardMapping)?.topic?.id == topic.id }
        return put(old, TutorCardMapping(topic, ids)).ref()
    }

    fun resetEvidence(topic: TutorRef, now: Long): TutorRef {
        requireIdle()
        existing<TutorTopic>(topic)
        val old = snapshot.tutorEntries().singleOrNull { (it.content as? TutorEvidenceReset)?.topic?.id == topic.id }
        val previous = old?.content as? TutorEvidenceReset
        return put(old, TutorEvidenceReset(topic, maxOf(now, previous?.through ?: 0))).ref()
    }

    fun acceptPlan(preview: TutorPlanPreview, selected: List<TutorPlanTask>, now: Long,
                   unavailable: Set<UUID>, replace: Boolean): TutorRef {
        requireIdle()
        require(preview.inputDigest == tutorInputDigest(snapshot)) { "Plan inputs changed; refresh preview" }
        require(preview.date.date == tutorPlanDate(now, preview.date.zone).date) {
            "Local date changed; refresh preview"
        }
        val engine = TutorPlannerEngine(snapshot, now, unavailable)
        val verified = engine.preview(preview.date, preview.budget)
        validatePlanTasks(preview.budget, selected)
        require(selected.isNotEmpty()) { "No eligible tasks selected" }
        val choices = verified.choices.flatMap { it.individualChoices() }.map(TutorPlanTask::key).toSet()
        require(selected.all { task ->
            engine.valid(task) && task.individualChoices().all { it.key() in choices }
        }) { "Plan target changed" }
        val latest = tutorPlans(snapshot).firstOrNull()
        require(latest == null || replace) { "Explicit replacement or carry-forward required" }
        val prior = latest?.content as? TutorAcceptedPlan
        require(prior == null || (preview.date.date >= prior.date.date && now >= prior.acceptedAt)) {
            "Date or time moved backwards; retain accepted plan"
        }
        val ordinal = Math.addExact(prior?.ordinal ?: 0L, 1L)
        val basis = TutorPlanBasis(preview.inputDigest, tutorPlanEvents(snapshot))
        val plan = TutorAcceptedPlan(ordinal, preview.date, preview.budget, now, basis, selected)
        TutorWire.encode(plan).fill(0)
        return add(plan).ref()
    }

    fun planTask(ref: TutorRef, index: Int, now: Long, unavailable: Set<UUID>): TutorPlanTask {
        requireIdle()
        val entry = existing<TutorAcceptedPlan>(ref)
        require(tutorPlans(snapshot).firstOrNull()?.let(ref::matches) == true) { "Historical plan is read only" }
        val engine = TutorPlannerEngine(snapshot, now, unavailable)
        val view = engine.view(entry)
        val row = view.tasks.getOrNull(index) ?: throw VaultReferenceUnavailable()
        require(row.status == TutorTaskStatus.PENDING) { "Task complete, deferred or blocked; refresh plan" }
        return engine.remainingTask(row.task, entry.content as TutorAcceptedPlan)
    }

    fun disposition(ref: TutorRef, index: Int, status: TutorTaskStatus, day: LocalDate?, now: Long) {
        requireIdle()
        val entry = existing<TutorAcceptedPlan>(ref)
        require(tutorPlans(snapshot).firstOrNull()?.let(ref::matches) == true)
        val plan = entry.content as TutorAcceptedPlan
        val task = plan.tasks.getOrNull(index) ?: throw VaultReferenceUnavailable()
        require(snapshot.tutorEntries().none { (it.content as? TutorPlanDisposition)?.let { d ->
            d.plan == ref.id && d.index == index
        } == true })
        when (status) {
            TutorTaskStatus.COMPLETED -> require(task.kind == TutorTaskKind.READING ||
                TutorPlanProgress(snapshot, plan).completed(task)) { "No committed completion event" }
            TutorTaskStatus.DEFERRED -> require(day != null && day > tutorPlanDate(now, plan.date.zone).date)
            TutorTaskStatus.SKIPPED -> Unit
            else -> throw IllegalArgumentException("Not a saved task disposition")
        }
        add(TutorPlanDisposition(ref.id, index, status, day))
    }

    /** Explicit logical reset of planning records only; evidence and curriculum are not changed. */
    fun resetPlans(ref: TutorRef, count: Int) {
        requireIdle()
        val plans = tutorPlans(snapshot)
        require(plans.firstOrNull()?.let(ref::matches) == true && plans.size == count) { "Plan history changed" }
        val ids = plans.map { it.id }.toSet()
        val dispositions = snapshot.tutorEntries().filter { (it.content as? TutorPlanDisposition)?.plan in ids }
        (plans + dispositions).forEach { records.remove(it.id) }
        validateTutor(snapshot)
    }

    /** Progress is recorded separately; the accepted plan's payload never changes. */
    fun savePlanProgress(now: Long) {
        requireIdle()
        val entry = tutorPlans(snapshot).firstOrNull() ?: return
        val view = TutorPlannerEngine(snapshot, now, emptySet()).view(entry)
        val existing = snapshot.tutorEntries().mapNotNull { it.content as? TutorPlanDisposition }
            .filter { it.plan == entry.id }.map { it.index }.toSet()
        view.tasks.filter { it.status == TutorTaskStatus.COMPLETED && it.index !in existing }
            .forEach { add(TutorPlanDisposition(entry.id, it.index, TutorTaskStatus.COMPLETED)) }
    }
}
