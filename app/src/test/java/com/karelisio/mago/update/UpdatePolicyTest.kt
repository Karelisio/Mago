package com.karelisio.mago.update

import com.karelisio.mago.update.UpdatePolicy.CHECK_INTERVAL_MS
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatePolicyTest {
    private val t0 = 1_800_000_000_000L

    @Test
    fun devBuildsSkipAutomaticCheck() {
        assertFalse(UpdatePolicy.autoCheckEnabled("0.0.0-dev"))
        assertTrue(UpdatePolicy.autoCheckEnabled("1.0.0"))
    }

    @Test
    fun checkAtMostEverySixHours() {
        assertTrue(UpdatePolicy.isCheckDue(now = t0, lastCheckAt = 0L))
        assertFalse(UpdatePolicy.isCheckDue(now = t0 + 1_000, lastCheckAt = t0))
        assertFalse(UpdatePolicy.isCheckDue(now = t0 + CHECK_INTERVAL_MS - 1, lastCheckAt = t0))
        assertTrue(UpdatePolicy.isCheckDue(now = t0 + CHECK_INTERVAL_MS, lastCheckAt = t0))
        // Horloge revenue en arrière : on ne reste pas bloqué des heures.
        assertTrue(UpdatePolicy.isCheckDue(now = t0 - 60_000, lastCheckAt = t0))
    }

    @Test
    fun laterHidesSameVersionUntilNextWindow() {
        assertFalse(UpdatePolicy.shouldPrompt("v1.1.0", ignoredTag = "v1.1.0", ignoredAt = t0, now = t0 + 1_000))
        assertFalse(UpdatePolicy.shouldPrompt("v1.1.0", "v1.1.0", t0, t0 + CHECK_INTERVAL_MS - 1))
        assertTrue(UpdatePolicy.shouldPrompt("v1.1.0", "v1.1.0", t0, t0 + CHECK_INTERVAL_MS))
    }

    @Test
    fun otherVersionIsPromptedRightAway() {
        assertTrue(UpdatePolicy.shouldPrompt("v1.2.0", ignoredTag = "v1.1.0", ignoredAt = t0, now = t0 + 1_000))
        assertTrue(UpdatePolicy.shouldPrompt("v1.1.0", ignoredTag = null, ignoredAt = 0L, now = t0))
    }
}
