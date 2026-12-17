package org.vaachak.supernote.nativebridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayControllerTest {
    private class Fake : LiveInkTransport {
        val calls = mutableListOf<String>()
        var claimOk = true
        var releaseOk = true
        var clearOk = true
        var throws = false

        override fun claim(): Boolean {
            calls += "claim"
            return claimOk
        }

        override fun release(): Boolean {
            calls += "release"
            check(!throws)
            return releaseOk
        }

        override fun clear(): Boolean {
            calls += "clear"
            return clearOk
        }
    }

    @Test fun unavailableFailsClosed() {
        val controller = OverlayController(null)
        assertEquals(OverlayState.UNAVAILABLE, controller.state)
        assertFalse(controller.enter())
        assertTrue(controller.leave())
    }

    @Test fun lifecycleIsIdempotent() {
        val fake = Fake()
        val controller = OverlayController(fake)
        assertTrue(controller.enter())
        assertTrue(controller.enter())
        assertEquals(OverlayState.ACTIVE, controller.state)
        assertTrue(controller.leave())
        assertTrue(controller.leave())
        assertEquals(OverlayState.READY, controller.state)
        assertEquals(listOf("claim", "release", "clear"), fake.calls)
        assertTrue(controller.enter())
        assertTrue(controller.leave())
    }

    @Test fun failedClaimAttemptsCleanupAndBlocks() {
        val fake = Fake().apply { claimOk = false }
        val controller = OverlayController(fake)
        assertFalse(controller.enter())
        assertEquals(OverlayState.BLOCKED, controller.state)
        assertFalse(controller.enter())
        assertFalse(controller.leave())
        assertEquals(listOf("claim", "release", "clear"), fake.calls)
    }

    @Test fun failedReleaseStillClearsAndBlocks() {
        val fake = Fake().apply { releaseOk = false }
        val controller = OverlayController(fake)
        assertTrue(controller.enter())
        assertFalse(controller.leave())
        assertEquals(listOf("claim", "release", "clear"), fake.calls)
        assertEquals(OverlayState.BLOCKED, controller.state)
    }

    @Test fun exceptionStillClearsAndBlocks() {
        val fake = Fake().apply { throws = true }
        val controller = OverlayController(fake)
        assertTrue(controller.enter())
        assertFalse(controller.leave())
        assertEquals(listOf("claim", "release", "clear"), fake.calls)
        assertFalse(controller.enter())
    }

    @Test fun failedClearBlocks() {
        val fake = Fake().apply { clearOk = false }
        val controller = OverlayController(fake)
        assertTrue(controller.enter())
        assertFalse(controller.leave())
        assertEquals(OverlayState.BLOCKED, controller.state)
    }
}
