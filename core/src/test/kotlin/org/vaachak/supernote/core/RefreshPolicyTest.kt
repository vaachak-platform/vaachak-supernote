package org.vaachak.supernote.core

import org.junit.Assert.assertEquals
import org.junit.Test
import org.vaachak.supernote.core.eink.RefreshPolicy

class RefreshPolicyTest {
    @Test fun flashesEveryNthTurn() {
        val policy = RefreshPolicy(3)
        assertEquals(listOf(false, false, true, false, false, true), List(6) { policy.onPageTurn() })
    }

    @Test fun zeroNeverFlashes() {
        val policy = RefreshPolicy(0)
        assertEquals(List(10) { false }, List(10) { policy.onPageTurn() })
    }

    @Test fun changingIntervalRestartsCount() {
        val policy = RefreshPolicy(2)
        policy.onPageTurn()
        policy.setInterval(2)
        assertEquals(listOf(false, true), List(2) { policy.onPageTurn() })
    }

    @Test fun negativeIsOff() = assertEquals(0, RefreshPolicy(-4).interval)
}
