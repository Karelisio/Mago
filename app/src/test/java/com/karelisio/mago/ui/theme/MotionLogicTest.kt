package com.karelisio.mago.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionLogicTest {
    @Test
    fun cascadeDelaysGrowPerIndexThenCap() {
        assertEquals(0L, cascadeDelayMillis(0))
        assertEquals(CASCADE_STEP_MS, cascadeDelayMillis(1))
        assertEquals(5 * CASCADE_STEP_MS, cascadeDelayMillis(5))
        val capped = cascadeDelayMillis(CASCADE_MAX_STEPS)
        assertEquals(capped, cascadeDelayMillis(CASCADE_MAX_STEPS + 40))
        assertEquals(0L, cascadeDelayMillis(-3))
    }

    @Test
    fun cascadeStepStaysInTheExpectedRange() {
        assertTrue(CASCADE_STEP_MS in 30L..40L)
        assertEquals(70L, cascadeDelayMillis(2, step = 35))
    }

    @Test
    fun cascadeWindowCoversTheLastItem() {
        assertTrue(cascadeWindowMillis() > cascadeDelayMillis(CASCADE_MAX_STEPS))
        assertTrue(cascadeWindowMillis() <= 1_000L)
    }

    @Test
    fun counterDirection() {
        assertEquals(1, countDirection(2, 3))
        assertEquals(-1, countDirection(10, 2))
        assertEquals(0, countDirection(4, 4))
    }

    @Test
    fun digitsAreKeyedFromTheRight() {
        assertEquals(listOf(0 to '7'), digitsFromRight(7))
        assertEquals(listOf(1 to '1', 0 to '0'), digitsFromRight(10))
        assertEquals(listOf(2 to '1', 1 to '0', 0 to '5'), digitsFromRight(105))
        // 9 → 10 : les unités gardent la clé 0.
        assertEquals(digitsFromRight(9).single().first, digitsFromRight(10).last().first)
    }
}
