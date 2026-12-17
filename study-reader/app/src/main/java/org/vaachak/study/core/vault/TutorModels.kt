package org.vaachak.study.core.vault

import java.util.UUID
import org.vaachak.study.core.ReaderSourceAnchor

/** Private, versioned payloads. No content-bearing generated toString. */
sealed interface TutorRecord : LearningContent
object TutorLimits {
    const val SUBJECTS = 20
    const val TOPICS = 200
    const val PREREQUISITES = 10
    const val OBJECTIVES = 20
    const val BLOCKS = 20
    const val HINTS = 3
    const val QUESTIONS = LearningLimits.MAX_BATCH
    const val MIN_MINUTES = 5
    const val MAX_MINUTES = 180
    const val SHORT = 160
    const val BODY = 2048
}

enum class TutorLevel { UNSET, BEGINNER, INTERMEDIATE, ADVANCED }
enum class TutorPace { GENTLE, STANDARD, INTENSIVE }
enum class TutorDepth { OVERVIEW, STANDARD, DETAILED }
enum class TutorHints { ON_REQUEST, GUIDED }
enum class TutorBlockKind { EXPLANATION, EXAMPLE, SELF_REVIEW, QUESTION }
internal enum class TutorRunState { ACTIVE, COMPLETED }

class TutorRef(val id: UUID, val revision: Long) {
    init { require(id != UUID(0, 0) && revision > 0) }
    fun matches(entry: LearningEntry) = id == entry.id && revision == entry.revision
}

class TutorSubject(name: String) : TutorRecord {
    val name = LearningRules.text(name, TutorLimits.SHORT)
}

class TutorObjective(val id: UUID, label: String) {
    val label = LearningRules.text(label, TutorLimits.SHORT)
    init { require(id != UUID(0, 0)) }
}

class TutorTopicLinks(
    prerequisites: List<UUID>, objectives: List<TutorObjective>, questions: List<TutorRef>,
) {
    val prerequisites = prerequisites.toList()
    val objectives = objectives.toList()
    val questions = questions.toList()
}

class TutorTopic(
    val subject: UUID, title: String, val sequence: Int,
    links: TutorTopicLinks, val source: ReaderSourceAnchor? = null,
) : TutorRecord {
    val title = LearningRules.text(title, TutorLimits.SHORT)
    val prerequisites = links.prerequisites.toList()
    val objectives = links.objectives.toList()
    val questions = links.questions.toList()
    init {
        require(subject != UUID(0, 0) && sequence in 0 until TutorLimits.TOPICS)
        require(this.prerequisites.size <= TutorLimits.PREREQUISITES)
        require(this.prerequisites.distinct().size == this.prerequisites.size)
        require(this.objectives.size in 1..TutorLimits.OBJECTIVES)
        require(this.objectives.map { it.id }.distinct().size == this.objectives.size)
        require(this.questions.size <= TutorLimits.QUESTIONS)
        require(this.questions.map { it.id }.distinct().size == this.questions.size)
    }
}

class TutorStudySettings(
    val level: TutorLevel, val pace: TutorPace, val depth: TutorDepth, val minutes: Int, val hints: TutorHints,
)

class TutorPreferences(
    val subject: UUID?, goal: String, language: String, settings: TutorStudySettings,
    val goalDate: java.time.LocalDate? = null,
) : TutorRecord {
    val goal = LearningRules.text(goal, TutorLimits.BODY)
    val language = LearningRules.text(language, TutorLimits.SHORT)
    val level = settings.level
    val pace = settings.pace
    val depth = settings.depth
    val minutes = settings.minutes
    val hints = settings.hints
    init { require(minutes in TutorLimits.MIN_MINUTES..TutorLimits.MAX_MINUTES) }
}

class TutorBlock(val kind: TutorBlockKind, val objective: UUID, text: String,
                          hints: List<String> = emptyList(), example: String? = null, val question: TutorRef? = null) {
    val text = LearningRules.text(text, TutorLimits.BODY)
    val hints = hints.map { LearningRules.text(it, TutorLimits.BODY) }
    val example = example?.let { LearningRules.text(it, TutorLimits.BODY) }
    init {
        require(objective != UUID(0, 0) && this.hints.size <= TutorLimits.HINTS)
        require((kind == TutorBlockKind.SELF_REVIEW) == (this.example != null))
        require((kind == TutorBlockKind.QUESTION) == (question != null))
        require(kind == TutorBlockKind.SELF_REVIEW || kind == TutorBlockKind.QUESTION || this.hints.isEmpty())
    }
}

class TutorLesson(val topic: TutorRef, blocks: List<TutorBlock>) : TutorRecord {
    val blocks = blocks.toList()
    init { require(this.blocks.size in 1..TutorLimits.BLOCKS) }
}

/** Frozen authored material and per-block progress; no generated correctness for self-review. */
internal class TutorStep(val acknowledged: Boolean = false, val hints: Int = 0,
                         val revealed: Boolean = false, selected: Set<Int> = emptySet(),
                         val checked: Boolean = false) {
    val selected = selected.toSet()
}

internal class TutorRunProgress(val cursor: Int, steps: List<TutorStep>, questions: Map<Int, LearningEntry>) {
    val steps = steps.toList()
    val questions = questions.toMap()
}

internal class TutorLessonRun(
    val lesson: TutorRef, val frozen: TutorLesson, progress: TutorRunProgress,
    val override: Boolean, val state: TutorRunState,
) : TutorRecord {
    val cursor = progress.cursor
    val steps = progress.steps.toList()
    val questions = progress.questions.toMap()
    init {
        require(cursor in frozen.blocks.indices && this.steps.size == frozen.blocks.size)
        require(this.questions.keys == frozen.blocks.indices.filter { frozen.blocks[it].question != null }.toSet())
        this.steps.forEachIndexed { index, step -> validateStep(index, step) }
        require(state != TutorRunState.COMPLETED || this.steps.all { it.acknowledged })
    }
    private fun validateStep(index: Int, step: TutorStep) {
        val block = frozen.blocks[index]
        require(step.hints in 0..block.hints.size && (!step.revealed || block.example != null))
        val question = questions[index]
        if (question == null) require(step.selected.isEmpty() && !step.checked)
        else {
            require(block.question?.matches(question) == true && question.content is QuestionDraft)
            LearningRules.selection(question.content, step.selected)
            require(!step.checked || step.selected.isNotEmpty())
        }
        require(!step.acknowledged || (block.example == null || step.revealed) && (question == null || step.checked))
    }
}

internal class TutorDiagnostic(val topic: TutorRef, val count: Int, val cursor: Int,
                               val submittedAt: Long?) : TutorRecord {
    init {
        require(count in 1..TutorLimits.QUESTIONS && cursor in 0 until count)
        require(submittedAt == null || submittedAt >= 0)
    }
}

internal class TutorDiagnosticItem(val diagnostic: UUID, val position: Int, val question: LearningEntry,
                                   selected: Set<Int>) : TutorRecord {
    val selected = selected.toSet()
    val draft get() = question.content as QuestionDraft
    init {
        require(diagnostic != UUID(0, 0) && position in 0 until TutorLimits.QUESTIONS)
        require(question.content is QuestionDraft)
        LearningRules.selection(draft, this.selected)
    }
}

/** Redacted views never contain unsubmitted keys, examples or explanations. */
class TutorPrompt internal constructor(item: TutorDiagnosticItem) {
    val prompt = item.draft.prompt
    val type = item.draft.type
    val options = item.draft.options.toList()
    val selected = item.selected.toSet()
}

class TutorLessonView internal constructor(entry: LearningEntry, run: TutorLessonRun) {
    val ref = TutorRef(entry.id, entry.revision)
    val cursor = run.cursor
    val count = run.frozen.blocks.size
    private val block = run.frozen.blocks[run.cursor]
    private val step = run.steps[run.cursor]
    private val question = run.questions[run.cursor]?.content as? QuestionDraft
    val text = block.text
    val hints = block.hints.take(step.hints)
    val example = block.example.takeIf { step.revealed }
    val canHint = step.hints < block.hints.size && !step.checked && !step.revealed
    val canReveal = block.example != null && !step.revealed
    val prompt = question?.prompt
    val options = question?.options.orEmpty()
    val type = question?.type
    val selected = step.selected
    val checked = step.checked
    val correctness = question?.let { if (step.checked) step.selected == it.correct else null }
    val correctChoices = if (step.checked) question?.correct.orEmpty() else emptySet()
    val explanation = question?.explain.takeIf { step.checked }
    val assisted = step.hints > 0
    val done = step.acknowledged
    val completed = run.state == TutorRunState.COMPLETED
    val readyToFinish = run.steps.all { it.acknowledged }
    val prerequisiteOverride = run.override
    val frozenLessonRevision = run.lesson.revision
}

class TutorDiagnosticView internal constructor(entry: LearningEntry, items: List<TutorDiagnosticItem>,
    prior: List<TutorRef>) {
    val ref = TutorRef(entry.id, entry.revision)
    private val header = entry.content as TutorDiagnostic
    val cursor = header.cursor
    val prompts = items.map(::TutorPrompt)
    val topic = header.topic
    val submittedAt = header.submittedAt
    val questionRefs = items.map { it.question.ref() }
    val repeated = questionRefs.map { question ->
        prior.any { it.id == question.id && it.revision == question.revision }
    }
    val score: ExamScore? = header.submittedAt?.let {
        // Reuse the existing exact-set score, with zero wrong-answer penalty. No timer is started.
        ExamScore.calculate(items.map { item -> ExamItem(entry.id, item.position, item.question, item.selected) },
            ExamRules(items.size, 1, 0))
    }
    val explanations = if (header.submittedAt == null) emptyList() else items.map { it.draft.explain }
    val correctChoices = if (header.submittedAt == null) emptyList() else items.map { it.draft.correct }
}
