package com.karelisio.mago.push

import java.security.MessageDigest

/** Décisions du push FCM, logique pure (testée sans Android). */
object PushPolicy {
    const val TYPE_SYNC = "sync"

    /** Push data du Worker `{type:"sync", snapshot?}` : seul `type` compte (Room suffit, `snapshot` ignoré). */
    fun isSyncRequest(data: Map<String, String>): Boolean = data["type"] == TYPE_SYNC

    /**
     * Envoyer le jeton FCM au Worker ? Oui s'il existe et n'a pas déjà été
     * envoyé pour CET appareil appairé ([deviceKey] du jeton de session : un
     * nouvel appairage, même membre, est un autre appareil côté Worker).
     */
    fun shouldSendToken(token: String?, lastSentToken: String?, lastSentFor: String?, deviceKey: String): Boolean =
        !token.isNullOrBlank() && (token != lastSentToken || lastSentFor != deviceKey)

    /** Empreinte courte du jeton de session (on ne recopie pas le jeton lui-même). */
    fun deviceKey(sessionToken: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(sessionToken.toByteArray(Charsets.UTF_8))
            .take(DEVICE_KEY_BYTES)
            .joinToString("") { "%02x".format(it) }

    private const val DEVICE_KEY_BYTES = 16
}
