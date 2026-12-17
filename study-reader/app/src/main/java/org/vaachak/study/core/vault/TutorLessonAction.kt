package org.vaachak.study.core.vault

sealed interface TutorLessonAction {
    class Navigate(val cursor: Int) : TutorLessonAction
    class Select(indices: Set<Int>) : TutorLessonAction { val indices = indices.toSet() }
    data object Check : TutorLessonAction
    data object Hint : TutorLessonAction
    data object Reveal : TutorLessonAction
    data object Acknowledge : TutorLessonAction
    data object Finish : TutorLessonAction
}
