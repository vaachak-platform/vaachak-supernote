package org.vaachak.study.core.vault

import java.util.UUID

/** UTC is a conservative secondary deadline; elapsed realtime is the primary deadline. */
class ExamMoment(val wall: Long, val elapsed: Long, val boot: Int) {
    init { require(wall >= 0 && elapsed >= 0 && boot >= -1) }
}

fun interface ExamClock { fun now(): ExamMoment }

class ExamRules(val count: Int, val minutes: Int, val penalty: Int) {
    init {
        require(count in 1..LearningLimits.MAX_BATCH && minutes in 1..MAX_MINUTES)
        require(penalty in PENALTIES)
    }
    val duration get() = minutes * MINUTE_MS
    companion object {
        const val MAX_MINUTES = 180
        const val POINT = 4
        const val MINUTE_MS = 60_000L
        val PENALTIES = listOf(0, 1, 2, POINT)
    }
}

enum class ExamEnd { ACTIVE, SUBMITTED, EXPIRED, CLOCK_UNAVAILABLE }

class ExamTiming(val start: ExamMoment, val last: ExamMoment = start) {
    init {
        require(start.boot >= 0 && last.boot == start.boot && last.wall >= start.wall && last.elapsed >= start.elapsed)
    }
    fun end(rules: ExamRules, now: ExamMoment): ExamEnd = when {
        now.boot != start.boot || now.elapsed < last.elapsed || now.wall < last.wall -> ExamEnd.CLOCK_UNAVAILABLE
        remaining(rules, now) <= 0 -> ExamEnd.EXPIRED
        else -> ExamEnd.ACTIVE
    }
    fun remaining(rules: ExamRules, now: ExamMoment): Long = minOf(
        Math.addExact(start.elapsed, rules.duration) - now.elapsed,
        Math.addExact(start.wall, rules.duration) - now.wall,
    ).coerceAtLeast(0)
}

class ExamHeader(val rules: ExamRules, val timing: ExamTiming, val position: Int = 0,
                 val end: ExamEnd = ExamEnd.ACTIVE) : LearningContent {
    init { require(position in 0 until rules.count) }
    fun active() = end == ExamEnd.ACTIVE
}

class ExamItem(val exam: UUID, val position: Int, val questionEntry: LearningEntry,
               selected: Set<Int> = emptySet(), val flagged: Boolean = false) : LearningContent {
    val selected = selected.toSet()
    val question get() = questionEntry.content as QuestionDraft
    init {
        require(exam != UUID(0, 0) && position in 0 until LearningLimits.MAX_BATCH)
        require(questionEntry.content is QuestionDraft)
        LearningRules.selection(question, this.selected)
    }
    val pointsCorrect get() = selected == question.correct
}

/** Active views intentionally omit correct keys, explanations and source anchors. */
class ExamPrompt internal constructor(item: ExamItem) {
    val topic = item.question.topic
    val prompt = item.question.prompt
    val type = item.question.type
    val options = item.question.options.toList()
    val selected = item.selected.toSet()
    val flagged = item.flagged
}

class ExamView internal constructor(entry: LearningEntry, items: List<ExamItem>) {
    private val header = entry.content as ExamHeader
    val id = entry.id
    val revision = entry.revision
    val rules = header.rules
    val position = header.position
    val questions = items.map(::ExamPrompt)
    val wallDeadline = Math.addExact(header.timing.start.wall, rules.duration)
    val elapsedDeadline = Math.addExact(header.timing.start.elapsed, rules.duration)
    val lastWall = header.timing.last.wall
    val lastElapsed = header.timing.last.elapsed
}

sealed interface ExamWorkspace {
    class Active(val view: ExamView) : ExamWorkspace
    class Ready(val snapshot: LearningSnapshot, val submitted: UUID? = null) : ExamWorkspace
}

sealed interface ExamAction {
    class Select(val indices: Set<Int>) : ExamAction
    data object Flag : ExamAction
    class Navigate(val position: Int) : ExamAction
    data object Submit : ExamAction
    data object Refresh : ExamAction
}

class ExamScore(val correct: Int, val incorrect: Int, val unanswered: Int, val quarters: Int) {
    val total get() = correct + incorrect + unanswered
    companion object {
        fun calculate(items: List<ExamItem>, rules: ExamRules): ExamScore {
            require(items.size == rules.count)
            val correct = items.count { it.pointsCorrect }
            val unanswered = items.count { it.selected.isEmpty() }
            val incorrect = items.size - correct - unanswered
            return ExamScore(correct, incorrect, unanswered, correct * ExamRules.POINT - incorrect * rules.penalty)
        }
    }
}
