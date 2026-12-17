package org.vaachak.study.core.vault

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LearningEngineTest {
    @Test fun initialIntervalsAndExactUtc() {
        val now = 1_750_000_000_000L
        val expected = listOf(600_000L, 86_400_000L, 259_200_000L, 604_800_000L)
        CardRating.entries.forEachIndexed { index, rating ->
            val schedule = LearningScheduler.next(CardSchedule(now), rating, now)
            assertEquals(now + expected[index], schedule.dueAt)
            assertEquals(now, schedule.reviewedAt)
        }
    }

    @Test fun laterIntervalsCapAndReset() {
        val old = CardSchedule(1000, 11, 0)
        assertEquals(14, LearningScheduler.next(old, CardRating.HARD, 1000).days)
        assertEquals(22, LearningScheduler.next(old, CardRating.GOOD, 1000).days)
        assertEquals(33, LearningScheduler.next(old, CardRating.EASY, 1000).days)
        assertEquals(365, LearningScheduler.next(CardSchedule(1000, 365, 0), CardRating.EASY, 1000).days)
        assertEquals(0, LearningScheduler.next(old, CardRating.AGAIN, 1000).days)
    }

    @Test fun clockRollbackAndOverflowFailClosed() {
        assertThrows(IllegalArgumentException::class.java) {
            LearningScheduler.next(CardSchedule(1000), CardRating.GOOD, 999)
        }
        assertThrows(ArithmeticException::class.java) {
            LearningScheduler.next(CardSchedule(Long.MAX_VALUE), CardRating.GOOD, Long.MAX_VALUE)
        }
    }

    @Test fun normalizedDuplicatesAndNonEmptyDeckRejected() {
        val ledger = LearningLedger(emptyList())
        ledger.deck("Café")
        assertThrows(IllegalArgumentException::class.java) { ledger.deck(" CAFE\u0301 ") }
        val deck = ledger.snapshot.decks.single()
        ledger.card(deck.id, CardDraft("Front", "Back"), 0)
        assertThrows(IllegalArgumentException::class.java) { ledger.card(deck.id, CardDraft("front", "Other"), 0) }
        assertThrows(VaultNotebookNotEmpty::class.java) { ledger.delete(deck.id, deck.revision) }
    }

    @Test fun revisionedRatingAndEditPreserveHistory() {
        val ledger = LearningLedger(emptyList())
        ledger.deck("Deck")
        val deck = ledger.snapshot.decks.single()
        ledger.card(deck.id, CardDraft("Q", "A"), 0)
        val original = ledger.snapshot.cards.single()
        ledger.rate(original.id, 1, CardRating.GOOD, 0)
        assertThrows(VaultConflict::class.java) { ledger.rate(original.id, 1, CardRating.GOOD, 0) }
        val rated = ledger.snapshot.cards.single()
        ledger.card(deck.id, CardDraft("Changed", "A"), 1, rated)
        assertEquals(259_200_000L, (ledger.snapshot.cards.single().content as LearningCard).schedule.dueAt)
        ledger.card(deck.id, CardDraft("Changed", "A"), 1, ledger.snapshot.cards.single(), reset = true)
        assertEquals(1L, (ledger.snapshot.cards.single().content as LearningCard).schedule.dueAt)
        ledger.delete(original.id, ledger.snapshot.cards.single().revision)
        assertEquals(1, ledger.snapshot.reviews.size)
    }

    @Test fun queueDeterministicAndAgainNotImmediatelyDue() {
        val deck = UUID.randomUUID()
        val a = UUID(0, 1)
        val b = UUID(0, 2)
        val draft = CardDraft("Front", "Back")
        val snapshot = LearningSnapshot(listOf(LearningEntry(b, 1, LearningCard(deck, draft, CardSchedule(10))),
            LearningEntry(a, 1, LearningCard(deck, draft, CardSchedule(10)))))
        assertTrue(snapshot.due(9).isEmpty())
        assertEquals(listOf(a, b), snapshot.due(10).map { it.id })
        assertEquals(600_010L, LearningScheduler.next(CardSchedule(10), CardRating.AGAIN, 10).dueAt)
    }

    @Test fun exactSetAndImmutableAttempt() {
        val ledger = LearningLedger(emptyList())
        val question = multi()
        ledger.question(question)
        val original = ledger.snapshot.questions.single()
        val id = UUID.randomUUID()
        ledger.finish(id, listOf(original), listOf(setOf(0)), 10)
        ledger.question(QuestionDraft("Topic", QuestionType.SINGLE, "New",
            QuestionChoices(listOf("X", "Y"), setOf(1)), "Why"), original)
        val result = ledger.snapshot.attempts.getValue(id).single().content as PracticeItem
        assertFalse(result.correct)
        assertEquals(question.prompt, result.question.prompt)
        assertEquals(setOf(0, 2), result.question.correct)
        assertThrows(IllegalArgumentException::class.java) {
            ledger.finish(id, listOf(original), listOf(setOf(0, 2)), 11)
        }
        ledger.deleteAttempt(id)
        assertTrue(ledger.snapshot.attempts.isEmpty())
    }

    @Test fun objectiveValidationRejectsMalformedKeys() {
        assertThrows(IllegalArgumentException::class.java) { LearningRules.selection(multi(), setOf(9)) }
        assertThrows(IllegalArgumentException::class.java) {
            LearningRules.question(QuestionDraft("T", QuestionType.SINGLE, "Q",
                QuestionChoices(listOf("A", "a"), setOf(0)), "E"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            LearningRules.question(QuestionDraft("T", QuestionType.TRUE_FALSE, "Q",
                QuestionChoices(listOf("False", "True"), setOf(0)), "E"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            LearningRules.question(QuestionDraft("T", QuestionType.SINGLE, "Q",
                QuestionChoices(listOf("A", "B"), setOf(0, 1)), "E"))
        }
    }

    @Test fun strictCardImportsAndUnicode() {
        val parsed = LearningImport.cards("""[{"front":"\u00e9","back":"A\nB"}]""".byteInputStream()).single()
        assertEquals("é", parsed.front)
        assertEquals("A\nB", parsed.back)
        for (invalid in listOf("[]", "[{}]", """[{"front":"F","back":"B","extra":1}]""",
            """[{"front":"F","front":"G","back":"B"}]""", """[{"front":"F","back":"B"},]""",
            """[{"front":"F","back":"B"},{"front":" f ","back":"A"}]""")) {
            assertThrows(IllegalArgumentException::class.java) { LearningImport.cards(invalid.byteInputStream()) }
        }
    }

    @Test fun strictQuestionImportAndBounds() {
        val valid = """[{"topic":"T","type":"multi","prompt":"Q","options":["A","B","C"],""" +
            """"correct":[0,2],"explain":"E"}]"""
        assertEquals(setOf(0, 2), LearningImport.questions(valid.byteInputStream()).single().correct)
        for (invalid in listOf(valid.replace("[0,2]", "[0,0]"), valid.replace("[0,2]", "[0,9]"),
            valid.replace("[0,2]", "[0,2.0]"), valid.replace("[0,2]", "[00,2]"))) {
            assertThrows(IllegalArgumentException::class.java) { LearningImport.questions(invalid.byteInputStream()) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            LearningImport.cards(ByteArray(LearningLimits.MAX_IMPORT_BYTES + 1).inputStream())
        }
        val tooMany = List(LearningLimits.MAX_BATCH + 1) { """{"front":"$it","back":"A"}""" }
            .joinToString(",", "[", "]")
        assertThrows(IllegalArgumentException::class.java) { LearningImport.cards(tooMany.byteInputStream()) }
    }

    @Test fun wireRoundTripAndMalformedRejection() {
        val ledger = LearningLedger(emptyList())
        ledger.deck("Deck")
        ledger.card(ledger.snapshot.decks.single().id, CardDraft("Q", "A"), 0)
        ledger.rate(ledger.snapshot.cards.single().id, 1, CardRating.EASY, 0)
        ledger.question(multi())
        ledger.finish(UUID.randomUUID(), ledger.snapshot.questions, listOf(setOf(0, 2)), 3)
        ledger.snapshot.entries.forEach { entry ->
            val encoded = LearningWire.encode(entry.content)
            val decoded = LearningWire.decode(encoded)
            assertTrue(encoded.contentEquals(LearningWire.encode(decoded)))
            assertThrows(IllegalArgumentException::class.java) { LearningWire.decode(encoded + byteArrayOf(0)) }
        }
    }

    private fun multi() = QuestionDraft("Topic", QuestionType.MULTIPLE, "Prompt",
        QuestionChoices(listOf("A", "B", "C"), setOf(0, 2)), "Explanation")
}
