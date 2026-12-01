package com.karelisio.mago.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SplashGateTest {
    @Test
    fun keptUntilReady() {
        val gate = SplashGate(startedAt = 1_000)
        assertTrue(gate.keepOnScreen(now = 1_200))
        gate.markReady()
        assertFalse(gate.keepOnScreen(now = 1_250))
    }

    @Test
    fun releasedAfterTheMaximumEvenIfNotReady() {
        val gate = SplashGate(startedAt = 1_000)
        assertTrue(gate.keepOnScreen(now = 1_000 + SplashGate.MAX_SPLASH_MS - 1))
        assertFalse(gate.keepOnScreen(now = 1_000 + SplashGate.MAX_SPLASH_MS))
    }
}
