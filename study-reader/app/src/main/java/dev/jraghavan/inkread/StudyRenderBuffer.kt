/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import java.nio.ByteBuffer

/** Only the shell's writable direct allocation may cross the render boundary. */
internal object StudyRenderBuffer {
    fun requireWritable(buffer: ByteBuffer) {
        require(buffer.isDirect && !buffer.isReadOnly && buffer.capacity() > 0)
        require(buffer.position() == 0 && buffer.limit() == buffer.capacity())
    }
}
