package com.karelisio.mago.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.karelisio.mago.ui.formatCountdown
import kotlinx.coroutines.delay

/** « 123 456 » : code groupé par 3 pour la lecture. */
fun groupCode(code: String): String = if (code.length == 6) code.take(3) + " " + code.drop(3) else code

/** Code d'appairage en grand, avec compte à rebours jusqu'à son expiration (10 min). */
@Composable
fun PairingCodeDialog(code: PairingCodeUi, onDismiss: () -> Unit, onRenew: () -> Unit) {
    var now by remember(code) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(code) {
        while (now < code.expiresAt) {
            delay(1_000)
            now = System.currentTimeMillis()
        }
    }
    val expired = now >= code.expiresAt
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (code.forMe) "Code pour un autre de mes téléphones" else "Code pour l’autre personne") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = groupCode(code.code),
                    style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = 4.sp),
                    color = if (expired) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.semantics { contentDescription = code.code.toCharArray().joinToString(" ") }
                )
                Text(
                    text = if (expired) "Code expiré" else "Expire dans ${formatCountdown(code.expiresAt - now)}",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (expired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (code.forMe) {
                        "À saisir dans Mago sur ton autre téléphone (écran « Rejoindre »). Tes listes privées le suivront. Une seule utilisation."
                    } else {
                        "À saisir dans Mago sur le téléphone de l’autre personne (écran « Rejoindre »). Une seule utilisation."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Terminé") } },
        dismissButton = if (expired) ({ TextButton(onClick = onRenew) { Text("Nouveau code") } }) else null
    )
}
