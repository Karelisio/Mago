package com.karelisio.mago.ui.theme

/** Préférence de thème de l'appli (Réglages). */
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK;

    /** Thème sombre effectif, compte tenu du réglage système. */
    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK -> true
    }
}
