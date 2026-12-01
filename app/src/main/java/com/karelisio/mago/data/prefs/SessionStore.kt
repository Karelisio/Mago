package com.karelisio.mago.data.prefs

import android.content.SharedPreferences
import androidx.core.content.edit
import com.karelisio.mago.data.api.ApiClient
import com.karelisio.mago.data.api.ApiException
import com.karelisio.mago.data.api.MeResponse
import com.karelisio.mago.data.api.PairCode
import com.karelisio.mago.data.api.PairResponse
import com.karelisio.mago.data.model.RefusedException
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull

/** Appareil appairé à un foyer : jeton Bearer + id du membre (la personne) et du foyer. */
data class Session(
    val token: String,
    val memberId: String,
    val householdId: String
)

/**
 * Session de l'appareil (plus de compte e-mail), gardée dans les
 * SharedPreferences privées "mago_session". Remplace `AuthContext`.
 *
 * @param flushSync envoie la file de sync (avant de quitter le foyer).
 * @param wipeData efface toutes les données locales du foyer (Room : tables,
 *   file, curseur, journal d'erreurs).
 */
class SessionStore(
    private val prefs: SharedPreferences,
    private val api: () -> ApiClient,
    private val flushSync: suspend () -> Unit,
    private val wipeData: suspend () -> Unit
) {
    private val _session = MutableStateFlow(readSession())
    val session: StateFlow<Session?> = _session.asStateFlow()

    private val wipeListeners = CopyOnWriteArrayList<suspend () -> Unit>()

    /**
     * Installation reprise de l'ancienne appli Capacitor (session récupérée) :
     * l'accueil / onboarding doit être sauté.
     */
    val migratedFromCapacitor: Boolean
        get() = prefs.getBoolean(KEY_MIGRATED, false)

    /** Hook appelé après chaque [wipeLocal] (widget, préférences par appareil…). */
    fun addWipeListener(listener: suspend () -> Unit) {
        wipeListeners += listener
    }

    /** Nouveau foyer (ce téléphone en est le premier membre). */
    suspend fun pairCreate(): Session = save(api().pairCreate())

    /** Rejoint un foyer avec le code à 6 chiffres affiché par un autre téléphone. */
    suspend fun pairJoin(code: String): Session {
        val normalized = normalizePairCode(code) ?: throw RefusedException(INVALID_CODE)
        return save(api().pairJoin(normalized))
    }

    /** Code d'appairage (10 min) : [forMe] = autre téléphone du même membre (listes privées comprises). */
    suspend fun requestCode(forMe: Boolean): PairCode = api().pairCode(forMe)

    suspend fun me(): MeResponse = api().me()

    /**
     * Quitter le foyer sur CET appareil : la file est d'abord envoyée (10 s
     * max), l'appareil retiré côté Worker (best-effort, 5 s max : plus de
     * push), puis rien du foyer ne reste sur le téléphone.
     */
    suspend fun leave() {
        if (_session.value != null) {
            withTimeoutOrNull(LEAVE_FLUSH_MS) { flushSync() }
            withTimeoutOrNull(LEAVE_DELETE_MS) {
                try {
                    api().deleteDevice()
                } catch (_: ApiException) {
                    // Hors ligne ou appareil déjà retiré : nettoyage local quand même.
                }
            }
        }
        wipeLocal()
    }

    /** Efface session, file, données locales, curseur et journal, puis prévient les [addWipeListener]. */
    suspend fun wipeLocal() {
        prefs.edit {
            remove(KEY_TOKEN)
            remove(KEY_MEMBER)
            remove(KEY_HOUSEHOLD)
        }
        _session.value = null
        wipeData()
        for (listener in wipeListeners) {
            try {
                listener()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Un hook en échec n'empêche pas les suivants.
            }
        }
    }

    /**
     * Reprise de la session de l'ancienne appli Capacitor : seulement s'il n'y
     * a pas déjà une session native. Renvoie true si elle a été reprise.
     */
    fun restoreFromCapacitor(session: Session): Boolean {
        if (_session.value != null) return false
        write(session)
        prefs.edit { putBoolean(KEY_MIGRATED, true) }
        return true
    }

    private fun save(response: PairResponse): Session =
        Session(response.token, response.memberId, response.householdId).also(::write)

    private fun write(session: Session) {
        prefs.edit {
            putString(KEY_TOKEN, session.token)
            putString(KEY_MEMBER, session.memberId)
            putString(KEY_HOUSEHOLD, session.householdId)
        }
        _session.value = session
    }

    private fun readSession(): Session? {
        val token = prefs.getString(KEY_TOKEN, null)
        val member = prefs.getString(KEY_MEMBER, null)
        val household = prefs.getString(KEY_HOUSEHOLD, null)
        if (token.isNullOrEmpty() || member.isNullOrEmpty() || household.isNullOrEmpty()) return null
        return Session(token, member, household)
    }

    companion object {
        const val PREFS_NAME = "mago_session"
        private const val KEY_TOKEN = "token"
        private const val KEY_MEMBER = "member_id"
        private const val KEY_HOUSEHOLD = "household_id"
        private const val KEY_MIGRATED = "migrated_from_capacitor"
        private const val LEAVE_FLUSH_MS = 10_000L
        private const val LEAVE_DELETE_MS = 5_000L
        const val INVALID_CODE = "Le code doit contenir 6 chiffres."

        private val CODE_REGEX = Regex("^\\d{6}$")

        /** Code saisi → code envoyé (trim), null s'il n'a pas exactement 6 chiffres. */
        fun normalizePairCode(code: String): String? = code.trim().takeIf { CODE_REGEX.matches(it) }
    }
}
