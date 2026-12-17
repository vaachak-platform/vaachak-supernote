package org.vaachak.study.core.vault

import java.util.UUID

/** Additional learning payloads; no independent permission authority. */
internal class TutorCardMapping(val topic: TutorRef, cards: List<UUID>) : TutorRecord {
    val cards = cards.toList()
    init { require(this.cards.size <= TutorLimits.QUESTIONS && this.cards.distinct().size == this.cards.size) }
}

/** Only newly committed first-response practice receives this provenance witness. */
internal class TutorPracticeWitness(val attempt: UUID) : TutorRecord

internal class TutorEvidenceReset(val topic: TutorRef, val through: Long) : TutorRecord {
    init { require(through >= 0) }
}

enum class TutorAssessment { NOT_ASSESSED, LIMITED, REVISIT, CONSOLIDATE, STRONG }

class TutorUnderstanding internal constructor(val correct: Int, val total: Int, val observedAt: Long?,
    val excluded: Int, val duplicates: Int) {
    val percentage get() = if (total == 0) null else correct * PERCENT / total
    val assessment get() = when {
        total == 0 -> TutorAssessment.NOT_ASSESSED
        total < MIN_SAMPLE -> TutorAssessment.LIMITED
        correct * PERCENT < total * REVISIT -> TutorAssessment.REVISIT
        correct * PERCENT < total * STRONG -> TutorAssessment.CONSOLIDATE
        else -> TutorAssessment.STRONG
    }
    private companion object {
        const val MIN_SAMPLE = 5
        const val PERCENT = 100
        const val REVISIT = 60
        const val STRONG = 80
    }
}

class TutorRecall internal constructor(val card: UUID, val rating: CardRating?, val due: Boolean)
class TutorEvidence internal constructor(val topic: TutorRef, val acknowledged: Int, val objectives: Int,
    val recall: List<TutorRecall>, val understanding: TutorUnderstanding, val staleMappings: Int)

internal class TutorObservation(val question: TutorRef, val attempt: UUID, val at: Long, val correct: Boolean,
    val topic: TutorRef? = null)
