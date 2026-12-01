package com.karelisio.mago.data.model

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Configuration JSON commune (API, file de sync). `encodeDefaults` et
 * `explicitNulls` : une ligne envoyée au Worker porte toutes ses colonnes,
 * `deleted_at: null` compris.
 */
val MagoJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = true
    coerceInputValues = true
}

private val ISO_MILLIS: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

/** Instant UTC au format de JS `Date.toISOString()` (millisecondes, 'Z'). */
fun isoTimestamp(instant: Instant = Instant.now()): String = ISO_MILLIS.format(instant)

/** `id` d'une ligne JSON (null si absent ou non textuel). */
fun JsonObject.rowId(): String? =
    (this["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content

/** Refus d'une action, message affichable tel quel. */
class RefusedException(message: String) : Exception(message)
