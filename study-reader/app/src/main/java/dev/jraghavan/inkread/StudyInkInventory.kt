/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

/** Discover existing page files without following symlinks or changing any layout. */
internal object StudyInkInventory {
    data class Partition(val layout: String, val pageFiles: Int)
    private const val MAX_ENTRIES = 10_000
    private val pageName = Regex("page-[0-9]{4,}\\.inkbin")

    fun inspect(book: File): List<Partition> {
        require(book.name.matches(Regex("[0-9a-f]{64}\\.epub")))
        val root = File(book.parentFile, book.nameWithoutExtension + ".inkread").toPath()
        if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) return emptyList()
        require(Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS))
        var visited = 0
        fun children(dir: Path): List<Path> {
            if (!Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) return emptyList()
            require(Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS))
            return Files.newDirectoryStream(dir).use { entries ->
                entries.map { entry ->
                    require(++visited <= MAX_ENTRIES && !Files.isSymbolicLink(entry))
                    entry
                }.sortedBy { it.fileName.toString() }
            }
        }
        fun count(dir: Path): Int = children(dir).count {
            Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS) && pageName.matches(it.fileName.toString())
        }
        val result = mutableListOf<Partition>()
        val legacy = count(root.resolve("annotations"))
        if (legacy > 0) result.add(Partition("Legacy unbound ink", legacy))
        for (layout in children(root.resolve("study-layout-v1"))) {
            if (!Files.isDirectory(layout, LinkOption.NOFOLLOW_LINKS)) continue
            for (environment in children(layout)) {
                if (!Files.isDirectory(environment, LinkOption.NOFOLLOW_LINKS)) continue
                val pages = count(environment.resolve("annotations"))
                if (pages > 0) result.add(Partition("${layout.fileName} / ${environment.fileName.toString().take(12)}", pages))
            }
        }
        return result
    }
}
