package com.karelisio.mago.importer

import com.karelisio.mago.data.model.ItemEntity
import com.karelisio.mago.data.model.ListEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Port de `externalImport.test.ts` (ancienne appli web, historique git) (mêmes entrées, mêmes attentes),
// plus quelques cas propres au port Kotlin (ordre des erreurs, URL).

private const val VALID_PAYLOAD = """{
  "version": 1,
  "source": "Recettes",
  "listName": "Courses",
  "items": [
    { "name": "Tomates", "quantity": 3, "unit": null, "category": "Légumes", "note": null, "recipeTitle": "Ratatouille" },
    { "name": "Crème fraîche", "quantity": 20, "unit": "cl", "category": null, "note": "épaisse", "recipeTitle": null }
  ]
}"""

/** Payload valide avec quelques champs remplacés (comme `{ ...validPayload, x }`). */
private fun validWith(vararg fields: Pair<String, String>): JsonElement {
    var obj = Json.parseToJsonElement(VALID_PAYLOAD) as kotlinx.serialization.json.JsonObject
    for ((key, rawJson) in fields) {
        obj = kotlinx.serialization.json.JsonObject(obj + (key to Json.parseToJsonElement(rawJson)))
    }
    return obj
}

private fun json(text: String): JsonElement = Json.parseToJsonElement(text)

private fun item(
    name: String,
    quantity: Double? = null,
    unit: String? = null,
    category: String? = null,
    note: String? = null,
    recipeTitle: String? = null
) = ImportItem(name, quantity, unit, category, note, recipeTitle)

private fun row(
    name: String,
    qty: Double? = null,
    unit: String? = null,
    completed: Boolean = false,
    deletedAt: String? = null
) = ItemEntity(
    id = "id-$name",
    listId = "list-1",
    name = name,
    qty = qty,
    unit = unit,
    category = null,
    note = null,
    recipeTitle = null,
    completed = completed,
    addedBy = "u",
    lastModifiedBy = "u",
    createdAt = "2026-01-01T00:00:00Z",
    updatedAt = "2026-01-01T00:00:00Z",
    deletedAt = deletedAt
)

private fun list(id: String, name: String, createdAt: String) =
    ListEntity(id = id, name = name, ownerId = "u", createdAt = createdAt, updatedAt = createdAt)

private fun errorOf(result: ParseResult?): String = (result as ParseResult.Error).error

class ExternalImportDecodingTest {
    @Test
    fun base64UrlRoundTripWithNonAsciiCharacters() {
        val text = """{"a":"Crème brûlée — œufs ✓"}"""
        val encoded = base64UrlEncodeString(text)
        assertFalse(Regex("[+/=]").containsMatchIn(encoded))
        assertEquals(text, base64UrlDecodeToString(encoded))
    }

    @Test
    fun decodesDataQueryUrl() {
        val result = parseImportUrl(buildImportUrl(VALID_PAYLOAD))
        assertTrue(result is ParseResult.Ok)
        assertEquals("Recettes", (result as ParseResult.Ok).payload.source)
    }

    @Test
    fun acceptsPayloadAsLastPathSegment() {
        val encoded = buildImportUrl(VALID_PAYLOAD).split("data=")[1]
        assertTrue(parseImportUrl("mago://import/$encoded") is ParseResult.Ok)
    }

    @Test
    fun acceptsPayloadQueryParameter() {
        val encoded = base64UrlEncodeString(VALID_PAYLOAD)
        assertTrue(parseImportUrl("mago://import?payload=$encoded") is ParseResult.Ok)
    }

    @Test
    fun ignoresUrlsThatAreNotImports() {
        assertNull(parseImportUrl("com.karelisio.mago://login-callback#access_token=x"))
        assertNull(parseImportUrl("mago://autre?data=abc"))
        assertNull(parseImportUrl("pas une url"))
        assertNull(parseImportUrl("https://import?data=abc"))
        assertFalse(isImportUrl("mago:import?data=abc"))
        assertTrue(isImportUrl("mago://import"))
    }

    @Test
    fun rejectsInvalidBase64OrInvalidJson() {
        assertTrue(errorOf(parseImportUrl("mago://import?data=%%%")).contains("encodage"))
        assertEquals("JSON invalide", errorOf(parseImportUrl("mago://import?data=${base64UrlEncodeString("{pas du json")}")))
    }

    @Test
    fun rejectsInvalidUtf8() {
        // 0xC3 0x28 : séquence UTF-8 invalide (TextDecoder fatal).
        val encoded = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(byteArrayOf(0xC3.toByte(), 0x28))
        assertEquals("encodage invalide (base64url attendu)", errorOf(parseImportUrl("mago://import?data=$encoded")))
    }

    @Test
    fun rejectsUnquotedJsonLiterals() {
        assertEquals("JSON invalide", errorOf(decodeImportPayload(base64UrlEncodeString("""{"version": un}"""))))
    }

    @Test
    fun rejectsImportLinkWithoutPayload() {
        assertTrue(errorOf(parseImportUrl("mago://import")).contains("vide"))
        assertEquals("lien d’import vide", errorOf(parseImportUrl("mago://import?data=")))
    }

    @Test
    fun rejectsTooLongLink() {
        assertEquals("lien trop long", errorOf(parseImportUrl("mago://import?data=" + "A".repeat(MAX_ENCODED_LENGTH + 1))))
    }
}

class ExternalImportValidationTest {
    @Test
    fun normalizesEmptyTextFieldsToNullAndConvertsTextQuantities() {
        val result = validateImportPayload(
            json("""{"version":1,"source":" Recettes ","items":[{"name":" Farine ","quantity":"1,5","unit":"","category":"  "}]}""")
        )
        assertTrue(result is ParseResult.Ok)
        val payload = (result as ParseResult.Ok).payload
        assertEquals("Recettes", payload.source)
        assertNull(payload.listName)
        assertEquals(ImportItem(name = "Farine", quantity = 1.5), payload.items[0])
    }

    private fun assertRejected(raw: JsonElement, fragment: String) {
        val result = validateImportPayload(raw)
        assertTrue("devrait être refusé : $raw", result is ParseResult.Error)
        val error = (result as ParseResult.Error).error
        assertTrue("« $error » devrait contenir « $fragment »", error.contains(fragment))
    }

    @Test
    fun rejectsUnknownVersion() = assertRejected(validWith("version" to "2"), "version")

    @Test
    fun rejectsMissingSource() = assertRejected(validWith("source" to "\"\""), "source")

    @Test
    fun rejectsNoItem() = assertRejected(validWith("items" to "[]"), "aucun article")

    @Test
    fun rejectsEmptyName() = assertRejected(validWith("items" to """[{"name":"  "}]"""), "nom")

    @Test
    fun rejectsNegativeQuantity() = assertRejected(validWith("items" to """[{"name":"Sel","quantity":-1}]"""), "quantité")

    @Test
    fun rejectsNonNumericQuantity() = assertRejected(validWith("items" to """[{"name":"Sel","quantity":"beaucoup"}]"""), "quantité")

    @Test
    fun rejectsNonObject() = assertRejected(json("\"hello\""), "")

    @Test
    fun reportsFirstProblemWithDottedPath() {
        assertEquals("version de format non supportée (version)", errorOf(validateImportPayload(validWith("version" to "\"1\""))))
        assertEquals("source manquante (source)", errorOf(validateImportPayload(validWith("source" to "\"   \""))))
        assertEquals("aucun article (items)", errorOf(validateImportPayload(validWith("items" to "[]"))))
        assertEquals(
            "nom d’article vide (items.1.name)",
            errorOf(validateImportPayload(validWith("items" to """[{"name":"A"},{"name":""},{"name":"B","quantity":0}]""")))
        )
        assertEquals(
            "quantité invalide (-1) (items.0.quantity)",
            errorOf(validateImportPayload(validWith("items" to """[{"name":"Sel","quantity":-1.0}]""")))
        )
        assertEquals(
            "quantité invalide (beaucoup) (items.0.quantity)",
            errorOf(validateImportPayload(validWith("items" to """[{"name":"Sel","quantity":" beaucoup "}]""")))
        )
        // Version avant source, source avant articles (ordre du schéma).
        assertEquals(
            "version de format non supportée (version)",
            errorOf(validateImportPayload(json("""{"version":3,"source":"","items":[]}""")))
        )
    }

    @Test
    fun quantityBounds() {
        fun qty(raw: String) = validateImportPayload(validWith("items" to """[{"name":"Sel","quantity":$raw}]"""))
        assertEquals(100_000.0, (qty("100000") as ParseResult.Ok).payload.items[0].quantity)
        assertEquals("quantité invalide (100001) (items.0.quantity)", errorOf(qty("100001")))
        assertEquals("quantité invalide (0) (items.0.quantity)", errorOf(qty("0")))
        assertNull((qty("null") as ParseResult.Ok).payload.items[0].quantity)
        assertNull((qty("\"  \"") as ParseResult.Ok).payload.items[0].quantity)
        assertEquals(0.5, (qty("\".5\"") as ParseResult.Ok).payload.items[0].quantity)
        assertEquals(1000.0, (qty("\"1e3\"") as ParseResult.Ok).payload.items[0].quantity)
        assertTrue(qty("true") is ParseResult.Error)
    }

    @Test
    fun itemCountBounds() {
        val many = (1..301).joinToString(",", "[", "]") { """{"name":"A$it"}""" }
        assertEquals("trop d’articles (300 max) (items)", errorOf(validateImportPayload(validWith("items" to many))))
        val exactly = (1..300).joinToString(",", "[", "]") { """{"name":"A$it"}""" }
        assertTrue(validateImportPayload(validWith("items" to exactly)) is ParseResult.Ok)
        // Comme zod v4 : les problèmes des éléments passent avant la borne de taille.
        val manyWithBadItem = (1..301).joinToString(",", "[", "]") { if (it == 5) """{"name":""}""" else """{"name":"A$it"}""" }
        assertEquals("nom d’article vide (items.4.name)", errorOf(validateImportPayload(validWith("items" to manyWithBadItem))))
    }

    @Test
    fun textLengthLimits() {
        val longName = "x".repeat(201)
        assertTrue(errorOf(validateImportPayload(validWith("items" to """[{"name":"$longName"}]"""))).endsWith("(items.0.name)"))
        assertTrue(errorOf(validateImportPayload(validWith("listName" to "\"${"x".repeat(121)}\""))).endsWith("(listName)"))
        val ok = validateImportPayload(validWith("listName" to "\"  ${"x".repeat(120)}  \"")) as ParseResult.Ok
        assertEquals(120, ok.payload.listName?.length)
    }
}

class ExternalImportMergeTest {
    @Test
    fun addsQuantitiesOfExistingItemIgnoringCaseAndAccents() {
        val existing = listOf(row("Crème Fraiche", qty = 10.0, unit = "CL"))
        val plan = planImport(listOf(item("crème fraîche", quantity = 20.0, unit = "cl")), listOf(0), existing, true)
        assertEquals(1, plan.size)
        val merge = plan[0] as PlannedEntry.Merge
        assertEquals(30.0, merge.qty)
        assertEquals(existing[0], merge.existing)
    }

    @Test
    fun doesNotMergeWhenUnitDiffers() {
        val existing = listOf(row("Lait", qty = 1.0, unit = "l"))
        val plan = planImport(listOf(item("Lait", quantity = 50.0, unit = "cl")), listOf(0), existing, true)
        val add = plan.single() as PlannedEntry.Add
        assertEquals(50.0, add.qty)
        assertEquals("cl", add.unit)
    }

    @Test
    fun neverReusesCheckedOrDeletedItem() {
        val existing = listOf(row("Pain", completed = true), row("Beurre", deletedAt = "2026-01-01T00:00:00.000Z"))
        val plan = planImport(listOf(item("Pain"), item("Beurre")), listOf(0, 1), existing, true)
        assertEquals(listOf(true, true), plan.map { it is PlannedEntry.Add })
    }

    @Test
    fun groupsPayloadDuplicatesAndJoinsRecipes() {
        val items = listOf(
            item("Oignon", quantity = 1.0, recipeTitle = "Soupe"),
            item("oignon", quantity = 2.0, recipeTitle = "Tarte"),
            item("Oignon", quantity = null, recipeTitle = "soupe")
        )
        val add = planImport(items, listOf(0, 1, 2), emptyList(), true).single() as PlannedEntry.Add
        assertEquals(listOf(0, 1, 2), add.sourceIndexes)
        assertEquals(3.0, add.qty)
        assertEquals("Soupe, Tarte", add.recipeTitle)
    }

    @Test
    fun withoutMergeEachSelectedItemIsAddedAsIs() {
        val existing = listOf(row("Oignon", qty = 1.0))
        val items = listOf(item("Oignon", quantity = 1.0), item("Oignon", quantity = 2.0))
        val plan = planImport(items, listOf(0, 1), existing, false)
        assertEquals(listOf(true to 1.0, true to 2.0), plan.map { (it is PlannedEntry.Add) to it.qty })
    }

    @Test
    fun ignoresUncheckedItems() {
        val items = listOf(item("A"), item("B"), item("C"))
        val plan = planImport(items, listOf(0, 2), emptyList(), true)
        assertEquals(listOf("A", "C"), plan.map { (it as PlannedEntry.Add).name })
    }

    @Test
    fun attachesImportedCategoryToExistingOne() {
        val plan = planImport(listOf(item("Tomates", category = "legumes")), listOf(0), emptyList(), true, listOf("Légumes"))
        assertEquals("Légumes", plan[0].category)
    }

    @Test
    fun sumsUnknownQuantitiesPredictably() {
        assertNull(sumQuantities(null, null))
        assertEquals(2.0, sumQuantities(null, 2.0))
        assertEquals(0.3, sumQuantities(0.1, 0.2))
    }

    @Test
    fun mergeKeepsExistingCategoryAndJoinsNotes() {
        val existing = listOf(
            row("Lait", qty = null).copy(category = "Frais", note = "demi-écrémé", recipeTitle = null)
        )
        val merge = planImport(
            listOf(item("lait", category = "Crèmerie", note = "Demi-Écrémé", recipeTitle = "Crêpes")),
            listOf(0),
            existing,
            true
        ).single() as PlannedEntry.Merge
        assertEquals("Frais", merge.category)
        assertEquals("demi-écrémé", merge.note)
        assertEquals("Crêpes", merge.recipeTitle)
        assertNull(merge.qty)
    }

    @Test
    fun normalizeKeyHelpers() {
        assertEquals("creme fraiche", normalizeKey("  Crème \t Fraîche "))
        assertEquals("", normalizeKey(null))
        assertEquals("lait|cl", mergeKey("LAIT", " Cl "))
        assertEquals("a, b", joinDistinct("a", "b"))
        assertEquals("a", joinDistinct("a", null))
        assertEquals("b", joinDistinct("", "b"))
        assertNull(resolveCategory("", listOf("X")))
        assertEquals("Neuve", resolveCategory("Neuve", listOf("X")))
    }
}

class ExternalImportTargetTest {
    private val lists = listOf(list("l1", "Courses", "1"), list("l2", "Cadeaux", "2"))

    @Test
    fun picksListWithSameName() {
        assertEquals(ImportTarget.Existing("l1"), pickDefaultTarget(lists, "courses", "", "Import"))
    }

    @Test
    fun proposesCreatingNamedListWhenMissing() {
        assertEquals(ImportTarget.New("Apéro"), pickDefaultTarget(lists, "Apéro", "l2", "Import"))
    }

    @Test
    fun withoutNameLastTargetThenOldestThenNew() {
        assertEquals(ImportTarget.Existing("l2"), pickDefaultTarget(lists, null, "l2", "Import"))
        assertEquals(ImportTarget.Existing("l1"), pickDefaultTarget(lists, null, "supprimée", "Import"))
        assertEquals(ImportTarget.New("Import Recettes"), pickDefaultTarget(emptyList(), null, "", "Import Recettes"))
        assertEquals(ImportTarget.Existing("l1"), pickDefaultTarget(lists, null, null, "Import"))
    }
}

class ExternalImportFormatTest {
    @Test
    fun formatsQuantityTheFrenchWayWithUnit() {
        assertEquals("1,5 kg", formatQuantity(1.5, "kg"))
        assertEquals("3", formatQuantity(3.0, null))
        assertEquals("g", formatQuantity(null, "g"))
        assertEquals("", formatQuantity(null, null))
    }

    @Test
    fun jsNumberHelpers() {
        assertEquals("-1", jsNumberToString(-1.0))
        assertEquals("100001", jsNumberToString(100001.0))
        assertEquals("0.5", jsNumberToString(0.5))
        assertEquals("1e+21", jsNumberToString(1e21))
        assertEquals("Infinity", jsNumberToString(Double.POSITIVE_INFINITY))
        assertEquals(16.0, jsNumber("0x10"), 0.0)
        assertTrue(jsNumber("1_000").isNaN())
        assertEquals(5.0, jsNumber("5."), 0.0)
    }
}
