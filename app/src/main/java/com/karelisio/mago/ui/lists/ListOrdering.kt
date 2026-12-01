package com.karelisio.mago.ui.lists

import com.karelisio.mago.data.repo.ListSection

/** Ordre provisoire d'une section pendant un glisser-déposer (ids dans l'ordre affiché). */
data class DragOrder(val type: String, val ids: List<String>)

/** Déplace [fromId] à la place de [toId] ; liste inchangée si l'un des deux est absent. */
fun moveId(ids: List<String>, fromId: String, toId: String): List<String> {
    val from = ids.indexOf(fromId)
    val to = ids.indexOf(toId)
    if (from == -1 || to == -1 || from == to) return ids
    return ids.toMutableList().apply { add(to, removeAt(from)) }
}

/**
 * Applique l'ordre provisoire à sa section : listes connues dans l'ordre de
 * [order], puis celles apparues entre-temps (sync) dans leur ordre d'origine ;
 * les ids disparus sont ignorés.
 */
fun applyOrder(sections: List<ListSection>, order: DragOrder?): List<ListSection> {
    if (order == null) return sections
    return sections.map { section ->
        if (section.type != order.type) return@map section
        val byId = section.lists.associateBy { it.id }
        val ordered = order.ids.mapNotNull { byId[it] }
        val known = order.ids.toSet()
        section.copy(lists = ordered + section.lists.filter { it.id !in known })
    }
}

/** L'ordre provisoire est-il déjà celui des données (le glisser est enregistré) ? */
fun isOrderApplied(sections: List<ListSection>, order: DragOrder): Boolean =
    sections.firstOrNull { it.type == order.type }?.lists?.map { it.id } == order.ids
