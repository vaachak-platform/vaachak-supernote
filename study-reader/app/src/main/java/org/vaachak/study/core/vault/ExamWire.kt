package org.vaachak.study.core.vault

import java.nio.ByteBuffer
import java.util.UUID

/** Additive payload types 6 and 7; the five v1 learning types remain byte-for-byte unchanged. */
internal object ExamWire {
    const val HEADER = 6
    const val ITEM = 7
    private const val VERSION = 1

    fun encode(content: LearningContent): ByteArray {
        val buffer = ByteBuffer.allocate(LearningLimits.MAX_RECORD_BYTES)
        try {
            buffer.putInt(VERSION)
            when (content) {
                is ExamHeader -> { buffer.putInt(HEADER); ExamWireWriter(buffer).header(content) }
                is ExamItem -> { buffer.putInt(ITEM); ExamWireWriter(buffer).item(content) }
                else -> error("Not an examination payload")
            }
            return buffer.array().copyOf(buffer.position())
        } finally { buffer.array().fill(0) }
    }

    fun decode(type: Int, buffer: ByteBuffer): LearningContent = when (type) {
        HEADER -> ExamWireReader(buffer).header()
        ITEM -> ExamWireReader(buffer).item()
        else -> error("Invalid examination payload type")
    }

}

private class ExamWireWriter(private val buffer: ByteBuffer) {
    fun header(value: ExamHeader) {
        buffer.putInt(value.rules.count).putInt(value.rules.minutes).putInt(value.rules.penalty)
        moment(value.timing.start); moment(value.timing.last)
        buffer.putInt(value.position).putInt(endCode(value.end))
    }

    fun item(value: ExamItem) {
        uuid(value.exam); buffer.putInt(value.position)
        uuid(value.questionEntry.id); buffer.putLong(value.questionEntry.revision)
        val question = LearningWire.encode(value.question)
        try { buffer.putInt(question.size); buffer.put(question) } finally { question.fill(0) }
        buffer.putInt(value.selected.size); value.selected.sorted().forEach { buffer.putInt(it) }
        buffer.putInt(if (value.flagged) 1 else 0)
    }

    private fun moment(value: ExamMoment) {
        buffer.putLong(value.wall).putLong(value.elapsed).putInt(value.boot)
    }
    private fun uuid(id: UUID) { buffer.putLong(id.mostSignificantBits).putLong(id.leastSignificantBits) }
}

private class ExamWireReader(private val buffer: ByteBuffer) {
    fun header(): ExamHeader {
        val rules = ExamRules(buffer.int, buffer.int, buffer.int)
        val timing = ExamTiming(moment(), moment())
        val position = buffer.int
        return ExamHeader(rules, timing, position, decodeEnd(buffer.int))
    }

    fun item(): ExamItem {
        val exam = uuid()
        val position = buffer.int
        val id = uuid()
        val revision = buffer.long
        val question = question()
        val count = buffer.int
        require(count in 0..LearningLimits.MAX_OPTIONS)
        val selected = List(count) { buffer.int }.toSet()
        require(selected.size == count)
        val flag = buffer.int
        require(flag in 0..1)
        return ExamItem(exam, position, LearningEntry(id, revision, question), selected, flag == 1)
    }

    private fun question(): QuestionDraft {
        val size = buffer.int
        require(size in (2 * Int.SIZE_BYTES)..buffer.remaining())
        val bytes = ByteArray(size).also { buffer.get(it) }
        try {
            val prefix = ByteBuffer.wrap(bytes)
            require(prefix.int == QUESTION_VERSION && prefix.int == QUESTION_TAG)
            return LearningWire.decode(bytes) as QuestionDraft
        } finally { bytes.fill(0) }
    }

    private fun moment() = ExamMoment(buffer.long, buffer.long, buffer.int)
    private fun uuid() = UUID(buffer.long, buffer.long)

    private companion object {
        const val QUESTION_VERSION = 1
        const val QUESTION_TAG = 3
    }
}

private const val WIRE_ACTIVE = 0
private const val WIRE_SUBMITTED = 1
private const val WIRE_EXPIRED = 2
private const val WIRE_CLOCK_UNAVAILABLE = 3

private fun endCode(end: ExamEnd) = when (end) {
    ExamEnd.ACTIVE -> WIRE_ACTIVE
    ExamEnd.SUBMITTED -> WIRE_SUBMITTED
    ExamEnd.EXPIRED -> WIRE_EXPIRED
    ExamEnd.CLOCK_UNAVAILABLE -> WIRE_CLOCK_UNAVAILABLE
}

private fun decodeEnd(code: Int) = when (code) {
    WIRE_ACTIVE -> ExamEnd.ACTIVE
    WIRE_SUBMITTED -> ExamEnd.SUBMITTED
    WIRE_EXPIRED -> ExamEnd.EXPIRED
    WIRE_CLOCK_UNAVAILABLE -> ExamEnd.CLOCK_UNAVAILABLE
    else -> throw IllegalArgumentException("Invalid examination status")
}
