package dev.jraghavan.inkread

import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class StudyNotebookStoreTest {
    private fun withStore(block: (StudyNotebookStore, File, File) -> Unit) {
        val root=Files.createTempDirectory("study-notebook-test").toFile()
        try { val books=File(root,"books"); val meta=File(root,"meta"); block(StudyNotebookStore(books,meta),books,meta) }
        finally { root.deleteRecursively() }
    }
    @Test fun recoversOnlyPairedPendingNotebook() = withStore { store,books,meta ->
        val id = "notebook-00000000-0000-0000-0000-000000000002.pdf"
        store.write(id, StudyNotebookStore.Record("Recover",null,null))
        books.mkdirs(); val pending = File(books, ".$id.pending")
        val pdf = StudyFiles.notebookPdf(3); pending.writeBytes(pdf)
        val before = File(meta,"$id.meta").readBytes()
        assertEquals(listOf(id), store.pendingIds()); assertEquals(1, store.orphanCount())
        val dest = store.recoverPending(id)
        assertTrue(dest.readBytes().contentEquals(pdf)); assertFalse(pending.exists())
        assertTrue(before.contentEquals(File(meta,"$id.meta").readBytes()))
        assertEquals(0, store.orphanCount())
        assertThrows(IllegalArgumentException::class.java) { store.recoverPending(id) }
    }
    @Test fun refusesMalformedPendingAndExistingInk() = withStore { store,books,_ ->
        val id = "notebook-00000000-0000-0000-0000-000000000003.pdf"
        store.write(id, StudyNotebookStore.Record("Recover",null,null))
        books.mkdirs(); val pending = File(books, ".$id.pending")
        pending.writeText("%PDF- invalid")
        assertThrows(IllegalArgumentException::class.java) { store.recoverPending(id) }
        assertEquals("%PDF- invalid", pending.readText()); assertFalse(File(books,id).exists())
        val pdf = StudyFiles.notebookPdf(1); pending.writeBytes(pdf)
        File(books, id.removeSuffix(".pdf")+".inkread").mkdirs()
        assertThrows(IllegalArgumentException::class.java) { store.recoverPending(id) }
        assertTrue(pdf.contentEquals(pending.readBytes())); assertFalse(File(books,id).exists())
    }
    @Test fun orphanInventoryPreservesRecords() = withStore { store,books,meta ->
        val id = "notebook-00000000-0000-0000-0000-000000000001.pdf"
        store.write(id, StudyNotebookStore.Record("Orphan",null,null))
        val record = File(meta,"$id.meta")
        val before = record.readBytes()
        assertEquals(1,store.orphanCount())
        assertTrue(before.contentEquals(record.readBytes()))
        assertFalse(File(books,id).exists())
        store.create(StudyNotebookStore.Record("Published",null,null),1)
        assertEquals(1,store.orphanCount())
    }
    @Test fun publishesPdfWithLinkedMetadata() = withStore { store,books,meta ->
        val source="a".repeat(64)+".pdf"
        val file=store.create(StudyNotebookStore.Record("Notes",source,"pdf-page:4"),2)
        assertTrue(file.isFile); assertTrue(file.readText(Charsets.ISO_8859_1).startsWith("%PDF-"))
        val restored=StudyNotebookStore(books,meta).read(file.name)!!
        assertEquals("Notes",restored.title); assertEquals(source,restored.sourceId); assertEquals("pdf-page:4",restored.target)
        store.write(file.name,StudyNotebookStore.Record("Renamed",restored.sourceId,restored.target))
        assertEquals("Renamed",store.read(file.name)!!.title); assertEquals("pdf-page:4",store.read(file.name)!!.target)
        // R4.10.1: exact glyph link validation, persistence and failure cases.
        val exact="pdf-glyph-v1:4:1:3:Text: with colon"
        val selected=store.create(StudyNotebookStore.Record("Selected",source,exact),1)
        val linked=StudyNotebookStore(books,meta).read(selected.name)!!
        assertEquals(source,linked.sourceId); assertEquals(exact,linked.target)
        val before=books.listFiles().orEmpty().map { it.name }.toSet()
        for (invalid in listOf("pdf-glyph-v1:4:3:1:Text","pdf-glyph-v1:-1:1:3:Text",
                "pdf-glyph-v1:4:1:3:", "pdf-glyph-v1:4:1:3", "pdf-glyph-v1:bad:1:3:Text")) {
            assertThrows(IllegalArgumentException::class.java) {
                store.create(StudyNotebookStore.Record("Invalid",source,invalid),1)
            }
        }
        assertThrows(IllegalArgumentException::class.java) { StudyNotebookStore.Record("Missing source",null,exact) }
        assertThrows(IllegalArgumentException::class.java) { StudyNotebookStore.Record("Wrong edition","a".repeat(64)+".epub",exact) }
        assertNull(StudyNotebookStore.Record("No target",source,null).target)
        assertNull(StudyNotebookStore.Record("Standalone",null,null).target)
        assertEquals(before,books.listFiles().orEmpty().map { it.name }.toSet())
    }
    @Test fun invalidCreationLeavesNoPublishedNotebook() = withStore { store,books,_ ->
        assertThrows(IllegalArgumentException::class.java) { store.create(StudyNotebookStore.Record("Notes",null,null),0) }
        assertTrue(books.listFiles().orEmpty().isEmpty())
    }
    @Test fun corruptMetadataFailsClosed() = withStore { store,_,meta ->
        val file=store.create(StudyNotebookStore.Record("Notes",null,null),1)
        File(meta,"${file.name}.meta").writeBytes(byteArrayOf(1,2,3))
        assertThrows(IllegalArgumentException::class.java) { store.read(file.name) }
        assertTrue(file.isFile)
    }
}
