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
