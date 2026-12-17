package org.vaachak.study.core.vault

/** No task is credited by opening a screen. Events that predate acceptance cannot be reused. */
internal class TutorPlanProgress(private val data: LearningSnapshot, private val plan: TutorAcceptedPlan) {
    private val fresh = data.entries.filter { it.id !in plan.baselineEvents }
    private val practiceWitnesses = data.tutorEntries()
        .mapNotNull { (it.content as? TutorPracticeWitness)?.attempt }.toSet()

    fun completed(task: TutorPlanTask): Boolean = when (task.kind) {
        TutorTaskKind.REVIEW -> remainingReviews(task).isEmpty()
        TutorTaskKind.DIAGNOSTIC -> diagnostic(task)
        TutorTaskKind.PRACTICE -> practice(task)
        TutorTaskKind.LESSON -> fresh.any { row ->
            val run = row.content as? TutorLessonRun
            run != null && run.state == TutorRunState.COMPLETED && task.topic?.let {
                it.id == run.frozen.topic.id && it.revision == run.frozen.topic.revision
            } == true && sameRef(task.targets.single(), run.lesson)
        }
        TutorTaskKind.READING -> false
    }

    fun remainingReviews(task: TutorPlanTask) = task.targets.filterNot { target -> fresh.any { row ->
        val value = row.content as? LearningReview
        value != null && value.card == target.id && value.cardRevision == target.revision && value.at >= plan.acceptedAt
    } }

    private fun diagnostic(task: TutorPlanTask) = fresh.any { entry ->
        val header = entry.content as? TutorDiagnostic ?: return@any false
        header.submittedAt?.let { it >= plan.acceptedAt } == true &&
            task.topic?.let { sameRef(it, header.topic) } == true &&
            sameTargets(task, data.diagnosticItems(entry.id).map { (it.content as TutorDiagnosticItem).question })
    }

    private fun practice(task: TutorPlanTask) = fresh.filter { it.content is PracticeItem }
        .groupBy { (it.content as PracticeItem).attempt }.any { (attempt, rows) ->
            attempt in practiceWitnesses && rows.all { (it.content as PracticeItem).at >= plan.acceptedAt } &&
                sameTargets(task, rows.map { (it.content as PracticeItem).questionEntry })
        }

    private fun sameTargets(task: TutorPlanTask, entries: List<LearningEntry>) =
        entries.size == task.targets.size && task.targets.all { ref -> entries.any(ref::matches) }
}

internal fun sameRef(a: TutorRef, b: TutorRef) = a.id == b.id && a.revision == b.revision
