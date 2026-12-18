/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import java.io.*
import java.nio.file.Files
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
                ((sourceId.endsWith(".pdf") && target.matches(Regex("pdf-page:[0-9]{1,9}"))) ||
                 (sourceId.endsWith(".epub") && target.startsWith("pin:")))))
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
        val id = "notebook-${UUID.randomUUID()}.pdf"
        val dest = File(books, id)
        require(!dest.exists() && read(id) == null)
        val temp = Files.createTempFile(books.toPath(), ".new-notebook-", ".part")
        try {
            val pdf = StudyFiles.notebookPdf(pages)
            FileOutputStream(temp.toFile()).use { raw -> raw.write(pdf); raw.fd.sync() }
            write(id, record)
            // Publishing the PDF is the visibility boundary. No replacement of an existing book.
            StudyDurableFiles.publish(temp, dest.toPath(), replace = false)
            return dest
        } finally { Files.deleteIfExists(temp) }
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
