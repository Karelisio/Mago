@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.karelisio.mago.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.karelisio.mago.BuildConfig
import com.karelisio.mago.system.SystemSettings
import com.karelisio.mago.ui.components.PermissionRow
import com.karelisio.mago.ui.components.PermissionStatus
import com.karelisio.mago.update.UpdateCheckState

/** Réglages > Autorisations : installation d'APK, batterie, lancement Honor (état relu au retour). */
@Composable
fun PermissionSettings(status: PermissionStatus) {
    val context = LocalContext.current
    Text(
        "Réglages système utiles à Mago. Rien d’obligatoire : sans eux, l’appli marche mais se met à jour " +
            "à la main et synchronise moins vite en arrière-plan.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    PermissionRow(
        icon = Icons.Rounded.InstallMobile,
        title = "Installer les mises à jour",
        description = if (status.canInstallPackages) {
            "Mago peut installer ses nouvelles versions."
        } else {
            "Autorise Mago à installer des applis pour les mises à jour intégrées."
        },
        granted = status.canInstallPackages,
        actionLabel = "Autoriser",
        onAction = { SystemSettings.openUnknownSources(context) }
    )
    PermissionRow(
        icon = Icons.Rounded.BatteryChargingFull,
        title = "Synchro en arrière-plan",
        description = if (status.ignoringBatteryOptimizations) {
            "Optimisation de la batterie désactivée : les modifications arrivent tout de suite."
        } else if (status.honorLike) {
            "Optimisation de la batterie active : sur Honor / Huawei, les synchros sont retardées et l’appli est fermée en arrière-plan."
        } else {
            "Optimisation de la batterie active : les synchros en arrière-plan peuvent être retardées."
        },
        granted = status.ignoringBatteryOptimizations,
        actionLabel = "Désactiver l’optimisation",
        onAction = { SystemSettings.openBatteryOptimization(context) }
    )
    if (status.honorLike) {
        PermissionRow(
            icon = Icons.Rounded.RocketLaunch,
            title = "Lancement Honor",
            description = "Gestion manuelle de Mago : autorise le lancement automatique, le lancement secondaire " +
                "et l’activité en arrière-plan (état non lisible par l’appli).",
            granted = null,
            actionLabel = "Réglages de lancement",
            onAction = { SystemSettings.openHonorStartupManager(context) }
        )
    }
}

/** Réglages > Mise à jour : version installée, vérification manuelle, état. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UpdateSettings(
    version: String,
    autoCheck: Boolean,
    state: UpdateCheckState,
    onCheck: () -> Unit,
    onShow: () -> Unit
) {
    Text("Version installée : $version (${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.titleMedium)
    Text(
        if (autoCheck) {
            "Les nouvelles versions publiées sur GitHub sont recherchées au plus toutes les 6 heures."
        } else {
            "Version de développement : pas de recherche automatique."
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    AnimatedContent(
        targetState = state,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        contentKey = { it::class },
        label = "update-check"
    ) { current ->
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            when (current) {
                UpdateCheckState.Idle -> Unit
                UpdateCheckState.Checking -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LoadingIndicator(Modifier.size(32.dp))
                    Text("Recherche d’une mise à jour…", style = MaterialTheme.typography.bodyMedium)
                }
                UpdateCheckState.UpToDate -> Text(
                    "Mago est à jour.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                is UpdateCheckState.Available -> {
                    Text("Version ${current.info.tag} disponible.", style = MaterialTheme.typography.bodyLarge)
                    Button(shapes = ButtonDefaults.shapes(), onClick = onShow, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("Voir la mise à jour")
                    }
                }
                is UpdateCheckState.Failed -> Text(
                    current.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
    OutlinedButton(
        shapes = ButtonDefaults.shapes(),
        onClick = onCheck,
        enabled = state != UpdateCheckState.Checking,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    ) { Text("Vérifier maintenant") }
}
