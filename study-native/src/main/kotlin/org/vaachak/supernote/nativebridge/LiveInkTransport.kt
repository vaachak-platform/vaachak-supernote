package org.vaachak.supernote.nativebridge

/** A future device implementation must validate availability, authorization and actual operation. */
interface LiveInkTransport {
    fun claim(): Boolean
    fun clear(): Boolean
    fun release(): Boolean
}
