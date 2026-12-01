package com.karelisio.mago.update

/**
 * Règles de la vérification automatique des mises à jour (pures, testées).
 *
 * - au plus une vérification automatique toutes les [CHECK_INTERVAL_MS] ;
 * - jamais pour une version de dev (« 0.0.0-dev ») : le bouton manuel reste ;
 * - « Plus tard » : la même version n'est plus proposée d'office avant la
 *   fenêtre suivante.
 */
object UpdatePolicy {
    const val CHECK_INTERVAL_MS: Long = 6 * 60 * 60 * 1000L

    fun autoCheckEnabled(versionName: String): Boolean = !versionName.contains("dev", ignoreCase = true)

    /** Vérification due : jamais faite, fenêtre écoulée, ou horloge revenue en arrière. */
    fun isCheckDue(now: Long, lastCheckAt: Long): Boolean =
        lastCheckAt <= 0L || now < lastCheckAt || now - lastCheckAt >= CHECK_INTERVAL_MS

    /** Proposer d'office [tag] ? Non s'il a été remis à plus tard il y a moins d'une fenêtre. */
    fun shouldPrompt(tag: String, ignoredTag: String?, ignoredAt: Long, now: Long): Boolean =
        tag != ignoredTag || now < ignoredAt || now - ignoredAt >= CHECK_INTERVAL_MS
}
