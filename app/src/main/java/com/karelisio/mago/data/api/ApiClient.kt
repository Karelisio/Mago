package com.karelisio.mago.data.api

import com.karelisio.mago.data.model.MagoJson
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** Route de sync, isolée pour tester le moteur sans réseau. */
fun interface SyncApi {
    suspend fun sync(request: SyncRequest): SyncResponse
}

/**
 * Client HTTP du Worker Mago (`worker/src/index.ts`). Le jeton de l'appareil
 * part en `Authorization: Bearer`. Un 401 sur une requête authentifiée dont
 * le jeton est encore le jeton courant (appareil retiré du foyer) déclenche
 * [onUnauthorized].
 */
class ApiClient(
    baseUrl: String,
    private val tokenProvider: () -> String?,
    private val onUnauthorized: () -> Unit,
    httpClient: OkHttpClient? = null
) : SyncApi {
    private val baseUrl = baseUrl.trimEnd('/')

    private val http: OkHttpClient = httpClient ?: OkHttpClient.Builder()
        .callTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    suspend fun pairCreate(): PairResponse =
        request("POST", "/pair/create", JsonObject(emptyMap()), PairResponse.serializer(), authenticated = false)

    suspend fun pairJoin(code: String): PairResponse =
        request(
            "POST", "/pair/join",
            buildJsonObject { put("code", code) },
            PairResponse.serializer(),
            authenticated = false
        )

    suspend fun pairCode(forMe: Boolean): PairCode =
        request("POST", "/pair/code", buildJsonObject { put("for_me", forMe) }, PairCode.serializer())

    suspend fun me(): MeResponse = request("GET", "/me", null, MeResponse.serializer())

    override suspend fun sync(request: SyncRequest): SyncResponse =
        request("POST", "/sync", MagoJson.encodeToJsonElement(request), SyncResponse.serializer())

    suspend fun putFcmToken(fcmToken: String) {
        request("PUT", "/device/fcm", buildJsonObject { put("fcm_token", fcmToken) }, JsonObject.serializer())
    }

    suspend fun deleteDevice() {
        request("DELETE", "/device", null, JsonObject.serializer())
    }

    private suspend fun <T> request(
        method: String,
        path: String,
        body: JsonElement?,
        deserializer: DeserializationStrategy<T>,
        authenticated: Boolean = true
    ): T {
        val token = if (authenticated) tokenProvider() else null
        if (authenticated && token == null) throw ApiException(401, "Appareil non appairé")

        val builder = Request.Builder().url(baseUrl + path)
        val requestBody = body?.let { MagoJson.encodeToString(JsonElement.serializer(), it).toRequestBody(JSON) }
        builder.method(method, requestBody)
        if (token != null) builder.header("Authorization", "Bearer $token")

        val (status, text) = try {
            http.newCall(builder.build()).await()
        } catch (e: IOException) {
            throw ApiException(0, e.message ?: "Serveur injoignable", e)
        }

        if (status !in 200..299) {
            if (status == 401 && token != null && token == tokenProvider()) onUnauthorized()
            val message = runCatching { MagoJson.decodeFromString(ErrorBody.serializer(), text).error }
                .getOrNull()
            throw ApiException(status, message ?: "HTTP $status")
        }
        return try {
            MagoJson.decodeFromString(deserializer, text)
        } catch (e: SerializationException) {
            throw ApiException(status, "Réponse invalide du serveur", e)
        } catch (e: IllegalArgumentException) {
            throw ApiException(status, "Réponse invalide du serveur", e)
        }
    }

    /** Exécute l'appel (corps lu sur le thread d'OkHttp) : code HTTP + corps texte. */
    private suspend fun Call.await(): Pair<Int, String> = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                val result = try {
                    response.use { it.code to it.body.string() }
                } catch (e: IOException) {
                    cont.resumeWithException(e)
                    return
                }
                cont.resume(result)
            }
        })
    }

    private companion object {
        const val TIMEOUT_SECONDS = 20L
        val JSON = "application/json; charset=utf-8".toMediaType()
    }
}
