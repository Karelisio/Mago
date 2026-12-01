package com.karelisio.mago.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// Palette terracotta de repli (avant Android 12, sans couleurs dynamiques).
// Rôles primary/surface/outline/inverse/error repris de l'appli web
// (src/styles/theme.css) ; secondary (brun chaud), tertiary (olive doré) et
// surfaceContainer* complétés dans la même teinte.

internal val LightColors = lightColorScheme(
    primary = Color(0xFFC4622D),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDBC7),
    onPrimaryContainer = Color(0xFF341100),
    inversePrimary = Color(0xFFFFB68C),
    secondary = Color(0xFF765749),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFDBCB),
    onSecondaryContainer = Color(0xFF2C160B),
    tertiary = Color(0xFF655F31),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFECE3A9),
    onTertiaryContainer = Color(0xFF1F1C00),
    background = Color(0xFFFFFBF8),
    onBackground = Color(0xFF201A15),
    surface = Color(0xFFFFFBF8),
    onSurface = Color(0xFF201A15),
    surfaceVariant = Color(0xFFF5DED0),
    onSurfaceVariant = Color(0xFF53433A),
    surfaceTint = Color(0xFFC4622D),
    inverseSurface = Color(0xFF362F2B),
    inverseOnSurface = Color(0xFFFBEEE8),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    outline = Color(0xFF85736A),
    outlineVariant = Color(0xFFD8C2B8),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFFFBF8),
    surfaceDim = Color(0xFFE6D7CF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFF1EA),
    surfaceContainer = Color(0xFFFCEAE1),
    surfaceContainerHigh = Color(0xFFF6E4DB),
    surfaceContainerHighest = Color(0xFFF0DFD6)
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB68C),
    onPrimary = Color(0xFF5C2200),
    primaryContainer = Color(0xFF7D3300),
    onPrimaryContainer = Color(0xFFFFDBC7),
    inversePrimary = Color(0xFF9A4520),
    secondary = Color(0xFFE6BEAD),
    onSecondary = Color(0xFF432A1E),
    secondaryContainer = Color(0xFF5C4033),
    onSecondaryContainer = Color(0xFFFFDBCB),
    tertiary = Color(0xFFD0C78F),
    onTertiary = Color(0xFF353107),
    tertiaryContainer = Color(0xFF4C471B),
    onTertiaryContainer = Color(0xFFECE3A9),
    background = Color(0xFF201A17),
    onBackground = Color(0xFFEDE0D9),
    surface = Color(0xFF201A17),
    onSurface = Color(0xFFEDE0D9),
    surfaceVariant = Color(0xFF53433A),
    onSurfaceVariant = Color(0xFFD8C2B8),
    surfaceTint = Color(0xFFFFB68C),
    inverseSurface = Color(0xFFEDE0D9),
    inverseOnSurface = Color(0xFF362F2B),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
    outline = Color(0xFFA08D83),
    outlineVariant = Color(0xFF53433A),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF473E3A),
    surfaceDim = Color(0xFF201A17),
    surfaceContainerLowest = Color(0xFF1A1411),
    surfaceContainerLow = Color(0xFF28211D),
    surfaceContainer = Color(0xFF2D2521),
    surfaceContainerHigh = Color(0xFF38302B),
    surfaceContainerHighest = Color(0xFF433A36)
)
