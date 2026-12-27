package org.vaachak.study.core.vault

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import org.junit.Assert.*
import org.junit.Test

class ProtectedLearningStoreTest {
    private class TestKey : LearningKey {
        var value: SecretKey? = null
        var creations = 0
        override fun existing() = value
        override fun create(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey().also { value = it; creations++ }
    }
    private fun inDirectory(block: (File) -> Unit) {
        val dir = Files.createTempDirectory("study-protected-test").toFile()
        try { block(dir) } finally { dir.deleteRecursively() }
    }
    @Test fun protectsExistingSnapshotAndPreservesIdentity() = inDirectory { dir ->
        val file = File(dir, "v1.bin")
        val plain = LocalLearningStore(file)
        plain.learning { deck("Existing sensitive learning") }
        val id = plain.read().decks.single().id
        val key = TestKey(); val protected = LocalLearningStore(file, key)
        assertEquals(id, protected.read().decks.single().id)
        assertTrue(protected.protectCurrent())
        assertTrue(ProtectedSnapshot.isDevice(file.readBytes()))
        assertFalse(file.readBytes().toString(Charsets.ISO_8859_1).contains("Existing sensitive learning"))
        assertEquals(id, LocalLearningStore(file, key).read().decks.single().id)
        val before = file.readBytes(); assertFalse(protected.protectCurrent())
        assertTrue(before.contentEquals(file.readBytes()))
        assertThrows(IllegalArgumentException::class.java) { protected.exportSnapshot(ByteArrayOutputStream()) }
    }
    @Test fun newWritesEncryptedAndNonceChanges() = inDirectory { dir ->
        val file = File(dir, "v1.bin"); val key = TestKey(); val store = LocalLearningStore(file, key)
        store.learning { deck("First") }; val before = file.readBytes()
        store.learning { deck("Second") }; val after = file.readBytes()
        assertTrue(ProtectedSnapshot.isDevice(before) && ProtectedSnapshot.isDevice(after))
        assertFalse(before.copyOfRange(4, 16).contentEquals(after.copyOfRange(4, 16)))
        assertEquals(1, key.creations); assertEquals(2, store.read().decks.size)
    }
    @Test fun missingKeyNeverRegeneratedAndTamperPreserved() = inDirectory { dir ->
        val file = File(dir, "v1.bin"); val key = TestKey(); val store = LocalLearningStore(file, key)
        store.learning { deck("First") }; val original = file.readBytes()
        val absent = TestKey(); val unreadable = LocalLearningStore(file, absent)
        assertThrows(IllegalArgumentException::class.java) { unreadable.learning { deck("No") } }
        assertEquals(0, absent.creations); assertTrue(original.contentEquals(file.readBytes()))
        val tampered = original.clone(); tampered[tampered.lastIndex] = (tampered.last().toInt() xor 1).toByte(); file.writeBytes(tampered)
        assertThrows(javax.crypto.AEADBadTagException::class.java) { store.learning { deck("No") } }
        assertTrue(tampered.contentEquals(file.readBytes()))
    }
    @Test fun protectedBackupRestoresToDifferentKeyAndRefusesConflict() = inDirectory { dir ->
        val source = LocalLearningStore(File(dir, "source.bin"), TestKey())
        source.learning { deck("Original") }; val id = source.read().decks.single().id
        val pass = java.util.UUID.randomUUID().toString().toCharArray()
        try {
            val out = ByteArrayOutputStream(); source.exportProtected(out, pass); val backup = out.toByteArray()
            val destination = File(dir, "dest.bin"); val target = LocalLearningStore(destination, TestKey())
            assertTrue(target.restoreProtected(backup.inputStream(), pass))
            assertTrue(ProtectedSnapshot.isDevice(destination.readBytes()))
            assertEquals(id, target.read().decks.single().id)
            assertFalse(target.restoreProtected(backup.inputStream(), pass))
            target.learning { deck("Conflict") }; val before = destination.readBytes()
            assertThrows(IllegalArgumentException::class.java) { target.restoreProtected(backup.inputStream(), pass) }
            assertTrue(before.contentEquals(destination.readBytes()))
        } finally { pass.fill('\u0000') }
    }
    @Test fun rejectsWrongPassphraseTamperedAndTruncatedBackup() = inDirectory { dir ->
        val source = LocalLearningStore(File(dir, "source.bin"), TestKey())
        source.learning { deck("Source") }
        val pass = java.util.UUID.randomUUID().toString().toCharArray()
        val wrong = pass.clone().apply { this[0] = if (this[0] == 'a') 'b' else 'a' }
        try {
            val out = ByteArrayOutputStream(); source.exportProtected(out, pass); val backup = out.toByteArray()
            val dest = File(dir, "dest.bin"); val key = TestKey(); val target = LocalLearningStore(dest, key)
            assertThrows(javax.crypto.AEADBadTagException::class.java) { target.restoreProtected(backup.inputStream(), wrong) }
            val tampered = backup.clone(); tampered[21] = (tampered[21].toInt() xor 1).toByte()
            assertThrows(javax.crypto.AEADBadTagException::class.java) { target.restoreProtected(tampered.inputStream(), pass) }
            assertThrows(javax.crypto.AEADBadTagException::class.java) { target.restoreProtected(backup.copyOf(backup.size - 1).inputStream(), pass) }
            assertFalse(dest.exists()); assertEquals(0, key.creations)
        } finally { pass.fill('\u0000'); wrong.fill('\u0000') }
    }
    @Test fun oldBackupImportedEncryptedAndRawVaultRejected() = inDirectory { dir ->
        val source = LocalLearningStore(File(dir, "old.bin")); source.learning { deck("Old") }
        val out = ByteArrayOutputStream(); source.exportSnapshot(out)
        val file = File(dir, "new.bin"); val target = LocalLearningStore(file, TestKey())
        assertThrows(IllegalArgumentException::class.java) { target.restoreSnapshot("VSTYencrypted".byteInputStream()) }
        assertFalse(file.exists())
        assertTrue(target.restoreSnapshot(out.toByteArray().inputStream()))
        assertTrue(ProtectedSnapshot.isDevice(file.readBytes()))
        assertEquals(source.read().decks.single().id, target.read().decks.single().id)
    }
    @Test fun readingAnnotationsRevisionProtectionAndBackup() = inDirectory { dir ->
        val file = File(dir, "reading.bin")
        val key = TestKey()
        val store = LocalLearningStore(file, key)
        val pdf = org.vaachak.study.core.ReaderEdition("local", "a".repeat(64)+".pdf", "a".repeat(64))
        val source = org.vaachak.study.core.ReaderSourceAnchor.Pdf(pdf, 1, true, "pdf-glyph-v1:1:0:4:Text")
        val epub = org.vaachak.study.core.ReaderEdition("local", "b".repeat(64)+".epub", "b".repeat(64))
        val epubSource = org.vaachak.study.core.ReaderSourceAnchor.Epub(epub,
            "range:invalid")
        // EPUB syntactic validation is also exercised with native valid ranges in device tests.
        val highlight = ReadingAnnotation(ReadingAnnotation.Kind.HIGHLIGHT, "Highlighted passage", "", "Text", source)
        val note = ReadingAnnotation(ReadingAnnotation.Kind.NOTE, "Private title", "Private body", "Text", source)
        store.learning { deck("Prior deck"); readingAnnotation(note); readingAnnotation(highlight); readingAnnotation(highlight) }
        assertEquals(2, store.read().readingAnnotations.size)
        assertTrue(ProtectedSnapshot.isDevice(file.readBytes()))
        assertFalse(file.readBytes().toString(Charsets.ISO_8859_1).contains("Private body"))
        val old = store.read().readingAnnotations.single { (it.content as ReadingAnnotation).kind == ReadingAnnotation.Kind.NOTE }
        assertEquals(source, sourceOf(old.content))
        val edited = ReadingAnnotation(ReadingAnnotation.Kind.NOTE, "Edited title", "Edited body", "Text", source)
        store.learning { readingAnnotation(edited, old) }
        assertThrows(VaultConflict::class.java) { store.learning { readingAnnotation(edited, old) } }
        val next = store.read().readingAnnotations.single { it.id == old.id }
        assertEquals(2L, next.revision)
        val standalone = ReadingAnnotation(ReadingAnnotation.Kind.NOTE, "Standalone", "Independent", "", null)
        assertThrows(IllegalArgumentException::class.java) { store.learning { readingAnnotation(standalone, next) } }
        assertThrows(IllegalArgumentException::class.java) { ReadingAnnotation(ReadingAnnotation.Kind.HIGHLIGHT,"Bad","","Different",source) }
        assertThrows(IllegalArgumentException::class.java) { ReadingAnnotation(ReadingAnnotation.Kind.NOTE,"Bad","Body","Text",epubSource) }
        assertThrows(IllegalArgumentException::class.java) { ReadingAnnotation(ReadingAnnotation.Kind.NOTE,"Bad","","",null) }
        store.learning { readingAnnotation(standalone) }
        val pass = java.util.UUID.randomUUID().toString().toCharArray()
        try {
            val backup = ByteArrayOutputStream()
            store.exportProtected(backup, pass)
            val restored = LocalLearningStore(File(dir,"restored-reading.bin"), TestKey())
            assertTrue(restored.restoreProtected(backup.toByteArray().inputStream(), pass))
            assertEquals(3, restored.read().readingAnnotations.size)
            assertEquals("Edited body", (restored.read().readingAnnotations.single { it.id == old.id }.content as ReadingAnnotation).body)
            restored.learning { delete(next.id, next.revision) }
            assertEquals(2, restored.read().readingAnnotations.size)
            assertEquals(1, restored.read().decks.size)
            assertEquals(3, store.read().readingAnnotations.size)
        } finally { pass.fill('\u0000') }
    }

}
