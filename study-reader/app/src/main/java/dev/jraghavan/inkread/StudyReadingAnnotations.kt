/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import java.io.File
import org.vaachak.study.core.vault.*

/** Explicit selection action, not in the live pen-event/render path. Two stores remain separate. */
internal object StudyReadingAnnotations {
    fun register(root: File, file: File, excerpt: StudyExcerpt, key: LearningKey,
                 flush: () -> Boolean, currentRoot: () -> File) {
        require(file.name == excerpt.source.edition.documentId)
        require(flush()) // native persistence must succeed before publication of the text record
        StudyFiles.verifyEdition(file)
        require(currentRoot() == root)
        LocalLearningStore(File(root, "study-learning/v1.bin"), key).learning {
            readingAnnotation(ReadingAnnotation(ReadingAnnotation.Kind.HIGHLIGHT,
                "Highlighted passage", "", excerpt.text, excerpt.source))
        }
    }
}
