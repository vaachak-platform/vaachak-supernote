package org.vaachak.study.core.vault

import java.util.UUID

/** Validate the complete proposed graph, not only the edited vertex. */
internal class TutorGraph(entries: List<LearningEntry>) {
    val subjects = entries.filter { it.content is TutorSubject }
    val topics = entries.filter { it.content is TutorTopic }
    private val byId = topics.associateBy { it.id }

    fun validate() {
        require(subjects.size <= TutorLimits.SUBJECTS)
        val names = subjects.map { LearningRules.normalized((it.content as TutorSubject).name) }
        require(names.distinct().size == names.size) { "Duplicate curriculum" }
        val groups = topics.groupBy { (it.content as TutorTopic).subject }
        require(groups.keys.all { id -> subjects.any { it.id == id } }) { "Missing curriculum" }
        groups.values.forEach(::validateGroup)
        // Kahn's algorithm bounds graph traversal and avoids recursive stack depth.
        val remaining = byId.mapValues { (_, entry) -> (entry.content as TutorTopic).prerequisites.size }.toMutableMap()
        val dependents = mutableMapOf<UUID, MutableList<UUID>>()
        topics.forEach { entry -> (entry.content as TutorTopic).prerequisites.forEach { prerequisite ->
            dependents.getOrPut(prerequisite) { mutableListOf() }.add(entry.id)
        } }
        val ready = java.util.ArrayDeque<UUID>(remaining.filterValues { it == 0 }.keys)
        var visited = 0
        while (ready.isNotEmpty()) {
            val id = ready.removeFirst()
            visited++
            dependents[id].orEmpty().forEach { dependent ->
                val next = remaining.getValue(dependent) - 1
                remaining[dependent] = next
                if (next == 0) ready.addLast(dependent)
            }
        }
        require(visited == topics.size) { "Curriculum prerequisite cycle" }
    }

    private fun validateGroup(group: List<LearningEntry>) {
        require(group.size <= TutorLimits.TOPICS)
        val names = group.map { LearningRules.normalized((it.content as TutorTopic).title) }
        require(names.distinct().size == names.size) { "Duplicate topic" }
        group.forEach { entry ->
            val topic = entry.content as TutorTopic
            require(topic.prerequisites.all { prerequisite ->
                prerequisite != entry.id && (byId[prerequisite]?.content as? TutorTopic)?.subject == topic.subject
            }) { "Invalid prerequisite" }
        }
    }

    fun blockers(entry: LearningEntry, completed: List<TutorRef>): List<UUID> =
        (entry.content as TutorTopic).prerequisites.filter { id ->
            val prerequisite = byId.getValue(id)
            completed.none { it.matches(prerequisite) }
        }
}

internal fun LearningSnapshot.tutorEntries() = entries.filter { it.content is TutorRecord }
internal fun LearningSnapshot.diagnosticItems(id: UUID) = tutorEntries().filter {
    (it.content as? TutorDiagnosticItem)?.diagnostic == id
}.sortedBy { (it.content as TutorDiagnosticItem).position }

internal fun validateTutor(snapshot: LearningSnapshot) {
    val entries = snapshot.tutorEntries()
    TutorGraph(entries).validate()
    val subjects = entries.filter { it.content is TutorSubject }.map { it.id }.toSet()
    val preferences = entries.mapNotNull { it.content as? TutorPreferences }
    require(preferences.map { it.subject }.distinct().size == preferences.size)
    require(preferences.all { it.subject == null || it.subject in subjects })
    val topics = entries.filter { it.content is TutorTopic }.associateBy { it.id }
    val lessons = entries.mapNotNull { it.content as? TutorLesson }
    require(lessons.map { it.topic.id }.distinct().size == lessons.size)
    require(lessons.all { it.topic.id in topics })
    val runs = entries.mapNotNull { it.content as? TutorLessonRun }
    require(runs.count { it.state == TutorRunState.ACTIVE } +
        entries.count { (it.content as? TutorDiagnostic)?.let { header -> header.submittedAt == null } == true } <= 1)
    validateDiagnostics(snapshot, entries)
    validatePlanning(snapshot)
}

private fun validateDiagnostics(snapshot: LearningSnapshot, entries: List<LearningEntry>) {
    val headers = entries.filter { it.content is TutorDiagnostic }
    val groups = entries.mapNotNull { it.content as? TutorDiagnosticItem }.groupBy { it.diagnostic }
    require(headers.count { (it.content as TutorDiagnostic).submittedAt == null } <= 1)
    require(headers.map { it.id }.toSet() == groups.keys)
    headers.forEach { entry ->
        val header = entry.content as TutorDiagnostic
        val items = snapshot.diagnosticItems(entry.id).map { it.content as TutorDiagnosticItem }
        require(items.size == header.count && items.map { it.position } == items.indices.toList())
        require(items.map { it.question.id }.distinct().size == items.size)
    }
}
