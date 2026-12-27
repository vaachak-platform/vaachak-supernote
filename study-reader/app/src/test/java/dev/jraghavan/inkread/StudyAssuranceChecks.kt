/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import java.io.File
import java.nio.file.Files
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import org.vaachak.study.core.*
import org.vaachak.study.core.vault.*

/** Same actual assertions run locally and under Gradle; no Android mocks. */
internal object StudyAssuranceChecks {
    private fun refused(block: () -> Unit) { check(runCatching(block).isFailure) }
    private class Key : LearningKey {
        var creations = 0
        var key: SecretKey? = null
        override fun existing() = key
        override fun create(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey().also {
            key = it; creations++
        }
    }
    private fun withDir(block: (File) -> Unit) {
        val dir = Files.createTempDirectory("study-assurance").toFile()
        try { block(dir) } finally { dir.deleteRecursively() }
    }
    fun sourceNavigation() {
        val sha = "a".repeat(64)
        val pdf = ReaderEdition("local", "$sha.pdf", sha)
        val epub = ReaderEdition("local", "$sha.epub", sha)
        val choices = listOf(PageExcerptLocator.Segment(0, "pdf-glyph-v1:0:0:2:First", "First"),
            PageExcerptLocator.Segment(1, "pdf-glyph-v1:1:0:2:Second", "Second"))
        val multi = ReaderSourceAnchor.Pdf(pdf, 0, true, PageExcerptLocator.encode(choices, true))
        val dest = StudySourceNavigation.destination(multi)
        check(dest.label == "Open 2 selected excerpts" && dest.locator == null)
        check(dest.choices.dropLast(1).map { it.locator } == choices.map { it.locator })
        check(dest.choices.last().locator == PageExcerptLocator.encode(choices, true))
        check(dest.choices.first().label == "Capture page 1: First")
        check(StudySourceNavigation.destination(ReaderSourceAnchor.Pdf(pdf, 0)).locator == null)
        check(StudySourceNavigation.destination(ReaderSourceAnchor.Pdf(pdf, 2, true)).locator == "pdf-page:2")
        check(StudySourceNavigation.destination(ReaderSourceAnchor.Pdf(pdf, 0, true, choices.first().locator)).label == "Return to selected text")
        check(StudySourceNavigation.destination(ReaderSourceAnchor.Epub(epub, "document")).locator == null)
        check(StudySourceNavigation.destination(ReaderSourceAnchor.Epub(epub, "pin:position")).label == "Return to saved source position")
        check(StudySourceNavigation.destination(ReaderSourceAnchor.Epub(epub, "range:bounds")).label == "Return to selection start")
    }
    fun refuseSnapshotLinks() = withDir { dir ->
        val source = File(dir, "source.bin")
        LocalLearningStore(source).learning { deck("Original") }
        val before = source.readBytes()
        val link = File(dir, "link.bin")
        Files.createSymbolicLink(link.toPath(), source.toPath())
        val key = Key(); val store = LocalLearningStore(link, key)
        refused { store.read() }; refused { store.learning { deck("Not allowed") } }; refused { store.protectCurrent() }
        check(key.creations == 0 && before.contentEquals(source.readBytes()) && Files.isSymbolicLink(link.toPath()))
        Files.delete(link.toPath()); Files.delete(source.toPath()); Files.createSymbolicLink(link.toPath(), source.toPath())
        refused { store.learning { deck("Not allowed") } }
        check(key.creations == 0 && !source.exists() && Files.isSymbolicLink(link.toPath()))
    }
    fun refusePublishLinks() = withDir { dir ->
        val temp = File(dir, "stage").apply { writeText("new") }
        val original = File(dir, "original").apply { writeText("old") }
        val link = File(dir, "destination")
        Files.createSymbolicLink(link.toPath(), original.toPath())
        for (replace in listOf(false, true)) refused { StudyDurableFiles.publish(temp.toPath(), link.toPath(), replace) }
        check(temp.readText() == "new" && original.readText() == "old" && Files.isSymbolicLink(link.toPath()))
        Files.delete(original.toPath())
        refused { StudyDurableFiles.publish(temp.toPath(), link.toPath(), false) }
        check(temp.exists() && !original.exists() && Files.isSymbolicLink(link.toPath()))
    }
    fun authenticatedBoundaries() {
        val key = Key().create(); val other = Key().create()
        val plain = ByteArray(64) { it.toByte() }
        val sealed = ProtectedSnapshot.sealDevice(plain, key)
        check(ProtectedSnapshot.openDevice(sealed, key).contentEquals(plain))
        refused { ProtectedSnapshot.openDevice(sealed, other) }
        for (index in listOf(0, 4, 15, 16, sealed.lastIndex)) {
            val corrupt = sealed.clone().also { it[index] = (it[index].toInt() xor 1).toByte() }
            refused { ProtectedSnapshot.openDevice(corrupt, key) }
        }
        refused { ProtectedSnapshot.openDevice(sealed.copyOf(sealed.size - 1), key) }
        refused { ProtectedSnapshot.openDevice(sealed + 0.toByte(), key) }
    }
    fun directoryPublicationBoundaries() = withDir { dir ->
        val real = File(dir, "real").apply { mkdir() }
        val link = File(dir, "directory-link")
        Files.createSymbolicLink(link.toPath(), real.toPath())
        refused { StudyDurableFiles.ensureDirectory(link) }
        val stage = File(real, "stage").apply { writeText("original") }
        refused { StudyDurableFiles.publish(File(link, "stage").toPath(), File(link, "output").toPath(), false) }
        check(stage.readText() == "original" && !File(real, "output").exists())
        val stagedDir = File(dir, "restore-stage").apply { mkdir() }
        File(stagedDir, "data").writeText("recovered")
        val dest = File(dir, "restored")
        StudyDurableFiles.publish(stagedDir.toPath(), dest.toPath(), false)
        check(!stagedDir.exists() && File(dest, "data").readText() == "recovered")
        refused { StudyDurableFiles.publish(stage.toPath(), File(real, "stage").toPath(), false) }
    }
    @JvmStatic fun main(args: Array<String>) {
        listOf(::sourceNavigation, ::refuseSnapshotLinks, ::refusePublishLinks, ::authenticatedBoundaries, ::directoryPublicationBoundaries).forEach {
            it(); println("PASS: ${it.name}")
        }
    }
}
