package org.vaachak.study.core.vault

import java.nio.ByteBuffer
import java.util.UUID

/** Additive type 8 under the unchanged LearningWire v1 envelope. */
internal object TutorWire {
    const val TYPE = 8
    private const val VERSION = 1
    private const val SUBJECT = 1
    private const val TOPIC = 2
    private const val PREFERENCES = 3
    private const val LESSON = 4
    private const val LESSON_RUN = 5
    private const val DIAGNOSTIC = 6
    private const val DIAGNOSTIC_ITEM = 7

    fun encode(content: TutorRecord): ByteArray {
        val buffer = ByteBuffer.allocate(LearningLimits.MAX_RECORD_BYTES)
        try {
            buffer.putInt(VERSION).putInt(TYPE)
            val writer = TutorWriter(buffer)
            when (content) {
                is TutorSubject -> { buffer.putInt(SUBJECT); writer.text(content.name) }
                is TutorTopic -> { buffer.putInt(TOPIC); writer.topic(content) }
                is TutorPreferences -> { buffer.putInt(PREFERENCES); writer.preferences(content) }
                is TutorLesson -> { buffer.putInt(LESSON); writer.lesson(content) }
                is TutorLessonRun -> { buffer.putInt(LESSON_RUN); writer.run(content) }
                is TutorDiagnostic -> { buffer.putInt(DIAGNOSTIC); writer.diagnostic(content) }
                is TutorDiagnosticItem -> { buffer.putInt(DIAGNOSTIC_ITEM); writer.item(content) }
                else -> TutorPlanningWire.encode(buffer, content)
            }
            return buffer.array().copyOf(buffer.position())
        } catch (_: java.nio.BufferOverflowException) {
            throw IllegalArgumentException("Tutor record exceeds encrypted payload capacity")
        } finally { buffer.array().fill(0) }
    }

    fun decode(buffer: ByteBuffer): TutorRecord {
        val reader = TutorReader(buffer)
        return when (val type = buffer.int) {
            SUBJECT -> TutorSubject(reader.text())
            TOPIC -> reader.topic()
            PREFERENCES -> reader.preferences()
            LESSON -> reader.lesson()
            LESSON_RUN -> reader.run()
            DIAGNOSTIC -> reader.diagnostic()
            DIAGNOSTIC_ITEM -> reader.item()
            else -> TutorPlanningWire.decode(type, buffer)
        }
    }
}

private open class TutorWriteFields(protected val buffer: ByteBuffer) {
    protected val codec = LearningWriter(buffer)
    fun text(value: String) = codec.text(value)
    protected fun uuid(id: UUID) = codec.uuid(id)
    protected fun ref(value: TutorRef) { uuid(value.id); buffer.putLong(value.revision) }
    protected fun flag(value: Boolean) { buffer.putInt(if (value) 1 else 0) }
    protected fun selection(value: Set<Int>) { buffer.putInt(value.fold(0) { mask, index -> mask or (1 shl index) }) }
}

private class TutorWriter(buffer: ByteBuffer) : TutorWriteFields(buffer) {
    fun topic(value: TutorTopic) {
        uuid(value.subject); text(value.title); buffer.putInt(value.sequence)
        buffer.putInt(value.prerequisites.size); value.prerequisites.forEach(::uuid)
        buffer.putInt(value.objectives.size); value.objectives.forEach { uuid(it.id); text(it.label) }
        buffer.putInt(value.questions.size); value.questions.forEach(::ref)
        codec.source(value.source)
    }
    fun preferences(value: TutorPreferences) {
        flag(value.subject != null); value.subject?.let(::uuid)
        text(value.goal); text(value.language); text(value.level.name); text(value.pace.name)
        text(value.depth.name); buffer.putInt(value.minutes); text(value.hints.name)
        flag(value.goalDate != null); value.goalDate?.let { text(it.toString()) }
    }
    fun lesson(value: TutorLesson) {
        ref(value.topic); buffer.putInt(value.blocks.size)
        value.blocks.forEach { block ->
            text(block.kind.name); uuid(block.objective); text(block.text)
            buffer.putInt(block.hints.size); block.hints.forEach(::text)
            flag(block.example != null); block.example?.let(::text)
            flag(block.question != null); block.question?.let(::ref)
        }
    }
    fun run(value: TutorLessonRun) {
        ref(value.lesson); lesson(value.frozen)
        buffer.putInt(value.cursor); flag(value.override); flag(value.state == TutorRunState.COMPLETED)
        value.steps.forEachIndexed { index, step ->
            flag(step.acknowledged); buffer.putInt(step.hints); flag(step.revealed)
            selection(step.selected); flag(step.checked)
            value.questions[index]?.let { codec.question(it.content as QuestionDraft) }
        }
    }
    fun diagnostic(value: TutorDiagnostic) {
        ref(value.topic); buffer.putInt(value.count).putInt(value.cursor).putLong(value.submittedAt ?: -1L)
    }
    fun item(value: TutorDiagnosticItem) {
        uuid(value.diagnostic); buffer.putInt(value.position); ref(value.question.ref())
        codec.question(value.draft)
        // Fixed-width selection avoids additional storage growth after a diagnostic starts.
        selection(value.selected)
    }
}

private open class TutorReadFields(protected val buffer: ByteBuffer) {
    protected val codec = LearningReader(buffer)
    fun text(): String = codec.text()
    protected fun uuid() = codec.uuid()
    protected fun ref() = TutorRef(uuid(), buffer.long)
    protected fun flag() = when (buffer.int) {
        0 -> false
        1 -> true
        else -> throw IllegalArgumentException("Invalid Tutor flag")
    }
    protected fun count(max: Int) = buffer.int.also { require(it in 0..max) }
    protected fun selection(): Set<Int> {
        val mask = buffer.int
        require(mask >= 0 && mask ushr LearningLimits.MAX_OPTIONS == 0)
        return (0 until LearningLimits.MAX_OPTIONS).filter { mask and (1 shl it) != 0 }.toSet()
    }
}

private class TutorReader(buffer: ByteBuffer) : TutorReadFields(buffer) {
    fun topic(): TutorTopic {
        val subject = uuid()
        val title = text()
        val sequence = buffer.int
        val prerequisites = List(count(TutorLimits.PREREQUISITES)) { uuid() }
        val objectives = List(count(TutorLimits.OBJECTIVES)) { TutorObjective(uuid(), text()) }
        val questions = List(count(TutorLimits.QUESTIONS)) { ref() }
        return TutorTopic(
            subject, title, sequence, TutorTopicLinks(prerequisites, objectives, questions), codec.source(),
        )
    }
    fun preferences(): TutorPreferences {
        val subject = if (flag()) uuid() else null
        val goal = text()
        val language = text()
        val settings = TutorStudySettings(
            TutorLevel.valueOf(text()), TutorPace.valueOf(text()), TutorDepth.valueOf(text()),
            buffer.int, TutorHints.valueOf(text()),
        )
        val goalDate = if (flag()) java.time.LocalDate.parse(text()) else null
        return TutorPreferences(subject, goal, language, settings, goalDate)
    }
    fun lesson(): TutorLesson {
        val topic = ref()
        val blocks = List(count(TutorLimits.BLOCKS)) {
            val kind = TutorBlockKind.valueOf(text())
            val objective = uuid()
            val body = text()
            val hints = List(count(TutorLimits.HINTS)) { text() }
            val example = if (flag()) text() else null
            TutorBlock(kind, objective, body, hints, example, if (flag()) ref() else null)
        }
        return TutorLesson(topic, blocks)
    }
    fun run(): TutorLessonRun {
        val lesson = ref()
        val frozen = lesson()
        val cursor = buffer.int
        val override = flag()
        val state = if (flag()) TutorRunState.COMPLETED else TutorRunState.ACTIVE
        val questions = mutableMapOf<Int, LearningEntry>()
        val steps = frozen.blocks.mapIndexed { index, block ->
            val step = TutorStep(flag(), buffer.int, flag(), selection(), flag())
            block.question?.let { questions[index] = LearningEntry(it.id, it.revision, codec.question()) }
            step
        }
        return TutorLessonRun(lesson, frozen, TutorRunProgress(cursor, steps, questions), override, state)
    }
    fun diagnostic(): TutorDiagnostic {
        val topic = ref()
        val count = buffer.int
        val cursor = buffer.int
        val at = buffer.long
        require(at >= -1L)
        return TutorDiagnostic(topic, count, cursor, at.takeIf { it >= 0 })
    }
    fun item(): TutorDiagnosticItem {
        val diagnostic = uuid()
        val position = buffer.int
        val question = ref()
        val draft = codec.question()
        return TutorDiagnosticItem(
            diagnostic, position, LearningEntry(question.id, question.revision, draft), selection(),
        )
    }
}
