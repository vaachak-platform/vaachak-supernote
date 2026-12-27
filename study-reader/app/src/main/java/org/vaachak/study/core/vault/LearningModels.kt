package org.vaachak.study.core.vault

import java.text.Normalizer
import java.util.Locale
import java.util.UUID
import org.vaachak.study.core.ReaderSourceAnchor

/** Private values have no generated content-bearing toString. All times are UTC epoch millis. */
object LearningLimits {
    const val MAX_RECORDS = 1500
    const val MAX_BATCH = 100
    const val MAX_IMPORT_BYTES = 256 * 1024
    const val MAX_RECORD_BYTES = 48 * 1024
    const val MAX_TOTAL_BYTES = 24L * 1024 * 1024
    const val NAME = 160
    const val TEXT = 4096
    const val OPTION = 1024
    const val MIN_OPTIONS = 2
    const val MAX_OPTIONS = 6
}

enum class CardRating { AGAIN, HARD, GOOD, EASY }
enum class QuestionType { SINGLE, MULTIPLE, TRUE_FALSE }

class CardSchedule(val dueAt: Long, val days: Int = 0, val reviewedAt: Long? = null) {
    init {
        require(dueAt >= 0 && days in 0..LearningScheduler.MAX_DAYS)
        require(reviewedAt == null || reviewedAt in 0..dueAt)
        require(reviewedAt != null || days == 0)
    }
}

object LearningScheduler {
    const val VERSION = 1
    const val MAX_DAYS = 365
    private const val DAY = 86_400_000L
    private const val AGAIN = 600_000L
    private const val HARD_NUMERATOR = 6
    private const val HARD_DENOMINATOR = 5
    private const val GOOD_MULTIPLIER = 2
    private const val EASY_MULTIPLIER = 3
    private const val GOOD_MIN = 3
    private const val EASY_MIN = 7

    fun next(previous: CardSchedule, rating: CardRating, now: Long): CardSchedule {
        require(now >= previous.dueAt && now >= (previous.reviewedAt ?: 0))
        val p = previous.days
        val days = when (rating) {
            CardRating.AGAIN -> 0
            CardRating.HARD -> maxOf(1, (HARD_NUMERATOR * p + HARD_DENOMINATOR - 1) / HARD_DENOMINATOR)
            CardRating.GOOD -> maxOf(GOOD_MIN, GOOD_MULTIPLIER * p)
            CardRating.EASY -> maxOf(EASY_MIN, EASY_MULTIPLIER * p)
        }.coerceAtMost(MAX_DAYS)
        return CardSchedule(Math.addExact(now, if (days == 0) AGAIN else days * DAY), days, now)
    }
}

sealed interface LearningContent
class LearningDeck(val name: String) : LearningContent

/** A private text note or exact selected passage; never a native ink object. */
class ReadingAnnotation(kind: Kind, title: String, body: String, excerpt: String,
                        val source: ReaderSourceAnchor?) : LearningContent {
    enum class Kind { NOTE, HIGHLIGHT }
    val kind = kind
    val title = LearningRules.text(title, LearningLimits.NAME)
    val body = if (kind == Kind.NOTE) LearningRules.text(body, LearningLimits.TEXT) else body.also { require(it.isEmpty()) }
    val excerpt = if (source == null) excerpt.also { require(it.isEmpty() && kind == Kind.NOTE) }
                  else LearningRules.text(excerpt, LearningLimits.TEXT)
    init {
        when (source) {
            null -> Unit
            is ReaderSourceAnchor.Pdf -> {
                val locator = requireNotNull(source.glyphRange)
                require(locator.startsWith("pdf-glyph-v1:") && locator.split(':', limit = 5).last() == this.excerpt)
            }
            is ReaderSourceAnchor.Epub -> require(dev.jraghavan.inkread.StudyEpubRange.validSelection(source.locator))
        }
    }
}
class CardDraft(val front: String, val back: String, val source: ReaderSourceAnchor? = null)
class LearningCard(val deck: UUID, val draft: CardDraft, val schedule: CardSchedule) : LearningContent
class QuestionChoices(options: List<String>, correct: Set<Int>) {
    val options = options.toList()
    val correct = correct.toSet()
}
class QuestionDraft(
    val topic: String, val type: QuestionType, val prompt: String,
    choices: QuestionChoices, val explain: String,
    val source: ReaderSourceAnchor? = null,
) : LearningContent {
    val options = choices.options.toList()
    val correct = choices.correct.toSet()
}
class LearningReview(val card: UUID, val cardRevision: Long, val rating: CardRating, val at: Long,
                     val before: CardSchedule, val after: CardSchedule) : LearningContent
class PracticeItem(val attempt: UUID, val position: Int, val count: Int, val questionEntry: LearningEntry,
                   selected: Set<Int>, val at: Long) : LearningContent {
    val questionId get() = questionEntry.id
    val questionRevision get() = questionEntry.revision
    val question get() = questionEntry.content as QuestionDraft
    val selected = selected.toSet()
    val correct get() = selected == question.correct
}
class LearningEntry(val id: UUID, val revision: Long, val content: LearningContent) {
    init { require(id != UUID(0, 0) && revision > 0) }
}
class LearningSnapshot internal constructor(entries: List<LearningEntry>) {
    val entries = entries.toList()
    val readingAnnotations get() = entries.filter { it.content is ReadingAnnotation }
    val decks get() = entries.filter { it.content is LearningDeck }
    val cards get() = entries.filter { it.content is LearningCard }
    val questions get() = entries.filter { it.content is QuestionDraft }
    val reviews get() = entries.filter { it.content is LearningReview }
    val attempts get() = entries.filter { it.content is PracticeItem }.groupBy { (it.content as PracticeItem).attempt }
    fun due(now: Long, deck: UUID? = null) = cards.filter {
        val card = it.content as LearningCard
        card.schedule.dueAt <= now && (deck == null || card.deck == deck)
    }.sortedWith(compareBy<LearningEntry> { (it.content as LearningCard).schedule.dueAt }.thenBy { it.id.toString() })
}

internal object LearningRules {
    fun normalized(value: String) = Normalizer.normalize(value.trim(), Normalizer.Form.NFKC).lowercase(Locale.ROOT)

    fun text(value: String, limit: Int): String {
        val clean = value.trim()
        require(clean.isNotEmpty() && clean.length <= limit) { "Invalid learning field length" }
        require(clean.none { it == '\u0000' }) { "Invalid learning field" }
        val bytes = Charsets.UTF_8.newEncoder().encode(java.nio.CharBuffer.wrap(clean))
        try { require(bytes.remaining() <= limit) { "Invalid learning field size" } }
        finally { if (bytes.hasArray()) bytes.array().fill(0) }
        return clean
    }

    fun card(draft: CardDraft) = CardDraft(text(draft.front, LearningLimits.TEXT),
        text(draft.back, LearningLimits.TEXT), draft.source)

    fun question(draft: QuestionDraft): QuestionDraft {
        val options = draft.options.map { text(it, LearningLimits.OPTION) }
        require(options.size in LearningLimits.MIN_OPTIONS..LearningLimits.MAX_OPTIONS)
        require(options.map(::normalized).toSet().size == options.size) { "Duplicate options" }
        require(draft.correct.isNotEmpty() && draft.correct.all { it in options.indices })
        when (draft.type) {
            QuestionType.SINGLE -> require(draft.correct.size == 1)
            QuestionType.MULTIPLE -> Unit
            QuestionType.TRUE_FALSE -> require(options == listOf("True", "False") && draft.correct.size == 1)
        }
        return QuestionDraft(text(draft.topic, LearningLimits.NAME), draft.type,
            text(draft.prompt, LearningLimits.TEXT), QuestionChoices(options, draft.correct),
            text(draft.explain, LearningLimits.TEXT), draft.source)
    }

    fun selection(question: QuestionDraft, selected: Set<Int>) {
        require(selected.all { it in question.options.indices })
        require(question.type == QuestionType.MULTIPLE || selected.size <= 1)
    }
}
