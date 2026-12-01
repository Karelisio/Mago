package com.karelisio.mago.system

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.core.net.toUri

/**
 * Autorisations « système » de Mago (pas des permissions d'exécution) :
 * installer des APK depuis Mago (mises à jour in-app) et échapper à
 * l'optimisation batterie (push FCM non retardés, surtout sur Honor/MagicOS),
 * avec les écrans de réglages correspondants.
 */
object SystemSettings {

    /** Gestionnaires de démarrage Honor/Huawei connus, essayés dans l'ordre. */
    private val HONOR_STARTUP_COMPONENTS = listOf(
        ComponentName("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
        ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
        ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity")
    )

    /** Mago peut-il installer des APK (« sources inconnues ») ? */
    fun canInstallPackages(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    /** Mago est-il exclu de l'optimisation batterie ? */
    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val power = context.getSystemService(PowerManager::class.java) ?: return true
        return power.isIgnoringBatteryOptimizations(context.packageName)
    }

    /** Téléphone Honor ou Huawei (gestionnaire de démarrage maison) ? */
    fun isHonorLike(manufacturer: String = Build.MANUFACTURER): Boolean =
        manufacturer.equals("honor", ignoreCase = true) || manufacturer.equals("huawei", ignoreCase = true)

    /** Animations décoratives coupées (« Supprimer les animations », échelle d'animation à 0). */
    fun animationsDisabled(context: Context): Boolean =
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

    /** Réglage « Installer des applis inconnues » de Mago. */
    fun openUnknownSources(context: Context): Boolean =
        context.tryStart(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, packageUri(context)))
            || openAppDetails(context)

    /**
     * Demande d'exclusion de l'optimisation batterie (dialogue système), sinon
     * la liste des applis optimisées, sinon les détails de l'appli.
     */
    // Mago n'est pas distribuée sur le Play Store (APK GitHub) : la demande
    // directe est voulue, les push FCM étant retardés sur Honor/MagicOS sans elle.
    @SuppressLint("BatteryLife")
    fun openBatteryOptimization(context: Context): Boolean =
        context.tryStart(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri(context)))
            || context.tryStart(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            || openAppDetails(context)

    /** Gestionnaire de lancement Honor/Huawei (lancement auto, en arrière-plan), sinon détails de l'appli. */
    fun openHonorStartupManager(context: Context): Boolean =
        HONOR_STARTUP_COMPONENTS.any { context.tryStart(Intent().setComponent(it)) } || openAppDetails(context)

    fun openAppDetails(context: Context): Boolean =
        context.tryStart(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri(context)))

    private fun packageUri(context: Context): Uri = "package:${context.packageName}".toUri()

    private fun Context.tryStart(intent: Intent): Boolean {
        if (this !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        } catch (e: SecurityException) {
            // Activité non exportée sur cette version du système.
            Log.w("Mago", "Réglage inaccessible : ${intent.component ?: intent.action}", e)
            false
        }
    }
}
