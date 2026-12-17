package org.vaachak.study.core.vault

internal const val TUTOR_EVIDENCE_WINDOW = 30L * 86_400_000L

/** Evidence is a projection of committed events, not another question bank or a combined score. */
internal class TutorEvidenceEngine(private val data: LearningSnapshot, private val now: Long) {
    private val records = data.tutorEntries()
    private val observations = tutorObservations(data)
    private val cards = data.cards.associateBy { it.id }
    private val questions = data.questions.associateBy { it.id }
    private val reviews = data.reviews.groupBy { (it.content as LearningReview).card }

    fun topic(entry: LearningEntry): TutorEvidence {
        val value = entry.content as TutorTopic
        val mapped = value.questions.filter { ref -> questions[ref.id]?.let(ref::matches) == true }
        val reset = records.mapNotNull { it.content as? TutorEvidenceReset }
            .filter { it.topic.matches(entry) }.maxOfOrNull { it.through } ?: -1L
        val mappedIds = value.questions.map(TutorRef::id).toSet()
        val relevant = observations.filter { it.question.id in mappedIds }
        val accepted = relevant.filter { eligible(it, entry, mapped, reset) }
        val latest = accepted.groupBy { it.question.id }.values.map { group ->
            group.maxWith(compareBy<TutorObservation> { it.at }.thenBy { it.attempt.toString() })
        }
        val understanding = TutorUnderstanding(latest.count { it.correct }, latest.size,
            latest.maxOfOrNull { it.at }, relevant.size - accepted.size, accepted.size - latest.size)
        return TutorEvidence(entry.ref(), coverage(entry), value.objectives.size, recall(entry), understanding,
            value.questions.size - mapped.size)
    }

    private fun eligible(value: TutorObservation, topic: LearningEntry, mapped: List<TutorRef>, reset: Long) =
        value.at in (now - TUTOR_EVIDENCE_WINDOW).coerceAtLeast(0)..now && value.at > reset &&
            (value.topic == null || value.topic.matches(topic)) &&
            mapped.any { it.id == value.question.id && it.revision == value.question.revision }

    private fun coverage(topic: LearningEntry): Int {
        val current = records.singleOrNull { (it.content as? TutorLesson)?.topic?.matches(topic) == true }
            ?: return 0
        val objectives = records.mapNotNull { it.content as? TutorLessonRun }.filter {
            it.frozen.topic.matches(topic) && it.lesson.matches(current) && it.state == TutorRunState.COMPLETED
        }.flatMap { run -> run.frozen.blocks.filterIndexed { index, _ -> run.steps[index].acknowledged }
            .map { it.objective } }.toSet()
        return (topic.content as TutorTopic).objectives.count { it.id in objectives }
    }

    private fun recall(topic: LearningEntry): List<TutorRecall> {
        val ids = records.mapNotNull { it.content as? TutorCardMapping }
            .singleOrNull { it.topic.matches(topic) }?.cards.orEmpty()
        return ids.mapNotNull { cards[it] }.map { entry ->
            val latest = reviews[entry.id].orEmpty().filter { (it.content as LearningReview).at <= now }
                .maxWithOrNull(compareBy<LearningEntry> { (it.content as LearningReview).at }
                    .thenBy { it.id.toString() })
            TutorRecall(entry.id, (latest?.content as? LearningReview)?.rating,
                (entry.content as LearningCard).schedule.dueAt <= now)
        }
    }
}

private fun tutorObservations(data: LearningSnapshot): List<TutorObservation> {
    val records = data.tutorEntries()
    val diagnostic = records.filter { (it.content as? TutorDiagnostic)?.submittedAt != null }.flatMap { entry ->
        val header = entry.content as TutorDiagnostic
        data.diagnosticItems(entry.id).map { it.content as TutorDiagnosticItem }.filter { it.selected.isNotEmpty() }
            .map { TutorObservation(it.question.ref(), entry.id, checkNotNull(header.submittedAt),
                it.selected == it.draft.correct, header.topic) }
    }
    val witnessed = records.mapNotNull { (it.content as? TutorPracticeWitness)?.attempt }.toSet()
    val practice = data.attempts.filterKeys { it in witnessed }.values.flatten().map { it.content as PracticeItem }
        .map { TutorObservation(it.questionEntry.ref(), it.attempt, it.at, it.correct) }
    // Older exam headers do not store submission time. Use the last persisted observation, not a fabricated time.
    val exams = data.examHeaders().filter { (it.content as ExamHeader).end != ExamEnd.CLOCK_UNAVAILABLE }.flatMap { e ->
        val at = (e.content as ExamHeader).timing.last.wall
        data.examItems(e.id).map { it.content as ExamItem }.filter { it.selected.isNotEmpty() }
            .map { TutorObservation(it.questionEntry.ref(), e.id, at, it.pointsCorrect) }
    }
    return diagnostic + practice + exams
}

internal fun TutorLedger.evidence(now: Long): List<TutorEvidence> {
    require(activeTutor(snapshot) == null)
    val engine = TutorEvidenceEngine(snapshot, now)
    return snapshot.tutorEntries().filter { it.content is TutorTopic }.map(engine::topic)
}

