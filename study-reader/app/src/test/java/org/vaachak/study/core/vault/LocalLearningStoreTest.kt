package org.vaachak.study.core.vault

import java.io.File
import java.nio.file.Files
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import org.vaachak.study.core.ReaderEdition
import org.vaachak.study.core.ReaderSourceAnchor

class LocalLearningStoreTest {
    private fun withStore(block: (File, LocalLearningStore) -> Unit) {
        val dir = Files.createTempDirectory("study-learning-test").toFile()
        try { val file = File(dir, "learning.bin"); block(file, LocalLearningStore(file)) }
        finally { dir.deleteRecursively() }
    }
    @Test fun backupRoundTripAndIdenticalRestore() = withStore { file, store ->
        store.learning { deck("Backup deck") }
        val out = java.io.ByteArrayOutputStream(); store.exportSnapshot(out)
        val backup = out.toByteArray()
        val target = File(file.parentFile, "restored.bin")
        val restored = LocalLearningStore(target)
        assertTrue(restored.restoreSnapshot(backup.inputStream()))
        assertTrue(file.readBytes().contentEquals(target.readBytes()))
        assertEquals(1, restored.read().decks.size)
        assertFalse(restored.restoreSnapshot(backup.inputStream()))
    }
    @Test fun backupRejectsCorruptionAndLegacyWithoutCreatingSnapshot() = withStore { file, store ->
        store.learning { deck("Backup deck") }
        val out = java.io.ByteArrayOutputStream(); store.exportSnapshot(out)
        val backup = out.toByteArray(); backup[backup.lastIndex] = (backup.last().toInt() xor 1).toByte()
        val target = File(file.parentFile, "restored.bin")
        val restored = LocalLearningStore(target)
        assertThrows(IllegalArgumentException::class.java) { restored.restoreSnapshot(backup.inputStream()) }
        assertThrows(IllegalArgumentException::class.java) { restored.restoreSnapshot(file.readBytes().inputStream()) }
        assertFalse(target.exists())
    }
    @Test fun backupRefusesDifferentExistingSnapshot() = withStore { file, store ->
        store.learning { deck("Source") }
        val out = java.io.ByteArrayOutputStream(); store.exportSnapshot(out)
        val target = File(file.parentFile, "other.bin")
        val restored = LocalLearningStore(target); restored.learning { deck("Destination") }
        val before = target.readBytes()
        assertThrows(IllegalArgumentException::class.java) { restored.restoreSnapshot(out.toByteArray().inputStream()) }
        assertTrue(before.contentEquals(target.readBytes()))
    }
    @Test fun persistsReviewsAndRejectsStaleEdits() = withStore { file, store ->
        store.learning { deck("Test") }
        val deck = store.read().decks.single()
        store.learning { card(deck.id, CardDraft("Front", "Back"), 100L) }
        val card = store.read().cards.single()
        store.learning { rate(card.id, card.revision, CardRating.GOOD, 100L) }
        val bytes = file.readBytes()
        assertThrows(VaultConflict::class.java) { store.learning { rate(card.id, card.revision, CardRating.HARD, 100L) } }
        assertTrue(bytes.contentEquals(file.readBytes()))
        val restored = LocalLearningStore(file).read()
        assertEquals(1, restored.reviews.size)
        assertEquals(3, (restored.cards.single().content as LearningCard).schedule.days)
    }
    @Test fun transactionFailurePreservesWholeSnapshot() = withStore { file, store ->
        store.learning { deck("Existing") }
        val before = file.readBytes()
        assertThrows(IllegalArgumentException::class.java) { store.learning { deck("New"); deck("Existing") } }
        assertTrue(before.contentEquals(file.readBytes()))
        assertEquals(1, store.read().decks.size)
    }
    @Test fun durableExamAndClockRollback() = withStore { file, store ->
        store.learning { question(QuestionDraft("Topic", QuestionType.SINGLE,"Prompt",QuestionChoices(listOf("A","B"),setOf(0)),"Reason")) }
        val first = (store.exam { start(null, ExamRules(1, 1, 1), ExamMoment(100,100,1)) } as ExamWorkspace.Active).view
        val answered = (store.exam { apply(first.id,first.revision,ExamAction.Select(setOf(0)),ExamMoment(200,200,1)) } as ExamWorkspace.Active).view
        assertEquals(setOf(0), answered.questions.single().selected)
        assertThrows(IllegalArgumentException::class.java) { store.learning { deck("Blocked") } }
        val result = LocalLearningStore(file).exam { workspace(ExamMoment(201,201,2)) } as ExamWorkspace.Ready
        val header = result.snapshot.examHeaders().single().content as ExamHeader
        assertEquals(ExamEnd.CLOCK_UNAVAILABLE, header.end)
    }
    @Test fun corruptSnapshotNeverReplaced() = withStore { file, store ->
        file.writeBytes(byteArrayOf(1,2,3)); val before = file.readBytes()
        assertThrows(IllegalArgumentException::class.java) { store.learning { deck("No") } }
        assertTrue(before.contentEquals(file.readBytes()))
    }
    @Test fun editionIdentityRoundTrip() = withStore { file, store ->
        val hash = "a".repeat(64)
        val anchor = ReaderSourceAnchor.Epub(ReaderEdition("local", "$hash.epub",hash),"document")
        store.learning { deck("Deck"); card(snapshot.decks.single().id,CardDraft("Front","Back",anchor),0) }
        assertEquals(anchor,(LocalLearningStore(file).read().cards.single().content as LearningCard).draft.source)
        assertThrows(IllegalArgumentException::class.java) { ReaderEdition("local","other.epub",hash) }
    }
    @Test fun persistsLessonAndAcceptedPlan() = withStore { file, store ->
        val topic = store.tutor {
            val subject = subject("Subject")
            topic(TutorTopic(subject.id,"Topic",0,TutorTopicLinks(emptyList(),listOf(TutorObjective(UUID.randomUUID(),"Goal")),emptyList())))
        }
        val lesson = store.tutor {
            val objective = (get(topic.id,topic.revision).content as TutorTopic).objectives.single()
            lesson(TutorLesson(topic,listOf(TutorBlock(TutorBlockKind.EXPLANATION,objective.id,"Authored material"))))
        }
        val now = 1_000_000L
        val preview = TutorPlannerEngine(store.read(),now,emptySet()).preview(tutorPlanDate(now,"UTC"),30)
        assertTrue(preview.tasks.isNotEmpty())
        store.tutor { acceptPlan(preview,preview.tasks,now,emptySet(),false) }
        var run = store.tutor { startLesson(lesson,false) }
        run = LocalLearningStore(file).tutor { lessonAction(run.ref,TutorLessonAction.Acknowledge) }
        store.tutor { lessonAction(run.ref,TutorLessonAction.Finish) }
        val restored = LocalLearningStore(file).read()
        assertEquals(TutorTaskStatus.COMPLETED,TutorPlannerEngine(restored,now,emptySet()).view(tutorPlans(restored).single()).tasks.single().status)
    }
}
