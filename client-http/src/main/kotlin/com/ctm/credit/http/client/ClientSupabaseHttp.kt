package com.ctm.credit.http.client

import com.ctm.credit.network.ApiErrorClassifier
import com.ctm.credit.network.ApiErrorKind
import com.ctm.credit.network.ApiException
import com.ctm.credit.security.DeviceFingerprint
import com.ctm.credit.security.TokenStore
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Client HTTP OkHttp pour Supabase (application Client CTM).
 *
 * - OTP : `POST /functions/v1/client-auth`
 * - Actions : `POST /functions/v1/api`
 * - PostgREST : `GET /rest/v1/...`
 * - Rafraîchissement automatique sur 401 via `POST /auth/v1/token?grant_type=refresh_token`.
 */
class ClientSupabaseHttp(
    private val config: ClientHttpConfig,
    private val tokens: TokenStore,
    private val device: DeviceFingerprint,
    private val client: OkHttpClient = defaultClient(),
) {
    private val json = "application/json".toMediaType()
    private val refreshLock = Any()

    fun sendOtp(phone: String): JsonObject? {
        val body = JsonObject().apply {
            addProperty("action", "send_otp")
            addProperty("phone", phone)
        }
        val request = Request.Builder()
            .url(config.clientAuthUrl)
            .header("apikey", config.anonKey)
            .header("x-device-fingerprint", device.get())
            .post(body.toString().toRequestBody(json))
            .build()
        return execute(request).asJsonObjectOrNull()
    }

    fun verifyOtp(phone: String, code: String): JsonObject {
        val body = JsonObject().apply {
            addProperty("action", "verify_otp")
            addProperty("phone", phone)
            addProperty("code", code)
        }
        val request = Request.Builder()
            .url(config.clientAuthUrl)
            .header("apikey", config.anonKey)
            .header("x-device-fingerprint", device.get())
            .post(body.toString().toRequestBody(json))
            .build()
        return execute(request).asJsonObjectOrFail()
    }

    fun checkHardwareLock(widevineIdHash: String?, imei: String?): JsonObject? {
        val body = JsonObject().apply {
            if (!widevineIdHash.isNullOrBlank()) addProperty("widevine_id_hash", widevineIdHash)
            if (!imei.isNullOrBlank()) addProperty("imei", imei)
        }
        val request = Request.Builder()
            .url(config.deviceCheckUrl)
            .header("apikey", config.anonKey)
            .header("x-device-fingerprint", device.get())
            .post(body.toString().toRequestBody(json))
            .build()
        return execute(request).asJsonObjectOrNull()
    }

    fun callApi(action: String, params: JsonObject = JsonObject()): JsonElement? {
        val payload = JsonObject().apply {
            addProperty("action", action)
            add("params", params)
        }
        val response = authorized { token ->
            Request.Builder()
                .url(config.apiUrl)
                .header("apikey", config.anonKey)
                .header("Authorization", "Bearer $token")
                .header("x-device-fingerprint", device.get())
                .post(payload.toString().toRequestBody(json))
                .build()
        }
        val obj = response.asJsonObjectOrNull() ?: return null
        val data = obj.get("data")
        return if (data == null || data.isJsonNull) null else data
    }

    fun rest(pathAndQuery: String): JsonArray {
        val element = authorized { token ->
            Request.Builder()
                .url("${config.restUrl}/$pathAndQuery")
                .header("apikey", config.anonKey)
                .header("Authorization", "Bearer $token")
                .get()
                .build()
        }
        return if (element != null && element.isJsonArray) element.asJsonArray else JsonArray()
    }

    private fun authorized(build: (token: String) -> Request): JsonElement? {
        val first = tokens.accessToken()
            ?: throw ApiException(ApiErrorKind.UNAUTHORIZED, "Session expirée. Reconnectez-vous.")
        try {
            return execute(build(first))
        } catch (e: ApiException) {
            if (e.kind != ApiErrorKind.UNAUTHORIZED) throw e
        }
        val fresh = refreshAccessToken(first)
        return execute(build(fresh))
    }

    private fun refreshAccessToken(staleToken: String): String = synchronized(refreshLock) {
        val current = tokens.accessToken()
        if (current != null && current != staleToken) return current
        val refresh = tokens.refreshToken()
            ?: throw ApiException(ApiErrorKind.UNAUTHORIZED, "Session expirée. Reconnectez-vous.")
        val body = JsonObject().apply { addProperty("refresh_token", refresh) }
        val request = Request.Builder()
            .url("${config.authUrl}/token?grant_type=refresh_token")
            .header("apikey", config.anonKey)
            .post(body.toString().toRequestBody(json))
            .build()
        val obj = try {
            execute(request).asJsonObjectOrFail()
        } catch (e: ApiException) {
            if (e.kind == ApiErrorKind.NETWORK || e.kind == ApiErrorKind.SERVER) throw e
            throw ApiException(ApiErrorKind.UNAUTHORIZED, "Session expirée. Reconnectez-vous.", e)
        }
        val access = obj.get("access_token")?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asString
        val newRefresh = obj.get("refresh_token")?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asString
        if (access.isNullOrBlank() || newRefresh.isNullOrBlank()) {
            throw ApiException(ApiErrorKind.UNAUTHORIZED, "Session expirée. Reconnectez-vous.")
        }
        tokens.save(access, newRefresh)
        access
    }

    private fun execute(request: Request): JsonElement? {
        val response: Response = try {
            client.newCall(request).execute()
        } catch (e: IOException) {
            throw ApiException(ApiErrorKind.NETWORK, "Pas de connexion au serveur.", e)
        }
        val raw = response.use { r ->
            val text = try {
                r.body?.string().orEmpty()
            } catch (e: IOException) {
                throw ApiException(ApiErrorKind.NETWORK, "Réponse du serveur interrompue.", e)
            }
            val parsed = if (text.isBlank()) {
                null
            } else {
                try {
                    JsonParser.parseString(text)
                } catch (_: Exception) {
                    null
                }
            }
            RawResponse(r.code, r.isSuccessful, parsed)
        }
        if (raw.ok) return raw.parsed
        val obj = raw.parsed.asJsonObjectOrNull()
        val code = obj?.str("code") ?: obj?.str("error_code")
        val message = obj?.str("error")
            ?: obj?.str("message")
            ?: obj?.str("msg")
            ?: obj?.str("error_description")
            ?: "Erreur ${raw.status}"
        throw ApiException(ApiErrorClassifier.classify(raw.status, code), message)
    }

    private class RawResponse(val status: Int, val ok: Boolean, val parsed: JsonElement?)

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}

private fun JsonElement?.asJsonObjectOrNull(): JsonObject? =
    if (this != null && isJsonObject) asJsonObject else null

private fun JsonElement?.asJsonObjectOrFail(): JsonObject =
    asJsonObjectOrNull() ?: throw ApiException(ApiErrorKind.SERVER, "Réponse inattendue du serveur.")

private fun JsonObject.str(key: String): String? {
    val e = get(key) ?: return null
    return if (e.isJsonNull || !e.isJsonPrimitive) null else e.asString
}
