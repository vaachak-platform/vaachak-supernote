package org.vaachak.study.core.vault

import java.util.UUID

/** A ledger is constructed within the serialized local learning transaction. */
internal abstract class TutorCurriculumLedger(initial: List<LearningEntry>) : LearningMutations(initial) {
    init { require(LearningSnapshot(initial).activeExam() == null) }

    protected inline fun <reified T : TutorRecord> existing(ref: TutorRef): LearningEntry =
        get(ref.id, ref.revision).also { require(it.content is T) }

    protected fun put(old: LearningEntry?, value: TutorRecord): LearningEntry {
        if (old == null) return add(value)
        replace(old, value)
        return records.getValue(old.id)
    }

    fun subject(name: String, previous: TutorRef? = null): TutorRef {
        val entry = put(previous?.let { existing<TutorSubject>(it) }, TutorSubject(name))
        validateTutor(snapshot)
        return entry.ref()
    }

    fun topic(value: TutorTopic, previous: TutorRef? = null): TutorRef {
        val old = previous?.let { existing<TutorTopic>(it) }
        require(old == null || (old.content as TutorTopic).subject == value.subject)
        value.questions.forEach { require(get(it.id, it.revision).content is QuestionDraft) }
        val entry = put(old, value)
        validateTutor(snapshot)
        return entry.ref()
    }

    fun importTopics(values: List<TutorTopic>): List<TutorRef> {
        require(values.size in 1..TutorLimits.TOPICS)
        require(values.map { it.subject }.distinct().size == 1)
        return values.map { topic(it) }
    }

    fun preferences(value: TutorPreferences, previous: TutorRef? = null): TutorRef {
        val old = previous?.let { existing<TutorPreferences>(it) }
        require(old == null || (old.content as TutorPreferences).subject == value.subject)
        val entry = put(old, value)
        validateTutor(snapshot)
        return entry.ref()
    }

    fun lesson(value: TutorLesson, previous: TutorRef? = null): TutorRef {
        val topic = existing<TutorTopic>(value.topic).content as TutorTopic
        require(value.blocks.map { it.objective }.toSet() == topic.objectives.map { it.id }.toSet())
        val old = previous?.let { existing<TutorLesson>(it) }
        require(old == null || (old.content as TutorLesson).topic.id == value.topic.id)
        val questions = lessonQuestions(value)
        val entry = put(old, value)
        // Ensure a frozen session can fit before committing the authored lesson.
        val run = newLessonRun(entry.ref(), value, questions, false)
        TutorWire.encode(run).fill(0)
        validateTutor(snapshot)
        return entry.ref()
    }

    protected fun lessonQuestions(value: TutorLesson): Map<Int, LearningEntry> =
        value.blocks.mapIndexedNotNull { index, block ->
            block.question?.let { ref ->
                index to get(ref.id, ref.revision).also { require(it.content is QuestionDraft) }
            }
        }.toMap()

    fun remove(ref: TutorRef) {
        val entry = get(ref.id, ref.revision)
        when (entry.content) {
            is TutorSubject, is TutorTopic, is TutorPreferences, is TutorLesson -> records.remove(entry.id)
            else -> throw IllegalArgumentException("Use explicit session or history action")
        }
        validateTutor(snapshot)
    }
}

internal abstract class TutorLessonLedger(initial: List<LearningEntry>) : TutorCurriculumLedger(initial) {
    fun blockers(topic: TutorRef): List<UUID> {
        val entry = existing<TutorTopic>(topic)
        val completed = snapshot.tutorEntries().mapNotNull { it.content as? TutorLessonRun }
            .filter { it.state == TutorRunState.COMPLETED }.map { it.frozen.topic }
        return TutorGraph(snapshot.tutorEntries()).blockers(entry, completed)
    }

    fun startLesson(lesson: TutorRef, override: Boolean): TutorLessonView {
        require(activeTutor(snapshot) == null)
        val content = existing<TutorLesson>(lesson).content as TutorLesson
        val blocked = blockers(content.topic)
        require(blocked.isEmpty() || override) { "Prerequisites incomplete" }
        val run = newLessonRun(lesson, content, lessonQuestions(content), blocked.isNotEmpty())
        val entry = add(run)
        return TutorLessonView(entry, run)
    }

    fun lessonView(ref: TutorRef): TutorLessonView {
        val entry = existing<TutorLessonRun>(ref)
        return TutorLessonView(entry, entry.content as TutorLessonRun)
    }

    fun lessonAction(ref: TutorRef, action: TutorLessonAction): TutorLessonView {
        val entry = existing<TutorLessonRun>(ref)
        val run = entry.content as TutorLessonRun
        require(run.state == TutorRunState.ACTIVE)
        val next = advanceLesson(run, action)
        return TutorLessonView(put(entry, next), next)
    }

    fun discardLesson(ref: TutorRef) {
        val entry = existing<TutorLessonRun>(ref)
        require((entry.content as TutorLessonRun).state == TutorRunState.ACTIVE)
        records.remove(entry.id)
    }
}

internal class TutorLedger(initial: List<LearningEntry>) : TutorPlanningLedger(initial) {
    fun startDiagnostic(topic: TutorRef, selection: List<TutorRef>? = null): TutorDiagnosticView {
        require(activeTutor(snapshot) == null)
        val value = existing<TutorTopic>(topic).content as TutorTopic
        require(blockers(topic).isEmpty()) { "Prerequisites incomplete" }
        val chosen = selection ?: value.questions
        require(chosen.all { ref -> value.questions.any { sameRef(it, ref) } })
        require(chosen.map { it.id }.distinct().size == chosen.size)
        val questions = chosen.map { get(it.id, it.revision).also { entry ->
            require(entry.content is QuestionDraft)
        } }.sortedBy { it.id.toString() }
        require(questions.isNotEmpty()) { "No eligible questions" }
        require(records.size + questions.size + 1 <= LearningLimits.MAX_RECORDS)
        val header = add(TutorDiagnostic(topic, questions.size, 0, null))
        questions.forEachIndexed { position, question ->
            add(TutorDiagnosticItem(header.id, position, question, emptySet()))
        }
        return diagnosticView(header.ref())
    }

    fun diagnosticView(ref: TutorRef): TutorDiagnosticView {
        val header = existing<TutorDiagnostic>(ref)
        return TutorDiagnosticView(header, diagnosticItems(header.id), snapshot.priorDiagnosticQuestions(header))
    }

    private fun diagnosticItems(id: UUID) = snapshot.diagnosticItems(id).map { it.content as TutorDiagnosticItem }

    fun diagnosticAnswer(ref: TutorRef, selected: Set<Int>, nextCursor: Int): TutorDiagnosticView {
        val header = existing<TutorDiagnostic>(ref)
        val content = header.content as TutorDiagnostic
        require(content.submittedAt == null && nextCursor in 0 until content.count)
        val row = snapshot.diagnosticItems(header.id)[content.cursor]
        val item = row.content as TutorDiagnosticItem
        replace(row, TutorDiagnosticItem(item.diagnostic, item.position, item.question, selected))
        val next = put(header, TutorDiagnostic(content.topic, content.count, nextCursor, null))
        return diagnosticView(next.ref())
    }

    fun submitDiagnostic(ref: TutorRef, now: Long): TutorDiagnosticView {
        val header = records[ref.id] ?: throw VaultReferenceUnavailable()
        val content = diagnosticContent(header)
        if (content.submittedAt != null) return diagnosticView(header.ref())
        if (header.revision != ref.revision) throw VaultConflict()
        val next = put(header, TutorDiagnostic(content.topic, content.count, content.cursor, now))
        return diagnosticView(next.ref())
    }

    fun removeCompleted(ref: TutorRef) {
        val entry = get(ref.id, ref.revision)
        when (val content = entry.content) {
            is TutorDiagnostic -> {
                require(content.submittedAt != null)
                snapshot.diagnosticItems(entry.id).forEach { records.remove(it.id) }
            }
            is TutorLessonRun -> require(content.state == TutorRunState.COMPLETED)
            else -> throw IllegalArgumentException("Not a completed Tutor session")
        }
        records.remove(entry.id)
    }

    fun discardDiagnostic(ref: TutorRef) {
        val entry = existing<TutorDiagnostic>(ref)
        require((entry.content as TutorDiagnostic).submittedAt == null)
        snapshot.diagnosticItems(entry.id).forEach { records.remove(it.id) }
        records.remove(entry.id)
    }

    private fun diagnosticContent(header: LearningEntry): TutorDiagnostic =
        header.content as? TutorDiagnostic ?: throw VaultReferenceUnavailable()
}

private fun newLessonRun(
    ref: TutorRef, lesson: TutorLesson, questions: Map<Int, LearningEntry>, override: Boolean,
) = TutorLessonRun(
    ref, lesson, TutorRunProgress(0, List(lesson.blocks.size) { TutorStep() }, questions),
    override, TutorRunState.ACTIVE,
)

internal fun LearningEntry.ref() = TutorRef(id, revision)
