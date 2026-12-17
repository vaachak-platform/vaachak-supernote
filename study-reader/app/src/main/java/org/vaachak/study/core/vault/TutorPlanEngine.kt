package org.vaachak.study.core.vault

import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

internal fun tutorPlanDate(now: Long, zone: String) = TutorPlanDate(Instant.ofEpochMilli(now)
    .atZone(ZoneId.of(zone)).toLocalDate(), zone)

/** Fingerprint binds the entire immutable input revision inventory, not the display names. */
internal fun tutorInputDigest(data: LearningSnapshot): String {
    val digest = MessageDigest.getInstance("SHA-256")
    data.entries.sortedBy { it.id.toString() }.forEach {
        digest.update("${it.id}:${it.revision}\n".toByteArray(Charsets.UTF_8))
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

internal fun tutorPlans(data: LearningSnapshot) = data.tutorEntries().filter { it.content is TutorAcceptedPlan }
    .sortedByDescending { (it.content as TutorAcceptedPlan).ordinal }

internal fun tutorPlanEvents(data: LearningSnapshot): Set<UUID> = data.entries.filter {
    when (val content = it.content) {
        is LearningReview, is PracticeItem -> true
        is TutorDiagnostic -> content.submittedAt != null
        is TutorLessonRun -> content.state == TutorRunState.COMPLETED
        else -> false
    }
}.map { it.id }.toSet()

internal class TutorPlannerEngine(private val data: LearningSnapshot, private val now: Long,
    private val unavailable: Set<UUID>) {
    private val records = data.tutorEntries()
    private val candidates = TutorPlanChoices(data, now, unavailable)

    fun preferences(subject: UUID?) = candidates.preferences(subject)

    fun preview(date: TutorPlanDate, budget: Int): TutorPlanPreview {
        require(budget in TutorLimits.MIN_MINUTES..TutorLimits.MAX_MINUTES)
        val pool = TutorTaskPool(budget)
        val ready = candidates.topics.filter(candidates::ready)
        val carry = TutorPlanCarry(data, date, ::view)
        val pending = carry.outstanding()
        pending.filter(::valid).forEach { pool.add(it) }
        val retained = pool.tasks.size
        val deferred = carry.futureTargets
        val due = data.due(now).filter { it.id !in unavailable && it.id !in deferred }
        val diagnostics = carry.available(candidates.diagnosticChoices(ready, budget))
        val practices = carry.available(candidates.practiceChoices(ready, budget))
        val lessons = carry.available(candidates.lessonChoices(ready))
        val readings = carry.available(candidates.readingChoices(ready))
        val other = (diagnostics + practices + lessons + readings).isNotEmpty()
        val reviewBudget = if (other) budget / 2 else budget
        pool.reviews(due, (reviewBudget - pool.tasks.filter { it.kind == TutorTaskKind.REVIEW }
            .sumOf { it.minutes }).coerceAtLeast(0))
        (diagnostics + practices).forEach { pool.questions(it) }
        lessons.forEach { pool.add(it) }
        pool.reviews(due, pool.remaining)
        val offered = pool.tasks + diagnostics + practices + lessons + readings +
            due.chunked(TutorPlanLimits.REVIEW_CHUNK).map { reviewTask(it) } + pending.filter(::valid)
        val choices = (offered + offered.flatMap { it.individualChoices() }).distinctBy(TutorPlanTask::key)
        val noMaterial = ready.count { topic ->
            candidates.lesson(topic) == null && candidates.questions(topic).isEmpty() &&
                (topic.content as TutorTopic).source == null
        }
        return TutorPlanPreview(date, budget, tutorInputDigest(data), pool.tasks, choices,
            TutorPlanReasons(candidates.topics.size - ready.size +
                unavailable.count { id -> data.cards.any { it.id == id } },
                noMaterial, retained, pending.size - retained))
    }

    fun valid(task: TutorPlanTask) = candidates.valid(task)

    fun remainingTask(task: TutorPlanTask, plan: TutorAcceptedPlan): TutorPlanTask {
        if (task.kind != TutorTaskKind.REVIEW) return task
        val remaining = TutorPlanProgress(data, plan).remainingReviews(task)
        return if (remaining.isEmpty()) task else TutorPlanTask(task.kind, null, remaining, remaining.size)
    }

    fun view(entry: LearningEntry): TutorPlanView {
        val plan = entry.content as TutorAcceptedPlan
        val progress = TutorPlanProgress(data, plan)
        val dispositions = records.mapNotNull { it.content as? TutorPlanDisposition }.filter { it.plan == entry.id }
        val rows = plan.tasks.mapIndexed { index, task ->
            val saved = dispositions.singleOrNull { it.index == index }
            val status = saved?.status ?: when {
                progress.completed(task) -> TutorTaskStatus.COMPLETED
                !valid(remainingTask(task, plan)) -> TutorTaskStatus.BLOCKED
                else -> TutorTaskStatus.PENDING
            }
            TutorPlanTaskView(index, task, status, saved?.deferredTo)
        }
        return TutorPlanView(entry.ref(), plan.ordinal, plan.date, plan.budget, rows)
    }
}

private class TutorPlanChoices(data: LearningSnapshot, private val now: Long,
    private val unavailable: Set<UUID>) {
    private val records = data.tutorEntries()
    private val byId = data.entries.associateBy { it.id }
    private val completed = records.mapNotNull { it.content as? TutorLessonRun }
        .filter { it.state == TutorRunState.COMPLETED }.map { it.frozen.topic }
    private val graph = TutorGraph(records)
    private val evidence = TutorEvidenceEngine(data, now)
    private val preferences = records.mapNotNull { it.content as? TutorPreferences }
    val topics = graph.topics.sortedWith(compareBy<LearningEntry> { (it.content as TutorTopic).sequence }
        .thenBy { preferences((it.content as TutorTopic).subject)?.goalDate ?: java.time.LocalDate.MAX }
        .thenBy { it.id.toString() })

    fun preferences(subject: UUID?) = preferences.firstOrNull { it.subject == subject }
        ?: preferences.firstOrNull { it.subject == null }

    fun ready(entry: LearningEntry) = entry.id !in unavailable && graph.blockers(entry, completed).isEmpty()

    fun questions(topic: LearningEntry) = (topic.content as TutorTopic).questions.mapNotNull { ref ->
        byId[ref.id]?.takeIf { ref.matches(it) && it.content is QuestionDraft && it.id !in unavailable }
    }.sortedBy { it.id.toString() }

    fun lesson(topic: LearningEntry) = records.singleOrNull { entry ->
        val value = entry.content as? TutorLesson ?: return@singleOrNull false
        value.topic.matches(topic) && value.blocks.all { block ->
            block.question?.let { ref -> byId[ref.id]?.let(ref::matches) == true && ref.id !in unavailable } ?: true
        }
    }

    fun diagnosticChoices(ready: List<LearningEntry>, budget: Int) = ready.filter {
        evidence.topic(it).understanding.total == 0
    }.flatMap { questionTasks(it, TutorTaskKind.DIAGNOSTIC, budget, questions(it)) }

    fun practiceChoices(ready: List<LearningEntry>, budget: Int) =
        ready.map { it to evidence.topic(it).understanding }
        .filter { (_, result) -> result.total > 0 && result.assessment != TutorAssessment.STRONG }
        .sortedWith(compareBy<Pair<LearningEntry, TutorUnderstanding>> { (_, result) ->
            result.correct.toDouble() / result.total }.thenBy {
                preferences((it.first.content as TutorTopic).subject)?.goalDate ?: java.time.LocalDate.MAX
            }
            .thenBy { it.first.id.toString() })
        .flatMap { questionTasks(it.first, TutorTaskKind.PRACTICE, budget, questions(it.first)) }

    fun lessonChoices(ready: List<LearningEntry>) = ready.mapNotNull { topic ->
        val entry = lesson(topic) ?: return@mapNotNull null
        if (records.any { (it.content as? TutorLessonRun)?.let { run ->
            run.state == TutorRunState.COMPLETED && run.lesson.matches(entry)
        } == true }) return@mapNotNull null
        val minutes = lessonMinutes(preferences((topic.content as TutorTopic).subject)?.pace)
        TutorPlanTask(TutorTaskKind.LESSON, topic.ref(), listOf(entry.ref()), minutes)
    }

    fun readingChoices(ready: List<LearningEntry>) = ready.filter { (it.content as TutorTopic).source != null }
        .map { TutorPlanTask(TutorTaskKind.READING, it.ref(), listOf(it.ref()),
            lessonMinutes(preferences((it.content as TutorTopic).subject)?.pace)) }

    fun valid(task: TutorPlanTask): Boolean = when {
        task.targets.any { byId[it.id]?.let(it::matches) != true || it.id in unavailable } -> false
        task.kind == TutorTaskKind.REVIEW -> task.targets.all { ref ->
            (byId[ref.id]?.content as? LearningCard)?.schedule?.dueAt?.let { it <= now } == true
        }
        else -> validTopicTask(task)
    }

    private fun validTopicTask(task: TutorPlanTask): Boolean {
        val topic = task.topic?.let { byId[it.id]?.takeIf(it::matches) } ?: return false
        return topic.content is TutorTopic && ready(topic) && when (task.kind) {
            TutorTaskKind.DIAGNOSTIC, TutorTaskKind.PRACTICE -> task.targets.all { target ->
                questions(topic).any(target::matches)
            }
            TutorTaskKind.LESSON -> lesson(topic)?.let(task.targets.single()::matches) == true
            TutorTaskKind.READING -> task.targets.single().matches(topic) && topic.content.source != null
            TutorTaskKind.REVIEW -> false
        }
    }
}

private fun lessonMinutes(pace: TutorPace?) = when (pace) {
    TutorPace.GENTLE -> TutorPlanLimits.GENTLE_MINUTES
    TutorPace.INTENSIVE -> TutorPlanLimits.INTENSIVE_MINUTES
    else -> TutorPlanLimits.LESSON_MINUTES
}

private fun questionTasks(topic: LearningEntry, kind: TutorTaskKind, budget: Int,
    questions: List<LearningEntry>) = questions
    .chunked(minOf(TutorPlanLimits.QUESTION_CHUNK, budget / TutorPlanLimits.QUESTION_MINUTES)).map { entries ->
        TutorPlanTask(kind, topic.ref(), entries.map { it.ref() },
            entries.size * TutorPlanLimits.QUESTION_MINUTES)
    }

private fun reviewTask(entries: List<LearningEntry>) = TutorPlanTask(TutorTaskKind.REVIEW, null,
    entries.map { it.ref() }, entries.size)

private class TutorTaskPool(private val budget: Int) {
    private val selected = mutableListOf<TutorPlanTask>()
    private val used = mutableSetOf<UUID>()
    val tasks get() = selected.toList()
    val remaining get() = budget - selected.sumOf { it.minutes }

    fun add(task: TutorPlanTask) {
        if (task.targets.any { it.id in used } || task.minutes > remaining) return
        selected += task
        used += task.targets.map { it.id }
    }

    fun questions(task: TutorPlanTask) {
        val targets = task.targets.filterNot { it.id in used }.take(remaining / TutorPlanLimits.QUESTION_MINUTES)
        if (targets.isNotEmpty()) add(TutorPlanTask(task.kind, task.topic, targets,
            targets.size * TutorPlanLimits.QUESTION_MINUTES))
    }

    fun reviews(due: List<LearningEntry>, maximum: Int) {
        due.filterNot { it.id in used }.take(minOf(maximum, remaining)).chunked(TutorPlanLimits.REVIEW_CHUNK)
            .forEach { add(reviewTask(it)) }
    }
}
