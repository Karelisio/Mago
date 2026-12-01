@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.karelisio.mago.ui.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.graphics.shapes.RoundedPolygon
import com.karelisio.mago.R
import com.karelisio.mago.system.SystemSettings
import com.karelisio.mago.ui.components.MorphBlob
import com.karelisio.mago.ui.components.PermissionBadge
import com.karelisio.mago.ui.components.PermissionStatus
import com.karelisio.mago.ui.components.rememberAnimationsEnabled
import com.karelisio.mago.ui.components.rememberPermissionStatus
import kotlin.math.absoluteValue
import kotlinx.coroutines.launch

private enum class OnboardingPage { WELCOME, UPDATES, BATTERY, READY }

/**
 * Premier lancement d'une installation neuve : présentation, puis les deux
 * autorisations utiles (installer les mises à jour, batterie), chacune
 * pouvant être passée. [onDone] → écran d'appairage.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val pages = OnboardingPage.entries
    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()
    val permissions = rememberPermissionStatus()
    val animations = rememberAnimationsEnabled()
    val goTo: (Int) -> Unit = { page ->
        scope.launch { if (animations) pagerState.animateScrollToPage(page) else pagerState.scrollToPage(page) }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) { index ->
                val page = pages[index]
                val offset = pagerState.offsetOf(index)
                OnboardingPageContent(
                    page = page,
                    permissions = permissions,
                    animations = animations,
                    pageOffset = if (animations) offset else 0f
                )
            }
            BottomBar(
                pagerState = pagerState,
                page = pages[pagerState.currentPage],
                permissions = permissions,
                onNext = { goTo(pagerState.currentPage + 1) },
                onDone = onDone
            )
        }
    }
}

/** Décalage signé de la page [page] par rapport à l'écran (0 = centrée, ±1 = hors champ). */
private fun PagerState.offsetOf(page: Int): Float = (currentPage - page) + currentPageOffsetFraction

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OnboardingPageContent(
    page: OnboardingPage,
    permissions: PermissionStatus,
    animations: Boolean,
    pageOffset: Float
) {
    val context = LocalContext.current
    val distance = pageOffset.absoluteValue.coerceIn(0f, 1f)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                // Page qui s'éloigne : légèrement réduite et estompée.
                val scale = lerp(1f, 0.88f, distance)
                scaleX = scale
                scaleY = scale
                alpha = lerp(1f, 0.3f, distance)
            }
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically)
    ) {
        val (shapes, icon) = page.illustration()
        MorphBlob(
            start = shapes.first,
            end = shapes.second,
            color = MaterialTheme.colorScheme.primaryContainer,
            animate = animations,
            modifier = Modifier
                .size(176.dp)
                // Parallaxe : l'illustration glisse plus vite que le texte.
                .graphicsLayer { translationX = pageOffset * size.width * 0.5f }
        ) {
            if (icon == null) {
                Icon(
                    painter = painterResource(R.drawable.ic_launcher_monochrome),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(150.dp)
                )
            } else {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(64.dp))
            }
        }
        when (page) {
            OnboardingPage.WELCOME -> {
                PageTitle("Mago, la liste de courses à deux")
                Column(
                    Modifier.widthIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Feature(Icons.Rounded.Sync, "Synchro instantanée", "Ce que l’un coche, l’autre le voit aussitôt.")
                    Feature(Icons.Rounded.CloudOff, "Marche hors ligne", "Au fond du magasin sans réseau : tout est envoyé au retour.")
                    Feature(Icons.Rounded.Widgets, "Widget", "La liste sur l’écran d’accueil, à cocher sans ouvrir l’appli.")
                }
            }
            OnboardingPage.UPDATES -> {
                PageTitle("Mises à jour intégrées")
                PageText(
                    "Mago n’est pas sur le Play Store : les nouvelles versions s’installent depuis l’appli. " +
                        "Android demande pour ça d’autoriser Mago à installer des applis."
                )
                PermissionAction(
                    granted = permissions.canInstallPackages,
                    grantedText = "Mago peut installer ses mises à jour",
                    actionLabel = "Autoriser",
                    onAction = { SystemSettings.openUnknownSources(context) }
                )
            }
            OnboardingPage.BATTERY -> {
                PageTitle("Synchro en arrière-plan")
                PageText(
                    "Pour que les modifications de l’autre arrivent tout de suite (et que le widget suive), " +
                        "Mago doit échapper à l’optimisation de la batterie. Elle consomme très peu : " +
                        "elle se réveille seulement quand une liste change."
                )
                if (permissions.honorLike) {
                    PageText(
                        "Sur Honor / Huawei (MagicOS), c’est indispensable : sans ça, les synchros sont retardées " +
                            "et l’appli est fermée en arrière-plan. Autorise aussi le lancement automatique et " +
                            "l’activité en arrière-plan dans les réglages de lancement."
                    )
                }
                PermissionAction(
                    granted = permissions.ignoringBatteryOptimizations,
                    grantedText = "Optimisation de la batterie désactivée pour Mago",
                    actionLabel = "Désactiver l’optimisation",
                    onAction = { SystemSettings.openBatteryOptimization(context) }
                )
                if (permissions.honorLike) {
                    OutlinedButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = { SystemSettings.openHonorStartupManager(context) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text("Réglages de lancement Honor") }
                }
            }
            OnboardingPage.READY -> {
                PageTitle("Tout est prêt")
                PageText(
                    "Crée ton foyer, ou rejoins celui de l’autre personne avec le code affiché sur son téléphone. " +
                        "Les autorisations restent modifiables dans Réglages."
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun OnboardingPage.illustration(): Pair<Pair<RoundedPolygon, RoundedPolygon>, ImageVector?> = when (this) {
    OnboardingPage.WELCOME -> (MaterialShapes.Cookie9Sided to MaterialShapes.Cookie12Sided) to null
    OnboardingPage.UPDATES -> (MaterialShapes.SoftBurst to MaterialShapes.Flower) to Icons.Rounded.SystemUpdate
    OnboardingPage.BATTERY -> (MaterialShapes.Clover4Leaf to MaterialShapes.Clover8Leaf) to Icons.Rounded.BatteryChargingFull
    OnboardingPage.READY -> (MaterialShapes.Sunny to MaterialShapes.VerySunny) to Icons.Rounded.Done
}

@Composable
private fun PageTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.headlineMedium,
        textAlign = TextAlign.Center,
        modifier = Modifier.widthIn(max = 420.dp).semantics { heading() }
    )
}

@Composable
private fun PageText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.widthIn(max = 420.dp)
    )
}

@Composable
private fun Feature(icon: ImageVector, title: String, text: String) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Bouton d'autorisation, remplacé par « ✓ … » une fois accordée (relu au retour des réglages). */
@Composable
private fun PermissionAction(granted: Boolean, grantedText: String, actionLabel: String, onAction: () -> Unit) {
    AnimatedContent(
        targetState = granted,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "permission-action"
    ) { ok ->
        if (ok) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(grantedText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PermissionBadge(granted = false)
                FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onAction, modifier = Modifier.heightIn(min = 48.dp)) { Text(actionLabel) }
            }
        }
    }
}

@Composable
private fun BottomBar(
    pagerState: PagerState,
    page: OnboardingPage,
    permissions: PermissionStatus,
    onNext: () -> Unit,
    onDone: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PageIndicator(pagerState, Modifier.weight(1f))
        val pending = when (page) {
            OnboardingPage.UPDATES -> !permissions.canInstallPackages
            OnboardingPage.BATTERY -> !permissions.ignoringBatteryOptimizations
            else -> false
        }
        when {
            page == OnboardingPage.READY -> Button(onClick = onDone, modifier = Modifier.heightIn(min = 48.dp)) { Text("Commencer") }
            pending -> TextButton(onClick = onNext, modifier = Modifier.heightIn(min = 48.dp)) { Text("Plus tard") }
            else -> Button(onClick = onNext, modifier = Modifier.heightIn(min = 48.dp)) { Text("Suivant") }
        }
    }
}

/** Points de page : celui de la page courante s'allonge. */
@Composable
private fun PageIndicator(pagerState: PagerState, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.semantics {
            contentDescription = "Page ${pagerState.currentPage + 1} sur ${pagerState.pageCount}"
        },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(pagerState.pageCount) { index ->
            val selected = pagerState.currentPage == index
            val width by animateDpAsState(if (selected) 28.dp else 8.dp, label = "dot-width")
            val color by animateColorAsState(
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                label = "dot-color"
            )
            Box(
                Modifier
                    .height(8.dp)
                    .size(width = width, height = 8.dp)
                    .background(color, CircleShape)
            )
        }
    }
}
