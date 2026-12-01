package com.karelisio.mago.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionTest {
    @Test
    fun nativeReleaseIsNewerThanCapacitorBuild() {
        // L'ancienne appli (tag v0.2.0-37) doit voir v1.0.0 comme plus récente.
        assertTrue(isNewerVersion("v1.0.0", "0.2.0-37"))
        assertTrue(isNewerVersion("v1.0.0", "v0.2.0-37"))
    }

    @Test
    fun comparesPartByPart() {
        assertTrue(isNewerVersion("v1.0.1", "1.0.0"))
        assertTrue(isNewerVersion("v1.10.0", "1.9.9"))
        assertTrue(isNewerVersion("v0.1.0-100", "v0.1.0-32"))
        assertFalse(isNewerVersion("v0.9.9", "1.0.0"))
    }

    @Test
    fun equalIsNotNewer() {
        assertFalse(isNewerVersion("v1.0.0", "1.0.0"))
        // Partie manquante = 0.
        assertFalse(isNewerVersion("v1.0", "1.0.0"))
        assertFalse(isNewerVersion("v1.0.0", "1.0"))
        assertTrue(isNewerVersion("v1.0.0-1", "1.0"))
    }

    @Test
    fun noDigitsIsNeverNewer() {
        assertFalse(isNewerVersion("", "1.0.0"))
        assertFalse(isNewerVersion("v1.0.0", ""))
        assertFalse(isNewerVersion("latest", "1.0.0"))
    }

    @Test
    fun devVersionParts() {
        assertEquals(listOf(0L, 0L, 0L), versionParts("0.0.0-dev"))
        assertTrue(isNewerVersion("v1.0.0", "0.0.0-dev"))
    }
}
