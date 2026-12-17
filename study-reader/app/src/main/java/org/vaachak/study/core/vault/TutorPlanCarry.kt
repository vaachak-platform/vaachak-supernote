package org.vaachak.study.core.vault

import java.util.UUID

/** Newer accepted occurrences supersede older ones by target ID. Omitted deferred work survives. */
internal class TutorPlanCarry(data: LearningSnapshot, date: TutorPlanDate, view: (LearningEntry) -> TutorPlanView) {
    private val pending = mutableListOf<TutorPlanTask>()
    private val future = mutableSetOf<UUID>()
    val futureTargets: Set<UUID> get() = future.toSet()

    init {
        val seen = mutableSetOf<UUID>()
        tutorPlans(data).forEachIndexed { index, entry ->
            val plan = entry.content as TutorAcceptedPlan
            if (plan.date.date <= date.date) view(entry).tasks.forEach { row ->
                val targets = row.task.targets.filter { seen.add(it.id) }
                val task = remainingTask(data, plan, row.task, targets)
                if (task != null) collect(row, task, index == 0, date)
            }
        }
    }

    private fun collect(row: TutorPlanTaskView, task: TutorPlanTask, latest: Boolean, date: TutorPlanDate) {
        when {
            row.status == TutorTaskStatus.DEFERRED && checkNotNull(row.deferredTo) > date.date ->
                future.addAll(task.targets.map { it.id })
            row.status == TutorTaskStatus.DEFERRED -> pending.add(task)
            latest && row.status in setOf(TutorTaskStatus.PENDING, TutorTaskStatus.BLOCKED) -> pending.add(task)
        }
    }

    fun outstanding() = pending.toList()

    fun available(tasks: List<TutorPlanTask>) = tasks.mapNotNull { task ->
        task.subset(task.targets.filterNot { it.id in future })
    }
}

private fun remainingTask(data: LearningSnapshot, plan: TutorAcceptedPlan, task: TutorPlanTask,
                          targets: List<TutorRef>): TutorPlanTask? {
    val remaining = if (task.kind == TutorTaskKind.REVIEW) {
        val ids = TutorPlanProgress(data, plan).remainingReviews(task).map { it.id }.toSet()
        targets.filter { it.id in ids }
    } else targets
    return task.subset(remaining)
}

internal fun TutorPlanTask.subset(refs: List<TutorRef>): TutorPlanTask? = when {
    refs.isEmpty() -> null
    refs.size == targets.size -> this
    kind == TutorTaskKind.REVIEW -> TutorPlanTask(kind, topic, refs, refs.size)
    kind in setOf(TutorTaskKind.DIAGNOSTIC, TutorTaskKind.PRACTICE) ->
        TutorPlanTask(kind, topic, refs, refs.size * TutorPlanLimits.QUESTION_MINUTES)
    else -> null
}

internal fun TutorPlanTask.individualChoices() = targets.mapNotNull { subset(listOf(it)) }
