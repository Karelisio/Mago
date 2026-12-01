package com.karelisio.mago.update

import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Télécharge l'APK d'une release dans le cache privé ([dir]/app-release.apk,
 * l'ancien est supprimé). Annulable : l'appel HTTP est coupé à l'annulation
 * de la coroutine (une lecture bloquée n'attend pas son délai de 30 s).
 */
class ApkDownloader(
    private val http: OkHttpClient,
    private val dir: File
) {
    /** [onProgress] reçoit 0..1 (seulement si la taille est connue). */
    suspend fun download(url: String, expectedSize: Long, onProgress: (Float) -> Unit): File = coroutineScope {
        val call = http.newCall(Request.Builder().url(url).build())
        val canceller = launch {
            try {
                awaitCancellation()
            } finally {
                call.cancel()
            }
        }
        try {
            withContext(Dispatchers.IO) {
                dir.mkdirs()
                val target = File(dir, UpdateChecker.APK_NAME)
                val partial = File(dir, "${UpdateChecker.APK_NAME}.part")
                target.delete()
                partial.delete()
                try {
                    call.execute().use { response ->
                        if (!response.isSuccessful) throw UpdateException("Téléchargement refusé (HTTP ${response.code})")
                        val body = response.body
                        val total = body.contentLength().takeIf { it > 0 } ?: expectedSize
                        body.byteStream().use { input ->
                            partial.outputStream().use { output ->
                                val buffer = ByteArray(BUFFER_SIZE)
                                var done = 0L
                                while (true) {
                                    ensureActive()
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    output.write(buffer, 0, read)
                                    done += read
                                    if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                                }
                            }
                        }
                    }
                } catch (e: IOException) {
                    partial.delete()
                    ensureActive() // Annulation : CancellationException plutôt qu'une erreur.
                    throw UpdateException("Téléchargement interrompu (${e.message ?: "réseau"})", e)
                }
                if (!partial.renameTo(target)) {
                    partial.delete()
                    throw UpdateException("Impossible d'enregistrer l'APK")
                }
                onProgress(1f)
                target
            }
        } finally {
            canceller.cancel()
        }
    }

    private companion object {
        const val BUFFER_SIZE = 64 * 1024
    }
}
