/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import java.io.*
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.util.UUID
import org.vaachak.study.core.StudyDurableFiles
import org.vaachak.study.core.vault.LearningKey
import org.vaachak.study.core.vault.LocalLearningStore

/** A single fresh-destination activation. Never replace or merge a populated workspace.
 * The visibility boundary is an atomic directory publication; no live SQLite/XML import.
 * All paths are app-private. The caller must hold the process workspace exclusion gate.
 */
internal class WorkspaceRecovery(private val base: File, private val key: LearningKey) {
    companion object {
        private const val ACTIVE = "study-restored-v1"
        private const val MARKER = "workspace.v1"
        private const val MAGIC = 0x56574331
        private const val MAX_FILES = 10000
        private const val MAX_FILE = 128L * 1024 * 1024
        private const val MAX_TOTAL = 2L * 1024 * 1024 * 1024
        private val edition = Regex("[0-9a-f]{64}\\.(pdf|epub)")
        private val notebook = Regex("notebook-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.pdf")
        private val stem = Regex("(?:[0-9a-f]{64}|notebook-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})")
        private fun exists(file: File) = Files.exists(file.toPath(), NOFOLLOW_LINKS)
        private fun regular(file: File) = Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS)
        private fun directory(file: File) = Files.isDirectory(file.toPath(), NOFOLLOW_LINKS)
        private fun bookId(id: String) = edition.matches(id) || notebook.matches(id)
        fun root(base: File): File {
            val active = File(base, ACTIVE)
            if (!exists(active)) return base
            require(directory(active) && regular(File(active, MARKER)) && directory(File(active, "files"))) { "Incomplete restored workspace" }
            DataInputStream(FileInputStream(File(active, MARKER))).use { require(it.readInt() == MAGIC) { "Unsupported active workspace" } }
            return File(active, "files")
        }
        fun restored(base: File) = root(base) != base
        fun restoredTitles(base: File): Map<String, String> = if (restored(base)) readMarker(File(base, "$ACTIVE/$MARKER")).second else emptyMap()
        private fun readMarker(file: File): Pair<Boolean, Map<String, String>> {
            require(regular(file) && file.length() in 9..(4L * 1024 * 1024))
            return DataInputStream(BufferedInputStream(FileInputStream(file))).use { input ->
                require(input.readInt() == MAGIC) { "Unsupported workspace version" }
                val learning = input.readBoolean(); val count = input.readInt(); require(count in 0..MAX_FILES)
                val titles = linkedMapOf<String, String>()
                repeat(count) {
                    val id = input.readUTF(); val title = input.readUTF()
                    require(bookId(id) && title.length <= 100 && '\u0000' !in title && titles.put(id, title) == null)
                }
                require(input.read() == -1); learning to titles
            }
        }
        private fun verifyNotebook(file: File) {
            require(regular(file) && file.length() in 1..65536)
            val bytes = FileInputStream(file).use { input -> ByteArray(file.length().toInt()).also { DataInputStream(input).readFully(it); require(input.read() == -1) } }
            val count = requireNotNull(Regex("/Count ([0-9]{1,3}) /Kids").find(bytes.toString(Charsets.US_ASCII))).groupValues[1].toInt()
            require(count in 1..100 && bytes.contentEquals(StudyFiles.notebookPdf(count))) { "Unverified notebook PDF" }
        }
    }
    private class Budget {
        var nodes = 0; var bytes = 0L
        fun node() { require(++nodes <= MAX_FILES * 2) { "Workspace inventory limit" } }
        fun file(size: Long) { require(size in 0..MAX_FILE && bytes <= MAX_TOTAL - size); bytes += size }
    }
    private fun children(dir: File, visit: (File) -> Unit) {
        require(directory(dir))
        Files.newDirectoryStream(dir.toPath()).use { entries -> for (entry in entries) visit(entry.toFile()) }
    }
    private fun copy(from: File, to: File, budget: Budget, depth: Int = 0) {
        budget.node(); require(depth <= 18 && !Files.isSymbolicLink(from.toPath()))
        if (directory(from)) {
            StudyDurableFiles.ensureDirectory(to)
            children(from) { copy(it, File(to, it.name), budget, depth + 1) }
        } else {
            require(regular(from)); val size = from.length(); budget.file(size)
            StudyDurableFiles.ensureDirectory(requireNotNull(to.parentFile))
            require(!exists(to))
            FileInputStream(from).use { input -> FileOutputStream(to).use { output ->
                val buffer = ByteArray(65536); var left = size
                while (left > 0) {
                    val n = input.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt()); require(n > 0)
                    output.write(buffer, 0, n); left -= n
                }
                require(input.read() == -1); output.fd.sync()
            } }
        }
    }
    private fun verifyContent(files: File): Set<String> {
        require(directory(files)); val ids = linkedSetOf<String>(); val stems = hashSetOf<String>()
        children(files) { require(it.name in setOf("books", "study-notebook-meta") && directory(it)) }
        val books = File(files, "books"); val metadata = File(files, "study-notebook-meta")
        if (exists(books)) children(books) { item ->
            when {
                edition.matches(item.name) -> { StudyFiles.verifyEdition(item); require(stems.add(item.nameWithoutExtension)); ids.add(item.name) }
                notebook.matches(item.name) -> { verifyNotebook(item); require(stems.add(item.nameWithoutExtension)); ids.add(item.name) }
                item.name.startsWith(".notebook-") && item.name.endsWith(".pdf.pending") -> {
                    require(notebook.matches(item.name.removePrefix(".").removeSuffix(".pending"))); verifyNotebook(item)
                }
                directory(item) && item.name.contains(".inkread") -> {
                    // Preserve exact native sidecar names (including quarantines), never remap or restamp.
                    val original = item.name.substringBefore(".inkread")
                    require(stem.matches(original) && item.name.removePrefix(original).matches(Regex("\\.inkread(?:\\.stale(?:\\.[0-9]+)?)?")))
                }
                else -> error("Unsupported publication or sidecar entry")
            }
        }
        if (exists(metadata)) {
            val records = StudyNotebookStore(books, metadata)
            children(metadata) { item ->
                val id = item.name.removeSuffix(".meta")
                require(item.name.endsWith(".meta") && notebook.matches(id) && regular(item))
                requireNotNull(records.read(id))
            }
        }
        return ids
    }
    /** Extra detached copy is deliberate: no live streams while the archive is emitted. */
    fun export(destination: OutputStream, pass: CharArray, titles: Map<String, String>) {
        val current = root(base)
        val stage = Files.createTempDirectory(base.toPath(), ".workspace-export-").toFile()
        try {
            val files = File(stage, "files"); StudyDurableFiles.ensureDirectory(files); val budget = Budget()
            for (name in listOf("books", "study-notebook-meta")) {
                val src = File(current, name); if (exists(src)) copy(src, File(files, name), budget)
            }
            val ids = verifyContent(files)
            val learning = File(current, "study-learning/v1.bin")
            val hasLearning = exists(learning)
            if (hasLearning) FileOutputStream(File(stage, "learning.vbp")).use { out -> LocalLearningStore(learning, key).exportProtected(out, pass); out.fd.sync() }
            val valid = titles.filterKeys { it in ids }
            require(valid.size <= MAX_FILES)
            FileOutputStream(File(stage, MARKER)).use { raw ->
                val out = DataOutputStream(BufferedOutputStream(raw)); out.writeInt(MAGIC); out.writeBoolean(hasLearning); out.writeInt(valid.size)
                valid.toSortedMap().forEach { (id, title) -> require(title.length <= 100 && '\u0000' !in title); out.writeUTF(id); out.writeUTF(title) }
                out.flush(); raw.fd.sync()
            }
            WorkspaceArchive.write(stage.toPath(), destination, pass)
        } finally { check(stage.deleteRecursively()) }
    }
    fun stagedCount(): Int {
        var count = 0; var scanned = 0
        children(base) { file ->
            require(++scanned <= MAX_FILES)
            if (file.name.startsWith(".workspace-export-") || file.name.startsWith(".workspace-restore-") || file.name.startsWith(".vwa-restore-")) count++
        }
        return count
    }
    private fun requireFresh() {
        require(!exists(File(base, ACTIVE))) { "Restored workspace already exists" }
        for (name in listOf("books", "study-notebook-meta", "study-learning", "bookmarks", "reader.db", "reader.db-wal", "reader.db-shm", "reader.db-journal", "recents.json")) {
            val path = File(base, name)
            if (exists(path)) require(directory(path) && Files.newDirectoryStream(path.toPath()).use { !it.iterator().hasNext() }) { "Existing workspace data; restore refused" }
        }
    }
    /** The failure hook is only used by host regression tests before the commit boundary. */
    fun restore(source: InputStream, pass: CharArray, beforePublish: () -> Unit = {}) {
        requireFresh()
        val stage = File(base, ".workspace-restore-${UUID.randomUUID()}")
        try {
            WorkspaceArchive.readWorkspace(source, stage.toPath(), pass)
            children(stage) { require(it.name in setOf(MARKER, "learning.vbp", "files")) { "Detached-only data cannot be activated" } }
            val (hasLearning, titles) = readMarker(File(stage, MARKER))
            val files = File(stage, "files"); StudyDurableFiles.ensureDirectory(files)
            val ids = verifyContent(files); require(titles.keys.all { it in ids })
            val portable = File(stage, "learning.vbp"); require(exists(portable) == hasLearning)
            if (hasLearning) {
                require(regular(portable)); FileInputStream(portable).use { LocalLearningStore(File(files, "study-learning/v1.bin"), key).restoreProtected(it, pass) }
                Files.delete(portable.toPath())
            }
            WorkspaceArchive.syncTree(stage.toPath()); beforePublish(); requireFresh()
            StudyDurableFiles.publish(stage.toPath(), File(base, ACTIVE).toPath(), replace = false)
        } finally { if (exists(stage)) check(stage.deleteRecursively()) }
    }
}

/** Exclusion is held until native close runs, not merely until the reader screen disappears. */
internal object WorkspaceAccess {
    private var readers = 0
    private var exclusive = false
    @Synchronized fun enterReader(): Boolean { if (exclusive || readers != 0) return false; readers++; return true }
    @Synchronized fun leaveReader() { check(readers > 0); readers-- }
    @Synchronized private fun begin() { require(!exclusive && readers == 0) { "Close reader before workspace recovery" }; exclusive = true }
    @Synchronized private fun end() { check(exclusive); exclusive = false }
    fun <T> recovery(block: () -> T): T { begin(); try { return block() } finally { end() } }
}
