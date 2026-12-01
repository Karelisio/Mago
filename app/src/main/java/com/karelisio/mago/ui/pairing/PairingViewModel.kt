package com.karelisio.mago.ui.pairing

import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.karelisio.mago.data.prefs.SessionStore
import com.karelisio.mago.ui.pairingErrorMessage
import com.karelisio.mago.ui.sanitizePairCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

const val CODE_LENGTH = 6

/** Saisie du code : chiffres seulement (collage compris), 6 au plus. */
object PairCodeInputTransformation : InputTransformation {
    override fun TextFieldBuffer.transformInput() {
        val clean = sanitizePairCode(asCharSequence().toString())
        if (clean != asCharSequence().toString()) replace(0, length, clean)
    }
}

enum class PairingAction { CREATE, JOIN }

data class PairingUiState(
    val busy: PairingAction? = null,
    val error: String? = null
)

/** Appairage : la session enregistrée par [SessionStore] fait basculer l'appli sur les listes. */
class PairingViewModel(private val sessionStore: SessionStore) : ViewModel() {
    private val _state = MutableStateFlow(PairingUiState())
    val state: StateFlow<PairingUiState> = _state.asStateFlow()

    /** Code saisi (chiffres seulement, 6 au plus : voir [PairCodeInputTransformation]). */
    val codeState = TextFieldState()

    init {
        viewModelScope.launch {
            var previous = ""
            snapshotFlow { codeState.text.toString() }.collect { code ->
                if (code != previous) _state.update { it.copy(error = null) }
                // Sixième chiffre saisi : on rejoint directement.
                if (code.length == CODE_LENGTH && previous.length < CODE_LENGTH) join()
                previous = code
            }
        }
    }

    fun join() {
        val code = codeState.text.toString()
        if (code.length != CODE_LENGTH) return
        run(PairingAction.JOIN) { sessionStore.pairJoin(code) }
    }

    fun create() = run(PairingAction.CREATE) { sessionStore.pairCreate() }

    private fun run(action: PairingAction, block: suspend () -> Unit) {
        if (_state.value.busy != null) return
        _state.update { it.copy(busy = action, error = null) }
        viewModelScope.launch {
            try {
                block()
                _state.update { it.copy(busy = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = if (action == PairingAction.CREATE) {
                    "Création impossible : ${pairingErrorMessage(e)}"
                } else {
                    pairingErrorMessage(e)
                }
                _state.update { it.copy(busy = null, error = message) }
            }
        }
    }
}
