package org.vaachak.study.core.vault

import java.nio.ByteBuffer
import java.time.LocalDate
import java.util.UUID

/** Additive Tutor discriminators. Existing seven subtype encodings are untouched. */
internal object TutorPlanningWire {
    private const val CARD_MAPPING = 8
    private const val PRACTICE_WITNESS = 9
    private const val RESET = 10
    private const val PLAN = 11
    private const val DISPOSITION = 12

    fun encode(buffer: ByteBuffer, content: TutorRecord) {
        val writer = PlanWriter(buffer)
        when (content) {
            is TutorCardMapping -> {
                buffer.putInt(CARD_MAPPING); writer.ref(content.topic); writer.ids(content.cards)
            }
            is TutorPracticeWitness -> { buffer.putInt(PRACTICE_WITNESS); writer.uuid(content.attempt) }
            is TutorEvidenceReset -> {
                buffer.putInt(RESET); writer.ref(content.topic); buffer.putLong(content.through)
            }
            is TutorAcceptedPlan -> { buffer.putInt(PLAN); writer.plan(content) }
            is TutorPlanDisposition -> { buffer.putInt(DISPOSITION); writer.disposition(content) }
            else -> error("Unknown planning payload")
        }
    }

    fun decode(type: Int, buffer: ByteBuffer): TutorRecord {
        val reader = PlanReader(buffer)
        return when (type) {
            CARD_MAPPING -> TutorCardMapping(reader.ref(), reader.ids(TutorLimits.QUESTIONS))
            PRACTICE_WITNESS -> TutorPracticeWitness(reader.uuid())
            RESET -> TutorEvidenceReset(reader.ref(), buffer.long)
            PLAN -> reader.plan()
            DISPOSITION -> reader.disposition()
            else -> throw IllegalArgumentException("Unknown Tutor payload")
        }
    }
}

private class PlanWriter(private val buffer: ByteBuffer) {
    private val codec = LearningWriter(buffer)
    fun uuid(id: UUID) = codec.uuid(id)
    fun ref(ref: TutorRef) { uuid(ref.id); buffer.putLong(ref.revision) }
    fun ids(ids: Collection<UUID>) { buffer.putInt(ids.size); ids.forEach(::uuid) }
    private fun task(value: TutorPlanTask) {
        codec.text(value.kind.name); buffer.putInt(if (value.topic == null) 0 else 1)
        value.topic?.let(::ref)
        buffer.putInt(value.minutes).putInt(value.targets.size); value.targets.forEach(::ref)
    }
    fun plan(value: TutorAcceptedPlan) {
        buffer.putLong(value.ordinal).putLong(value.acceptedAt).putInt(value.budget)
        codec.text(value.date.date.toString()); codec.text(value.date.zone); codec.text(value.inputDigest)
        buffer.putInt(value.tasks.size); value.tasks.forEach(::task)
        ids(value.baselineEvents.sortedBy(UUID::toString))
    }
    fun disposition(value: TutorPlanDisposition) {
        uuid(value.plan); buffer.putInt(value.index); codec.text(value.status.name)
        codec.text(value.deferredTo?.toString().orEmpty())
    }
}

private class PlanReader(private val buffer: ByteBuffer) {
    private val codec = LearningReader(buffer)
    fun uuid() = codec.uuid()
    fun ref() = TutorRef(uuid(), buffer.long)
    private fun count(max: Int) = buffer.int.also { require(it in 0..max) }
    fun ids(max: Int) = List(count(max)) { uuid() }.also { require(it.distinct().size == it.size) }
    private fun task(): TutorPlanTask {
        val kind = TutorTaskKind.valueOf(codec.text())
        val topic = when (buffer.int) {
            0 -> null
            1 -> ref()
            else -> throw IllegalArgumentException("Invalid plan topic flag")
        }
        val minutes = buffer.int
        return TutorPlanTask(kind, topic, List(count(TutorPlanLimits.REVIEW_CHUNK)) { ref() }, minutes)
    }
    fun plan(): TutorAcceptedPlan {
        val ordinal = buffer.long
        val at = buffer.long
        val budget = buffer.int
        val date = TutorPlanDate(LocalDate.parse(codec.text()), codec.text())
        val digest = codec.text()
        val tasks = List(count(TutorPlanLimits.MAX_TASKS)) { task() }
        val basis = TutorPlanBasis(digest, ids(LearningLimits.MAX_RECORDS).toSet())
        return TutorAcceptedPlan(ordinal, date, budget, at, basis, tasks)
    }
    fun disposition() = TutorPlanDisposition(uuid(), buffer.int, TutorTaskStatus.valueOf(codec.text()),
        codec.text().takeIf { it.isNotEmpty() }?.let(LocalDate::parse))
}

internal fun validatePlanning(data: LearningSnapshot) {
    val records = data.tutorEntries().map { it.content }
    val maps = records.filterIsInstance<TutorCardMapping>()
    val resets = records.filterIsInstance<TutorEvidenceReset>()
    val witnesses = records.filterIsInstance<TutorPracticeWitness>()
    require(maps.map { it.topic.id }.distinct().size == maps.size)
    require(resets.map { it.topic.id }.distinct().size == resets.size)
    require(witnesses.map { it.attempt }.distinct().size == witnesses.size)
    require(witnesses.all { it.attempt in data.attempts })
    val plans = tutorPlans(data).associateBy { it.id }
    require(plans.values.map { (it.content as TutorAcceptedPlan).ordinal }.distinct().size == plans.size)
    val statuses = records.filterIsInstance<TutorPlanDisposition>()
    require(statuses.map { it.plan to it.index }.distinct().size == statuses.size)
    require(statuses.all { status -> (plans[status.plan]?.content as? TutorAcceptedPlan)?.tasks
        ?.indices?.contains(status.index) == true })
}
