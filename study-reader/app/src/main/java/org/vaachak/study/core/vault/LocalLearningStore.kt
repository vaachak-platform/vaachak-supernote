/* SPDX-License-Identifier: AGPL-3.0-only */
package org.vaachak.study.core.vault

import java.io.*
import java.nio.file.Files
import java.nio.file.LinkOption
import java.security.MessageDigest
import org.vaachak.study.core.StudyDurableFiles
import java.util.UUID
import org.vaachak.study.core.ReaderSourceAnchor

/** Single-process local learning snapshot. The production caller supplies a device-bound key.
 * Legacy VS31 snapshots remain readable; first mutation or explicit protection publishes VLS2.
 * No legacy Room vault import, user-authenticated access, or secure deletion is implied.
 */
internal class LocalLearningStore(private val file: File, private val key: LearningKey? = null) {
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
        if (!snapshotExists()) return emptyList()
        val bytes = snapshotBytes()
        try { return decodeSnapshot(bytes) } finally { bytes.fill(0) }
    }
    // Serialized app-private writers. Refuse even dangling leaf links; this is not a
    // hostile concurrent-filesystem guarantee.
    private fun snapshotExists(): Boolean {
        val path = file.toPath()
        require(!Files.isSymbolicLink(path)) { "Unexpected learning snapshot link" }
        return Files.exists(path, LinkOption.NOFOLLOW_LINKS)
    }
    private fun snapshotBytes(): ByteArray {
        require(Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS) && file.length() in 8..(LearningLimits.MAX_TOTAL_BYTES + ProtectedSnapshot.OVERHEAD))
        val bytes = FileInputStream(file).use { readBounded(it, LearningLimits.MAX_TOTAL_BYTES + ProtectedSnapshot.OVERHEAD) }
        if (!ProtectedSnapshot.isDevice(bytes)) {
            require(bytes.size.toLong() <= LearningLimits.MAX_TOTAL_BYTES)
            // A device key is provisioned only when protection starts. If publication was
            // interrupted, an old plaintext snapshot can still be explicitly protected again.
            return bytes
        }
        val existing = requireNotNull(key?.existing()) { "Protected learning key unavailable" }
        return ProtectedSnapshot.openDevice(bytes, existing)
    }
    private fun decodeSnapshot(bytes: ByteArray): List<LearningEntry> {
        require(bytes.size.toLong() in 8..LearningLimits.MAX_TOTAL_BYTES)
        return DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            require(input.readInt() == MAGIC)
            val count = input.readInt(); require(count in 0..LearningLimits.MAX_RECORDS)
            var total = 8L
            val entries = List(count) {
                val id = UUID(input.readLong(), input.readLong()); val revision = input.readLong()
                val size = input.readInt(); require(size in 1..LearningLimits.MAX_RECORD_BYTES)
                total += 28L + size
                require(total <= LearningLimits.MAX_TOTAL_BYTES)
                val payload = ByteArray(size); input.readFully(payload)
                try { LearningEntry(id, revision, LearningWire.decode(payload)) } finally { payload.fill(0) }
            }
            require(input.read() == -1); validate(entries); entries
        }
    }
    private fun save(before: List<LearningEntry>, after: List<LearningEntry>) {
        validate(after)
        if (before.map { it.id to it.revision } == after.map { it.id to it.revision }) return
        val buffer = ByteArrayOutputStream()
        val out = DataOutputStream(buffer)
        out.writeInt(MAGIC); out.writeInt(after.size)
        var total = 8L
        after.forEach { entry ->
            val bytes = LearningWire.encode(entry.content)
            try {
                total += 28L + bytes.size
                require(total <= LearningLimits.MAX_TOTAL_BYTES) { "Learning storage capacity reached" }
                out.writeLong(entry.id.mostSignificantBits); out.writeLong(entry.id.leastSignificantBits)
                out.writeLong(entry.revision); out.writeInt(bytes.size); out.write(bytes)
            } finally { bytes.fill(0) }
        }
        // Preserve D05-A worst-case answer growth reservations.
        val active = LearningSnapshot(after).activeExam()
        val reserve = if (active == null) 0L else after.mapNotNull { it.content as? ExamItem }
            .filter { it.exam == active.id }.sumOf { (LearningLimits.MAX_OPTIONS - it.selected.size).toLong() * 4 }
        val pending = LearningSnapshot(after).pendingPractice().map { it.content as PendingPracticeItem }
        val practiceReserve = pending.sumOf { (LearningLimits.MAX_OPTIONS - it.selected.size).toLong() * 4 } +
            (if (pending.firstOrNull()?.independent == true) 128L else 0L)
        require(total + reserve + practiceReserve <= LearningLimits.MAX_TOTAL_BYTES)
        out.flush()
        val bytes = buffer.toByteArray()
        try { publishSnapshot(bytes, snapshotExists()) } finally { bytes.fill(0) }
    }
    private fun publishSnapshot(bytes: ByteArray, replace: Boolean) {
        require(snapshotExists() == replace) { "Learning destination changed" }
        val stored = if (key == null) bytes else {
            // Existing encrypted data was authenticated by load() or restore comparison before
            // reaching this write. Never generate a replacement key for an encrypted file.
            val existing = key.existing()
            val secret = if (existing != null) existing else {
                require(!isProtectedFile()) { "Protected learning key unavailable" }
                key.create()
            }
            ProtectedSnapshot.sealDevice(bytes, secret)
        }
        val parent = requireNotNull(file.absoluteFile.parentFile)
        StudyDurableFiles.ensureDirectory(parent)
        val temp = Files.createTempFile(parent.toPath(), ".learning-", ".part")
        try {
            FileOutputStream(temp.toFile()).use { raw -> raw.write(stored); raw.fd.sync() }
            StudyDurableFiles.publish(temp, file.toPath(), replace)
        } finally { Files.deleteIfExists(temp) }
    }
    private fun isProtectedFile(): Boolean = snapshotExists() && file.length() >= 4 &&
        DataInputStream(FileInputStream(file)).use { ProtectedSnapshot.isDevice(ByteArray(4).also(it::readFully)) }

    /** Explicit conversion of current local data only, not the legacy Android Study vault. */
    fun protectCurrent(): Boolean = synchronized(lock) {
        requireNotNull(key)
        if (!snapshotExists()) return@synchronized false
        val bytes = snapshotBytes()
        try {
            decodeSnapshot(bytes)
            if (isProtectedFile()) false else { publishSnapshot(bytes, true); true }
        } finally { bytes.fill(0) }
    }

    /** Retained for old-format test compatibility only. No app caller can export plaintext. */
    fun exportSnapshot(destination: OutputStream) = synchronized(lock) {
        require(key == null) { "Plaintext export disabled" }
        val bytes = snapshotBytes()
        try {
            decodeSnapshot(bytes)
            val out = DataOutputStream(BufferedOutputStream(destination))
            out.writeInt(BACKUP_MAGIC); out.writeInt(bytes.size); out.write(bytes)
            out.write(MessageDigest.getInstance("SHA-256").digest(bytes)); out.flush()
        } finally { bytes.fill(0) }
    }

    /** Explicit import of the old unprotected D05-A VBK1 format into the current store. */
    fun restoreSnapshot(source: InputStream): Boolean = synchronized(lock) {
        val input = DataInputStream(BufferedInputStream(source))
        require(input.readInt() == BACKUP_MAGIC) { "Unsupported backup or legacy format" }
        val size = input.readInt().toLong()
        require(size in 8..LearningLimits.MAX_TOTAL_BYTES)
        val bytes = ByteArray(size.toInt())
        try {
            input.readFully(bytes)
            val expected = ByteArray(32); input.readFully(expected)
            require(MessageDigest.isEqual(expected, MessageDigest.getInstance("SHA-256").digest(bytes)) && input.read() == -1)
            restoreBytes(bytes)
        } finally { bytes.fill(0) }
    }
    fun exportProtected(destination: OutputStream, password: CharArray) = synchronized(lock) {
        requireNotNull(key)
        val bytes = snapshotBytes()
        try {
            decodeSnapshot(bytes)
            destination.write(ProtectedSnapshot.sealPortable(bytes, password)); destination.flush()
        } finally { bytes.fill(0) }
    }
    fun restoreProtected(source: InputStream, password: CharArray): Boolean = synchronized(lock) {
        requireNotNull(key)
        val encrypted = readBounded(source, LearningLimits.MAX_TOTAL_BYTES + ProtectedSnapshot.OVERHEAD)
        val bytes = ProtectedSnapshot.openPortable(encrypted, password)
        try { restoreBytes(bytes) } finally { bytes.fill(0) }
    }
    private fun restoreBytes(bytes: ByteArray): Boolean {
        decodeSnapshot(bytes)
        if (snapshotExists()) {
            val current = snapshotBytes()
            try {
                decodeSnapshot(current)
                require(current.contentEquals(bytes)) { "Existing learning snapshot differs; restore refused" }
            } finally { current.fill(0) }
            // An identical legacy plaintext snapshot may be explicitly upgraded on restore.
            if (key != null && !isProtectedFile()) publishSnapshot(bytes, true)
            return false
        }
        publishSnapshot(bytes, false)
        return true
    }
    private fun readBounded(source: InputStream, maximum: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val count = source.read(buffer)
            if (count == -1) break
            require(count > 0)
            total += count; require(total <= maximum)
            out.write(buffer, 0, count)
        }
        return out.toByteArray()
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
    is ReadingAnnotation -> content.source
    is LearningCard -> content.draft.source
    is QuestionDraft -> content.source
    is PracticeItem -> content.question.source
    is ExamItem -> content.question.source
    is TutorTopic -> content.source
    is TutorDiagnosticItem -> content.draft.source
    else -> null
}
