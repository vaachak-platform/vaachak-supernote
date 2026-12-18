/* SPDX-License-Identifier: AGPL-3.0-only */
package org.vaachak.study.core.vault

import java.util.UUID

/** Frozen question and selection; not evidence until the entire round commits. */
internal class PendingPracticeItem(val attempt: UUID, val position: Int, val count: Int,
    val questionEntry: LearningEntry, val independent: Boolean, selected: Set<Int> = emptySet(),
    val checked: Boolean = false) : LearningContent {
    val selected = selected.toSet()
    val question get() = questionEntry.content as QuestionDraft
    init {
        require(attempt != UUID(0, 0) && count in 1..LearningLimits.MAX_BATCH && position in 0 until count)
        require(questionEntry.content is QuestionDraft)
        LearningRules.selection(question, this.selected)
        require(!checked || this.selected.isNotEmpty())
    }
}

internal fun LearningSnapshot.pendingPractice() = entries.filter { it.content is PendingPracticeItem }
    .sortedBy { (it.content as PendingPracticeItem).position }

internal fun validatePractice(snapshot: LearningSnapshot) {
    val rows = snapshot.pendingPractice().map { it.content as PendingPracticeItem }
    if (rows.isEmpty()) return
    val first = rows.first()
    require(snapshot.activeExam() == null && activeTutor(snapshot) == null)
    require(first.attempt !in snapshot.attempts && rows.size == first.count)
    require(rows.map { it.position } == rows.indices.toList())
    require(rows.all { it.attempt == first.attempt && it.count == first.count && it.independent == first.independent })
    require(rows.map { it.questionEntry.id }.distinct().size == rows.size)
    val cursor = rows.indexOfFirst { !it.checked }
    if (cursor >= 0) require(rows.drop(cursor + 1).all { !it.checked && it.selected.isEmpty() })
    require(snapshot.entries.size + (if (first.independent) 1 else 0) <= LearningLimits.MAX_RECORDS)
}

internal class PracticeLedger(initial: List<LearningEntry>) : LearningMutations(initial) {
    fun start(questions: List<LearningEntry>, independent: Boolean) {
        require(snapshot.pendingPractice().isEmpty() && snapshot.activeExam() == null && activeTutor(snapshot) == null)
        require(questions.size in 1..LearningLimits.MAX_BATCH && questions.map { it.id }.distinct().size == questions.size)
        require(records.size + questions.size + (if (independent) 1 else 0) <= LearningLimits.MAX_RECORDS)
        val attempt = UUID.randomUUID()
        questions.forEachIndexed { i, question ->
            if (independent) require(get(question.id, question.revision).content is QuestionDraft)
            add(PendingPracticeItem(attempt, i, questions.size, question, independent))
        }
    }
    private fun current(id: UUID, revision: Long): LearningEntry {
        val row = get(id, revision)
        require(snapshot.pendingPractice().firstOrNull { !(it.content as PendingPracticeItem).checked }?.id == id)
        return row
    }
    fun select(id: UUID, revision: Long, indices: Set<Int>) {
        val row = current(id, revision); val p = row.content as PendingPracticeItem
        replace(row, PendingPracticeItem(p.attempt, p.position, p.count, p.questionEntry, p.independent, indices))
    }
    fun check(id: UUID, revision: Long) {
        val row = current(id, revision); val p = row.content as PendingPracticeItem
        replace(row, PendingPracticeItem(p.attempt, p.position, p.count, p.questionEntry, p.independent, p.selected, true))
    }
    fun finish(attempt: UUID, now: Long) {
        val rows = snapshot.pendingPractice()
        require(rows.isNotEmpty() && rows.all { (it.content as PendingPracticeItem).let { p -> p.attempt == attempt && p.checked } })
        require(now >= 0 && attempt !in snapshot.attempts)
        rows.forEach { row ->
            val p = row.content as PendingPracticeItem
            replace(row, PracticeItem(attempt, p.position, p.count, p.questionEntry, p.selected, now))
        }
        if ((rows.first().content as PendingPracticeItem).independent) add(TutorPracticeWitness(attempt))
    }
    fun discard(attempt: UUID) {
        val rows = snapshot.pendingPractice()
        require(rows.isNotEmpty() && rows.all { (it.content as PendingPracticeItem).attempt == attempt })
        rows.forEach { records.remove(it.id) }
    }
}
