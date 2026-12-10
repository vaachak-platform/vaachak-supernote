package org.vaachak.supernote.core.common

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/** Dispatchers behind a seam so tests can swap them. */
object AppCoroutineConfig {
    @Volatile
    var ioOverride: CoroutineDispatcher? = null

    val io: CoroutineDispatcher
        get() = ioOverride ?: Dispatchers.IO
}
