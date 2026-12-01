package com.karelisio.mago.ui.onboarding

/** Écran racine : onboarding (installation neuve), appairage, ou l'appli. */
enum class RootScreen { ONBOARDING, PAIRING, APP }

/**
 * Onboarding seulement pour une installation neuve : aucune session, pas de
 * reprise de l'ancienne appli Capacitor, et pas déjà terminé (ni passé).
 */
fun shouldShowOnboarding(hasSession: Boolean, migratedFromCapacitor: Boolean, onboardingDone: Boolean): Boolean =
    !hasSession && !migratedFromCapacitor && !onboardingDone

fun rootScreen(hasSession: Boolean, migratedFromCapacitor: Boolean, onboardingDone: Boolean): RootScreen = when {
    hasSession -> RootScreen.APP
    shouldShowOnboarding(hasSession, migratedFromCapacitor, onboardingDone) -> RootScreen.ONBOARDING
    else -> RootScreen.PAIRING
}
