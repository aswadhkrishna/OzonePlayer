/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.remoteconfig

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.BuildConfig
import moe.rukamori.archivetune.constants.RemoteConfigEnabledKey
import moe.rukamori.archivetune.qa.QaEventLog
import moe.rukamori.archivetune.qa.QaOverrides
import moe.rukamori.archivetune.utils.dataStore
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

@Serializable
data class RemoteConfig(
    val schemaVersion: Int = 1,
    val updatedAt: String = "",
    val killSwitches: RemoteKillSwitches = RemoteKillSwitches(),
    val announcement: RemoteAnnouncement = RemoteAnnouncement(),
    val updatePrompt: RemoteUpdatePrompt = RemoteUpdatePrompt(),
    val limits: RemoteLimits = RemoteLimits(),
) {
    companion object {
        val DEFAULT = RemoteConfig(
            schemaVersion = 1,
            updatedAt = "bundled-default",
            killSwitches = RemoteKillSwitches(),
            announcement = RemoteAnnouncement(enabled = false),
            updatePrompt = RemoteUpdatePrompt(enabled = false),
            limits = RemoteLimits(),
        )
    }
}

@Serializable
data class RemoteKillSwitches(
    val remoteConfigFetchEnabled: Boolean = true,
    val musicTogetherEnabled: Boolean = true,
    val lyricsEnhancementsEnabled: Boolean = true,
    val canvasArtworkEnabled: Boolean = true,
    val internetRadioEnabled: Boolean = true,
    val inAppUpdatePromptEnabled: Boolean = true,
    val chatsTabEnabled: Boolean = true,
    val musicNotesEnabled: Boolean = true,
)

@Serializable
data class RemoteAnnouncement(
    val enabled: Boolean = false,
    val id: String = "",
    val title: String = "",
    val message: String = "",
    val actionLabel: String = "",
    val actionUrl: String = "",
    val dismissible: Boolean = true,
)

@Serializable
data class RemoteUpdatePrompt(
    val enabled: Boolean = false,
    val minVersionCode: Int = 0,
    val latestVersionName: String = "",
    val message: String = "",
    val storeOrDownloadUrl: String = "",
    val forceUpdate: Boolean = false,
)

@Serializable
data class RemoteLimits(
    val fetchIntervalMinutes: Int = 360,
    val maxCanvasCacheMb: Int = 256,
    val maxLyricsPrefetchCount: Int = 5,
    val maxSearchHistoryItems: Int = 100,
)

enum class RemoteConfigSource {
    DEFAULT,
    CACHE,
    NETWORK,
    QA_OVERRIDE,
}

data class RemoteConfigState(
    val config: RemoteConfig = RemoteConfig.DEFAULT,
    val source: RemoteConfigSource = RemoteConfigSource.DEFAULT,
    val lastFetchedAtMs: Long = 0L,
    val lastStatus: String = "default",
)

/**
 * Privacy-friendly static remote-config.json client.
 * Performs a read-only GET request with a 5s timeout, no telemetry/device headers,
 * respects the user's [RemoteConfigEnabledKey] opt-out setting, and fails silently
 * to the local cache or bundled [RemoteConfig.DEFAULT].
 */
object RemoteConfigManager {
    const val REMOTE_CONFIG_URL = "https://aswadhkrishna.github.io/OzonePlayer/remote-config.json"
    const val TIMEOUT_MS = 5_000
    private const val MAX_PAYLOAD_BYTES = 128 * 1024
    private const val CACHE_FILE_NAME = "remote_config_cache.json"

    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    private val _state = MutableStateFlow(RemoteConfigState())
    val state: StateFlow<RemoteConfigState> = _state.asStateFlow()

    /**
     * Returns the QA override when running under `r8Qa` with an override set,
     * otherwise the active cached/fetched/default config.
     */
    val effectiveConfig: RemoteConfig
        get() {
            if (BuildConfig.QA_PANEL_ENABLED) {
                val qaOverride = QaOverrides.remoteConfigOverride.value
                if (qaOverride != null) return qaOverride
            }
            return _state.value.config
        }

    val effectiveSource: RemoteConfigSource
        get() {
            if (BuildConfig.QA_PANEL_ENABLED && QaOverrides.remoteConfigOverride.value != null) {
                return RemoteConfigSource.QA_OVERRIDE
            }
            return _state.value.source
        }

    fun loadCached(context: Context): RemoteConfigState {
        val cached = runCatching {
            val file = File(context.cacheDir, CACHE_FILE_NAME)
            if (!file.isFile || file.length() <= 0L || file.length() > MAX_PAYLOAD_BYTES) {
                return@runCatching null
            }
            val raw = file.readText(Charsets.UTF_8)
            val decoded = json.decodeFromString<RemoteConfig>(raw)
            if (decoded.schemaVersion < 1) return@runCatching null
            RemoteConfigState(
                config = decoded,
                source = RemoteConfigSource.CACHE,
                lastFetchedAtMs = file.lastModified(),
                lastStatus = "cache_loaded",
            )
        }.getOrNull()

        if (cached != null) {
            _state.value = cached
            QaEventLog.debug("RemoteConfig", "Loaded cached config (v${cached.config.schemaVersion})")
        }
        return _state.value
    }

    suspend fun refreshIfEnabled(
        context: Context,
        force: Boolean = false,
    ): RemoteConfigState = withContext(Dispatchers.IO) {
        val enabled = runCatching {
            context.dataStore.data.first()[RemoteConfigEnabledKey] ?: true
        }.getOrDefault(true)

        if (!enabled && !force) {
            if (_state.value.source == RemoteConfigSource.DEFAULT) {
                loadCached(context)
            }
            val updated = _state.value.copy(lastStatus = "opted_out")
            _state.value = updated
            QaEventLog.info("RemoteConfig", "Skipped fetch (user opted out)")
            return@withContext updated
        }

        val current = _state.value
        val minIntervalMs = current.config.limits.fetchIntervalMinutes.coerceAtLeast(1) * 60_000L
        if (!force && current.source == RemoteConfigSource.NETWORK &&
            System.currentTimeMillis() - current.lastFetchedAtMs < minIntervalMs
        ) {
            return@withContext current
        }

        val result = fetchStaticJson()
        if (result != null) {
            saveCache(context, result.second)
            val next = RemoteConfigState(
                config = result.first,
                source = RemoteConfigSource.NETWORK,
                lastFetchedAtMs = System.currentTimeMillis(),
                lastStatus = "ok",
            )
            _state.value = next
            QaEventLog.info(
                "RemoteConfig",
                "Fetched v${result.first.schemaVersion} (${result.first.updatedAt.ifBlank { "no date" }})",
            )
            next
        } else {
            val fallback = if (current.source == RemoteConfigSource.DEFAULT) loadCached(context) else current
            val next = fallback.copy(lastStatus = "fetch_failed_fallback")
            _state.value = next
            QaEventLog.warn("RemoteConfig", "Fetch failed; using ${next.source.name}")
            next
        }
    }

    private fun fetchStaticJson(): Pair<RemoteConfig, String>? {
        var connection: HttpURLConnection? = null
        return try {
            val url = URL(REMOTE_CONFIG_URL)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = true
                doOutput = false
                useCaches = true
                // Privacy-friendly: only static Accept header, no device/user/telemetry headers.
                setRequestProperty("Accept", "application/json")
            }
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                QaEventLog.warn("RemoteConfig", "HTTP $code")
                return null
            }
            val raw = connection.inputStream.buffered().use { input ->
                val bytes = ByteArray(MAX_PAYLOAD_BYTES + 1)
                var total = 0
                while (total < bytes.size) {
                    val read = input.read(bytes, total, bytes.size - total)
                    if (read <= 0) break
                    total += read
                }
                if (total > MAX_PAYLOAD_BYTES) return null
                String(bytes, 0, total, Charsets.UTF_8)
            }
            val decoded = json.decodeFromString<RemoteConfig>(raw)
            if (decoded.schemaVersion < 1) return null
            decoded to raw
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    private fun saveCache(context: Context, rawJson: String) {
        runCatching {
            val target = File(context.cacheDir, CACHE_FILE_NAME)
            val tmp = File(context.cacheDir, "$CACHE_FILE_NAME.tmp")
            tmp.writeText(rawJson, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.writeText(rawJson, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    fun clearCache(context: Context) {
        runCatching {
            File(context.cacheDir, CACHE_FILE_NAME).delete()
        }
        _state.value = RemoteConfigState(
            config = RemoteConfig.DEFAULT,
            source = RemoteConfigSource.DEFAULT,
            lastFetchedAtMs = 0L,
            lastStatus = "cache_cleared",
        )
    }

    /**
     * Self-test verifying Kotlinx Serialization encode/decode roundtrip and unknown-key tolerance.
     * Safe under R8 without reflection.
     */
    fun runRoundtripSelfTest(): Result<String> = runCatching {
        val sample = RemoteConfig(
            schemaVersion = 2,
            updatedAt = "2026-12-20T00:00:00Z",
            killSwitches = RemoteKillSwitches(
                remoteConfigFetchEnabled = true,
                musicTogetherEnabled = false,
                lyricsEnhancementsEnabled = true,
                canvasArtworkEnabled = true,
                internetRadioEnabled = true,
                inAppUpdatePromptEnabled = false,
                chatsTabEnabled = true,
                musicNotesEnabled = true,
            ),
            announcement = RemoteAnnouncement(
                enabled = true,
                id = "probe-1",
                title = "Probe",
                message = "Roundtrip check",
                actionLabel = "Open",
                actionUrl = "https://aswadhkrishna.github.io/OzonePlayer/",
                dismissible = true,
            ),
            updatePrompt = RemoteUpdatePrompt(
                enabled = true,
                minVersionCode = 1_030_000,
                latestVersionName = "1.3.1",
                message = "Update available",
                storeOrDownloadUrl = "https://github.com/aswadhkrishna/OzonePlayer/releases",
                forceUpdate = false,
            ),
            limits = RemoteLimits(
                fetchIntervalMinutes = 120,
                maxCanvasCacheMb = 128,
                maxLyricsPrefetchCount = 8,
                maxSearchHistoryItems = 50,
            ),
        )
        val encoded = json.encodeToString(sample)
        val decoded = json.decodeFromString<RemoteConfig>(encoded)
        check(decoded == sample) { "Roundtrip mismatch" }

        val withUnknown = encoded.dropLast(1) + ""","futureFlag":true,"extra":{"nested":42}}"""
        val decodedUnknown = json.decodeFromString<RemoteConfig>(withUnknown)
        check(decodedUnknown.schemaVersion == 2 && decodedUnknown.announcement.id == "probe-1") {
            "Unknown-key tolerance failed"
        }
        "OK (${encoded.length} bytes, unknown keys ignored)"
    }
}
