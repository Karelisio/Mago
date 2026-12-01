package com.karelisio.mago

import android.content.Context
import android.content.SharedPreferences
import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin
import com.google.firebase.messaging.FirebaseMessaging
import java.lang.ref.WeakReference

// Expose le token FCM de l'appareil au JS (pour l'enregistrer auprès du
// Worker, PUT /device/fcm), relaie au JS les push {type:"sync"} reçus app
// ouverte (événement "sync", SyncContext relance une synchronisation), et gère le cas où MagoFcmService reçoit un nouveau
// token pendant que l'app est fermée (pas de session JS à qui le donner
// sur le moment) : il est mis de côté dans des SharedPreferences, et le
// JS le récupère/l'efface au prochain démarrage via getPendingToken /
// clearPendingToken.
@CapacitorPlugin(name = "PushToken")
class PushTokenPlugin : Plugin() {

    override fun load() {
        instance = WeakReference(this)
    }

    fun emitSync() {
        notifyListeners("sync", JSObject())
    }

    private fun prefs(): SharedPreferences =
        context.getSharedPreferences("mago_push", Context.MODE_PRIVATE)

    @PluginMethod
    fun getFcmToken(call: PluginCall) {
        FirebaseMessaging.getInstance().token
            .addOnSuccessListener { token ->
                val ret = JSObject()
                ret.put("token", token)
                call.resolve(ret)
            }
            .addOnFailureListener { e ->
                call.reject("Impossible de récupérer le token FCM : ${e.message}")
            }
    }

    @PluginMethod
    fun getPendingToken(call: PluginCall) {
        val ret = JSObject()
        ret.put("token", prefs().getString("pending_token", null))
        call.resolve(ret)
    }

    @PluginMethod
    fun clearPendingToken(call: PluginCall) {
        prefs().edit().remove("pending_token").apply()
        call.resolve()
    }

    companion object {
        @Volatile
        private var instance: WeakReference<PushTokenPlugin>? = null

        // Appelé par MagoFcmService (thread FCM). App fermée : pas de plugin
        // chargé, rien à faire (la sync tournera au prochain lancement).
        fun notifySync() {
            try {
                instance?.get()?.emitSync()
            } catch (e: Throwable) {
                // Best-effort : retour au premier plan / poll resynchronisent.
            }
        }
    }
}
