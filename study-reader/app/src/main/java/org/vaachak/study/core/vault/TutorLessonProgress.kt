package org.vaachak.study.core.vault

internal fun advanceLesson(run: TutorLessonRun, action: TutorLessonAction): TutorLessonRun {
    require(run.state == TutorRunState.ACTIVE)
    val steps = run.steps.toMutableList()
    var cursor = run.cursor
    var state = run.state
    when (action) {
        is TutorLessonAction.Navigate -> { require(action.cursor in steps.indices); cursor = action.cursor }
        TutorLessonAction.Finish -> {
            require(steps.all { it.acknowledged }) { "Review all objectives first" }
            state = TutorRunState.COMPLETED
        }
        else -> steps[cursor] = updateStep(run, action)
    }
    return TutorLessonRun(run.lesson, run.frozen, TutorRunProgress(cursor, steps, run.questions), run.override, state)
}

private fun updateStep(run: TutorLessonRun, action: TutorLessonAction): TutorStep {
    val block = run.frozen.blocks[run.cursor]
    val step = run.steps[run.cursor]
    val question = run.questions[run.cursor]?.content as? QuestionDraft
    return when (action) {
        is TutorLessonAction.Select -> selectStep(step, question, action.indices)
        TutorLessonAction.Check -> checkStep(step, question)
        TutorLessonAction.Hint -> {
            require(step.hints < block.hints.size && !step.checked && !step.revealed)
            TutorStep(step.acknowledged, step.hints + 1, step.revealed, step.selected, step.checked)
        }
        TutorLessonAction.Reveal -> {
            require(block.example != null)
            TutorStep(step.acknowledged, step.hints, true)
        }
        TutorLessonAction.Acknowledge -> {
            require((block.example == null || step.revealed) && (question == null || step.checked))
            TutorStep(true, step.hints, step.revealed, step.selected, step.checked)
        }
        else -> error("Not a block action")
    }
}

private fun selectStep(step: TutorStep, question: QuestionDraft?, indices: Set<Int>): TutorStep {
    require(question != null && !step.checked)
    LearningRules.selection(question, indices)
    return TutorStep(hints = step.hints, selected = indices)
}

private fun checkStep(step: TutorStep, question: QuestionDraft?): TutorStep {
    require(question != null && step.selected.isNotEmpty() && !step.checked)
    return TutorStep(hints = step.hints, selected = step.selected, checked = true)
}
