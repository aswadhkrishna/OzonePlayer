package moe.rukamori.archivetune.telemetry

import android.util.Log
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.util.concurrent.TimeUnit

class TelemetryApiClient(
    private val client: OkHttpClient,
    private val baseUrl: String = "https://ozone-analytics.adolf-streamx.workers.dev",
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val mediaType = "application/json".toMediaType()

    sealed class Result<out T> {
        data class Success<T>(val value: T) : Result<T>()
        data class Failure(val code: Int, val message: String) : Result<Nothing>()
        data class NetworkError(val throwable: Throwable) : Result<Nothing>()
    }

    suspend fun registerInstallation(request: InstallationRequest): Result<Any> = safeCall {
        val body = json.encodeToString(request).toRequestBody(mediaType)
        val req = Request.Builder()
            .url("$baseUrl/api/telemetry/installation")
            .post(body)
            .build()
        client.newCall(req).execute()
    }

    suspend fun submitEvents(request: EventsRequest): Result<Any> = safeCall {
        val body = json.encodeToString(request).toRequestBody(mediaType)
        val req = Request.Builder()
            .url("$baseUrl/api/telemetry/events")
            .post(body)
            .build()
        client.newCall(req).execute()
    }

    suspend fun submitCrashes(request: CrashesRequest): Result<Any> = safeCall {
        val body = json.encodeToString(request).toRequestBody(mediaType)
        val req = Request.Builder()
            .url("$baseUrl/api/telemetry/crashes")
            .post(body)
            .build()
        client.newCall(req).execute()
    }

    suspend fun updateConsent(request: ConsentRequest): Result<Any> = safeCall {
        val body = json.encodeToString(request).toRequestBody(mediaType)
        val req = Request.Builder()
            .url("$baseUrl/api/telemetry/consent")
            .post(body)
            .build()
        client.newCall(req).execute()
    }

    suspend fun deleteInstallation(request: DeleteRequest): Result<Any> = safeCall {
        val body = json.encodeToString(request).toRequestBody(mediaType)
        val req = Request.Builder()
            .url("$baseUrl/api/telemetry/installation")
            .delete(body)
            .build()
        client.newCall(req).execute()
    }

    private suspend fun safeCall(block: suspend () -> Response): Result<Any> = try {
        val response = block()
        val bodyString = response.body?.string() ?: ""
        if (response.isSuccessful) {
            Result.Success(Unit)
        } else {
            val sanitizedMessage = sanitizeErrorMessage(bodyString, response.code)
            Result.Failure(response.code, sanitizedMessage)
        }
    } catch (e: Exception) {
        Result.NetworkError(e)
    }

    private fun sanitizeErrorMessage(message: String, statusCode: Int): String {
        return when (statusCode) {
            400 -> "bad_request"
            401 -> "unauthorized"
            403 -> "forbidden"
            404 -> "not_found"
            409 -> "conflict"
            413 -> "payload_too_large"
            429 -> "rate_limited"
            in 500..599 -> "server_error"
            else -> "http_error_$statusCode"
        }
    }

    companion object {
        fun createDefault(): TelemetryApiClient {
            val client = OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .callTimeout(30, TimeUnit.SECONDS)
                .build()
            return TelemetryApiClient(client)
        }
    }
}
