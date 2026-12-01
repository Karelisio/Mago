@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.karelisio.mago.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.karelisio.mago.data.sync.SyncStatus
import com.karelisio.mago.ui.modifications
import kotlinx.coroutines.flow.Flow

/** Affiche en snackbar les messages ponctuels d'un ViewModel. */
@Composable
fun CollectMessages(messages: Flow<String>, snackbarHostState: SnackbarHostState) {
    LaunchedEffect(messages, snackbarHostState) {
        messages.collect { snackbarHostState.showSnackbar(it) }
    }
}

/** Dialogue de confirmation (actions destructrices en couleur d'erreur). */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = true,
    busy: Boolean = false
) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = onConfirm, enabled = !busy) {
                Text(
                    confirmLabel,
                    color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }
        },
        dismissButton = {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss, enabled = !busy) { Text("Annuler") }
        }
    )
}

/** Libellé lisible de l'état de synchronisation. */
fun syncLabel(status: SyncStatus, pending: Int): String = when (status) {
    SyncStatus.SYNCED -> "Synchronisé"
    SyncStatus.PENDING -> "${modifications(pending)} en attente"
    SyncStatus.OFFLINE -> if (pending > 0) "Hors ligne · ${modifications(pending)} en attente" else "Hors ligne"
}

/**
 * Indicateur discret de synchronisation (barre du haut) : nuage coché,
 * nuage d'envoi avec le nombre en attente, ou nuage barré hors ligne.
 * Un appui relance une synchronisation.
 */
@Composable
fun SyncIndicator(status: SyncStatus, pending: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = syncLabel(status, pending)
    IconButton(shapes = IconButtonDefaults.shapes(), onClick = onClick, modifier = modifier.semantics { contentDescription = "$label. Synchroniser" }) {
        AnimatedContent(
            targetState = status,
            // Changement d'état en douceur : l'ancien nuage s'efface avant que le nouveau n'éclose.
            transitionSpec = {
                (fadeIn(tween(220, delayMillis = 90)) + scaleIn(tween(220, delayMillis = 90), initialScale = 0.6f)) togetherWith
                    (fadeOut(tween(90)) + scaleOut(tween(90), targetScale = 0.8f))
            },
            label = "sync"
        ) { state ->
            when (state) {
                SyncStatus.SYNCED -> Icon(
                    Icons.Rounded.CloudDone,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SyncStatus.PENDING -> BadgedBox(badge = { if (pending > 0) Badge { AnimatedCounter(pending.coerceAtMost(99)) } }) {
                    Icon(Icons.Rounded.CloudUpload, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
                SyncStatus.OFFLINE -> Icon(
                    Icons.Rounded.CloudOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
