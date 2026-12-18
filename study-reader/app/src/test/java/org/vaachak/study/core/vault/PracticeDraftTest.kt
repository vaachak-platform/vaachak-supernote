package org.vaachak.study.core.vault

import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test
import org.vaachak.study.core.ReaderEdition
import org.vaachak.study.core.ReaderSourceAnchor

class PracticeDraftTest {
    private fun withStore(block: (File, LocalLearningStore) -> Unit) {
        val dir = Files.createTempDirectory("study-practice-test").toFile()
        try {
            val file=File(dir,"learning.bin"); val store=LocalLearningStore(file)
            store.learning { question(QuestionDraft("Topic", QuestionType.SINGLE, "Prompt", QuestionChoices(listOf("A","B"),setOf(0)), "Reason")) }
            block(file,store)
        } finally { dir.deleteRecursively() }
    }
    @Test fun resumesFrozenSelectionAndCommitsOnce() = withStore { file, store ->
        val q=store.read().questions.single(); store.practice { start(listOf(q),true) }
        val row=store.read().pendingPractice().single()
        store.practice { select(row.id,row.revision,setOf(0)) }
        val restored=LocalLearningStore(file); val chosen=restored.read().pendingPractice().single()
        assertEquals(setOf(0),(chosen.content as PendingPracticeItem).selected)
        assertTrue(restored.read().attempts.isEmpty())
        restored.practice { check(chosen.id,chosen.revision) }
        val checked=LocalLearningStore(file).read().pendingPractice().single().content as PendingPracticeItem
        assertTrue(checked.checked); assertEquals(q.id,checked.questionEntry.id)
        restored.practice { finish(checked.attempt,100) }
        val done=LocalLearningStore(file).read()
        assertTrue(done.pendingPractice().isEmpty()); assertEquals(1,done.attempts.size)
        assertEquals(1,done.entries.count { it.content is TutorPracticeWitness })
        assertThrows(IllegalArgumentException::class.java) { restored.practice { finish(checked.attempt,101) } }
    }
    @Test fun staleSelectionAndPrematureFinishRollback() = withStore { file, store ->
        store.practice { start(store.read().questions,true) }
        val row=store.read().pendingPractice().single(); val attempt=(row.content as PendingPracticeItem).attempt
        store.practice { select(row.id,row.revision,setOf(0)) }; val bytes=file.readBytes()
        assertThrows(VaultConflict::class.java) { store.practice { select(row.id,row.revision,setOf(1)) } }
        assertThrows(IllegalArgumentException::class.java) { store.practice { finish(attempt,100) } }
        assertTrue(bytes.contentEquals(file.readBytes()))
    }
    @Test fun pendingRoundBlocksOtherWritesAndDiscardAddsNoEvidence() = withStore { _, store ->
        store.practice { start(store.read().questions,true) }
        val attempt=(store.read().pendingPractice().single().content as PendingPracticeItem).attempt
        assertThrows(IllegalArgumentException::class.java) { store.learning { deck("Blocked") } }
        assertThrows(IllegalArgumentException::class.java) { store.exam { start(null,ExamRules(1,1,0),ExamMoment(10,10,1)) } }
        assertThrows(IllegalArgumentException::class.java) { store.tutor { subject("Blocked") } }
        store.practice { discard(attempt) }; assertTrue(store.read().attempts.isEmpty())
        assertTrue(store.read().entries.none { it.content is TutorPracticeWitness })
        store.learning { deck("Allowed") }
    }
    @Test fun retryDoesNotCreateIndependentWitness() = withStore { _, store ->
        store.practice { start(store.read().questions,false) }
        var row=store.read().pendingPractice().single()
        store.practice { select(row.id,row.revision,setOf(1)) }; row=store.read().pendingPractice().single()
        store.practice { check(row.id,row.revision) }; val p=store.read().pendingPractice().single().content as PendingPracticeItem
        store.practice { finish(p.attempt,100) }
        assertEquals(1,store.read().attempts.size); assertTrue(store.read().entries.none { it.content is TutorPracticeWitness })
    }
    @Test fun pdfExactAndLegacyDocumentLinksRoundTrip() = withStore { file,store ->
        val hash="a".repeat(64); val edition=ReaderEdition("local","$hash.pdf",hash)
        val old=ReaderSourceAnchor.Pdf(edition,0); val exact=ReaderSourceAnchor.Pdf(edition,5,true)
        store.learning { deck("Anchors"); val deck=snapshot.decks.single(); card(deck.id,CardDraft("Old","Answer",old),0); card(deck.id,CardDraft("Exact","Answer",exact),0) }
        val sources=LocalLearningStore(file).read().cards.map { (it.content as LearningCard).draft.source }.toSet()
        assertEquals(setOf(old,exact),sources)
    }
}
