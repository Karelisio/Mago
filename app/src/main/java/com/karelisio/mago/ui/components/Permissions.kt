@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.karelisio.mago.ui.components

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.karelisio.mago.system.SystemSettings
import com.karelisio.mago.ui.theme.LocalAnimationsEnabled

/** État des autorisations système de Mago (relu à chaque retour dans l'appli). */
data class PermissionStatus(
    val canInstallPackages: Boolean,
    val ignoringBatteryOptimizations: Boolean,
    /** Honor/Huawei : réglages de lancement maison à proposer. */
    val honorLike: Boolean
) {
    /** Autorisation importante manquante (pastille sur l'icône Réglages). */
    val needsAttention: Boolean get() = !ignoringBatteryOptimizations

    companion object {
        fun read(context: Context) = PermissionStatus(
            canInstallPackages = SystemSettings.canInstallPackages(context),
            ignoringBatteryOptimizations = SystemSettings.isIgnoringBatteryOptimizations(context),
            honorLike = SystemSettings.isHonorLike()
        )
    }
}

/** [PermissionStatus] recalculé à chaque ON_RESUME (retour des réglages système). */
@Composable
fun rememberPermissionStatus(): PermissionStatus {
    val context = LocalContext.current
    var status by remember { mutableStateOf(PermissionStatus.read(context)) }
    LifecycleResumeEffect(context) {
        status = PermissionStatus.read(context)
        onPauseOrDispose {}
    }
    return status
}

/** Animations décoratives permises (pas « Supprimer les animations »), voir [LocalAnimationsEnabled]. */
@Composable
fun rememberAnimationsEnabled(): Boolean = LocalAnimationsEnabled.current

/**
 * Ligne d'autorisation : icône, titre, explication, état (✓ accordée /
 * ⚠ manquante / rien si l'état n'est pas lisible) et bouton vers le réglage système.
 */
@Composable
fun PermissionRow(
    icon: ImageVector,
    title: String,
    description: String,
    granted: Boolean?,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (granted != null) PermissionBadge(granted)
            }
            if (granted == true) {
                OutlinedButton(shapes = ButtonDefaults.shapes(), onClick = onAction, modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp)) {
                    Text("Ouvrir le réglage")
                }
            } else {
                FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onAction, modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp)) {
                    Text(actionLabel)
                }
            }
        }
    }
}

/** ✓ (accordée) ou ⚠ (manquante), animé au changement. */
@Composable
fun PermissionBadge(granted: Boolean, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = granted,
        transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.6f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.6f)) },
        label = "permission",
        modifier = modifier.semantics { contentDescription = if (granted) "Accordée" else "À autoriser" }
    ) { ok ->
        if (ok) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        } else {
            Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
        }
    }
}
