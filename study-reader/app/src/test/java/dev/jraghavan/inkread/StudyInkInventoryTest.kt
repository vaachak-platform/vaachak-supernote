/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class StudyInkInventoryTest {
    @Test fun discoversWithoutChangingOldLayouts() {
        val root = Files.createTempDirectory("study-ink-inventory").toFile()
        try {
            val id = "a".repeat(64)
            val book = File(root, "$id.epub")
            val sidecar = File(root, "$id.inkread")
            val old = File(sidecar, "study-layout-v1/v9/${"1".repeat(64)}/annotations/page-0001.inkbin")
            val current = File(sidecar, "study-layout-v1/v10/${"2".repeat(64)}/annotations/page-0002.inkbin")
            val legacy = File(sidecar, "annotations/page-0003.inkbin")
            listOf(old, current, legacy).forEach { it.parentFile!!.mkdirs(); it.writeText(it.name) }
            val before = listOf(old, current, legacy).map { it.readBytes().toList() }
            val partitions = StudyInkInventory.inspect(book)
            assertEquals(3, partitions.size)
            assertEquals(3, partitions.sumOf { it.pageFiles })
            assertEquals(before, listOf(old, current, legacy).map { it.readBytes().toList() })
        } finally { root.deleteRecursively() }
    }
    @Test fun refusesForeignNameAndSymlink() {
        val root = Files.createTempDirectory("study-ink-inventory").toFile()
        try {
            assertTrue(runCatching { StudyInkInventory.inspect(File(root, "other.epub")) }.isFailure)
            val id = "a".repeat(64)
            val book = File(root, "$id.epub")
            assertTrue(StudyInkInventory.inspect(book).isEmpty())
            Files.createSymbolicLink(File(root, "$id.inkread").toPath(), root.toPath())
            assertTrue(runCatching { StudyInkInventory.inspect(book) }.isFailure)
        } finally { root.deleteRecursively() }
    }
}
