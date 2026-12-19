/* SPDX-License-Identifier: AGPL-3.0-only */
package org.vaachak.study.core

import java.io.File
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

/** Single-process private storage; sync new directory entries and published names.
 * A post-rename sync failure means commit durability is uncertain, not that rollback occurred.
 * Android filesystem support must be qualified on the target device. */
internal object StudyDurableFiles {
    private fun syncDirectory(path: Path) {
        FileChannel.open(path, StandardOpenOption.READ).use { it.force(true) }
    }
    fun ensureDirectory(directory: File) {
        val path = directory.toPath()
        if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
            require(Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) { "Unexpected storage directory type" }
            return
        }
        val parent = requireNotNull(directory.absoluteFile.parentFile)
        ensureDirectory(parent)
        Files.createDirectory(directory.toPath())
        syncDirectory(parent.toPath())
    }
    fun publish(temporary: Path, destination: Path, replace: Boolean) {
        val parent = requireNotNull(destination.toAbsolutePath().parent)
        require(temporary.toAbsolutePath().parent == parent)
        require(Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS))
        require(Files.isRegularFile(temporary, LinkOption.NOFOLLOW_LINKS) ||
            (!replace && Files.isDirectory(temporary, LinkOption.NOFOLLOW_LINKS)))
        require(!Files.exists(destination, LinkOption.NOFOLLOW_LINKS) ||
            (replace && Files.isRegularFile(destination, LinkOption.NOFOLLOW_LINKS)))
        syncDirectory(parent)
        if (replace) {
            Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } else {
            // App writers are serialized; ATOMIC_MOVE alone does not guarantee no replacement.
            require(!Files.exists(destination, LinkOption.NOFOLLOW_LINKS))
            Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE)
        }
        syncDirectory(parent)
    }
}
