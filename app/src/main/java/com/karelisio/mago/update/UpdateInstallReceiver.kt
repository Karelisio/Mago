package com.karelisio.mago.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import com.karelisio.mago.MagoApp

/**
 * Résultat d'une session [PackageInstaller] (non exporté : seul le
 * PendingIntent de [ApkInstaller] l'atteint).
 */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_INSTALL_STATUS) return
        val manager = (context.applicationContext as MagoApp).container.updateManager
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                if (confirm != null) {
                    manager.onUserActionRequired(confirm)
                } else {
                    manager.onInstallFailed("Le système n'a pas proposé de confirmation.")
                }
            }
            PackageInstaller.STATUS_SUCCESS -> manager.onInstalled()
            else -> manager.onInstallFailed(
                installFailureMessage(status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
            )
        }
    }

    companion object {
        const val ACTION_INSTALL_STATUS = "com.karelisio.mago.action.UPDATE_INSTALL_STATUS"
    }
}

/** Échec d'installation → message lisible. */
internal fun installFailureMessage(status: Int, detail: String?): String = when (status) {
    PackageInstaller.STATUS_FAILURE_ABORTED -> "Installation annulée."
    PackageInstaller.STATUS_FAILURE_BLOCKED -> "Installation bloquée par le système."
    PackageInstaller.STATUS_FAILURE_CONFLICT -> "Conflit avec l'appli installée (signature différente ?)."
    PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "Cette version n'est pas compatible avec ce téléphone."
    PackageInstaller.STATUS_FAILURE_INVALID -> "APK invalide ou incomplet."
    PackageInstaller.STATUS_FAILURE_STORAGE -> "Espace de stockage insuffisant."
    else -> "Échec de l'installation" + (detail?.takeIf { it.isNotBlank() }?.let { " : $it" } ?: ".")
}
