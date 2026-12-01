package com.karelisio.mago.ui

import com.karelisio.mago.data.api.ApiException
import com.karelisio.mago.data.model.ItemEntity
import com.karelisio.mago.data.model.RefusedException
import com.karelisio.mago.data.repo.formatQuantity
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

// Textes calculés de l'interface (purs, testés) : pluriels, messages d'erreur,
// détails d'article, compte à rebours.

/** « 1 article », « 3 articles » (singulier pour 0 et 1, comme en français). */
fun plural(count: Int, singular: String, plural: String = singular + "s"): String =
    "$count ${if (count > 1) plural else singular}"

fun modifications(count: Int): String = plural(count, "modification")

const val NETWORK_ERROR = "Serveur injoignable. Vérifie ta connexion et réessaie."

/** Message affichable pour une erreur d'action (snackbar). */
fun userMessage(error: Throwable): String = when (error) {
    is RefusedException -> error.message ?: "Action refusée."
    is ApiException -> when {
        error.isNetwork -> NETWORK_ERROR
        !error.message.isNullOrBlank() -> error.message!!
        else -> "Erreur du serveur (${error.status})."
    }
    else -> error.message?.takeIf { it.isNotBlank() } ?: "Erreur inattendue."
}

/** Erreurs de l'appairage : code refusé (404), trop d'essais (429), réseau. */
fun pairingErrorMessage(error: Throwable): String = when {
    error is ApiException && error.status == 404 -> "Code invalide ou expiré."
    error is ApiException && error.status == 429 -> "Trop d’essais. Réessaie dans 10 minutes."
    else -> userMessage(error)
}

/** Saisie du code d'appairage : chiffres seulement, 6 au plus. */
fun sanitizePairCode(input: String): String = input.filter { it in '0'..'9' }.take(6)

/** « 1,5 kg », « 3 », « kg » ou « » pour la quantité et l'unité d'un article. */
fun quantityLabel(item: ItemEntity): String =
    listOf(formatQuantity(item.qty), item.unit?.trim().orEmpty()).filter { it.isNotEmpty() }.joinToString(" ")

/** Ligne secondaire d'un article : recette puis note, séparées par « · ». */
fun itemSubtitle(item: ItemEntity): String =
    listOfNotNull(item.recipeTitle, item.note).map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" · ")

/** Compte à rebours « m:ss » (jamais négatif). */
fun formatCountdown(remainingMs: Long): String {
    val totalSeconds = (remainingMs.coerceAtLeast(0) + 999) / 1000
    return String.format(Locale.ROOT, "%d:%02d", totalSeconds / 60, totalSeconds % 60)
}

private val LOG_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.FRANCE)

/** Date du journal de sync (ISO UTC) en heure locale « 01/12/2026 14:05 » ; texte brut si illisible. */
fun formatLogDate(iso: String, zone: ZoneId = ZoneId.systemDefault()): String =
    try {
        LOG_DATE.format(Instant.parse(iso).atZone(zone))
    } catch (_: DateTimeParseException) {
        iso
    }
