package org.vaachak.supernote.core

import android.content.Context
import android.content.ContextWrapper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.vaachak.supernote.core.eink.SupernotePanel

@RunWith(RobolectricTestRunner::class)
class SupernotePanelTest {
    /** Stands in for android.os.EinkManager: same method name and shape. */
    class FakeEinkManager {
        var frames = 0
        @Suppress("unused") fun sendOneFullFrame() { frames++ }
    }

    class ThrowingEinkManager {
        @Suppress("unused") fun sendOneFullFrame(): Unit = error("panel busy")
    }

    private fun contextWith(service: Any?): Context =
        object : ContextWrapper(RuntimeEnvironment.getApplication()) {
            override fun getSystemService(name: String): Any? = if (name == "eink") service else super.getSystemService(name)
        }

    @After fun reset() = SupernotePanel.resetForTests()

    @Test fun firmwareRefreshIsUsedWhenTheServiceExists() {
        val manager = FakeEinkManager()
        val context = contextWith(manager)
        assertTrue(SupernotePanel.requestFullRefresh(context))
        assertTrue(SupernotePanel.requestFullRefresh(context))
        assertEquals(2, manager.frames)
    }

    @Test fun missingServiceFallsBackAndIsRemembered() {
        assertFalse(SupernotePanel.requestFullRefresh(contextWith(null)))
        // Once known to be missing, even a later service is not probed again in this process.
        assertFalse(SupernotePanel.requestFullRefresh(contextWith(FakeEinkManager())))
    }

    @Test fun serviceWithoutTheMethodFallsBack() {
        assertFalse(SupernotePanel.requestFullRefresh(contextWith(Any())))
    }

    @Test fun failingCallFallsBack() {
        assertFalse(SupernotePanel.requestFullRefresh(contextWith(ThrowingEinkManager())))
    }

    @Test fun plainAndroidDeviceHasNoEinkService() {
        assertFalse(SupernotePanel.requestFullRefresh(RuntimeEnvironment.getApplication()))
    }
}
