package org.vaachak.study.core.vault

/** Materials exposed only after protected admission. */
class TutorWorkspaceMaterials internal constructor(val questions: List<LearningEntry>, val cards: List<LearningEntry>,
    val cardMappings: Map<java.util.UUID, List<java.util.UUID>>)

/** Discover saved work after reopening. Active sessions expose only the redacted projection. */
sealed interface TutorWorkspace {
    class Browse(val subjects: List<LearningEntry>, val topics: List<LearningEntry>,
                 val preferences: List<LearningEntry>, val lessons: List<LearningEntry>,
                 materials: TutorWorkspaceMaterials, val history: TutorHistory) : TutorWorkspace {
        val questions = materials.questions
        val cards = materials.cards
        val cardMappings = materials.cardMappings
        val completed get() = history.completed
    }
    class Lesson(val view: TutorLessonView) : TutorWorkspace
    class Diagnostic(val view: TutorDiagnosticView) : TutorWorkspace
}

internal fun activeTutor(data: LearningSnapshot) = data.tutorEntries().singleOrNull {
    when (val content = it.content) {
        is TutorLessonRun -> content.state == TutorRunState.ACTIVE
        is TutorDiagnostic -> content.submittedAt == null
        else -> false
    }
}

internal fun TutorLedger.workspace(): TutorWorkspace {
    val data = snapshot
    val active = activeTutor(data)
    if (active != null) return when (active.content) {
        is TutorLessonRun -> TutorWorkspace.Lesson(lessonView(active.ref()))
        is TutorDiagnostic -> TutorWorkspace.Diagnostic(diagnosticView(active.ref()))
        else -> error("Invalid Tutor session")
    }
    val records = data.tutorEntries()
    val mappings = records.mapNotNull { it.content as? TutorCardMapping }.filter { mapping ->
        records.any { mapping.topic.matches(it) && it.content is TutorTopic }
    }.associate { it.topic.id to it.cards }
    val materials = TutorWorkspaceMaterials(data.questions, data.cards, mappings)
    return TutorWorkspace.Browse(records.filter { it.content is TutorSubject },
        records.filter { it.content is TutorTopic }, records.filter { it.content is TutorPreferences },
        records.filter { it.content is TutorLesson }, materials, history())
}
