@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.karelisio.mago.ui.pairing

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.karelisio.mago.R
import com.karelisio.mago.ui.components.MorphBlob
import com.karelisio.mago.ui.magoViewModel
import com.karelisio.mago.ui.theme.LocalAnimationsEnabled

/** Premier lancement (ou après avoir quitté le foyer) : créer le foyer ou le rejoindre avec un code. */
@Composable
fun PairingScreen() {
    val viewModel = magoViewModel { PairingViewModel(it.sessionStore) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    PairingContent(
        state = state,
        codeState = viewModel.codeState,
        onJoin = viewModel::join,
        onCreate = viewModel::create
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PairingContent(
    state: PairingUiState,
    codeState: TextFieldState,
    onJoin: () -> Unit,
    onCreate: () -> Unit
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically)
        ) {
            MorphBlob(
                start = MaterialShapes.Cookie12Sided,
                end = MaterialShapes.Cookie9Sided,
                color = MaterialTheme.colorScheme.primaryContainer,
                animate = LocalAnimationsEnabled.current,
                modifier = Modifier.size(112.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_launcher_monochrome),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(112.dp)
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "Mago",
                    style = MaterialTheme.typography.displayMediumEmphasized,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    "Les courses à deux, toujours à jour.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Card(
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text("Rejoindre un foyer", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Saisis le code à 6 chiffres affiché sur l’autre téléphone (Réglages → Foyer).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    CodeField(
                        state = codeState,
                        isError = state.error != null && state.busy == null,
                        enabled = state.busy == null,
                        onDone = onJoin
                    )
                    Button(
                        shapes = ButtonDefaults.shapes(),
                        onClick = onJoin,
                        enabled = state.busy == null && codeState.text.length == CODE_LENGTH,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    ) {
                        if (state.busy == PairingAction.JOIN) {
                            LoadingIndicator(
                                modifier = Modifier.size(32.dp),
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Text("Rejoindre")
                        }
                    }
                }
            }

            Card(
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Premier téléphone ?", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Crée le foyer ici, puis affiche un code dans les Réglages pour y ajouter l’autre téléphone.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FilledTonalButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = onCreate,
                        enabled = state.busy == null,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    ) {
                        if (state.busy == PairingAction.CREATE) {
                            LoadingIndicator(modifier = Modifier.size(32.dp))
                        } else {
                            Text("Créer un foyer")
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = state.error != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            state.error.orEmpty(),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** Saisie du code en 6 cases (un seul champ, clavier numérique). */
@Composable
private fun CodeField(
    state: TextFieldState,
    isError: Boolean,
    enabled: Boolean,
    onDone: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val code = state.text.toString()
    BasicTextField(
        state = state,
        enabled = enabled,
        inputTransformation = PairCodeInputTransformation,
        lineLimits = TextFieldLineLimits.SingleLine,
        cursorBrush = SolidColor(Color.Transparent),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
        onKeyboardAction = { if (state.text.length == CODE_LENGTH) onDone() },
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .semantics {
                contentDescription = "Code à 6 chiffres"
                if (isError) error("Code refusé")
            },
        decorator = { innerTextField ->
            Box(modifier = Modifier.fillMaxWidth()) {
                // Champ réel invisible (saisie, curseur, accessibilité) sous les cases.
                Box(Modifier.matchParentSize().alpha(0f)) { innerTextField() }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                ) {
                    repeat(CODE_LENGTH) { index ->
                        val active = focused && (index == code.length || (index == CODE_LENGTH - 1 && code.length == CODE_LENGTH))
                        val borderColor by animateColorAsState(
                            when {
                                isError -> MaterialTheme.colorScheme.error
                                active -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                            label = "cell"
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .size(width = 48.dp, height = 60.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                .border(2.dp, borderColor, RoundedCornerShape(16.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = code.getOrNull(index)?.toString().orEmpty(),
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    )
}
