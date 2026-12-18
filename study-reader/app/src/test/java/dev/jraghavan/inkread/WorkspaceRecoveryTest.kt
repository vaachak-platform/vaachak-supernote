/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.UUID
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import org.junit.Assert.*
import org.junit.Test
import org.vaachak.study.core.vault.LearningKey
import org.vaachak.study.core.vault.LocalLearningStore
import org.vaachak.study.core.vault.ProtectedSnapshot

class WorkspaceRecoveryTest {
    private class TestKey : LearningKey {
        var value: SecretKey? = null
        override fun existing() = value
        override fun create(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey().also { value = it }
    }
    private fun fixture(block: (File, File, CharArray) -> Unit) {
        val root = Files.createTempDirectory("workspace-test").toFile()
        val pass = UUID.randomUUID().toString().toCharArray()
        try { block(File(root, "src").apply { mkdir() }, File(root, "dst").apply { mkdir() }, pass) }
        finally { pass.fill('\u0000'); root.deleteRecursively() }
    }
    private fun exported(source: File, key: TestKey, pass: CharArray, titles: Map<String,String> = emptyMap()): ByteArray =
        ByteArrayOutputStream().also { WorkspaceRecovery(source, key).export(it, pass, titles) }.toByteArray()
    private fun book(source: File): File = StudyFiles.admit(File(source, "books"), StudyFiles.notebookPdf(2).inputStream())
    @Test fun wholeContentRoundTripPreservesOriginalAndUsesNewKey() = fixture { src, dst, pass ->
        val first = TestKey(); val second = TestKey(); val publication = book(src)
        val note = StudyNotebookStore(File(src,"books"),File(src,"study-notebook-meta")).create(StudyNotebookStore.Record("Notes",publication.name,"pdf-page:0"),2)
        val ink = File(src,"books/${publication.nameWithoutExtension}.inkread/annotations/page-0001.inkbin"); ink.parentFile!!.mkdirs(); ink.writeBytes(byteArrayOf(1,2,3))
        val original = LocalLearningStore(File(src,"study-learning/v1.bin"),first); original.learning { deck("Deck") }
        val id = original.read().decks.single().id
        val archive = exported(src,first,pass,mapOf(publication.name to "Title"))
        WorkspaceRecovery(dst,second).restore(archive.inputStream(),pass)
        val root = WorkspaceRecovery.root(dst); assertTrue(root != dst)
        assertTrue(publication.readBytes().contentEquals(File(root,"books/${publication.name}").readBytes()))
        assertTrue(ink.readBytes().contentEquals(File(root,ink.relativeTo(src).path).readBytes()))
        assertEquals("Title",WorkspaceRecovery.restoredTitles(dst)[publication.name])
        assertEquals("Notes",StudyNotebookStore(File(root,"books"),File(root,"study-notebook-meta")).read(note.name)!!.title)
        val learned = File(root,"study-learning/v1.bin"); assertTrue(ProtectedSnapshot.isDevice(learned.readBytes())); assertEquals(id,LocalLearningStore(learned,second).read().decks.single().id)
        assertThrows(javax.crypto.AEADBadTagException::class.java) { LocalLearningStore(learned,first).read() }
        assertEquals(id,original.read().decks.single().id); assertFalse(File(dst,"books/${publication.name}").exists())
    }
    @Test fun refusesPopulatedDestinationAndSecondRestore() = fixture { src,dst,pass ->
        val archive=exported(src,TestKey(),pass); val existing=book(dst); val bytes=existing.readBytes()
        assertThrows(IllegalArgumentException::class.java) { WorkspaceRecovery(dst,TestKey()).restore(archive.inputStream(),pass) }
        assertTrue(bytes.contentEquals(existing.readBytes())); assertEquals(dst,WorkspaceRecovery.root(dst))
        val fresh=File(dst.parentFile,"fresh").apply { mkdir() }; WorkspaceRecovery(fresh,TestKey()).restore(archive.inputStream(),pass)
        assertThrows(IllegalArgumentException::class.java) { WorkspaceRecovery(fresh,TestKey()).restore(archive.inputStream(),pass) }
    }
    @Test fun failureBeforePublicationLeavesRootUnchangedAndRetryable() = fixture { src,dst,pass ->
        book(src); val archive=exported(src,TestKey(),pass); val target=WorkspaceRecovery(dst,TestKey())
        assertThrows(IOException::class.java) { target.restore(archive.inputStream(),pass) { throw IOException("Injected pre-publication failure") } }
        assertEquals(dst,WorkspaceRecovery.root(dst)); assertEquals(0,target.stagedCount())
        target.restore(archive.inputStream(),pass); assertTrue(WorkspaceRecovery.restored(dst))
    }
    @Test fun orphanStageNeverBecomesActive() = fixture { src,dst,pass ->
        val stage=File(dst,".workspace-restore-${UUID.randomUUID()}").apply { mkdir() }; File(stage,"sentinel").writeText("preserved")
        assertEquals(dst,WorkspaceRecovery.root(dst)); assertEquals(1,WorkspaceRecovery(dst,TestKey()).stagedCount())
        WorkspaceRecovery(dst,TestKey()).restore(exported(src,TestKey(),pass).inputStream(),pass)
        assertTrue(WorkspaceRecovery.restored(dst)); assertEquals("preserved",File(stage,"sentinel").readText())
    }
    @Test fun authenticationAndTruncationCannotPublish() = fixture { src,dst,pass ->
        book(src); val archive=exported(src,TestKey(),pass); val target=WorkspaceRecovery(dst,TestKey())
        val wrong=pass.clone().apply { this[0]=if (this[0]=='a') 'b' else 'a' }
        try {
            assertThrows(javax.crypto.AEADBadTagException::class.java) { target.restore(archive.inputStream(),wrong) }
            assertThrows(IOException::class.java) { target.restore(archive.copyOf(archive.size-1).inputStream(),pass) }
        } finally { wrong.fill('\u0000') }
        assertEquals(dst,WorkspaceRecovery.root(dst)); assertEquals(0,target.stagedCount())
    }
    @Test fun detachedArchiveAndBadEditionAreRejected() = fixture { src,dst,pass ->
        val raw=File(src,"files/reader.db"); raw.parentFile!!.mkdirs(); raw.writeText("not a supported workspace")
        val archive=ByteArrayOutputStream(); WorkspaceArchive.write(src.toPath(),archive,pass)
        assertThrows(IOException::class.java) { WorkspaceRecovery(dst,TestKey()).restore(archive.toByteArray().inputStream(),pass) }
        val publication=book(src); publication.appendText("changed")
        assertThrows(IOException::class.java) { exported(src,TestKey(),pass) }
        assertEquals(dst,WorkspaceRecovery.root(dst))
    }
    @Test fun readerAndRecoveryCannotOverlapAndFailureReleasesGate() {
        assertTrue(WorkspaceAccess.enterReader()); try {
            assertFalse(WorkspaceAccess.enterReader()); assertThrows(IllegalArgumentException::class.java) { WorkspaceAccess.recovery { } }
        } finally { WorkspaceAccess.leaveReader() }
        assertThrows(IOException::class.java) { WorkspaceAccess.recovery { assertFalse(WorkspaceAccess.enterReader()); throw IOException("Injected failure") } }
        assertTrue(WorkspaceAccess.enterReader()); WorkspaceAccess.leaveReader()
    }
    @Test fun invalidActiveMarkerFailsClosed() = fixture { _,dst,_ ->
        val active=File(dst,"study-restored-v1").apply { mkdir() }; File(active,"files").mkdir(); File(active,"workspace.v1").writeBytes(byteArrayOf(1,2,3,4))
        assertThrows(IllegalArgumentException::class.java) { WorkspaceRecovery.root(dst) }
    }
}
