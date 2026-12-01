package com.karelisio.mago.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TonesTest {
    @Test
    fun toneMatchesWebAppHash() {
        // Valeurs calculées avec `categoryTone()` de l'ancienne appli web (`categoryTone.ts`, historique git).
        assertEquals(2622602136L, stableHash("Courses"))
        assertEquals(0, categoryTone("Courses"))
        assertEquals(0, categoryTone("Bricolage"))
        assertEquals(2, categoryTone("Pharmacie"))
        assertEquals(1834334762L, stableHash("Épicerie"))
        assertEquals(2, categoryTone("Épicerie"))
        assertEquals(0, categoryTone(""))
    }

    @Test
    fun toneIsStableAndInRange() {
        val names = listOf("Fruits", "Légumes", "Maison", "Anniversaire de Léa", "x".repeat(500))
        for (name in names) {
            val tone = categoryTone(name)
            assertEquals(tone, categoryTone(name))
            assertTrue(tone in 0 until TONE_COUNT)
        }
    }

    @Test
    fun harmonizeMovesHalfWayCapped() {
        assertEquals(30f, harmonizeHue(20f, 40f), 0.001f)
        // Écart de 100° : décalage plafonné à 15°.
        assertEquals(35f, harmonizeHue(20f, 120f), 0.001f)
        // Plus court chemin à travers 0°.
        assertEquals(345f, harmonizeHue(350f, 340f), 0.001f)
        assertEquals(5f, harmonizeHue(350f, 30f), 0.001f)
        assertTrue(hueDistance(harmonizeHue(200f, 210f), 205f) < 0.001f)
    }

    @Test
    fun hueOfPrimaryColors() {
        assertEquals(0f, hueOf(1f, 0f, 0f), 0.001f)
        assertEquals(120f, hueOf(0f, 1f, 0f), 0.001f)
        assertEquals(240f, hueOf(0f, 0f, 1f), 0.001f)
        assertEquals(300f, hueOf(1f, 0f, 1f), 0.001f)
        assertEquals(0f, hueOf(0.5f, 0.5f, 0.5f), 0.001f)
        // Terracotta de repli (#C4622D) : teinte orangée.
        val hue = hueOf(0xC4 / 255f, 0x62 / 255f, 0x2D / 255f)
        assertTrue(hue in 15f..30f)
    }
}
