package com.karelisio.mago.ui.components

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ListAvatarTest {
    @Test
    fun shapeIsStablePerListAndInRange() {
        val ids = List(200) { UUID.randomUUID().toString() }
        for (id in ids) {
            val index = avatarShapeIndex(id)
            assertEquals(index, avatarShapeIndex(id))
            assertTrue(index in 0 until AVATAR_SHAPE_COUNT)
        }
        // Variété : les 200 listes n'ont pas toutes la même forme.
        assertTrue(ids.map(::avatarShapeIndex).toSet().size > AVATAR_SHAPE_COUNT / 2)
    }

    @Test
    fun knownIdKeepsItsShape() {
        // Garde-fou : changer le hash ou le nombre de formes ferait changer toutes les cartes.
        // stableHash("Courses") = 2622602136 (même hash que l'appli web) → 2622602136 % 10 = 6.
        assertEquals(6, avatarShapeIndex("Courses"))
    }

    @Test
    fun initialSkipsSymbols() {
        assertEquals("C", avatarInitial("courses"))
        assertEquals("É", avatarInitial("  éte"))
        assertEquals("2", avatarInitial("#2 Noël"))
        assertEquals("•", avatarInitial("🎉"))
        assertEquals("•", avatarInitial(""))
    }

    @Test
    fun pressedShapeIsAlwaysAnotherShape() {
        for (index in 0 until AVATAR_SHAPE_COUNT) {
            val pressed = avatarPressedShapeIndex(index)
            assertTrue(pressed in 0 until AVATAR_SHAPE_COUNT)
            assertTrue(pressed != index)
        }
    }
}
