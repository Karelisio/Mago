package com.karelisio.mago.ui

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.karelisio.mago.data.AppContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** Dépendances de l'app pour les écrans (fournies par MainActivity). */
val LocalAppContainer = staticCompositionLocalOf<AppContainer> {
    error("AppContainer non fourni")
}

/** ViewModel créé par une factory manuelle depuis l'[AppContainer]. */
@Composable
inline fun <reified VM : ViewModel> magoViewModel(
    key: String? = null,
    crossinline create: (AppContainer) -> VM
): VM {
    val container = LocalAppContainer.current
    return viewModel(key = key, factory = viewModelFactory { initializer { create(container) } })
}

/**
 * Base des ViewModels : messages ponctuels (snackbars) et lancement d'actions
 * dont l'échec devient un message lisible ([userMessage]).
 */
abstract class MagoViewModel : ViewModel() {
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    protected fun showMessage(message: String) {
        _messages.trySend(message)
    }

    /** Lance [block] ; une erreur s'affiche en snackbar. [onError] permet un message propre à l'écran. */
    protected fun launchAction(
        onError: (Throwable) -> String = ::userMessage,
        block: suspend () -> Unit
    ): Job = viewModelScope.launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Mago", "Action échouée", e)
            showMessage(onError(e))
        }
    }
}
