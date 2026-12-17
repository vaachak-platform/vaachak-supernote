package org.vaachak.study.core.vault

import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

object TutorPlanLimits {
    const val MAX_TASKS = 180
    const val REVIEW_CHUNK = 10
    const val QUESTION_CHUNK = 5
    const val QUESTION_MINUTES = 2
    const val LESSON_MINUTES = 10
    const val GENTLE_MINUTES = 15
    const val INTENSIVE_MINUTES = 5
}

enum class TutorTaskKind { REVIEW, DIAGNOSTIC, PRACTICE, LESSON, READING }
enum class TutorTaskStatus { PENDING, COMPLETED, SKIPPED, DEFERRED, BLOCKED }

/** Target references are frozen. Only opaque identities, estimates and explicit reason codes are persisted. */
class TutorPlanTask internal constructor(val kind: TutorTaskKind, val topic: TutorRef?,
    targets: List<TutorRef>, val minutes: Int) {
    val targets = targets.toList()
    init {
        require(minutes in 1..TutorLimits.MAX_MINUTES && this.targets.isNotEmpty())
        require(this.targets.map { it.id }.distinct().size == this.targets.size)
        when (kind) {
            TutorTaskKind.REVIEW -> require(topic == null && targets.size <= TutorPlanLimits.REVIEW_CHUNK &&
                minutes == targets.size)
            TutorTaskKind.DIAGNOSTIC, TutorTaskKind.PRACTICE -> require(topic != null &&
                targets.size <= TutorPlanLimits.QUESTION_CHUNK &&
                minutes == targets.size * TutorPlanLimits.QUESTION_MINUTES)
            TutorTaskKind.LESSON, TutorTaskKind.READING -> require(topic != null && targets.size == 1)
        }
    }
    fun key() = kind.name + ":" + (topic?.let { "${it.id}:${it.revision}" } ?: "-") + ":" +
        targets.joinToString(",") { "${it.id}:${it.revision}" } + ":$minutes"
}

class TutorPlanDate(val date: LocalDate, val zone: String) {
    init { ZoneId.of(zone) }
}

/** The input revision fingerprint and the event boundary belong to the same accepted snapshot. */
internal class TutorPlanBasis(val inputDigest: String, baselineEvents: Set<UUID>) {
    val baselineEvents = baselineEvents.toSet()
}

/** Each explicit confirmation creates a new immutable record. Prior dated revisions are retained. */
internal class TutorAcceptedPlan(val ordinal: Long, val date: TutorPlanDate, val budget: Int,
    val acceptedAt: Long, basis: TutorPlanBasis, tasks: List<TutorPlanTask>) : TutorRecord {
    val inputDigest = basis.inputDigest
    val baselineEvents = basis.baselineEvents
    val tasks = tasks.toList()
    init {
        require(ordinal > 0 && acceptedAt >= 0 && inputDigest.matches(Regex("[0-9a-f]{64}")))
        require(this.baselineEvents.size <= LearningLimits.MAX_RECORDS)
        validatePlanTasks(budget, this.tasks)
    }
}

internal class TutorPlanDisposition(val plan: UUID, val index: Int, val status: TutorTaskStatus,
    val deferredTo: LocalDate? = null) : TutorRecord {
    init {
        require(index in 0 until TutorPlanLimits.MAX_TASKS)
        require(status in setOf(TutorTaskStatus.COMPLETED, TutorTaskStatus.SKIPPED, TutorTaskStatus.DEFERRED))
        require((status == TutorTaskStatus.DEFERRED) == (deferredTo != null))
    }
}

internal fun validatePlanTasks(budget: Int, tasks: List<TutorPlanTask>) {
    require(budget in TutorLimits.MIN_MINUTES..TutorLimits.MAX_MINUTES)
    require(tasks.size <= TutorPlanLimits.MAX_TASKS && tasks.sumOf { it.minutes } <= budget)
    val targets = tasks.flatMap { it.targets }.map { it.id }
    require(targets.distinct().size == targets.size) { "Duplicate planned target" }
}

internal class TutorPlanReasons(val blocked: Int, val withoutMaterial: Int, val retained: Int, val omitted: Int)

class TutorPlanPreview internal constructor(val date: TutorPlanDate, val budget: Int, val inputDigest: String,
    tasks: List<TutorPlanTask>, choices: List<TutorPlanTask>, reasons: TutorPlanReasons) {
    val blocked = reasons.blocked
    val withoutMaterial = reasons.withoutMaterial
    val retained = reasons.retained
    val omittedOutstanding = reasons.omitted
    val tasks = tasks.toList()
    val choices = choices.toList()
    val unused get() = budget - tasks.sumOf { it.minutes }
}

class TutorPlanTaskView internal constructor(val index: Int, val task: TutorPlanTask,
    val status: TutorTaskStatus, val deferredTo: LocalDate?)
class TutorPlanView internal constructor(val ref: TutorRef, val ordinal: Long, val date: TutorPlanDate,
    val budget: Int, tasks: List<TutorPlanTaskView>) {
    val tasks = tasks.toList()
}
class TutorPlanWorkspace internal constructor(val current: TutorPlanView?, val history: List<TutorPlanView>,
    val suggestedMinutes: Int)

