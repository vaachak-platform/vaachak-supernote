package org.vaachak.study.core.vault

internal fun planSourceEntries(data: LearningSnapshot) = data.entries.filter {
    it.content is TutorTopic || it.content is LearningCard || it.content is QuestionDraft
}
