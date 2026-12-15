/*
 * Ozone Player (2026)
 * Repository & DataStore persistence for Stage A External Media Sources (Subsonic / OpenSubsonic / Navidrome).
 * Credentials (serverUrl, username, password, token, salt) are stored strictly in SecureRoutedPreferencesDataStore.
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.external.subsonic

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.datastore.preferences.core.edit
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata as Media3Metadata
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.constants.SubsonicEnabledKey
import moe.rukamori.archivetune.constants.SubsonicFormatModeKey
import moe.rukamori.archivetune.constants.SubsonicLibraryFilterKey
import moe.rukamori.archivetune.constants.SubsonicPasswordKey
import moe.rukamori.archivetune.constants.SubsonicSaltKey
import moe.rukamori.archivetune.constants.SubsonicServerLabelKey
import moe.rukamori.archivetune.constants.SubsonicServerUrlKey
import moe.rukamori.archivetune.constants.SubsonicShowInSearchKey
import moe.rukamori.archivetune.constants.SubsonicTokenKey
import moe.rukamori.archivetune.constants.SubsonicUsernameKey
import moe.rukamori.archivetune.external.ExternalAlbum
import moe.rukamori.archivetune.external.ExternalArtist
import moe.rukamori.archivetune.external.ExternalMediaSource
import moe.rukamori.archivetune.external.ExternalPingResult
import moe.rukamori.archivetune.external.ExternalPlaylist
import moe.rukamori.archivetune.external.ExternalResolvedStream
import moe.rukamori.archivetune.external.ExternalSearchResults
import moe.rukamori.archivetune.external.ExternalSourceKind
import moe.rukamori.archivetune.external.ExternalSourceRedactor
import moe.rukamori.archivetune.external.ExternalStreamFormat
import moe.rukamori.archivetune.external.ExternalTrack
import moe.rukamori.archivetune.external.buildSubsonicMediaId
import moe.rukamori.archivetune.external.extractSubsonicTrackId
import moe.rukamori.archivetune.utils.dataStore
import timber.log.Timber
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class SubsonicConnectionState(
    val isConfigured: Boolean = false,
    val isEnabled: Boolean = false,
    val serverLabel: String = "",
    val serverUrl: String = "",
    val username: String = "",
    val format: ExternalStreamFormat = ExternalStreamFormat.RAW,
    val showInSearch: Boolean = true,
    val libraryFilter: String = "ALBUMS",
    val isLanHttp: Boolean = false,
    val isInsecurePublicHttp: Boolean = false,
    val lastLatencyMs: Long? = null,
    val serverType: String? = null,
    val serverVersion: String? = null,
) {
    val isActive: Boolean
        get() = isConfigured && isEnabled

    val effectiveLabel: String
        get() = serverLabel.trim().ifBlank {
            runCatching { java.net.URI(serverUrl).host }.getOrNull().orEmpty().ifBlank { "Subsonic Server" }
        }
}

class SubsonicRepository(
    context: Context,
    private val client: SubsonicClient = SubsonicClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ExternalMediaSource {
    override val kind: ExternalSourceKind = ExternalSourceKind.SUBSONIC

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val trackCache = ConcurrentHashMap<String, ExternalTrack>()

    private val _connectionState = MutableStateFlow(SubsonicConnectionState())
    val connectionState: StateFlow<SubsonicConnectionState> = _connectionState.asStateFlow()

    @Volatile
    private var cachedCredentials: SubsonicCredentials? = null

    init {
        scope.launch {
            appContext.dataStore.data.collect { prefs ->
                val url = prefs[SubsonicServerUrlKey].orEmpty().trim()
                val username = prefs[SubsonicUsernameKey].orEmpty().trim()
                val password = prefs[SubsonicPasswordKey].orEmpty()
                val salt = prefs[SubsonicSaltKey]?.takeIf { it.isNotBlank() }
                val token = prefs[SubsonicTokenKey]?.takeIf { it.isNotBlank() }
                val enabled = prefs[SubsonicEnabledKey] ?: false
                val label = prefs[SubsonicServerLabelKey].orEmpty()
                val format = ExternalStreamFormat.fromPrefValue(prefs[SubsonicFormatModeKey])
                val showInSearch = prefs[SubsonicShowInSearchKey] ?: true
                val libraryFilter = prefs[SubsonicLibraryFilterKey] ?: "ALBUMS"

                val hasAuth = password.isNotEmpty() || (!salt.isNullOrBlank() && !token.isNullOrBlank())
                val configured = url.isNotBlank() && username.isNotBlank() && hasAuth

                cachedCredentials = if (configured) {
                    SubsonicCredentials(
                        serverUrl = url,
                        username = username,
                        password = password,
                        salt = salt,
                        token = token,
                    )
                } else {
                    null
                }

                val prev = _connectionState.value
                _connectionState.value = prev.copy(
                    isConfigured = configured,
                    isEnabled = enabled,
                    serverLabel = label,
                    serverUrl = url,
                    username = username,
                    format = format,
                    showInSearch = showInSearch,
                    libraryFilter = libraryFilter,
                    isLanHttp = SubsonicClient.isLanHttpUrl(url),
                    isInsecurePublicHttp = SubsonicClient.isInsecurePublicHttpUrl(url),
                )
            }
        }
    }

    suspend fun testConnection(
        serverUrl: String,
        username: String,
        password: String,
    ): ExternalPingResult = withContext(ioDispatcher) {
        val cleanUrl = SubsonicClient.normalizeServerUrl(serverUrl)
        val cleanUser = username.trim()
        if (cleanUrl.isBlank() || cleanUser.isBlank() || password.isEmpty()) {
            return@withContext ExternalPingResult(
                ok = false,
                latencyMs = 0L,
                errorMessage = "Server URL, username, and password are required.",
            )
        }
        val salt = SubsonicClient.generateSalt()
        val token = SubsonicClient.computeSaltedToken(password, salt)
        val creds = SubsonicCredentials(
            serverUrl = cleanUrl,
            username = cleanUser,
            password = password,
            salt = salt,
            token = token,
        )
        val res = client.ping(creds)
        if (res.ok) {
            _connectionState.value = _connectionState.value.copy(
                lastLatencyMs = res.latencyMs,
                serverType = res.serverType,
                serverVersion = res.serverVersion,
            )
        }
        res
    }

    override suspend fun testConnection(): ExternalPingResult = withContext(ioDispatcher) {
        val creds = currentCredentials() ?: return@withContext ExternalPingResult(
            ok = false,
            latencyMs = 0L,
            errorMessage = "No Subsonic server configured.",
        )
        val res = client.ping(creds)
        if (res.ok) {
            _connectionState.value = _connectionState.value.copy(
                lastLatencyMs = res.latencyMs,
                serverType = res.serverType,
                serverVersion = res.serverVersion,
            )
        }
        res
    }

    suspend fun saveServerConfig(
        displayName: String,
        serverUrl: String,
        username: String,
        password: String,
        enableImmediately: Boolean = true,
    ) {
        val normalizedUrl = SubsonicClient.normalizeServerUrl(serverUrl)
        val cleanUser = username.trim()
        val salt = SubsonicClient.generateSalt()
        val token = SubsonicClient.computeSaltedToken(password, salt)
        val label = displayName.trim().ifBlank {
            runCatching { java.net.URI(normalizedUrl).host }.getOrNull().orEmpty().ifBlank { "Subsonic Server" }
        }

        // Credentials stored strictly in SecureRoutedPreferencesDataStore (SensitivePreferences.KEYS).
        appContext.dataStore.edit { prefs ->
            prefs[SubsonicServerUrlKey] = normalizedUrl
            prefs[SubsonicUsernameKey] = cleanUser
            prefs[SubsonicPasswordKey] = password
            prefs[SubsonicSaltKey] = salt
            prefs[SubsonicTokenKey] = token
            prefs[SubsonicServerLabelKey] = label
            prefs[SubsonicEnabledKey] = enableImmediately
        }
        cachedCredentials = SubsonicCredentials(
            serverUrl = normalizedUrl,
            username = cleanUser,
            password = password,
            salt = salt,
            token = token,
        )
    }

    suspend fun disconnectServer() {
        cachedCredentials = null
        trackCache.clear()
        appContext.dataStore.edit { prefs ->
            prefs.remove(SubsonicServerUrlKey)
            prefs.remove(SubsonicUsernameKey)
            prefs.remove(SubsonicPasswordKey)
            prefs.remove(SubsonicSaltKey)
            prefs.remove(SubsonicTokenKey)
            prefs.remove(SubsonicServerLabelKey)
            prefs[SubsonicEnabledKey] = false
        }
        _connectionState.value = _connectionState.value.copy(
            isConfigured = false,
            isEnabled = false,
            serverLabel = "",
            serverUrl = "",
            username = "",
            lastLatencyMs = null,
            serverType = null,
            serverVersion = null,
        )
    }

    suspend fun setEnabled(enabled: Boolean) {
        appContext.dataStore.edit { prefs ->
            prefs[SubsonicEnabledKey] = enabled
        }
    }

    suspend fun setStreamFormat(format: ExternalStreamFormat) {
        appContext.dataStore.edit { prefs ->
            prefs[SubsonicFormatModeKey] = format.prefValue
        }
    }

    suspend fun setShowInSearch(show: Boolean) {
        appContext.dataStore.edit { prefs ->
            prefs[SubsonicShowInSearchKey] = show
        }
    }

    suspend fun setLibraryFilter(filter: String) {
        appContext.dataStore.edit { prefs ->
            prefs[SubsonicLibraryFilterKey] = filter
        }
    }

    override suspend fun getAlbums(
        type: String,
        size: Int,
        offset: Int,
    ): Result<List<ExternalAlbum>> = withContext(ioDispatcher) {
        val creds = requireActiveCredentials()
            ?: return@withContext Result.failure(IllegalStateException("Subsonic server not active"))
        client.getAlbumList2(creds, type = type, size = size, offset = offset)
    }

    override suspend fun getAlbumTracks(albumId: String): Result<Pair<ExternalAlbum?, List<ExternalTrack>>> =
        withContext(ioDispatcher) {
            val creds = requireActiveCredentials()
                ?: return@withContext Result.failure(IllegalStateException("Subsonic server not active"))
            client.getAlbum(creds, albumId).onSuccess { (_, tracks) ->
                tracks.forEach { trackCache[it.id] = it }
            }
        }

    override suspend fun getArtists(): Result<List<ExternalArtist>> =
        withContext(ioDispatcher) {
            val creds = requireActiveCredentials()
                ?: return@withContext Result.failure(IllegalStateException("Subsonic server not active"))
            client.getArtists(creds)
        }

    override suspend fun getArtistAlbums(artistId: String): Result<Pair<ExternalArtist?, List<ExternalAlbum>>> =
        withContext(ioDispatcher) {
            val creds = requireActiveCredentials()
                ?: return@withContext Result.failure(IllegalStateException("Subsonic server not active"))
            client.getArtist(creds, artistId)
        }

    override suspend fun getPlaylists(): Result<List<ExternalPlaylist>> =
        withContext(ioDispatcher) {
            val creds = requireActiveCredentials()
                ?: return@withContext Result.failure(IllegalStateException("Subsonic server not active"))
            client.getPlaylists(creds)
        }

    override suspend fun getPlaylistTracks(playlistId: String): Result<Pair<ExternalPlaylist?, List<ExternalTrack>>> =
        withContext(ioDispatcher) {
            val creds = requireActiveCredentials()
                ?: return@withContext Result.failure(IllegalStateException("Subsonic server not active"))
            client.getPlaylist(creds, playlistId).onSuccess { (_, tracks) ->
                tracks.forEach { trackCache[it.id] = it }
            }
        }

    override suspend fun search(
        query: String,
        count: Int,
    ): Result<ExternalSearchResults> =
        withContext(ioDispatcher) {
            val creds = requireActiveCredentials()
                ?: return@withContext Result.failure(IllegalStateException("Subsonic server not active"))
            client.search3(creds, query = query, songCount = count, albumCount = count, artistCount = count)
                .onSuccess { results ->
                    results.tracks.forEach { trackCache[it.id] = it }
                }
        }

    override suspend fun resolveStream(
        trackId: String,
        format: ExternalStreamFormat,
    ): Result<ExternalResolvedStream> = withContext(ioDispatcher) {
        val creds = requireActiveCredentials()
            ?: return@withContext Result.failure(IllegalStateException("Subsonic server not active"))
        val track = trackCache[trackId] ?: client.getSong(creds, trackId).getOrNull()?.also {
            trackCache[it.id] = it
        }
        val url = client.buildStreamUrl(creds, trackId = trackId, format = format)
        val mime = resolveMimeType(track, format)
        val codec = resolveCodecLabel(track, format)
        val bitrate = format.maxBitRateKbps ?: track?.bitRateKbps
        Result.success(
            ExternalResolvedStream(
                trackId = trackId,
                streamUrl = url,
                mimeType = mime,
                codec = codec,
                bitrateKbps = bitrate,
                sampleRateHz = track?.sampleRateHz,
                bitsPerSample = track?.bitDepth,
                isLossless = format.isLossless && isLosslessTrack(track, mime),
            ),
        )
    }

    /**
     * Synchronous resolution helper for ExoPlayer `ResolvingDataSource` and Cast `AndroidCastMediaPreparer`.
     * Never logs auth parameters (`t=`, `s=`, `u=`).
     */
    fun resolveStreamBlocking(mediaIdOrUri: String): ExternalResolvedStream? {
        val trackId = extractSubsonicTrackId(mediaIdOrUri) ?: return null
        val creds = runBlocking(ioDispatcher) { currentCredentials() }
            ?: return null
        val format = _connectionState.value.format
        val track = trackCache[trackId] ?: runCatching {
            runBlocking(ioDispatcher) { client.getSong(creds, trackId).getOrNull() }
        }.getOrNull()?.also {
            trackCache[it.id] = it
        }
        val url = client.buildStreamUrl(creds, trackId = trackId, format = format)
        val mime = resolveMimeType(track, format)
        val codec = resolveCodecLabel(track, format)
        val bitrate = format.maxBitRateKbps ?: track?.bitRateKbps
        Timber.tag(TAG).d(
            "Resolved Subsonic stream track=%s format=%s mime=%s url=%s",
            trackId,
            format.prefValue,
            mime,
            ExternalSourceRedactor.redactUrl(url),
        )
        return ExternalResolvedStream(
            trackId = trackId,
            streamUrl = url,
            mimeType = mime,
            codec = codec,
            bitrateKbps = bitrate,
            sampleRateHz = track?.sampleRateHz,
            bitsPerSample = track?.bitDepth,
            isLossless = format.isLossless && isLosslessTrack(track, mime),
        )
    }

    fun toMediaItem(track: ExternalTrack): MediaItem {
        trackCache[track.id] = track
        val mediaId = buildSubsonicMediaId(track.id)
        val meta = track.toMediaMetadata()
        return MediaItem.Builder()
            .setMediaId(mediaId)
            .setUri(mediaId)
            .setCustomCacheKey("subsonic_${track.id}")
            .setTag(meta)
            .setMediaMetadata(
                Media3Metadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setSubtitle(track.artist)
                    .setAlbumTitle(track.album)
                    .setArtworkUri(track.coverArtUrl?.toUri())
                    .setIsPlayable(true)
                    .setMediaType(Media3Metadata.MEDIA_TYPE_MUSIC)
                    .build(),
            )
            .build()
    }

    fun buildCoverArtUrlForTrack(coverArtId: String?): String? {
        if (coverArtId.isNullOrBlank()) return null
        val creds = cachedCredentials ?: return null
        return client.buildCoverArtUrl(creds, coverArtId, size = 512)
    }

    private suspend fun requireActiveCredentials(): SubsonicCredentials? {
        val creds = currentCredentials() ?: return null
        val enabled = _connectionState.value.isEnabled ||
            runCatching { appContext.dataStore.data.first()[SubsonicEnabledKey] ?: false }.getOrDefault(false)
        return if (enabled) creds else null
    }

    private suspend fun currentCredentials(): SubsonicCredentials? {
        cachedCredentials?.let { return it }
        val prefs = runCatching { appContext.dataStore.data.first() }.getOrNull() ?: return null
        val url = prefs[SubsonicServerUrlKey].orEmpty().trim()
        val username = prefs[SubsonicUsernameKey].orEmpty().trim()
        val password = prefs[SubsonicPasswordKey].orEmpty()
        val salt = prefs[SubsonicSaltKey]?.takeIf { it.isNotBlank() }
        val token = prefs[SubsonicTokenKey]?.takeIf { it.isNotBlank() }
        val hasAuth = password.isNotEmpty() || (!salt.isNullOrBlank() && !token.isNullOrBlank())
        if (url.isBlank() || username.isBlank() || !hasAuth) return null
        return SubsonicCredentials(
            serverUrl = url,
            username = username,
            password = password,
            salt = salt,
            token = token,
        ).also { cachedCredentials = it }
    }

    private fun resolveMimeType(
        track: ExternalTrack?,
        format: ExternalStreamFormat,
    ): String {
        if (format != ExternalStreamFormat.RAW) {
            return when (format) {
                ExternalStreamFormat.MP3_320 -> "audio/mpeg"
                ExternalStreamFormat.OPUS_192 -> "audio/opus"
                ExternalStreamFormat.AAC_256 -> "audio/mp4"
                ExternalStreamFormat.RAW -> "audio/flac"
            }
        }
        track?.contentType?.takeIf { it.isNotBlank() }?.let { return it }
        return when (track?.suffix?.lowercase(Locale.US)) {
            "flac" -> "audio/flac"
            "alac", "m4a", "mp4", "aac" -> "audio/mp4"
            "mp3" -> "audio/mpeg"
            "opus" -> "audio/opus"
            "ogg", "oga" -> "audio/ogg"
            "wav" -> "audio/wav"
            else -> "audio/flac"
        }
    }

    private fun resolveCodecLabel(
        track: ExternalTrack?,
        format: ExternalStreamFormat,
    ): String? {
        if (format != ExternalStreamFormat.RAW) return format.subsonicFormat
        return track?.suffix?.lowercase(Locale.US) ?: "flac"
    }

    private fun isLosslessTrack(
        track: ExternalTrack?,
        mimeType: String,
    ): Boolean {
        val suffix = track?.suffix?.lowercase(Locale.US)
        return mimeType.contains("flac", ignoreCase = true) ||
            mimeType.contains("wav", ignoreCase = true) ||
            mimeType.contains("alac", ignoreCase = true) ||
            suffix in setOf("flac", "wav", "aiff", "alac", "wv", "ape")
    }

    companion object {
        private const val TAG = "SubsonicRepo"

        fun isLanHttpUri(uri: Uri?): Boolean {
            if (uri == null) return false
            return uri.scheme.equals("http", ignoreCase = true) &&
                uri.host?.let { SubsonicClient.isLanHost(it) } == true
        }
    }
}
