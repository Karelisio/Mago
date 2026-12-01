package com.karelisio.mago.ui.importer

import com.karelisio.mago.data.model.ItemEntity
import com.karelisio.mago.importer.PlannedEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImportTextTest {
    private val existing = ItemEntity(
        id = "e", listId = "l", name = "Lait", qty = 1.0, unit = "l", addedBy = "u", lastModifiedBy = "u",
        createdAt = "t", updatedAt = "t"
    )

    @Test
    fun subtitleShowsQueuedImports() {
        assertEquals("Import depuis Mijote", importSubtitle("Mijote", 0))
        assertEquals("Import depuis Mijote · 1 autre en attente", importSubtitle("Mijote", 1))
        assertEquals("Import depuis Mijote · 2 autres en attente", importSubtitle("Mijote", 2))
    }

    @Test
    fun planSummaryCountsAddsAndMerges() {
        val add = PlannedEntry.Add(listOf(0), "Pain", null, null, null, null, null)
        val merge = PlannedEntry.Merge(listOf(1), existing, 2.0, null, null, null)
        assertEquals("1 ajout · 1 fusion", planSummary(listOf(add, merge)))
        assertEquals("2 ajouts", planSummary(listOf(add, add)))
        assertEquals("Aucun article sélectionné", planSummary(emptyList()))
    }

    @Test
    fun hintsLikeTheWebApp() {
        val merge = PlannedEntry.Merge(listOf(1, 3), existing, 2.5, null, null, null)
        assertEquals("Déjà dans la liste : 1 l → 2,5 l", planHint(merge, 1))
        assertEquals("Regroupé ci-dessus", planHint(merge, 3))
        val grouped = PlannedEntry.Add(listOf(0, 2), "Oignon", null, null, null, null, null)
        assertEquals("Regroupé : 2×", planHint(grouped, 0))
        assertNull(planHint(PlannedEntry.Add(listOf(0), "Pain", null, null, null, null, null), 0))
        assertNull(planHint(null, 0))
    }
}
