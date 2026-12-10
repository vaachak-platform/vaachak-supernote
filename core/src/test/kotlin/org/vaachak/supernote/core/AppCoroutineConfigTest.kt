package org.vaachak.supernote.core

import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertSame
import org.junit.Test
import org.vaachak.supernote.core.common.AppCoroutineConfig

class AppCoroutineConfigTest {
    @After fun tearDown() {
        AppCoroutineConfig.ioOverride = null
    }

    @Test fun ioIsDispatchersIoUnlessOverridden() {
        assertSame(Dispatchers.IO, AppCoroutineConfig.io)
        AppCoroutineConfig.ioOverride = Dispatchers.Unconfined
        assertSame(Dispatchers.Unconfined, AppCoroutineConfig.io)
    }
}
