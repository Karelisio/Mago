@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.karelisio.mago.ui.update

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.karelisio.mago.system.SystemSettings
import com.karelisio.mago.ui.LocalAppContainer
import com.karelisio.mago.ui.components.rememberAnimationsEnabled
import com.karelisio.mago.update.InstallState
import com.karelisio.mago.update.MdBlock
import com.karelisio.mago.update.MdSpan
import com.karelisio.mago.update.UpdateInfo
import com.karelisio.mago.update.parseChangelog
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * Vérification automatique (au démarrage et à chaque retour au premier plan,
 * limitée à une fois par 6 h par [com.karelisio.mago.update.UpdateManager])
 * et feuille « Mise à jour disponible » ([showPrompt] = false pendant
 * l'onboarding : la feuille attend l'écran suivant).
 */
@Composable
fun UpdateHost(showPrompt: Boolean) {
    val manager = LocalAppContainer.current.updateManager
    LifecycleStartEffect(manager) {
        manager.autoCheck()
        onStopOrDispose {}
    }
    LifecycleResumeEffect(manager) {
        manager.onResume()
        onPauseOrDispose {}
    }
    val prompt by manager.prompt.collectAsStateWithLifecycle()
    val installState by manager.installState.collectAsStateWithLifecycle()
    val progress by manager.progress.collectAsStateWithLifecycle()
    val info = prompt
    if (showPrompt && info != null) {
        UpdateSheet(
            info = info,
            installState = installState,
            progress = progress,
            onLater = manager::later,
            onUpdate = manager::startUpdate,
            onCancel = manager::cancelDownload,
            onOpenInstaller = manager::openInstaller
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun UpdateSheet(
    info: UpdateInfo,
    installState: InstallState,
    progress: Float,
    onLater: () -> Unit,
    onUpdate: () -> Unit,
    onCancel: () -> Unit,
    onOpenInstaller: (Context) -> Unit
) {
    val context = LocalContext.current
    val busy by rememberUpdatedState(installState.busy)
    // Pendant le téléchargement, la feuille reste ouverte (« Annuler » pour l'arrêter).
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        confirmValueChange = { it != SheetValue.Hidden || !busy }
    )
    val scope = rememberCoroutineScope()
    // « Plus tard » : la feuille se referme en glissant avant d'être retirée.
    val later: () -> Unit = { scope.launch { sheetState.hide() }.invokeOnCompletion { onLater() } }
    ModalBottomSheet(
        onDismissRequest = { if (!busy) onLater() },
        sheetState = sheetState,
        sheetGesturesEnabled = !installState.busy,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !installState.busy)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.padding(12.dp))
                }
                Column {
                    Text(
                        "Mise à jour disponible",
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        info.tag + (if (info.size > 0) " · ${formatApkSize(info.size)}" else ""),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val blocks = remember(info.changelog) { parseChangelog(info.changelog) }
            if (blocks.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        Modifier
                            .heightIn(max = 280.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp)
                    ) {
                        ChangelogText(blocks)
                    }
                }
            }

            AnimatedContent(
                targetState = installState.stage(),
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "update-stage"
            ) { stage ->
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when (stage) {
                        Stage.PERMISSION -> {
                            Text(
                                "Pour installer la mise à jour, autorise Mago à installer des applis : " +
                                    "active « Autoriser cette source », puis reviens ici, l’installation reprendra.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            SheetButtons(
                                secondary = "Plus tard" to later,
                                primary = "Autoriser" to { SystemSettings.openUnknownSources(context) }
                            )
                        }
                        Stage.DOWNLOAD -> {
                            DownloadProgress(progress, installing = installState == InstallState.Installing)
                            SheetButtons(
                                secondary = if (installState == InstallState.Downloading) "Annuler" to onCancel else null,
                                primary = null
                            )
                        }
                        Stage.CONFIRM -> {
                            Text(
                                "Confirme l’installation dans la fenêtre du système.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            SheetButtons(
                                secondary = "Plus tard" to later,
                                primary = "Installer" to { onOpenInstaller(context) }
                            )
                        }
                        Stage.ERROR -> {
                            Text(
                                (installState as? InstallState.Failed)?.message.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                            SheetButtons(secondary = "Plus tard" to later, primary = "Réessayer" to onUpdate)
                        }
                        Stage.IDLE -> SheetButtons(secondary = "Plus tard" to later, primary = "Mettre à jour" to onUpdate)
                    }
                }
            }
        }
    }
}

private enum class Stage { IDLE, PERMISSION, DOWNLOAD, CONFIRM, ERROR }

private fun InstallState.stage(): Stage = when (this) {
    InstallState.Idle -> Stage.IDLE
    InstallState.NeedsPermission -> Stage.PERMISSION
    InstallState.Downloading, InstallState.Installing -> Stage.DOWNLOAD
    is InstallState.AwaitingConfirmation -> Stage.CONFIRM
    is InstallState.Failed -> Stage.ERROR
}

@Composable
private fun SheetButtons(secondary: Pair<String, () -> Unit>?, primary: Pair<String, () -> Unit>?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically
    ) {
        secondary?.let { (label, onClick) ->
            TextButton(shapes = ButtonDefaults.shapes(), onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) { Text(label) }
        }
        primary?.let { (label, onClick) ->
            Button(shapes = ButtonDefaults.shapes(), onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) { Text(label) }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DownloadProgress(progress: Float, installing: Boolean) {
    val animations = rememberAnimationsEnabled()
    val animated by animateFloatAsState(targetValue = if (installing) 1f else progress, label = "download")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LinearWavyProgressIndicator(
            progress = { animated },
            // « Supprimer les animations » : barre plate, sans vague.
            amplitude = if (animations) WavyProgressIndicatorDefaults.indicatorAmplitude else { _ -> 0f },
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            if (installing) "Installation…" else "Téléchargement… ${(progress * 100).toInt()} %",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Notes de release : titres, puces et gras. */
@Composable
fun ChangelogText(blocks: List<MdBlock>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        blocks.forEachIndexed { index, block ->
            when (block) {
                is MdBlock.Heading -> Text(
                    block.spans.toAnnotated(),
                    style = if (block.level <= 2) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(top = if (index == 0) 0.dp else 6.dp)
                        .semantics { heading() }
                )
                is MdBlock.Bullet -> Row {
                    Text("•", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.size(8.dp))
                    Text(block.spans.toAnnotated(), style = MaterialTheme.typography.bodyMedium)
                }
                is MdBlock.Paragraph -> Text(block.spans.toAnnotated(), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private fun List<MdSpan>.toAnnotated(): AnnotatedString = buildAnnotatedString {
    for (span in this@toAnnotated) {
        if (span.bold) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(span.text) } else append(span.text)
    }
}

/** Taille lisible en français : « 850 Ko », « 12,3 Mo ». */
internal fun formatApkSize(bytes: Long): String {
    if (bytes < 1024 * 1024) return "${(bytes + 1023) / 1024} Ko"
    return String.format(Locale.FRANCE, "%.1f Mo", bytes / (1024.0 * 1024.0))
}
