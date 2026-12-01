package com.karelisio.mago.ui.onboarding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingLogicTest {
    @Test
    fun onlyForFreshInstall() {
        assertTrue(shouldShowOnboarding(hasSession = false, migratedFromCapacitor = false, onboardingDone = false))
        assertFalse(shouldShowOnboarding(hasSession = true, migratedFromCapacitor = false, onboardingDone = false))
        assertFalse(shouldShowOnboarding(hasSession = false, migratedFromCapacitor = true, onboardingDone = false))
        assertFalse(shouldShowOnboarding(hasSession = false, migratedFromCapacitor = false, onboardingDone = true))
    }

    @Test
    fun rootScreenOrder() {
        assertEquals(RootScreen.ONBOARDING, rootScreen(hasSession = false, migratedFromCapacitor = false, onboardingDone = false))
        assertEquals(RootScreen.PAIRING, rootScreen(hasSession = false, migratedFromCapacitor = false, onboardingDone = true))
        // Reprise Capacitor dont la session a ensuite été perdue : appairage direct.
        assertEquals(RootScreen.PAIRING, rootScreen(hasSession = false, migratedFromCapacitor = true, onboardingDone = false))
        assertEquals(RootScreen.APP, rootScreen(hasSession = true, migratedFromCapacitor = true, onboardingDone = false))
    }
}
