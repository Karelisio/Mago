package com.karelisio.mago.ui

import com.karelisio.mago.data.api.ApiException
import com.karelisio.mago.data.model.ItemEntity
import com.karelisio.mago.data.model.RefusedException
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class UiTextTest {
    private fun item(qty: Double? = null, unit: String? = null, recipe: String? = null, note: String? = null) = ItemEntity(
        id = "i1", listId = "l1", name = "Farine", qty = qty, unit = unit, note = note, recipeTitle = recipe,
        addedBy = "m", lastModifiedBy = "m", createdAt = "2026-01-01T00:00:00.000Z", updatedAt = "2026-01-01T00:00:00.000Z"
    )

    @Test
    fun pluralsAreFrench() {
        assertEquals("0 article", plural(0, "article"))
        assertEquals("1 article", plural(1, "article"))
        assertEquals("2 articles", plural(2, "article"))
        assertEquals("3 travaux", plural(3, "travail", "travaux"))
        assertEquals("5 modifications", modifications(5))
    }

    @Test
    fun errorMessages() {
        assertEquals("« Fruits » existe déjà.", userMessage(RefusedException("« Fruits » existe déjà.")))
        assertEquals(NETWORK_ERROR, userMessage(ApiException(0, "timeout")))
        assertEquals("Liste inconnue", userMessage(ApiException(400, "Liste inconnue")))
        assertEquals("Erreur du serveur (500).", userMessage(ApiException(500, "")))
        assertEquals("Code invalide ou expiré.", pairingErrorMessage(ApiException(404, "Code invalide ou expiré")))
        assertEquals("Trop d’essais. Réessaie dans 10 minutes.", pairingErrorMessage(ApiException(429, "x")))
        assertEquals(NETWORK_ERROR, pairingErrorMessage(ApiException(0, "x")))
        assertEquals("Erreur inattendue.", userMessage(IllegalStateException()))
    }

    @Test
    fun pairCodeKeepsSixDigits() {
        assertEquals("123456", sanitizePairCode(" 123 456 789"))
        assertEquals("12", sanitizePairCode("1a2"))
        assertEquals("", sanitizePairCode("abc"))
    }

    @Test
    fun quantityAndSubtitle() {
        assertEquals("1,5 kg", quantityLabel(item(qty = 1.5, unit = "kg")))
        assertEquals("3", quantityLabel(item(qty = 3.0)))
        assertEquals("boîte", quantityLabel(item(unit = " boîte ")))
        assertEquals("", quantityLabel(item()))
        assertEquals("Crêpes · bio", itemSubtitle(item(recipe = "Crêpes", note = "bio")))
        assertEquals("bio", itemSubtitle(item(recipe = " ", note = "bio")))
        assertEquals("", itemSubtitle(item()))
    }

    @Test
    fun countdown() {
        assertEquals("10:00", formatCountdown(600_000))
        assertEquals("10:00", formatCountdown(599_001))
        assertEquals("9:59", formatCountdown(599_000))
        assertEquals("0:01", formatCountdown(1))
        assertEquals("0:00", formatCountdown(-5_000))
    }

    @Test
    fun logDateInLocalTime() {
        assertEquals("01/12/2026 15:05", formatLogDate("2026-12-01T14:05:00.000Z", ZoneId.of("Europe/Paris")))
        assertEquals("pas une date", formatLogDate("pas une date"))
    }
}
