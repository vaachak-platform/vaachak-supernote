/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import java.io.*
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardOpenOption
import org.vaachak.study.core.StudyDurableFiles
import java.util.UUID

/** Metadata is committed before its PDF becomes visible in the library. A crash before publish
 * may leave an orphan record, never a half-linked visible notebook. Existing notebooks are not
 * renamed or rewritten. Single-process worker serializes creation and rename. */
internal class StudyNotebookStore(private val books: File, private val metadata: File) {
    class Record(val title: String, val sourceId: String?, val target: String?) {
        init {
            require(title.isNotBlank() && title.length <= 100 && '\u0000' !in title)
            require(sourceId == null || sourceId.matches(Regex("[0-9a-f]{64}\\.(pdf|epub)")))
            require(target == null || (sourceId != null && target.length in 1..8192 &&
                ((sourceId.endsWith(".pdf") && (target.matches(Regex("pdf-page:[0-9]{1,9}")) ||
                    (target.startsWith("pdf-glyph-v1:") && runCatching { org.vaachak.study.core.PdfGlyphLocator.page(requireNotNull(target)) }.isSuccess))) ||
                 (sourceId.endsWith(".epub") && (target.startsWith("pin:") ||
                    (target.startsWith("range:") && StudyEpubRange.validSelection(target)))))))
        }
    }
    private fun name(id: String): String {
        require(id.matches(Regex("notebook-[0-9a-f-]{36}\\.pdf")))
        UUID.fromString(id.removePrefix("notebook-").removeSuffix(".pdf"))
        return "$id.meta"
    }
    fun read(id: String): Record? {
        val file = File(metadata, name(id))
        if (!file.exists()) return null
        require(file.isFile && file.length() in 8..32_768)
        return DataInputStream(BufferedInputStream(FileInputStream(file))).use { input ->
            require(input.readInt() == MAGIC)
            val title = input.readUTF(); val source = input.readUTF().ifEmpty { null }
            val target = input.readUTF().ifEmpty { null }
            require(input.read() == -1)
            Record(title, source, target)
        }
    }
    fun write(id: String, record: Record) {
        val dest = File(metadata, name(id)); StudyDurableFiles.ensureDirectory(metadata)
        val temp = Files.createTempFile(metadata.toPath(), ".note-meta-", ".part")
        try {
            FileOutputStream(temp.toFile()).use { raw ->
                val out = DataOutputStream(BufferedOutputStream(raw))
                out.writeInt(MAGIC); out.writeUTF(record.title); out.writeUTF(record.sourceId.orEmpty()); out.writeUTF(record.target.orEmpty())
                out.flush(); raw.fd.sync()
            }
            StudyDurableFiles.publish(temp, dest.toPath(), replace = true)
        } finally { Files.deleteIfExists(temp) }
    }
    fun create(record: Record, pages: Int): File {
        StudyDurableFiles.ensureDirectory(books)
        val pdf = StudyFiles.notebookPdf(pages)
        val id = "notebook-${UUID.randomUUID()}.pdf"
        val dest = File(books, id)
        require(!dest.exists() && read(id) == null)
        // The staged filename contains the same fresh notebook identity as its metadata.
        // Do not delete a staged file on failure: it may be the only recoverable publication.
        val pending = pendingFile(id)
        Files.newOutputStream(pending.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE).use { it.write(pdf) }
        java.nio.channels.FileChannel.open(pending.toPath(), StandardOpenOption.WRITE).use { it.force(true) }
        write(id, record)
        StudyDurableFiles.publish(pending.toPath(), dest.toPath(), replace = false)
        return dest
    }
    private fun pendingFile(id: String): File {
        name(id)
        return File(books, ".$id.pending")
    }
    /** Only new-format, explicitly paired pending files are candidates. Never guess an old PDF. */
    fun pendingIds(): List<String> {
        if (!books.exists()) return emptyList()
        val result = mutableListOf<String>()
        var scanned = 0
        Files.newDirectoryStream(books.toPath()).use { entries ->
            for (entry in entries) {
                require(++scanned <= 10_000) { "Notebook recovery inventory limit exceeded" }
                val filename = entry.fileName.toString()
                if (!filename.startsWith(".notebook-") || !filename.endsWith(".pdf.pending")) continue
                val id = filename.removePrefix(".").removeSuffix(".pending")
                name(id)
                if (Files.isRegularFile(entry, LinkOption.NOFOLLOW_LINKS) && !File(books, id).exists() && read(id) != null) result.add(id)
            }
        }
        return result.sorted()
    }
    fun recoverPending(id: String): File {
        val recordFile = File(metadata, name(id))
        require(Files.isRegularFile(recordFile.toPath(), LinkOption.NOFOLLOW_LINKS))
        requireNotNull(read(id)) { "Pending notebook metadata unavailable" }
        val pending = pendingFile(id)
        val dest = File(books, id)
        require(!Files.exists(dest.toPath(), LinkOption.NOFOLLOW_LINKS)) { "Notebook already exists" }
        // A previously published sidecar is ambiguous; retain it without reattaching.
        require(!Files.exists(File(books, dest.nameWithoutExtension + ".inkread").toPath(), LinkOption.NOFOLLOW_LINKS))
        require(Files.isRegularFile(pending.toPath(), LinkOption.NOFOLLOW_LINKS))
        require(pending.length() in 1..65_536)
        val bytes = FileInputStream(pending).use { input ->
            val result = ByteArray(pending.length().toInt().also { require(it in 1..65_536) })
            DataInputStream(input).readFully(result); require(input.read() == -1); result
        }
        val match = Regex("/Count ([0-9]{1,3}) /Kids").find(bytes.toString(Charsets.US_ASCII))
        val pages = requireNotNull(match).groupValues[1].toInt()
        require(pages in 1..100 && bytes.contentEquals(StudyFiles.notebookPdf(pages))) { "Unverified pending notebook" }
        java.nio.channels.FileChannel.open(pending.toPath(), StandardOpenOption.WRITE).use { it.force(true) }
        java.nio.channels.FileChannel.open(recordFile.toPath(), StandardOpenOption.WRITE).use { it.force(true) }
        java.nio.channels.FileChannel.open(metadata.toPath(), StandardOpenOption.READ).use { it.force(true) }
        StudyDurableFiles.publish(pending.toPath(), dest.toPath(), replace = false)
        return dest
    }
    /** Read-only bounded recovery inventory. Never remove or republish orphan records. */
    fun orphanCount(): Int {
        if (!metadata.exists()) return 0
        var scanned = 0
        var orphaned = 0
        Files.newDirectoryStream(metadata.toPath()).use { entries ->
            for (entry in entries) {
                require(++scanned <= 10_000) { "Notebook metadata inventory limit exceeded" }
                val filename = entry.fileName.toString()
                if (!filename.endsWith(".pdf.meta")) continue
                val id = filename.removeSuffix(".meta")
                name(id)
                if (!File(books, id).isFile) orphaned++
            }
        }
        return orphaned
    }
    private companion object { const val MAGIC = 0x564e3031 }
}
