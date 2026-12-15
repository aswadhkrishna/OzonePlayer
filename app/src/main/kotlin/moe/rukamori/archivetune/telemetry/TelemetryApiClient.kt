package moe.rukamori.archivetune.telemetry

import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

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
        executeRequest(req)
    }

    suspend fun submitEvents(request: EventsRequest): Result<Any> = safeCall {
        val body = json.encodeToString(request).toRequestBody(mediaType)
        val req = Request.Builder()
            .url("$baseUrl/api/telemetry/events")
            .post(body)
            .build()
        executeRequest(req)
    }

    // Note: the OzoneAnalytics API has no /api/telemetry/crashes endpoint;
    // crash reporting must not be routed through this client.

    suspend fun updateConsent(request: ConsentRequest): Result<Any> = safeCall {
        val body = json.encodeToString(request).toRequestBody(mediaType)
        val req = Request.Builder()
            .url("$baseUrl/api/telemetry/consent")
            .post(body)
            .build()
        executeRequest(req)
    }

    suspend fun deleteInstallation(request: DeleteRequest): Result<Any> = safeCall {
        val body = json.encodeToString(request).toRequestBody(mediaType)
        val req = Request.Builder()
            .url("$baseUrl/api/telemetry/installation")
            .delete(body)
            .build()
        executeRequest(req)
    }

    private suspend fun executeRequest(request: Request): Response = withContext(Dispatchers.IO) {
        val callRef = AtomicReference<Call>()
        val deferred = CompletableDeferred<Response>()

        val callback = object : Callback {
            override fun onFailure(call: Call, e: java.io.IOException) {
                deferred.completeExceptionally(e)
            }

            override fun onResponse(call: Call, response: Response) {
                deferred.complete(response)
            }
        }

        val call = client.newCall(request)
        callRef.set(call)
        call.enqueue(callback)

        try {
            deferred.await()
        } catch (e: Exception) {
            // Cancel the in-flight HTTP call if the coroutine was cancelled
            callRef.get()?.cancel()
            throw e
        }
    }

    private suspend fun safeCall(block: suspend () -> Response): Result<Any> {
        return try {
            val response = block()
            val bodyString = response.body?.string() ?: ""
            if (response.isSuccessful) {
                Result.Success(Unit)
            } else {
                val sanitizedMessage = sanitizeErrorMessage(bodyString, response.code)
                Result.Failure(response.code, sanitizedMessage)
            }
        } catch (e: CancellationException) {
            // Don't swallow cancellation - rethrow so WorkManager can handle it properly
            throw e
        } catch (e: Exception) {
            Result.NetworkError(e)
        }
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
