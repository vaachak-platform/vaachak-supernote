package org.vaachak.study.core.vault

/** Only submitted attempts appear here. No answer keys in browse summaries. */
class TutorDiagnosticSummary internal constructor(entry: LearningEntry, val score: ExamScore) {
    private val header = entry.content as TutorDiagnostic
    val ref = entry.ref()
    val topic = header.topic
    val submittedAt = checkNotNull(header.submittedAt)
}

class TutorHistory internal constructor(val completed: List<TutorRef>,
    val diagnostics: List<TutorDiagnosticSummary>, private val prior: List<TutorRef>) {
    fun repeatedQuestions(questions: List<TutorRef>): Int = questions.count { question ->
        prior.any { it.id == question.id && it.revision == question.revision }
    }
}

internal fun LearningSnapshot.submittedDiagnostics() = tutorEntries().filter {
    (it.content as? TutorDiagnostic)?.submittedAt != null
}.sortedWith(compareBy<LearningEntry> { (it.content as TutorDiagnostic).submittedAt }.thenBy { it.id.toString() })

internal fun LearningSnapshot.priorDiagnosticQuestions(current: LearningEntry? = null): List<TutorRef> {
    val submitted = submittedDiagnostics()
    val before = if (current == null || (current.content as TutorDiagnostic).submittedAt == null) submitted
        else submitted.takeWhile { it.id != current.id }
    val ids = before.map { it.id }.toSet()
    return tutorEntries().mapNotNull { (it.content as? TutorDiagnosticItem)?.takeIf { item -> item.diagnostic in ids } }
        .map { it.question.ref() }.distinctBy { it.id to it.revision }
}

internal fun TutorLedger.history(): TutorHistory {
    val records = snapshot.tutorEntries()
    val summaries = snapshot.submittedDiagnostics().asReversed().map { entry ->
        TutorDiagnosticSummary(entry, checkNotNull(diagnosticView(entry.ref()).score))
    }
    return TutorHistory(records.filter { it.content is TutorLessonRun || it.content is TutorDiagnostic }
        .map { it.ref() }, summaries, snapshot.priorDiagnosticQuestions())
}
