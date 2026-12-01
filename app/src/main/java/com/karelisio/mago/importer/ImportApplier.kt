package com.karelisio.mago.importer

import com.karelisio.mago.data.prefs.PrefsStore
import com.karelisio.mago.data.repo.ImportBatch
import com.karelisio.mago.data.repo.MagoRepository

/** Choix faits pour un import (écran de confirmation, ou valeurs par défaut sans confirmation). */
data class ImportArgs(
    val payload: ImportPayload,
    val target: ImportTarget,
    /** Type de la liste neuve ("" = sans type ; jamais bloquant). */
    val newListType: String,
    val newListPrivate: Boolean,
    /** Index des articles du payload à importer, croissants. */
    val selected: List<Int>,
    val merge: Boolean,
    val knownCategories: List<String>
)

/** Import appliqué : de quoi naviguer, l'annoncer et l'annuler. */
data class ImportResult(val count: Int, val batch: ImportBatch) {
    val listId: String get() = batch.listId
    val createdList: Boolean get() = batch.createdList != null
}

/**
 * Applique un import via [MagoRepository] (Room + file de sync dans une même
 * transaction : marche hors ligne, part au serveur dès que possible).
 */
class ImportApplier(private val repository: MagoRepository, private val prefs: PrefsStore) {

    suspend fun apply(args: ImportArgs): ImportResult {
        val batch = repository.applyImport(args.target, args.newListType, args.newListPrivate) { existing ->
            planImport(args.payload.items, args.selected, existing, args.merge, args.knownCategories)
        }
        prefs.setLastImportListId(batch.listId)
        return ImportResult(count = args.selected.size, batch = batch)
    }

    suspend fun undo(result: ImportResult) = repository.undoImport(result.batch)
}

/** « 3 articles ajoutés depuis Mijote ». */
fun importDoneMessage(count: Int, source: String): String =
    "$count article${if (count > 1) "s" else ""} ajouté${if (count > 1) "s" else ""} depuis $source"
