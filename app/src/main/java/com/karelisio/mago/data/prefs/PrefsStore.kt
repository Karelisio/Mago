package com.karelisio.mago.data.prefs

import android.content.SharedPreferences
import androidx.core.content.edit
import com.karelisio.mago.importer.HandledLinkStore
import com.karelisio.mago.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Préférences de CET appareil (SharedPreferences privées "mago_prefs"),
 * observables. Lues de façon synchrone à la création : le thème est connu
 * dès la première frame (pas de flash clair → sombre).
 *
 * Les préférences liées au foyer ([clearHouseholdPrefs]) sont effacées en
 * quittant le foyer ; le thème, « Importer sans confirmer », les empreintes
 * des imports déjà traités, l'onboarding et l'état des mises à jour restent.
 */
class PrefsStore(private val prefs: SharedPreferences) : HandledLinkStore {

    private val _theme = MutableStateFlow(readTheme())
    val theme: StateFlow<ThemeMode> = _theme.asStateFlow()

    private val _widgetListId = MutableStateFlow(prefs.getString(KEY_WIDGET_LIST, null))
    /** Liste affichée par le widget (null = la première par `created_at`). */
    val widgetListId: StateFlow<String?> = _widgetListId.asStateFlow()

    private val _importAutoConfirm = MutableStateFlow(prefs.getBoolean(KEY_IMPORT_AUTO, false))
    val importAutoConfirm: StateFlow<Boolean> = _importAutoConfirm.asStateFlow()

    private val _lastImportListId = MutableStateFlow(prefs.getString(KEY_LAST_IMPORT_LIST, null))
    val lastImportListId: StateFlow<String?> = _lastImportListId.asStateFlow()

    private val _lastListType = MutableStateFlow(prefs.getString(KEY_LAST_LIST_TYPE, null))
    /** Dernier type choisi à la création d'une liste (null = sans type). */
    val lastListType: StateFlow<String?> = _lastListType.asStateFlow()

    private val _lastItemCategory = MutableStateFlow(prefs.getString(KEY_LAST_ITEM_CATEGORY, null))
    /** Dernière catégorie choisie dans la saisie rapide (null = aucune). */
    val lastItemCategory: StateFlow<String?> = _lastItemCategory.asStateFlow()

    private val _onboardingDone = MutableStateFlow(prefs.getBoolean(KEY_ONBOARDING_DONE, false))
    /** Onboarding (installation neuve) déjà terminé ou passé. */
    val onboardingDone: StateFlow<Boolean> = _onboardingDone.asStateFlow()

    fun setOnboardingDone() {
        prefs.edit { putBoolean(KEY_ONBOARDING_DONE, true) }
        _onboardingDone.value = true
    }

    // --- Mises à jour in-app ------------------------------------------------

    /** Dernière vérification automatique (ms epoch, 0 = jamais). */
    var lastUpdateCheckAt: Long
        get() = prefs.getLong(KEY_UPDATE_CHECK_AT, 0L)
        set(value) = prefs.edit { putLong(KEY_UPDATE_CHECK_AT, value) }

    /** Version remise à plus tard (« Plus tard ») et quand. */
    val ignoredUpdateTag: String? get() = prefs.getString(KEY_UPDATE_IGNORED_TAG, null)
    val ignoredUpdateAt: Long get() = prefs.getLong(KEY_UPDATE_IGNORED_AT, 0L)

    fun setIgnoredUpdate(tag: String, at: Long) = prefs.edit {
        putString(KEY_UPDATE_IGNORED_TAG, tag)
        putLong(KEY_UPDATE_IGNORED_AT, at)
    }

    /** Dernière mise à jour trouvée (JSON de `UpdateInfo`), gardée entre deux lancements. */
    var availableUpdateJson: String?
        get() = prefs.getString(KEY_UPDATE_AVAILABLE, null)
        set(value) = prefs.edit { if (value == null) remove(KEY_UPDATE_AVAILABLE) else putString(KEY_UPDATE_AVAILABLE, value) }

    fun setTheme(mode: ThemeMode) {
        prefs.edit { putString(KEY_THEME, mode.name) }
        _theme.value = mode
    }

    fun setWidgetListId(id: String?) = putString(KEY_WIDGET_LIST, id, _widgetListId)

    fun setImportAutoConfirm(value: Boolean) {
        prefs.edit { putBoolean(KEY_IMPORT_AUTO, value) }
        _importAutoConfirm.value = value
    }

    fun setLastImportListId(id: String?) = putString(KEY_LAST_IMPORT_LIST, id, _lastImportListId)

    fun setLastListType(type: String?) = putString(KEY_LAST_LIST_TYPE, type, _lastListType)

    fun setLastItemCategory(category: String?) = putString(KEY_LAST_ITEM_CATEGORY, category, _lastItemCategory)

    /** Empreintes des liens d'import déjà traités (plus récente en tête). */
    override fun handledLinkKeys(): List<String> =
        prefs.getString(KEY_HANDLED_LINKS, null)?.split(',')?.filter { it.isNotEmpty() }.orEmpty()

    override fun saveHandledLinkKeys(keys: List<String>) {
        // apply() : écrit sur disque au plus tard à l'arrêt de l'activité (QueuedWork).
        prefs.edit { putString(KEY_HANDLED_LINKS, keys.joinToString(",")) }
    }

    /** Après avoir quitté le foyer : rien du foyer ne reste (widget, derniers choix). */
    fun clearHouseholdPrefs() {
        setWidgetListId(null)
        setLastImportListId(null)
        setLastListType(null)
        setLastItemCategory(null)
    }

    private fun putString(key: String, value: String?, flow: MutableStateFlow<String?>) {
        val clean = value?.takeIf { it.isNotEmpty() }
        prefs.edit { if (clean == null) remove(key) else putString(key, clean) }
        flow.value = clean
    }

    private fun readTheme(): ThemeMode =
        ThemeMode.entries.firstOrNull { it.name == prefs.getString(KEY_THEME, null) } ?: ThemeMode.SYSTEM

    companion object {
        const val PREFS_NAME = "mago_prefs"
        private const val KEY_THEME = "theme"
        private const val KEY_WIDGET_LIST = "widget_list_id"
        private const val KEY_IMPORT_AUTO = "import_auto_confirm"
        private const val KEY_LAST_IMPORT_LIST = "last_import_list_id"
        private const val KEY_LAST_LIST_TYPE = "last_list_type"
        private const val KEY_LAST_ITEM_CATEGORY = "last_item_category"
        private const val KEY_HANDLED_LINKS = "handled_import_links_v1"
        private const val KEY_ONBOARDING_DONE = "onboarding_done"
        private const val KEY_UPDATE_CHECK_AT = "update_check_at"
        private const val KEY_UPDATE_IGNORED_TAG = "update_ignored_tag"
        private const val KEY_UPDATE_IGNORED_AT = "update_ignored_at"
        private const val KEY_UPDATE_AVAILABLE = "update_available_json"
    }
}
