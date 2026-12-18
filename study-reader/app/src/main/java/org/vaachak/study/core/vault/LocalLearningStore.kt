/* SPDX-License-Identifier: AGPL-3.0-only */
package org.vaachak.study.core.vault

import java.io.*
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import org.vaachak.study.core.ReaderSourceAnchor

/** Plain private local snapshot, deliberately separate from the Android encrypted vault.
 * One process, serialized transactions, no writes from the reader/stylus thread.
 * Atomic same-filesystem replace; on failure the previous snapshot remains readable.
 */
internal class LocalLearningStore(private val file: File) {
    fun read(): LearningSnapshot = synchronized(lock) { LearningSnapshot(load()) }
    fun <T> learning(action: LearningLedger.() -> T): T = synchronized(lock) {
        val before = load(); requireIdle(before)
        val ledger = LearningLedger(before); val result = ledger.action()
        save(before, ledger.snapshot.entries); result
    }
    fun <T> exam(action: ExamLedger.() -> T): T = synchronized(lock) {
        val before = load(); require(activeTutor(LearningSnapshot(before)) == null && LearningSnapshot(before).pendingPractice().isEmpty())
        val ledger = ExamLedger(before); val result = ledger.action()
        save(before, ledger.snapshot.entries); result
    }
    fun <T> tutor(action: TutorLedger.() -> T): T = synchronized(lock) {
        val before = load(); require(LearningSnapshot(before).activeExam() == null && LearningSnapshot(before).pendingPractice().isEmpty())
        val ledger = TutorLedger(before); val result = ledger.action()
        save(before, ledger.snapshot.entries); result
    }
    fun <T> practice(action: PracticeLedger.() -> T): T = synchronized(lock) {
        val before = load(); val ledger = PracticeLedger(before); val result = ledger.action()
        save(before, ledger.snapshot.entries); result
    }
    private fun requireIdle(entries: List<LearningEntry>) {
        val snapshot = LearningSnapshot(entries)
        require(snapshot.activeExam() == null && activeTutor(snapshot) == null && snapshot.pendingPractice().isEmpty())
    }
    private fun load(): List<LearningEntry> {
        if (!file.exists()) return emptyList()
        require(file.isFile && file.length() in 8..LearningLimits.MAX_TOTAL_BYTES)
        return DataInputStream(BufferedInputStream(FileInputStream(file))).use { input ->
            require(input.readInt() == MAGIC)
            val count = input.readInt(); require(count in 0..LearningLimits.MAX_RECORDS)
            val entries = List(count) {
                val id = UUID(input.readLong(), input.readLong()); val revision = input.readLong()
                val size = input.readInt(); require(size in 1..LearningLimits.MAX_RECORD_BYTES)
                val bytes = ByteArray(size); input.readFully(bytes)
                LearningEntry(id, revision, LearningWire.decode(bytes))
            }
            require(input.read() == -1); validate(entries); entries
        }
    }
    private fun save(before: List<LearningEntry>, after: List<LearningEntry>) {
        validate(after)
        if (before.map { it.id to it.revision } == after.map { it.id to it.revision }) return
        val parent = requireNotNull(file.absoluteFile.parentFile)
        Files.createDirectories(parent.toPath())
        val temporary = Files.createTempFile(parent.toPath(), ".learning-", ".part")
        try {
            FileOutputStream(temporary.toFile()).use { raw ->
                val out = DataOutputStream(BufferedOutputStream(raw))
                out.writeInt(MAGIC); out.writeInt(after.size)
                var total = 8L
                after.forEach { entry ->
                    val bytes = LearningWire.encode(entry.content)
                    total += 28L + bytes.size
                    require(total <= LearningLimits.MAX_TOTAL_BYTES) { "Learning storage capacity reached" }
                    out.writeLong(entry.id.mostSignificantBits); out.writeLong(entry.id.leastSignificantBits)
                    out.writeLong(entry.revision); out.writeInt(bytes.size); out.write(bytes)
                }
                // Reserve worst-case answer growth while a timed exam is active.
                val active = LearningSnapshot(after).activeExam()
                val reserve = if (active == null) 0L else after.mapNotNull { it.content as? ExamItem }
                    .filter { it.exam == active.id }.sumOf { (LearningLimits.MAX_OPTIONS - it.selected.size).toLong() * 4 }
                val pending = LearningSnapshot(after).pendingPractice().map { it.content as PendingPracticeItem }
                val practiceReserve = pending.sumOf { (LearningLimits.MAX_OPTIONS - it.selected.size).toLong() * 4 } +
                    (if (pending.firstOrNull()?.independent == true) 128L else 0L)
                require(total + reserve + practiceReserve <= LearningLimits.MAX_TOTAL_BYTES)
                out.flush(); raw.fd.sync()
            }
            Files.move(temporary, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally { Files.deleteIfExists(temporary) }
    }
    private fun validate(entries: List<LearningEntry>) {
        require(entries.size <= LearningLimits.MAX_RECORDS && entries.map { it.id }.distinct().size == entries.size)
        val snapshot = LearningSnapshot(entries)
        validateExams(snapshot); validateTutor(snapshot); validatePractice(snapshot)
        val decks = snapshot.decks.map { it.id }.toSet()
        require(snapshot.cards.all { (it.content as LearningCard).deck in decks })
        snapshot.attempts.values.forEach { group ->
            val items = group.map { it.content as PracticeItem }
            require(items.all { it.count == items.size } && items.map { it.position }.toSet() == items.indices.toSet())
        }
    }
    private companion object { const val MAGIC = 0x56533331; val lock = Any() }
}

internal fun sourceOf(content: LearningContent): ReaderSourceAnchor? = when (content) {
    is LearningCard -> content.draft.source
    is QuestionDraft -> content.source
    is PracticeItem -> content.question.source
    is ExamItem -> content.question.source
    is TutorTopic -> content.source
    is TutorDiagnosticItem -> content.draft.source
    else -> null
}
