package com.karelisio.mago.update

private val DIGITS = Regex("\\d+")

/** Toutes les suites de chiffres d'un tag (« v1.0.0-12 » → [1, 0, 0, 12]). */
internal fun versionParts(tag: String): List<Long> =
    DIGITS.findAll(tag).mapNotNull { it.value.toLongOrNull() }.toList()

/**
 * [candidate] est-il strictement plus récent que [current] ? Comparaison
 * numérique partie par partie (partie manquante = 0), comme l'ancienne appli
 * (`version.ts`, historique git) : une release plus ANCIENNE que la version installée
 * n'est jamais proposée. Un tag sans chiffre n'est jamais plus récent.
 */
fun isNewerVersion(candidate: String, current: String): Boolean {
    val a = versionParts(candidate)
    val b = versionParts(current)
    if (a.isEmpty() || b.isEmpty()) return false
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrElse(i) { 0L }
        val y = b.getOrElse(i) { 0L }
        if (x != y) return x > y
    }
    return false
}
