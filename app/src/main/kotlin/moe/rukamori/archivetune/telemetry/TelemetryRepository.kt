package moe.rukamori.archivetune.telemetry

import android.content.Context
import moe.rukamori.archivetune.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class TelemetryRepository(
    private val context: Context,
    private val apiClient: TelemetryApiClient,
    private val consentManager: TelemetryConsentManager,
    private val identityManager: InstallationIdentityManager,
    private val queueDao: TelemetryQueueDao,
    // Worker scheduling seams (default to real WorkManager calls; substituted in tests).
    private val workerCanceller: (Context) -> Unit = { TelemetryWorker.cancelAll(it) },
    private val periodicScheduler: (Context) -> Unit = { TelemetryWorker.schedulePeriodic(it) },
    private val immediateScheduler: (Context) -> Unit = { TelemetryWorker.enqueueImmediate(it) },
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _uploadState = MutableStateFlow<UploadState>(UploadState.Idle)
    val uploadState = _uploadState.asStateFlow()

    private val MAX_BATCH_SIZE = 50
    private val MAX_QUEUE_SIZE = 500
    private val EVENT_TTL_MS = 7L * 24 * 60 * 60 * 1000 // 7 days
    private val MAX_RETRIES = 5
    private val RETRY_BACKOFF_BASE_MS = 5 * 60 * 1000 // 5 minutes

    suspend fun enqueueEvent(event: TelemetryEvent): Boolean {
        val enabled = consentManager.enabled.first()
        if (!enabled) return false
        if (!AllowedEvents.validate(event)) return false

        val sanitizedEvent = sanitizeEvent(event)
        if (sanitizedEvent == null) return false

        val entity = TelemetryEventEntity(
            id = sanitizedEvent.id,
            eventName = sanitizedEvent.eventName,
            eventVersion = sanitizedEvent.eventVersion,
            appVersion = sanitizedEvent.appVersion,
            appVersionCode = sanitizedEvent.appVersionCode,
            androidVersion = sanitizedEvent.androidVersion,
            metadataJson = if (sanitizedEvent.metadata.isNotEmpty())
                kotlinx.serialization.json.Json { }.encodeToString(sanitizedEvent.metadata)
            else null,
        )

        val count = queueDao.countPending()
        if (count >= MAX_QUEUE_SIZE) {
            queueDao.getOldestPending()?.let { oldest ->
                queueDao.deleteById(oldest.id)
            }
        }

        queueDao.insert(entity)
        scheduleUpload()
        return true
    }

    private fun sanitizeEvent(event: TelemetryEvent): TelemetryEvent? {
        val allowedKeys = AllowedEvents.metadataKeys[event.eventName] ?: emptySet()
        val sanitizedMetadata = event.metadata.filterKeys { it in allowedKeys }
            .filterValues { it.length in 1..64 }
        
        if (sanitizedMetadata.size != event.metadata.size) {
            return event.copy(metadata = sanitizedMetadata)
        }
        return event
    }

    fun scheduleUpload() {
        scope.launch {
            _uploadState.value = UploadState.Scheduled
            // Only enqueue work while consent is enabled; never before opt-in completes.
            if (consentManager.enabled.first()) {
                immediateScheduler(context)
            }
        }
    }

    suspend fun uploadPending(): Boolean {
        val enabled = consentManager.enabled.first()
        if (!enabled) {
            queueDao.deleteAll()
            return false
        }

        val installationId = identityManager.getOrCreate()
        val events = queueDao.getPendingEvents(MAX_BATCH_SIZE)
        if (events.isEmpty()) {
            _uploadState.value = UploadState.Idle
            return true
        }

        _uploadState.value = UploadState.Uploading

        val payloads = events.map { e ->
            val metadata = e.metadataJson?.let {
                kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString<Map<String, String>>(it)
            } ?: emptyMap()
            EventPayload(
                id = e.id,
                event_name = e.eventName,
                event_version = e.eventVersion,
                app_version = e.appVersion,
                app_version_code = e.appVersionCode,
                android_version = e.androidVersion,
                metadata = metadata,
            )
        }

        val request = EventsRequest(installation_id = installationId, events = payloads)
        val result = apiClient.submitEvents(request)

        when (result) {
            is TelemetryApiClient.Result.Success -> {
                queueDao.markSynced(events.map { it.id })
                _uploadState.value = UploadState.Success
                scope.launch {
                    queueDao.deleteOldSynced(System.currentTimeMillis() - EVENT_TTL_MS)
                    queueDao.deleteExhaustedRetries(MAX_RETRIES)
                    queueDao.deleteOldEvents(System.currentTimeMillis() - EVENT_TTL_MS)
                }
                return true
            }
            is TelemetryApiClient.Result.Failure -> {
                handleFailure(events, result.code)
                _uploadState.value = UploadState.Failed(result.message)
                return false
            }
            is TelemetryApiClient.Result.NetworkError -> {
                queueDao.markRetry(events.map { it.id }, System.currentTimeMillis())
                scheduleRetry()
                _uploadState.value = UploadState.Failed("network_error")
                return false
            }
        }
    }

    private suspend fun handleFailure(events: List<TelemetryEventEntity>, statusCode: Int) {
        when (statusCode) {
            409 -> queueDao.markSynced(events.map { it.id }) // already accepted
            400 -> queueDao.markSynced(events.map { it.id }) // permanent rejection
            401, 403 -> { /* suspend: keep pending, do not mark synced */ }
            404 -> { /* contract mismatch: retry later */ queueDao.markRetry(events.map { it.id }, System.currentTimeMillis()); scheduleRetry() }
            413 -> { /* oversized: retry one-by-one then drop */ retryIndividually(events) }
            429, in 500..599 -> { queueDao.markRetry(events.map { it.id }, System.currentTimeMillis()); scheduleRetry() }
            else -> { queueDao.markRetry(events.map { it.id }, System.currentTimeMillis()); scheduleRetry() }
        }
    }

    private suspend fun retryIndividually(events: List<TelemetryEventEntity>) {
        scope.launch {
            for (e in events) {
                val r = apiClient.submitEvents(EventsRequest(installation_id = identityManager.getOrCreate(), events = listOf(EventPayload(
                    id = e.id, event_name = e.eventName, event_version = e.eventVersion,
                    app_version = e.appVersion, app_version_code = e.appVersionCode,
                    android_version = e.androidVersion,
                    metadata = e.metadataJson?.let { kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString<Map<String,String>>(it) } ?: emptyMap()
                ))))
                when (r) {
                    is TelemetryApiClient.Result.Success -> queueDao.markSynced(listOf(e.id))
                    is TelemetryApiClient.Result.Failure -> if (r.code == 413) queueDao.markSynced(listOf(e.id)) else queueDao.markRetry(listOf(e.id), System.currentTimeMillis())
                    is TelemetryApiClient.Result.NetworkError -> queueDao.markRetry(listOf(e.id), System.currentTimeMillis())
                }
            }
        }
    }

    private fun scheduleRetry() {
        scope.launch {
            _uploadState.value = UploadState.Scheduled
        }
    }

    /**
     * Registers the installation with the backend (installation_id + app/device fields +
     * consent_version + consented=true, exactly the backend schema).
     *
     * This must only be reached via the explicit user opt-in action in [updateConsent]
     * while local consent is still OFF, so it deliberately does NOT gate on the local
     * consent flag. Local consent is persisted only after registration AND remote consent
     * confirmation succeed (see [updateConsent]); no events are enqueued or uploaded
     * before that point because [enqueueEvent] and [uploadPending] check local consent.
     */
    private suspend fun registerInstallation(
        appVersion: String,
        appVersionCode: Int,
        androidVersion: String?,
        manufacturer: String?,
        modelCategory: String?,
        screenCategory: String?,
        cpuArchitecture: String?,
    ): TelemetryApiClient.Result<Any> {
        val installationId = identityManager.getOrCreate()
        val request = InstallationRequest(
            installation_id = installationId,
            app_version = appVersion,
            app_version_code = appVersionCode,
            android_version = androidVersion,
            manufacturer = manufacturer,
            model_category = modelCategory,
            screen_category = screenCategory,
            cpu_architecture = cpuArchitecture,
            consent_version = TelemetryConsent.CONSENT_VERSION,
            consented = true,
        )
        return apiClient.registerInstallation(request)
    }

    suspend fun updateConsent(
        consented: Boolean,
        appVersion: String? = null,
        appVersionCode: Int? = null,
        androidVersion: String? = null,
        manufacturer: String? = null,
        modelCategory: String? = null,
        screenCategory: String? = null,
        cpuArchitecture: String? = null,
    ): TelemetryApiClient.Result<Any> {
        val installationId = identityManager.getOrCreate()

        if (consented) {
            // Explicit opt-in sequence: register first (local consent may still be OFF),
            // then confirm consent remotely, and only then persist local consent
            // and schedule upload work.
            val regResult = registerInstallation(
                appVersion = appVersion ?: BuildConfig.VERSION_NAME,
                appVersionCode = appVersionCode ?: BuildConfig.VERSION_CODE,
                androidVersion = androidVersion,
                manufacturer = manufacturer,
                modelCategory = modelCategory,
                screenCategory = screenCategory,
                cpuArchitecture = cpuArchitecture,
            )
            if (regResult !is TelemetryApiClient.Result.Success) {
                return regResult
            }

            val result = apiClient.updateConsent(
                ConsentRequest(
                    installation_id = installationId,
                    consented = true,
                    consent_version = TelemetryConsent.CONSENT_VERSION,
                ),
            )
            if (result is TelemetryApiClient.Result.Success) {
                consentManager.setEnabled(true)
                periodicScheduler(context)
                immediateScheduler(context)
            }
            return result
        }

        // Revocation: local protection first (immediately and fail-closed), remote second.
        // Cancelling WorkManager work cancels a running CoroutineWorker, which cancels the
        // in-flight upload coroutine; TelemetryApiClient then cancels the OkHttp Call.
        // The installation identity is preserved so a failed remote revocation can be
        // retried. Note: a server request already accepted cannot be undone client-side;
        // revocation stops future collection/upload and asks the server to revoke.
        consentManager.setEnabled(false)
        queueDao.deleteAll()
        workerCanceller(context)
        _uploadState.value = UploadState.Idle
        return apiClient.updateConsent(
            ConsentRequest(
                installation_id = installationId,
                consented = false,
                consent_version = TelemetryConsent.CONSENT_VERSION,
            ),
        )
    }

    suspend fun deleteInstallation(): TelemetryApiClient.Result<Any> {
        val installationId = identityManager.getOrCreate()
        // Fail closed locally first; identity and queue are preserved on remote
        // failure so the deletion can be retried.
        consentManager.setEnabled(false)
        workerCanceller(context)
        val result = apiClient.deleteInstallation(
            DeleteRequest(installation_id = installationId, confirm = true),
        )

        if (result is TelemetryApiClient.Result.Success) {
            queueDao.deleteAll()
            identityManager.reset()
        }

        return result
    }

    suspend fun consentCheck(): Boolean = consentManager.enabled.first()

    suspend fun pendingCount(): Int = queueDao.countPending()

    sealed interface UploadState {
        object Idle : UploadState
        object Scheduled : UploadState
        object Uploading : UploadState
        object Success : UploadState
        data class Failed(val message: String) : UploadState
    }
}
