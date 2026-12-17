package org.vaachak.study.core.vault

import java.util.UUID

internal fun LearningSnapshot.activeExam() = entries.singleOrNull { (it.content as? ExamHeader)?.active() == true }

fun LearningSnapshot.examHeaders() = entries.filter { (it.content as? ExamHeader)?.active() == false }

fun LearningSnapshot.examItems(id: UUID) = entries.filter { (it.content as? ExamItem)?.exam == id }
    .sortedBy { (it.content as ExamItem).position }

/** Validate every persisted examination group, not just the one the UI requests. */
internal fun validateExams(snapshot: LearningSnapshot) {
    val headers = snapshot.entries.filter { it.content is ExamHeader }
    val groups = snapshot.entries.filter { it.content is ExamItem }.groupBy { (it.content as ExamItem).exam }
    require(headers.count { (it.content as ExamHeader).active() } <= 1)
    require(groups.keys == headers.map { it.id }.toSet())
    headers.forEach { entry ->
        val header = entry.content as ExamHeader
        val items = groups.getValue(entry.id).map { it.content as ExamItem }
        require(items.size == header.rules.count && items.map { it.position }.toSet() == items.indices.toSet())
        require(items.map { it.questionEntry.id }.distinct().size == items.size)
    }
}

internal class ExamLedger(initial: List<LearningEntry>) : LearningMutations(initial) {
    fun workspace(now: ExamMoment): ExamWorkspace {
        val entry = snapshot.activeExam() ?: return ExamWorkspace.Ready(snapshot)
        val header = entry.content as ExamHeader
        val end = header.timing.end(header.rules, now)
        return if (end != ExamEnd.ACTIVE) {
            finish(entry, header, end)
        } else {
            replace(entry, ExamHeader(header.rules, ExamTiming(header.timing.start, now), header.position))
            view(records.getValue(entry.id))
        }
    }

    fun start(topic: String?, rules: ExamRules, now: ExamMoment): ExamWorkspace {
        require(snapshot.activeExam() == null) { "An examination is already active" }
        require(now.boot >= 0) { "Reliable examination clock unavailable" }
        val questions = snapshot.questions.filter { topic == null || (it.content as QuestionDraft).topic == topic }
            .take(rules.count)
        require(questions.size == rules.count) { "Question count changed; review setup again" }
        require(records.size + questions.size + 1 <= LearningLimits.MAX_RECORDS)
        val header = add(ExamHeader(rules, ExamTiming(now)))
        questions.forEachIndexed { position, entry -> add(ExamItem(header.id, position, entry)) }
        return view(header)
    }

    fun apply(id: UUID, revision: Long, action: ExamAction, now: ExamMoment): ExamWorkspace {
        val entry = records[id]?.takeIf { it.content is ExamHeader } ?: throw VaultReferenceUnavailable()
        val header = entry.content as ExamHeader
        val active = snapshot.activeExam()
        require(active == null || active.id == id) { "Another examination is active" }
        if (!header.active()) return ExamWorkspace.Ready(snapshot, id)
        val end = header.timing.end(header.rules, now)
        return when {
            end != ExamEnd.ACTIVE -> finish(entry, header, end)
            entry.revision != revision -> throw VaultConflict()
            action == ExamAction.Submit -> finish(entry, header, ExamEnd.SUBMITTED)
            else -> updateActive(entry, header, action, now)
        }
    }

    private fun updateActive(entry: LearningEntry, header: ExamHeader, action: ExamAction,
                             now: ExamMoment): ExamWorkspace {
        val position = if (action is ExamAction.Navigate) action.position else header.position
        require(position in 0 until header.rules.count)
        applyItem(entry.id, header.position, action)
        replace(entry, ExamHeader(header.rules, ExamTiming(header.timing.start, now), position))
        return view(records.getValue(entry.id))
    }

    private fun applyItem(id: UUID, position: Int, action: ExamAction) {
        val row = snapshot.examItems(id)[position]
        val item = row.content as ExamItem
        when (action) {
            is ExamAction.Select -> replace(row,
                ExamItem(id, position, item.questionEntry, action.indices, item.flagged))
            ExamAction.Flag -> replace(row, ExamItem(id, position, item.questionEntry, item.selected, !item.flagged))
            else -> Unit
        }
    }

    private fun finish(entry: LearningEntry, header: ExamHeader, end: ExamEnd): ExamWorkspace.Ready {
        replace(entry, ExamHeader(header.rules, header.timing, header.position, end))
        return ExamWorkspace.Ready(snapshot, entry.id)
    }

    private fun view(entry: LearningEntry) = ExamWorkspace.Active(ExamView(entry,
        snapshot.examItems(entry.id).map { it.content as ExamItem }))

    fun removeCompleted(id: UUID, revision: Long): ExamWorkspace.Ready {
        require(snapshot.activeExam() == null)
        val entry = get(id, revision)
        require((entry.content as? ExamHeader)?.active() == false)
        snapshot.examItems(id).forEach { records.remove(it.id) }
        records.remove(id)
        return ExamWorkspace.Ready(snapshot)
    }
}
