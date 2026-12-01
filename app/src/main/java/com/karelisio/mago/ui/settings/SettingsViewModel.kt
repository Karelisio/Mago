package com.karelisio.mago.ui.settings

import androidx.lifecycle.viewModelScope
import com.karelisio.mago.data.AppContainer
import com.karelisio.mago.data.api.MeResponse
import com.karelisio.mago.data.model.Category
import com.karelisio.mago.data.model.ListEntity
import com.karelisio.mago.data.model.CategoryKind
import com.karelisio.mago.data.model.RefusedException
import com.karelisio.mago.data.model.SyncErrorEntity
import com.karelisio.mago.ui.MagoViewModel
import com.karelisio.mago.ui.theme.ThemeMode
import com.karelisio.mago.ui.userMessage
import com.karelisio.mago.update.UpdateCheckState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Code d'appairage affiché en grand ([forMe] = pour un autre de mes téléphones). */
data class PairingCodeUi(val code: String, val expiresAt: Long, val forMe: Boolean)

/** Infos du foyer (GET /me) : chargement, chargées, ou indisponibles (hors ligne). */
sealed interface HouseholdInfo {
    data object Loading : HouseholdInfo
    data class Loaded(val me: MeResponse) : HouseholdInfo
    data object Unavailable : HouseholdInfo
}

/** Étapes de « Quitter le foyer ». */
sealed interface LeaveStep {
    data object Idle : LeaveStep
    data object Flushing : LeaveStep
    /** Confirmation : [remaining] écritures encore en file seront perdues. */
    data class Confirm(val remaining: Int) : LeaveStep
    data object Leaving : LeaveStep
}

class SettingsViewModel(private val container: AppContainer) : MagoViewModel() {
    private val repository = container.repository
    private val syncManager = container.syncManager
    private val sessionStore = container.sessionStore
    private val prefs = container.prefsStore
    private val updates = container.updateManager

    val theme: StateFlow<ThemeMode> = prefs.theme

    val listTypes: StateFlow<List<Category>> = repository.categories(CategoryKind.LIST)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val itemCategories: StateFlow<List<Category>> = repository.categories(CategoryKind.ITEM)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val pending: StateFlow<Int> = syncManager.pendingCount
    val syncErrors: StateFlow<List<SyncErrorEntity>> = syncManager.errors
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _categoryErrors = MutableStateFlow<Map<CategoryKind, String>>(emptyMap())
    /** Dernière erreur d'ajout par sorte de catégorie (doublon, nom vide). */
    val categoryErrors: StateFlow<Map<CategoryKind, String>> = _categoryErrors.asStateFlow()

    private val _household = MutableStateFlow<HouseholdInfo>(HouseholdInfo.Loading)
    val household: StateFlow<HouseholdInfo> = _household.asStateFlow()

    private val _code = MutableStateFlow<PairingCodeUi?>(null)
    val code: StateFlow<PairingCodeUi?> = _code.asStateFlow()

    private val _codeBusy = MutableStateFlow(false)
    val codeBusy: StateFlow<Boolean> = _codeBusy.asStateFlow()

    private val _leave = MutableStateFlow<LeaveStep>(LeaveStep.Idle)
    val leave: StateFlow<LeaveStep> = _leave.asStateFlow()

    init {
        loadHousehold()
    }

    fun setTheme(mode: ThemeMode) = prefs.setTheme(mode)

    /** « Importer sans confirmer » (liens mago://import). */
    val importAutoConfirm: StateFlow<Boolean> = prefs.importAutoConfirm

    fun setImportAutoConfirm(value: Boolean) = prefs.setImportAutoConfirm(value)

    // --- Widget -----------------------------------------------------------

    /** Listes vivantes proposées pour le widget (par `created_at`, comme son choix automatique). */
    val widgetLists: StateFlow<List<ListEntity>> = repository.lists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Liste choisie pour le widget (null = automatique : la plus ancienne). */
    val widgetListId: StateFlow<String?> = prefs.widgetListId

    fun setWidgetListId(id: String?) = prefs.setWidgetListId(id)

    // --- Catégories -------------------------------------------------------

    /** Ajoute une catégorie ; [onAdded] vide le champ. Doublon → message sous le champ. */
    fun addCategory(kind: CategoryKind, name: String, onAdded: () -> Unit) {
        viewModelScope.launch {
            try {
                repository.addCategory(kind, name)
                clearCategoryError(kind)
                onAdded()
            } catch (e: CancellationException) {
                throw e
            } catch (e: RefusedException) {
                _categoryErrors.update { it + (kind to userMessage(e)) }
            } catch (e: Exception) {
                showMessage(userMessage(e))
            }
        }
    }

    fun clearCategoryError(kind: CategoryKind) = _categoryErrors.update { it - kind }

    fun deleteCategory(kind: CategoryKind, id: String) = launchAction { repository.deleteCategory(kind, id) }

    // --- Foyer ------------------------------------------------------------

    fun loadHousehold() {
        viewModelScope.launch {
            if (_household.value !is HouseholdInfo.Loaded) _household.value = HouseholdInfo.Loading
            _household.value = try {
                HouseholdInfo.Loaded(sessionStore.me())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (_household.value is HouseholdInfo.Loaded) _household.value else HouseholdInfo.Unavailable
            }
        }
    }

    fun requestCode(forMe: Boolean) {
        if (_codeBusy.value) return
        _codeBusy.value = true
        launchAction(onError = { "Impossible de générer un code : ${userMessage(it)}" }) {
            try {
                val code = sessionStore.requestCode(forMe)
                _code.value = PairingCodeUi(code.code, code.expiresAt, forMe)
            } finally {
                _codeBusy.value = false
            }
        }
    }

    /** Fermeture du dialogue du code : les compteurs du foyer ont pu changer. */
    fun dismissCode() {
        _code.value = null
        loadHousehold()
    }

    // --- Synchronisation --------------------------------------------------

    fun resetQueue() = launchAction { syncManager.resetQueue() }

    fun clearErrors() = launchAction { syncManager.clearErrors() }

    // --- Mise à jour -----------------------------------------------------

    val updateCheck: StateFlow<UpdateCheckState> = updates.checkState
    val currentVersion: String = updates.currentVersion
    val autoUpdateCheck: Boolean = updates.autoCheckEnabled

    fun checkForUpdate() = updates.checkNow()

    /** Rouvre la feuille de la mise à jour trouvée. */
    fun showUpdate() = updates.showPrompt()

    // --- Quitter le foyer -------------------------------------------------

    /** Envoie d'abord la file (10 s max), puis demande confirmation avec ce qui reste. */
    fun startLeave() {
        if (_leave.value != LeaveStep.Idle) return
        _leave.value = LeaveStep.Flushing
        viewModelScope.launch {
            withTimeoutOrNull(LEAVE_FLUSH_MS) { syncManager.flush() }
            _leave.value = LeaveStep.Confirm(syncManager.queue.count())
        }
    }

    fun cancelLeave() {
        _leave.value = LeaveStep.Idle
    }

    /**
     * Quitte le foyer. Lancé sur le scope applicatif : l'écran disparaît dès
     * que la session est effacée, le nettoyage local doit aller au bout.
     */
    fun confirmLeave() {
        _leave.value = LeaveStep.Leaving
        container.appScope.launch { sessionStore.leave() }
    }

    private companion object {
        const val LEAVE_FLUSH_MS = 10_000L
    }
}
