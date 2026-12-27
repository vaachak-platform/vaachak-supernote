package org.vaachak.study.core.vault

import java.util.UUID

/** In-memory transaction plan; persist the complete delta or none of it. */
internal open class LearningMutations(initial: List<LearningEntry>) {
    protected val records = initial.associateBy { it.id }.toMutableMap()
    val snapshot get() = LearningSnapshot(records.values.sortedBy { it.id.toString() })

    fun get(id: UUID, expected: Long): LearningEntry {
        val value = records[id] ?: throw VaultReferenceUnavailable()
        if (value.revision != expected) throw VaultConflict()
        return value
    }

    protected fun add(content: LearningContent): LearningEntry {
        require(records.size < LearningLimits.MAX_RECORDS) { "Learning capacity reached" }
        val entry = LearningEntry(UUID.randomUUID(), 1, content)
        check(records.put(entry.id, entry) == null)
        return entry
    }

    protected fun replace(old: LearningEntry, content: LearningContent) {
        records[old.id] = LearningEntry(old.id, Math.addExact(old.revision, 1), content)
    }

    fun readingAnnotation(value: ReadingAnnotation, previous: LearningEntry? = null) {
        if (previous == null) {
            // Identical native selections have a single passage record, even on repeated highlight.
            if (value.kind == ReadingAnnotation.Kind.HIGHLIGHT && snapshot.readingAnnotations.any {
                val prior = it.content as ReadingAnnotation
                prior.kind == value.kind && prior.source == value.source && prior.excerpt == value.excerpt
            }) return
            add(value)
        } else {
            val old = get(previous.id, previous.revision)
            val prior = old.content as? ReadingAnnotation ?: throw VaultReferenceUnavailable()
            require(prior.kind == value.kind && prior.source == value.source && prior.excerpt == value.excerpt)
            replace(old, value)
        }
    }

    fun deck(name: String, previous: LearningEntry? = null) {
        val clean = LearningRules.text(name, LearningLimits.NAME)
        require(snapshot.decks.none { it.id != previous?.id &&
            LearningRules.normalized((it.content as LearningDeck).name) == LearningRules.normalized(clean) }) {
            "Duplicate deck name"
        }
        if (previous == null) add(LearningDeck(clean)) else {
            val old = get(previous.id, previous.revision)
            require(old.content is LearningDeck)
            replace(old, LearningDeck(clean))
        }
    }

    fun card(deck: UUID, draft: CardDraft, now: Long, previous: LearningEntry? = null, reset: Boolean = false) {
        require(records[deck]?.content is LearningDeck) { "Deck unavailable" }
        val clean = LearningRules.card(draft)
        require(snapshot.cards.none {
            it.id != previous?.id && duplicateCard(it.content as LearningCard, deck, clean)
        }) {
            "Duplicate card front"
        }
        if (previous == null) add(LearningCard(deck, clean, CardSchedule(now)))
        else editCard(previous, deck, clean, now, reset)
    }

    private fun editCard(previous: LearningEntry, deck: UUID, draft: CardDraft, now: Long, reset: Boolean) {
        val old = get(previous.id, previous.revision)
        val card = old.content as? LearningCard ?: throw VaultReferenceUnavailable()
        require(card.draft.source == draft.source) { "Source cannot change" }
        replace(old, LearningCard(deck, draft, if (reset) CardSchedule(now) else card.schedule))
    }

    private fun duplicateCard(card: LearningCard, deck: UUID, draft: CardDraft) =
        card.deck == deck && LearningRules.normalized(card.draft.front) == LearningRules.normalized(draft.front)

    fun question(draft: QuestionDraft, previous: LearningEntry? = null) {
        val clean = LearningRules.question(draft)
        require(snapshot.questions.none { it.id != previous?.id && LearningRules.normalized(
            (it.content as QuestionDraft).prompt) == LearningRules.normalized(clean.prompt) }) { "Duplicate prompt" }
        if (previous == null) add(clean) else {
            val old = get(previous.id, previous.revision)
            val question = old.content as? QuestionDraft ?: throw VaultReferenceUnavailable()
            require(question.source == clean.source) { "Source cannot change" }
            replace(old, clean)
        }
    }

    fun rate(id: UUID, expected: Long, rating: CardRating, now: Long) {
        val old = get(id, expected)
        val card = old.content as? LearningCard ?: throw VaultReferenceUnavailable()
        val next = LearningScheduler.next(card.schedule, rating, now)
        add(LearningReview(id, old.revision, rating, now, card.schedule, next))
        replace(old, LearningCard(card.deck, card.draft, next))
    }

    fun delete(id: UUID, expected: Long) {
        val value = get(id, expected)
        require(value.content is LearningDeck || value.content is LearningCard || value.content is QuestionDraft || value.content is ReadingAnnotation)
        if (value.content is LearningDeck && snapshot.cards.any { (it.content as LearningCard).deck == id }) {
            throw VaultNotebookNotEmpty()
        }
        records.remove(id)
    }

}

internal class LearningLedger(initial: List<LearningEntry>) : LearningMutations(initial) {
    fun finish(attempt: UUID, questions: List<LearningEntry>, answers: List<Set<Int>>, now: Long,
               independent: Boolean = false) {
        require(questions.size in 1..LearningLimits.MAX_BATCH && answers.size == questions.size)
        require(questions.map { it.id }.distinct().size == questions.size)
        require(attempt !in snapshot.attempts) { "Attempt already recorded" }
        val witnessCount = if (independent) 1 else 0
        require(records.size + questions.size + witnessCount <= LearningLimits.MAX_RECORDS) {
            "Learning capacity reached"
        }
        questions.forEachIndexed { index, entry ->
            val question = entry.content as? QuestionDraft ?: throw VaultReferenceUnavailable()
            LearningRules.selection(question, answers[index])
            require(answers[index].isNotEmpty()) { "Incomplete practice" }
            add(PracticeItem(attempt, index, questions.size, entry, answers[index], now))
        }
        if (independent) add(TutorPracticeWitness(attempt))
    }

    fun deleteAttempt(id: UUID) {
        val items = snapshot.attempts[id] ?: throw VaultReferenceUnavailable()
        items.forEach { records.remove(it.id) }
        records.values.filter { (it.content as? TutorPracticeWitness)?.attempt == id }
            .forEach { records.remove(it.id) }
    }
}
