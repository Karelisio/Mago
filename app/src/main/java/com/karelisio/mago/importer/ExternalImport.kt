package com.karelisio.mago.importer

import com.karelisio.mago.data.model.ItemEntity
import com.karelisio.mago.data.model.ListEntity
import com.karelisio.mago.data.repo.formatQuantity as formatQuantityInput
import java.math.BigDecimal
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.text.Normalizer
import java.util.Base64
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// Imports externes (ex. Mijote, appli de recettes) reçus par deep link :
//   mago://import?data=<base64url(JSON)>
// (le payload peut aussi être passé en dernier segment de chemin :
//   mago://import/<base64url(JSON)>). Port fidèle de `externalImport.ts` (ancienne appli web)
// (schéma zod v4 compris : mêmes messages, même ordre des erreurs). Tout ce
// fichier est pur (aucune dépendance Android) — voir ExternalImportTest.

const val IMPORT_SCHEME = "mago"
const val IMPORT_HOST = "import"

/** Au-delà, refus sans même tenter le décodage (URL anormalement longue). */
const val MAX_ENCODED_LENGTH = 200_000

const val MAX_IMPORT_ITEMS = 300
private const val MAX_IMPORT_QUANTITY = 100_000.0

data class ImportItem(
    val name: String,
    val quantity: Double? = null,
    val unit: String? = null,
    val category: String? = null,
    val note: String? = null,
    val recipeTitle: String? = null
)

data class ImportPayload(
    val version: Int,
    val source: String,
    val listName: String?,
    val items: List<ImportItem>
)

sealed interface ParseResult {
    data class Ok(val payload: ImportPayload) : ParseResult
    data class Error(val error: String) : ParseResult
}

// --- base64url --------------------------------------------------------------

/** Décodage base64url (padding facultatif) puis UTF-8 strict ; lève une exception si invalide. */
fun base64UrlDecodeToString(input: String): String {
    val b64 = input.replace('-', '+').replace('_', '/')
    val padded = b64 + "=".repeat((4 - b64.length % 4) % 4)
    val bytes = forgivingBase64Decode(padded) ?: throw IllegalArgumentException("base64 invalide")
    val decoder = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
    val text = decoder.decode(ByteBuffer.wrap(bytes)).toString()
    // TextDecoder (ignoreBOM: false) retire un BOM initial.
    return text.removePrefix("\uFEFF")
}

fun base64UrlEncodeString(input: String): String =
    Base64.getUrlEncoder().withoutPadding().encodeToString(input.toByteArray(Charsets.UTF_8))

/** Lien d'import pour un JSON déjà sérialisé. */
fun buildImportUrl(payloadJson: String): String =
    "$IMPORT_SCHEME://$IMPORT_HOST?data=${base64UrlEncodeString(payloadJson)}"

private const val BASE64_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

/** `atob` (« forgiving-base64 decode » du WHATWG) : null en cas d'échec. */
private fun forgivingBase64Decode(input: String): ByteArray? {
    var data = input.filterNot { it == '\t' || it == '\n' || it == '\u000C' || it == '\r' || it == ' ' }
    if (data.length % 4 == 0) {
        data = when {
            data.endsWith("==") -> data.dropLast(2)
            data.endsWith("=") -> data.dropLast(1)
            else -> data
        }
    }
    if (data.length % 4 == 1) return null
    val out = java.io.ByteArrayOutputStream(data.length * 3 / 4)
    var buffer = 0
    var bits = 0
    for (c in data) {
        val value = BASE64_ALPHABET.indexOf(c)
        if (value < 0) return null
        buffer = (buffer shl 6) or value
        bits += 6
        if (bits >= 8) {
            bits -= 8
            out.write((buffer shr bits) and 0xFF)
        }
    }
    return out.toByteArray()
}

// --- URL --------------------------------------------------------------------

/** Résultat de l'extraction : pas une URL d'import, URL d'import sans payload, ou payload. */
private sealed interface Extracted {
    data object NotImport : Extracted
    data object Empty : Extracted
    data class Payload(val encoded: String) : Extracted
}

fun isImportUrl(url: String): Boolean = extractEncodedPayload(url) != Extracted.NotImport

private val SCHEME_REGEX = Regex("^([A-Za-z][A-Za-z0-9+.\\-]*):")

/**
 * Équivalent de `new URL(url)` limité à ce qu'il faut ici (scheme non
 * spécial) : scheme, hôte, chemin brut, paramètres de requête décodés
 * comme `URLSearchParams` (séquences % invalides gardées telles quelles).
 */
private fun extractEncodedPayload(url: String): Extracted {
    val text = url.trim { it.code <= 0x20 }
    val scheme = SCHEME_REGEX.find(text) ?: return Extracted.NotImport
    if (!scheme.groupValues[1].equals(IMPORT_SCHEME, ignoreCase = true)) return Extracted.NotImport
    var rest = text.substring(scheme.range.last + 1)
    if (rest.any { it == '\t' || it == '\n' || it == '\r' }) {
        rest = rest.filterNot { it == '\t' || it == '\n' || it == '\r' }
    }
    if (!rest.startsWith("//")) return Extracted.NotImport
    rest = rest.substring(2)
    val authorityEnd = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }.let { if (it == -1) rest.length else it }
    val authority = rest.substring(0, authorityEnd)
    if (authority.any { it == ' ' || it == '<' || it == '>' || it == '^' || it == '|' }) return Extracted.NotImport
    val host = authority.substringAfterLast('@').let { h ->
        val colon = h.lastIndexOf(':')
        if (colon >= 0 && h.substring(colon + 1).all { it.isDigit() }) h.substring(0, colon) else h
    }
    if (host != IMPORT_HOST) return Extracted.NotImport
    val afterAuthority = rest.substring(authorityEnd).substringBefore('#')
    val path = afterAuthority.substringBefore('?')
    val query = if ('?' in afterAuthority) afterAuthority.substringAfter('?') else ""
    val params = parseQuery(query)
    val fromQuery = params.firstOrNull { it.first == "data" }?.second
        ?: params.firstOrNull { it.first == "payload" }?.second
    if (!fromQuery.isNullOrEmpty()) return Extracted.Payload(fromQuery)
    val lastSegment = path.split('/').lastOrNull { it.isNotEmpty() }
    return if (lastSegment != null) Extracted.Payload(lastSegment) else Extracted.Empty
}

private fun parseQuery(query: String): List<Pair<String, String>> =
    query.split('&').filter { it.isNotEmpty() }.map { part ->
        val eq = part.indexOf('=')
        if (eq == -1) formDecode(part) to "" else formDecode(part.substring(0, eq)) to formDecode(part.substring(eq + 1))
    }

/** Décodage application/x-www-form-urlencoded tolérant (comme URLSearchParams). */
private fun formDecode(value: String): String {
    val bytes = java.io.ByteArrayOutputStream(value.length)
    val raw = value.replace('+', ' ').toByteArray(Charsets.UTF_8)
    var i = 0
    while (i < raw.size) {
        val b = raw[i]
        if (b == '%'.code.toByte() && i + 2 < raw.size && isHex(raw[i + 1]) && isHex(raw[i + 2])) {
            bytes.write(((hexValue(raw[i + 1]) shl 4) or hexValue(raw[i + 2])))
            i += 3
        } else {
            bytes.write(b.toInt())
            i++
        }
    }
    return String(bytes.toByteArray(), Charsets.UTF_8)
}

private fun isHex(b: Byte): Boolean = b.toInt().toChar().let { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

private fun hexValue(b: Byte): Int = Character.digit(b.toInt(), 16)

// --- Décodage + validation --------------------------------------------------

/** null si l'URL n'est pas une URL d'import (autres deep links : à ignorer silencieusement). */
fun parseImportUrl(url: String): ParseResult? = when (val extracted = extractEncodedPayload(url)) {
    Extracted.NotImport -> null
    Extracted.Empty -> ParseResult.Error("lien d’import vide")
    is Extracted.Payload -> decodeImportPayload(extracted.encoded)
}

fun decodeImportPayload(encoded: String): ParseResult {
    if (encoded.length > MAX_ENCODED_LENGTH) return ParseResult.Error("lien trop long")
    val json = try {
        base64UrlDecodeToString(encoded)
    } catch (_: IllegalArgumentException) {
        return ParseResult.Error("encodage invalide (base64url attendu)")
    } catch (_: CharacterCodingException) {
        return ParseResult.Error("encodage invalide (base64url attendu)")
    }
    val raw = parseJsonStrict(json) ?: return ParseResult.Error("JSON invalide")
    return validateImportPayload(raw)
}

private val StrictJson = Json

private val JSON_NUMBER = Regex("-?(0|[1-9]\\d*)(\\.\\d+)?([eE][+-]?\\d+)?")

/** `JSON.parse` : null si invalide (kotlinx tolère des littéraux non cités, refusés ici). */
fun parseJsonStrict(text: String): JsonElement? {
    val element = try {
        StrictJson.parseToJsonElement(text)
    } catch (_: SerializationException) {
        return null
    } catch (_: IllegalArgumentException) {
        return null
    }
    return element.takeIf { isStrictJson(it) }
}

private fun isStrictJson(element: JsonElement): Boolean = when (element) {
    is JsonObject -> element.values.all { isStrictJson(it) }
    is JsonArray -> element.all { isStrictJson(it) }
    JsonNull -> true
    is JsonPrimitive -> element.isString || element.content == "true" || element.content == "false" ||
        JSON_NUMBER.matches(element.content)
}

/** Validation (schéma zod de externalImport.ts) : premier problème « message (chemin.pointé) ». */
fun validateImportPayload(raw: JsonElement): ParseResult = try {
    ParseResult.Ok(PayloadValidator().payload(raw))
} catch (e: ValidationFailure) {
    ParseResult.Error(e.message.orEmpty())
}

private class ValidationFailure(message: String) : Exception(message)

/**
 * Parcourt le JSON dans l'ordre où zod v4 relève les problèmes (clés dans
 * l'ordre du schéma, éléments d'un tableau avant ses bornes de taille) et
 * s'arrête au premier.
 */
private class PayloadValidator {
    private fun fail(message: String, path: List<Any>): Nothing {
        val where = if (path.isNotEmpty()) " (${path.joinToString(".")})" else ""
        throw ValidationFailure("$message$where")
    }

    fun payload(raw: JsonElement): ImportPayload {
        val obj = raw as? JsonObject ?: fail("type invalide (objet attendu)", emptyList())
        val version = obj["version"].let { v ->
            val number = (v as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toDoubleOrNull()
            if (number != 1.0) fail("version de format non supportée", listOf("version"))
            1
        }
        val source = requiredText(obj["source"], listOf("source"), max = 80, emptyMessage = "source manquante")
        val listName = optionalText(obj["listName"], listOf("listName"), max = 120)
        val items = items(obj["items"])
        return ImportPayload(version, source, listName, items)
    }

    private fun items(value: JsonElement?): List<ImportItem> {
        val path = listOf<Any>("items")
        val array = value as? JsonArray ?: fail(typeMessage("liste attendue"), path)
        val items = array.mapIndexed { index, element -> item(element, listOf("items", index)) }
        if (items.isEmpty()) fail("aucun article", path)
        if (items.size > MAX_IMPORT_ITEMS) fail("trop d’articles (300 max)", path)
        return items
    }

    private fun item(value: JsonElement, path: List<Any>): ImportItem {
        val obj = value as? JsonObject ?: fail(typeMessage("objet attendu"), path)
        return ImportItem(
            name = requiredText(obj["name"], path + "name", max = 200, emptyMessage = "nom d’article vide"),
            quantity = quantity(obj["quantity"], path + "quantity"),
            unit = optionalText(obj["unit"], path + "unit", max = 40),
            category = optionalText(obj["category"], path + "category", max = 80),
            note = optionalText(obj["note"], path + "note", max = 500),
            recipeTitle = optionalText(obj["recipeTitle"], path + "recipeTitle", max = 200)
        )
    }

    private fun requiredText(value: JsonElement?, path: List<Any>, max: Int, emptyMessage: String): String {
        val text = (value as? JsonPrimitive)?.takeIf { it.isString }?.content ?: fail(typeMessage("texte attendu"), path)
        val trimmed = jsTrim(text)
        if (trimmed.isEmpty()) fail(emptyMessage, path)
        if (trimmed.length > max) fail(tooLong(max), path)
        return trimmed
    }

    /** `z.string().trim().max(max).nullish()` puis vide → null. */
    private fun optionalText(value: JsonElement?, path: List<Any>, max: Int): String? {
        if (value == null || value == JsonNull) return null
        val text = (value as? JsonPrimitive)?.takeIf { it.isString }?.content ?: fail(typeMessage("texte attendu"), path)
        val trimmed = jsTrim(text)
        if (trimmed.length > max) fail(tooLong(max), path)
        return trimmed.ifEmpty { null }
    }

    /** Nombre, ou texte (virgule décimale acceptée) ; vide/null → null ; fini, > 0 et ≤ 100 000. */
    private fun quantity(value: JsonElement?, path: List<Any>): Double? {
        if (value == null || value == JsonNull) return null
        val primitive = value as? JsonPrimitive ?: fail("valeur invalide (nombre ou texte attendu)", path)
        val shown: String
        val number: Double
        if (primitive.isString) {
            val text = jsTrim(primitive.content)
            if (text.isEmpty()) return null
            shown = text
            number = jsNumber(text.replaceFirst(',', '.'))
        } else {
            val content = primitive.content
            if (content == "true" || content == "false") fail("valeur invalide (nombre ou texte attendu)", path)
            number = content.toDouble()
            shown = jsNumberToString(number)
        }
        if (!number.isFinite() || number <= 0.0 || number > MAX_IMPORT_QUANTITY) fail("quantité invalide ($shown)", path)
        return number
    }

    private fun typeMessage(expected: String) = "type invalide ($expected)"

    private fun tooLong(max: Int) = "texte trop long ($max caractères max)"
}

// --- Équivalents JS ---------------------------------------------------------

/** Espaces au sens de `String.prototype.trim` et de `\s` en JS. */
internal fun isJsWhitespace(c: Char): Boolean = when (c) {
    '\t', '\n', '\u000B', '\u000C', '\r', ' ', '\u00A0', '\u1680', '\u2028', '\u2029',
    '\u202F', '\u205F', '\u3000', '\uFEFF' -> true
    else -> c in '\u2000'..'\u200A'
}

internal fun jsTrim(value: String): String = value.trim { isJsWhitespace(it) }

private val JS_DECIMAL = Regex("^[+-]?(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?$")

/** `Number(text)` pour un texte déjà nettoyé (NaN si illisible). */
internal fun jsNumber(text: String): Double {
    val t = jsTrim(text)
    if (t.isEmpty()) return 0.0
    return when {
        JS_DECIMAL.matches(t) -> t.toDouble()
        t == "Infinity" || t == "+Infinity" -> Double.POSITIVE_INFINITY
        t == "-Infinity" -> Double.NEGATIVE_INFINITY
        t.length > 2 && t[0] == '0' && t[1] in "xXoObB" -> {
            val radix = when (t[1].lowercaseChar()) { 'x' -> 16; 'o' -> 8; else -> 2 }
            t.substring(2).toBigIntegerOrNull(radix)?.toDouble() ?: Double.NaN
        }
        else -> Double.NaN
    }
}

/** `String(number)` (approché pour les valeurs en notation exponentielle). */
internal fun jsNumberToString(value: Double): String = when {
    value.isNaN() -> "NaN"
    value == Double.POSITIVE_INFINITY -> "Infinity"
    value == Double.NEGATIVE_INFINITY -> "-Infinity"
    value == 0.0 -> "0"
    kotlin.math.abs(value) >= 1e21 || kotlin.math.abs(value) < 1e-6 -> {
        val (mantissa, exponent) = value.toString().split('E', 'e').let { it[0] to it.getOrElse(1) { "0" } }
        val m = mantissa.removeSuffix(".0")
        val e = exponent.toInt()
        "${m}e${if (e >= 0) "+" else "-"}${kotlin.math.abs(e)}"
    }
    else -> BigDecimal(value.toString()).stripTrailingZeros().toPlainString()
}

// --- Fusion -----------------------------------------------------------------

/** Clé de comparaison : accents retirés, espaces compactés, minuscules. */
fun normalizeKey(value: String?): String {
    val decomposed = Normalizer.normalize(value.orEmpty(), Normalizer.Form.NFD)
    val withoutMarks = decomposed.filterNot { it in '\u0300'..'\u036F' }
    val trimmed = jsTrim(withoutMarks).lowercase()
    val out = StringBuilder(trimmed.length)
    var inSpace = false
    for (c in trimmed) {
        if (isJsWhitespace(c)) {
            if (!inSpace) out.append(' ')
            inSpace = true
        } else {
            out.append(c)
            inSpace = false
        }
    }
    return out.toString()
}

fun mergeKey(name: String, unit: String?): String = "${normalizeKey(name)}|${normalizeKey(unit)}"

/**
 * Quantité inconnue + quantité connue = quantité connue ; deux inconnues
 * restent inconnues. Arrondi à 3 décimales (0.1 + 0.2 = 0.3).
 */
fun sumQuantities(a: Double?, b: Double?): Double? {
    if (a == null && b == null) return null
    return Math.round(((a ?: 0.0) + (b ?: 0.0)) * 1000) / 1000.0
}

fun joinDistinct(a: String?, b: String?): String? {
    if (a.isNullOrEmpty()) return b
    if (b.isNullOrEmpty()) return a
    val parts = a.split(", ")
    if (parts.any { normalizeKey(it) == normalizeKey(b) }) return a
    return "$a, $b"
}

/**
 * Rattache une catégorie importée à une catégorie existante de même nom
 * (casse/accents ignorés) ; sinon la garde telle quelle (pas de création
 * automatique dans item_categories).
 */
fun resolveCategory(category: String?, knownCategories: List<String>): String? {
    if (category.isNullOrEmpty()) return null
    return knownCategories.firstOrNull { normalizeKey(it) == normalizeKey(category) } ?: category
}

sealed interface PlannedEntry {
    val sourceIndexes: List<Int>
    val qty: Double?
    val category: String?
    val note: String?
    val recipeTitle: String?

    data class Add(
        override val sourceIndexes: List<Int>,
        val name: String,
        override val qty: Double?,
        val unit: String?,
        override val category: String?,
        override val note: String?,
        override val recipeTitle: String?
    ) : PlannedEntry

    data class Merge(
        override val sourceIndexes: List<Int>,
        val existing: ItemEntity,
        override val qty: Double?,
        override val category: String?,
        override val note: String?,
        override val recipeTitle: String?
    ) : PlannedEntry
}

private class AddBuilder(
    val sourceIndexes: MutableList<Int>,
    val name: String,
    var qty: Double?,
    val unit: String?,
    var category: String?,
    var note: String?,
    var recipeTitle: String?
) {
    fun build() = PlannedEntry.Add(sourceIndexes.toList(), name, qty, unit, category, note, recipeTitle)
}

/**
 * [items] : le payload complet ; [selected] : index cochés dans l'écran de
 * confirmation. Avec [merge], les doublons du payload sont regroupés entre
 * eux (même nom + même unité) puis fusionnés avec un article encore à
 * acheter de la liste cible (non coché, non supprimé) ; un article déjà
 * coché n'est jamais réutilisé — on en recrée un, puisqu'il faut le racheter.
 */
fun planImport(
    items: List<ImportItem>,
    selected: List<Int>,
    existing: List<ItemEntity>,
    merge: Boolean,
    knownCategories: List<String> = emptyList()
): List<PlannedEntry> {
    val adds = mutableListOf<AddBuilder>()
    val byKey = HashMap<String, AddBuilder>()

    for (index in selected) {
        val item = items.getOrNull(index) ?: continue
        val key = mergeKey(item.name, item.unit)
        val previous = if (merge) byKey[key] else null
        if (previous != null) {
            previous.sourceIndexes.add(index)
            previous.qty = sumQuantities(previous.qty, item.quantity)
            previous.note = joinDistinct(previous.note, item.note)
            previous.recipeTitle = joinDistinct(previous.recipeTitle, item.recipeTitle)
            previous.category = previous.category ?: resolveCategory(item.category, knownCategories)
            continue
        }
        val add = AddBuilder(
            sourceIndexes = mutableListOf(index),
            name = item.name,
            qty = item.quantity,
            unit = item.unit,
            category = resolveCategory(item.category, knownCategories),
            note = item.note,
            recipeTitle = item.recipeTitle
        )
        adds.add(add)
        byKey[key] = add
    }

    if (!merge) return adds.map { it.build() }

    val activeByKey = HashMap<String, ItemEntity>()
    for (row in existing) {
        if (row.completed || !row.deletedAt.isNullOrEmpty()) continue
        activeByKey.putIfAbsent(mergeKey(row.name, row.unit), row)
    }

    return adds.map { builder ->
        val add = builder.build()
        val target = activeByKey[mergeKey(add.name, add.unit)] ?: return@map add
        PlannedEntry.Merge(
            sourceIndexes = add.sourceIndexes,
            existing = target,
            qty = sumQuantities(target.qty, add.qty),
            category = target.category ?: add.category,
            note = joinDistinct(target.note, add.note),
            recipeTitle = joinDistinct(target.recipeTitle, add.recipeTitle)
        )
    }
}

sealed interface ImportTarget {
    data class Existing(val listId: String) : ImportTarget
    data class New(val name: String) : ImportTarget
}

/**
 * Liste cible proposée par défaut : celle qui porte le nom demandé par le
 * payload, sinon une nouvelle liste de ce nom ; sans nom, la dernière liste
 * utilisée pour un import, sinon la plus ancienne, sinon une nouvelle liste.
 */
fun pickDefaultTarget(
    lists: List<ListEntity>,
    listName: String?,
    lastTargetId: String?,
    fallbackName: String
): ImportTarget {
    if (!listName.isNullOrEmpty()) {
        val match = lists.firstOrNull { normalizeKey(it.name) == normalizeKey(listName) }
        return if (match != null) ImportTarget.Existing(match.id) else ImportTarget.New(listName)
    }
    if (!lastTargetId.isNullOrEmpty() && lists.any { it.id == lastTargetId }) return ImportTarget.Existing(lastTargetId)
    if (lists.isNotEmpty()) return ImportTarget.Existing(lists[0].id)
    return ImportTarget.New(fallbackName)
}

/** Affichage à la française (« 1,5 kg »), comme la liste. */
fun formatQuantity(qty: Double?, unit: String?): String =
    listOf(formatQuantityInput(qty), unit).filter { !it.isNullOrEmpty() }.joinToString(" ")
