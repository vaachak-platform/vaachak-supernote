/* SPDX-License-Identifier: AGPL-3.0-only */
package org.vaachak.study.core.vault

import java.io.*
import java.nio.file.Files
import java.security.MessageDigest
import org.vaachak.study.core.StudyDurableFiles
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
        return loadSnapshot(file)
    }
    private fun loadSnapshot(source: File): List<LearningEntry> {
        require(source.isFile && source.length() in 8..LearningLimits.MAX_TOTAL_BYTES)
        return DataInputStream(BufferedInputStream(FileInputStream(source))).use { input ->
            require(input.readInt() == MAGIC)
            val count = input.readInt(); require(count in 0..LearningLimits.MAX_RECORDS)
            var total = 8L
            val entries = List(count) {
                val id = UUID(input.readLong(), input.readLong()); val revision = input.readLong()
                val size = input.readInt(); require(size in 1..LearningLimits.MAX_RECORD_BYTES)
                total += 28L + size
                require(total <= LearningLimits.MAX_TOTAL_BYTES)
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
        StudyDurableFiles.ensureDirectory(parent)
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
            StudyDurableFiles.publish(temporary, file.toPath(), replace = true)
        } finally { Files.deleteIfExists(temporary) }
    }
    /** Export only the current unencrypted learning snapshot, not books, ink or legacy vaults. */
    fun exportSnapshot(destination: OutputStream) = synchronized(lock) {
        require(file.isFile) { "No learning snapshot to export" }
        loadSnapshot(file)
        val size = file.length()
        require(size in 8..LearningLimits.MAX_TOTAL_BYTES)
        val digest = MessageDigest.getInstance("SHA-256")
        val out = DataOutputStream(BufferedOutputStream(destination))
        out.writeInt(BACKUP_MAGIC); out.writeInt(size.toInt())
        FileInputStream(file).use { source -> copyExact(source, out, size, digest); require(source.read() == -1) }
        out.write(digest.digest()); out.flush()
    }

    /** Validate the entire envelope before publishing. Never merge or replace different live data. */
    fun restoreSnapshot(source: InputStream): Boolean = synchronized(lock) {
        val input = DataInputStream(BufferedInputStream(source))
        require(input.readInt() == BACKUP_MAGIC) { "Unsupported backup or legacy format" }
        val size = input.readInt().toLong()
        require(size in 8..LearningLimits.MAX_TOTAL_BYTES)
        val parent = requireNotNull(file.absoluteFile.parentFile)
        StudyDurableFiles.ensureDirectory(parent)
        val temp = Files.createTempFile(parent.toPath(), ".restore-", ".part")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            FileOutputStream(temp.toFile()).use { raw ->
                copyExact(input, raw, size, digest); raw.fd.sync()
            }
            val expected = ByteArray(32); input.readFully(expected)
            require(MessageDigest.isEqual(expected, digest.digest()) && input.read() == -1) { "Invalid backup checksum or trailing data" }
            loadSnapshot(temp.toFile())
            if (file.exists()) {
                loadSnapshot(file)
                require(file.length() == size && sameBytes(file, temp.toFile())) { "Existing learning snapshot differs; restore refused" }
                false
            } else {
                StudyDurableFiles.publish(temp, file.toPath(), replace = false)
                true
            }
        } finally { Files.deleteIfExists(temp) }
    }
    private fun copyExact(source: InputStream, out: OutputStream, size: Long, digest: MessageDigest) {
        val buffer = ByteArray(8192)
        var left = size
        while (left > 0) {
            val count = source.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
            if (count <= 0) throw EOFException("Truncated learning backup")
            out.write(buffer, 0, count); digest.update(buffer, 0, count); left -= count
        }
    }
    private fun sameBytes(a: File, b: File): Boolean {
        return DataInputStream(BufferedInputStream(FileInputStream(a))).use { first ->
            DataInputStream(BufferedInputStream(FileInputStream(b))).use { second ->
                val x = ByteArray(8192); val y = ByteArray(8192)
                var left = a.length()
                while (left > 0) {
                    val count = minOf(left, x.size.toLong()).toInt()
                    first.readFully(x, 0, count); second.readFully(y, 0, count)
                    if (!x.contentEquals(y)) return false
                    left -= count
                }
                first.read() == -1 && second.read() == -1
            }
        }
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
    private companion object { const val MAGIC = 0x56533331; const val BACKUP_MAGIC = 0x56424b31; val lock = Any() }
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
