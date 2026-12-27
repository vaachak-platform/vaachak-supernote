package org.vaachak.study.core.vault

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.util.UUID
import org.vaachak.study.core.ReaderEdition
import org.vaachak.study.core.ReaderSourceAnchor

/** Binary payload v1. Original payload codec reused within the private, unencrypted D03 snapshot. */
internal object LearningWire {
    private const val VERSION = 1
    private const val DECK = 1
    private const val CARD = 2
    private const val QUESTION = 3
    private const val REVIEW = 4
    private const val PRACTICE = 5
    private const val PENDING_PRACTICE = 9
    private const val READING_ANNOTATION = 10

    fun encode(content: LearningContent): ByteArray = when (content) {
        is ExamHeader, is ExamItem -> ExamWire.encode(content)
        is TutorRecord -> TutorWire.encode(content)
        else -> encodeLearning(content)
    }

    private fun encodeLearning(content: LearningContent): ByteArray {
        val buffer = ByteBuffer.allocate(LearningLimits.MAX_RECORD_BYTES)
        try {
            buffer.putInt(VERSION)
            val writer = LearningWriter(buffer)
            when (content) {
                is LearningDeck -> { buffer.putInt(DECK); writer.text(content.name) }
                is LearningCard -> { buffer.putInt(CARD); writer.card(content) }
                is QuestionDraft -> { buffer.putInt(QUESTION); writer.question(content) }
                is LearningReview -> { buffer.putInt(REVIEW); writer.review(content) }
                is PracticeItem -> { buffer.putInt(PRACTICE); writer.practice(content) }
                is ReadingAnnotation -> {
                    buffer.putInt(READING_ANNOTATION); writer.text(content.kind.name)
                    writer.text(content.title); writer.text(content.body); writer.text(content.excerpt); writer.source(content.source)
                }
                is PendingPracticeItem -> { buffer.putInt(PENDING_PRACTICE); writer.pendingPractice(content) }
                is ExamHeader, is ExamItem, is TutorRecord -> error("Payload dispatch failed")
            }
            return buffer.array().copyOf(buffer.position())
        } finally { buffer.array().fill(0) }
    }

    fun decode(bytes: ByteArray): LearningContent {
        require(bytes.size in Int.SIZE_BYTES..LearningLimits.MAX_RECORD_BYTES)
        val buffer = ByteBuffer.wrap(bytes)
        require(buffer.int == VERSION)
        val reader = LearningReader(buffer)
        val value = when (val type = buffer.int) {
            DECK -> LearningDeck(LearningRules.text(reader.text(), LearningLimits.NAME))
            CARD -> reader.card()
            QUESTION -> reader.question()
            REVIEW -> reader.review()
            PRACTICE -> reader.practice()
            READING_ANNOTATION -> ReadingAnnotation(ReadingAnnotation.Kind.valueOf(reader.text()), reader.text(),
                reader.text(), reader.text(), reader.source())
            PENDING_PRACTICE -> reader.pendingPractice()
            ExamWire.HEADER, ExamWire.ITEM -> ExamWire.decode(type, buffer)
            TutorWire.TYPE -> TutorWire.decode(buffer)
            else -> throw IllegalArgumentException("Unknown learning record")
        }
        require(!buffer.hasRemaining()) { "Trailing learning payload" }
        return value
    }
}

internal class LearningWriter(private val buffer: ByteBuffer) {
    fun text(value: String) {
        val encoded = Charsets.UTF_8.newEncoder().encode(CharBuffer.wrap(value))
        try { buffer.putInt(encoded.remaining()); buffer.put(encoded) }
        finally { if (encoded.hasArray()) encoded.array().fill(0) }
    }
    fun uuid(id: UUID) { buffer.putLong(id.mostSignificantBits); buffer.putLong(id.leastSignificantBits) }
    private fun schedule(value: CardSchedule) {
        buffer.putLong(value.dueAt); buffer.putInt(value.days); buffer.putLong(value.reviewedAt ?: -1)
    }
    fun source(value: ReaderSourceAnchor?) {
        buffer.putInt(if (value == null) 0 else 1)
        if (value != null) {
            text(value.edition.profileId); text(value.edition.documentId); text(value.edition.sha256)
            text(VaultNoteAnchors.encode(value))
        }
    }
    private fun indices(value: Set<Int>) { buffer.putInt(value.size); value.sorted().forEach { buffer.putInt(it) } }
    fun card(value: LearningCard) {
        uuid(value.deck); text(value.draft.front); text(value.draft.back); source(value.draft.source)
        schedule(value.schedule)
    }
    fun question(value: QuestionDraft) {
        text(value.topic); text(value.type.name); text(value.prompt)
        buffer.putInt(value.options.size); value.options.forEach(::text)
        indices(value.correct); text(value.explain); source(value.source)
    }
    fun review(value: LearningReview) {
        uuid(value.card); buffer.putLong(value.cardRevision); text(value.rating.name); buffer.putLong(value.at)
        buffer.putInt(LearningScheduler.VERSION); schedule(value.before); schedule(value.after)
    }
    fun pendingPractice(value: PendingPracticeItem) {
        uuid(value.attempt); buffer.putInt(value.position); buffer.putInt(value.count)
        uuid(value.questionEntry.id); buffer.putLong(value.questionEntry.revision); question(value.question)
        indices(value.selected); buffer.putInt(if (value.independent) 1 else 0); buffer.putInt(if (value.checked) 1 else 0)
    }
    fun practice(value: PracticeItem) {
        uuid(value.attempt); buffer.putInt(value.position); buffer.putInt(value.count)
        uuid(value.questionId); buffer.putLong(value.questionRevision); question(value.question)
        indices(value.selected); buffer.putLong(value.at)
    }
}

internal class LearningReader(private val buffer: ByteBuffer) {
    fun text(): String {
        val size = buffer.int
        require(size in 0..buffer.remaining())
        val view = buffer.slice().apply { limit(size) }
        val value = Charsets.UTF_8.newDecoder().decode(view).toString()
        buffer.position(buffer.position() + size)
        return value
    }
    fun uuid() = UUID(buffer.long, buffer.long).also { require(it != UUID(0, 0)) }
    private fun schedule(): CardSchedule {
        val due = buffer.long
        val days = buffer.int
        val at = buffer.long
        require(at >= -1)
        return CardSchedule(due, days, at.takeIf { it >= 0 })
    }
    fun source(): ReaderSourceAnchor? = when (buffer.int) {
        0 -> null
        1 -> VaultNoteAnchors.decode(ReaderEdition(text(), text(), text()), text())
        else -> throw IllegalArgumentException("Invalid source marker")
    }
    private fun indices(): Set<Int> {
        val size = buffer.int
        require(size in 0..LearningLimits.MAX_OPTIONS)
        val values = List(size) { buffer.int }
        require(values.distinct().size == size)
        return values.toSet()
    }
    fun card() = LearningCard(uuid(), LearningRules.card(CardDraft(text(), text(), source())), schedule())
    fun question(): QuestionDraft {
        val topic = text()
        val type = QuestionType.valueOf(text())
        val prompt = text()
        val count = buffer.int
        require(count in LearningLimits.MIN_OPTIONS..LearningLimits.MAX_OPTIONS)
        val choices = QuestionChoices(List(count) { text() }, indices())
        return LearningRules.question(QuestionDraft(topic, type, prompt, choices, text(), source()))
    }
    fun review(): LearningReview {
        val card = uuid()
        val revision = buffer.long
        val rating = CardRating.valueOf(text())
        val at = buffer.long
        require(revision > 0 && buffer.int == LearningScheduler.VERSION)
        val before = schedule()
        val after = schedule()
        val expected = LearningScheduler.next(before, rating, at)
        require(after.days == expected.days && after.dueAt == expected.dueAt && after.reviewedAt == expected.reviewedAt)
        return LearningReview(card, revision, rating, at, before, after)
    }
    fun pendingPractice(): PendingPracticeItem {
        val attempt = uuid(); val position = buffer.int; val count = buffer.int
        val entry = LearningEntry(uuid(), buffer.long, question())
        val selected = indices()
        val independent = buffer.int; val checked = buffer.int
        require(independent in 0..1 && checked in 0..1)
        return PendingPracticeItem(attempt, position, count, entry, independent == 1, selected, checked == 1)
    }
    fun practice(): PracticeItem {
        val attempt = uuid()
        val position = buffer.int
        val count = buffer.int
        val questionId = uuid()
        val revision = buffer.long
        require(count in 1..LearningLimits.MAX_BATCH && position in 0 until count && revision > 0)
        val question = question()
        val selected = indices()
        LearningRules.selection(question, selected)
        val at = buffer.long
        require(at >= 0 && selected.isNotEmpty())
        return PracticeItem(attempt, position, count, LearningEntry(questionId, revision, question), selected, at)
    }
}
