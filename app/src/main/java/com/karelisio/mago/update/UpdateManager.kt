package com.karelisio.mago.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Log
import com.karelisio.mago.data.model.MagoJson
import com.karelisio.mago.data.prefs.PrefsStore
import com.karelisio.mago.system.SystemSettings
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Dernière vérification (Réglages > Mise à jour). */
sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data object UpToDate : UpdateCheckState
    data class Available(val info: UpdateInfo) : UpdateCheckState
    data class Failed(val message: String) : UpdateCheckState
}

/** Téléchargement / installation de la mise à jour. */
sealed interface InstallState {
    data object Idle : InstallState
    /** « Installer des applis inconnues » refusé à Mago : reprise au retour des réglages. */
    data object NeedsPermission : InstallState
    data object Downloading : InstallState
    data object Installing : InstallState
    /** L'installeur système attend une confirmation (relançable si elle n'a pas pu s'ouvrir). */
    data class AwaitingConfirmation(val intent: Intent) : InstallState
    data class Failed(val message: String) : InstallState

    val busy: Boolean get() = this == Downloading || this == Installing
}

/**
 * Mises à jour in-app depuis les releases GitHub : vérification (auto au
 * plus toutes les 6 h, ou manuelle), proposition ([prompt] = feuille
 * affichée), téléchargement ([progress]) puis installation via PackageInstaller.
 */
class UpdateManager(
    private val context: Context,
    private val prefs: PrefsStore,
    private val checker: UpdateChecker,
    private val downloader: ApkDownloader,
    private val installer: ApkInstaller,
    private val scope: CoroutineScope,
    val currentVersion: String,
    private val now: () -> Long = System::currentTimeMillis
) {
    private val _available = MutableStateFlow(restoreAvailable())
    /** Mise à jour connue (gardée entre deux lancements tant qu'elle reste plus récente). */
    val available: StateFlow<UpdateInfo?> = _available.asStateFlow()

    private val _checkState = MutableStateFlow<UpdateCheckState>(
        _available.value?.let { UpdateCheckState.Available(it) } ?: UpdateCheckState.Idle
    )
    val checkState: StateFlow<UpdateCheckState> = _checkState.asStateFlow()

    private val _prompt = MutableStateFlow<UpdateInfo?>(null)
    /** Mise à jour proposée dans la feuille (null = feuille fermée). */
    val prompt: StateFlow<UpdateInfo?> = _prompt.asStateFlow()

    private val _installState = MutableStateFlow<InstallState>(InstallState.Idle)
    val installState: StateFlow<InstallState> = _installState.asStateFlow()

    private val _progress = MutableStateFlow(0f)
    /** Avancement du téléchargement (0..1). */
    val progress: StateFlow<Float> = _progress.asStateFlow()

    val autoCheckEnabled: Boolean get() = UpdatePolicy.autoCheckEnabled(currentVersion)

    private var checkJob: Job? = null
    private var downloadJob: Job? = null

    /** Vérification automatique (lancement, retour au premier plan) : au plus toutes les 6 h, jamais en dev. */
    fun autoCheck() {
        if (!autoCheckEnabled || checkJob?.isActive == true) return
        val time = now()
        if (!UpdatePolicy.isCheckDue(time, prefs.lastUpdateCheckAt)) return
        // Horodatée dès le départ : un échec (hors ligne) ne relance pas à chaque ouverture.
        prefs.lastUpdateCheckAt = time
        check(manual = false)
    }

    /** « Vérifier maintenant » : la feuille s'ouvre si une mise à jour existe, même remise à plus tard. */
    fun checkNow() {
        if (checkJob?.isActive == true) return
        check(manual = true)
    }

    private fun check(manual: Boolean) {
        checkJob = scope.launch {
            _checkState.value = UpdateCheckState.Checking
            try {
                val info = checker.latest(currentVersion)
                setAvailable(info)
                _checkState.value = info?.let { UpdateCheckState.Available(it) } ?: UpdateCheckState.UpToDate
                if (info != null && (manual || UpdatePolicy.shouldPrompt(info.tag, prefs.ignoredUpdateTag, prefs.ignoredUpdateAt, now()))) {
                    _prompt.value = info
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: UpdateException) {
                _checkState.value = UpdateCheckState.Failed(e.message ?: "Vérification impossible")
            }
        }
    }

    /** Rouvre la feuille de la mise à jour connue (Réglages). */
    fun showPrompt() {
        _available.value?.let { _prompt.value = it }
    }

    /** « Plus tard » / feuille fermée : pas reproposée d'office avant la prochaine fenêtre de 6 h. */
    fun later() {
        if (_installState.value.busy) return
        _prompt.value?.let { prefs.setIgnoredUpdate(it.tag, now()) }
        _prompt.value = null
        _installState.value = InstallState.Idle
    }

    /** « Mettre à jour » : autorisation d'installer, téléchargement, puis installeur système. */
    fun startUpdate() {
        val info = _prompt.value ?: _available.value ?: return
        if (_installState.value.busy) return
        if (!SystemSettings.canInstallPackages(context)) {
            _installState.value = InstallState.NeedsPermission
            return
        }
        _progress.value = 0f
        _installState.value = InstallState.Downloading
        downloadJob = scope.launch {
            try {
                val apk = downloader.download(info.apkUrl, info.size) { _progress.value = it }
                _installState.value = InstallState.Installing
                withContext(Dispatchers.IO) { installer.install(apk) }
                // La suite arrive dans UpdateInstallReceiver.
            } catch (e: CancellationException) {
                // État déjà remis à Idle par cancelDownload() (un nouvel essai a pu démarrer depuis).
                throw e
            } catch (e: UpdateException) {
                _installState.value = InstallState.Failed(e.message ?: "Échec du téléchargement")
            } catch (e: IOException) {
                Log.w("Mago", "Installation impossible", e)
                _installState.value = InstallState.Failed("Installation impossible (${e.message ?: "erreur"})")
            } catch (e: SecurityException) {
                Log.w("Mago", "Installation refusée", e)
                _installState.value = InstallState.Failed("Installation refusée par le système.")
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        _installState.value = InstallState.Idle
    }

    /** Retour dans l'appli : reprise si l'autorisation d'installer vient d'être accordée. */
    fun onResume() {
        if (_installState.value == InstallState.NeedsPermission && SystemSettings.canInstallPackages(context)) {
            startUpdate()
        }
    }

    // --- Résultats de PackageInstaller (UpdateInstallReceiver) ----------------

    fun onUserActionRequired(confirm: Intent) {
        _installState.value = InstallState.AwaitingConfirmation(confirm)
        openInstaller(context)
    }

    /** (Re)lance l'écran de confirmation de l'installeur système. */
    fun openInstaller(from: Context) {
        val state = _installState.value as? InstallState.AwaitingConfirmation ?: return
        val intent = Intent(state.intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            from.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            _installState.value = InstallState.Failed("Installeur système introuvable.")
        } catch (e: SecurityException) {
            // Démarrage en arrière-plan refusé : le bouton « Installer » de la feuille le relancera.
            Log.w("Mago", "Installeur non ouvert", e)
        }
    }

    fun onInstalled() {
        _installState.value = InstallState.Idle
        _prompt.value = null
    }

    fun onInstallFailed(message: String) {
        _installState.value = InstallState.Failed(message)
    }

    private fun setAvailable(info: UpdateInfo?) {
        _available.value = info
        prefs.availableUpdateJson = info?.let { MagoJson.encodeToString(UpdateInfo.serializer(), it) }
    }

    /** Mise à jour trouvée lors d'un lancement précédent, si elle reste plus récente que l'appli installée. */
    private fun restoreAvailable(): UpdateInfo? {
        val json = prefs.availableUpdateJson ?: return null
        val info = try {
            MagoJson.decodeFromString(UpdateInfo.serializer(), json)
        } catch (_: IllegalArgumentException) {
            // SerializationException en hérite.
            null
        }
        if (info == null || !isNewerVersion(info.tag, currentVersion)) {
            prefs.availableUpdateJson = null
            return null
        }
        return info
    }
}
