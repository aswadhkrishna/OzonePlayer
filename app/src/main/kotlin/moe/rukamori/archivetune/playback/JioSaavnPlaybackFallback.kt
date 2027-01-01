/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.playback

import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.HttpDataSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.constants.PlaybackSource
import moe.rukamori.archivetune.db.MusicDatabase
import moe.rukamori.archivetune.db.entities.FormatEntity
import moe.rukamori.archivetune.flaccore.streaming.JioSaavnDecryptor
import moe.rukamori.archivetune.flaccore.streaming.JioSaavnQualityCache
import moe.rukamori.archivetune.flaccore.streaming.JioSaavnQualityTier
import moe.rukamori.archivetune.flaccore.streaming.JioSaavnStreamResolver
import moe.rukamori.archivetune.playback.dsp.UpgradedStreamOriginStore
import timber.log.Timber
import java.util.concurrent.atomic.AtomicLong

/**
 * Handles automatic fallback recovery for JioSaavn CDN streams when rewritten 320 kbps
 * URLs encounter HTTP 404/403 or early source errors before audio begins playing.
 *
 * Sequence: 320 kbps -> 160 kbps -> original decrypted CDN URL.
 * Retries each quality once per step without showing an error to the user.
 * Caches the working quality so failing URLs are not tried again on subsequent plays.
 * If all fail, surfaces the normal error.
 */
object JioSaavnPlaybackFallback {
    private const val TAG = "JioSaavnFallback"
    private val lastFallbackAttemptMs = AtomicLong(0L)
    @Volatile private var lastFallbackMediaId: String? = null
    @Volatile private var lastFallbackTargetUrl: String? = null

    fun isJioSaavnTrack(mediaItem: MediaItem?, error: PlaybackException? = null): Boolean {
        if (mediaItem != null) {
            val id = mediaItem.mediaId
            if (id.startsWith("jiosaavn_")) return true
            if (UpgradedStreamOriginStore.get(id)?.provider.equals("jiosaavn", ignoreCase = true)) {
                return true
            }
            val uriStr = mediaItem.localConfiguration?.uri?.toString().orEmpty()
            if (uriStr.contains("saavncdn.com")) return true
        }
        if (error != null) {
            val msg = buildString {
                append(error.message.orEmpty())
                append(" ")
                append(error.cause?.message.orEmpty())
                append(" ")
                append(error.cause?.cause?.message.orEmpty())
            }
            if (msg.contains("JioSaavn", ignoreCase = true) || msg.contains("saavn", ignoreCase = true)) {
                return true
            }
        }
        return false
    }

    fun isPrePlaybackSourceError(
        error: PlaybackException,
        currentPositionMs: Long,
    ): Boolean {
        val msg = (error.message ?: "") + " " + (error.cause?.message ?: "") + " " + (error.cause?.cause?.message ?: "")
        val isExplicitJioSaavnError = msg.contains("JioSaavn", ignoreCase = true) || msg.contains("saavn", ignoreCase = true)

        // Must be before the first audio is played, unless it is an explicit JioSaavn stream failure
        if (!isExplicitJioSaavnError && currentPositionMs > 1000L) return false

        val isBadHttpStatus = error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
        val isIoNetwork = error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
        val isUnspecifiedIo = error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED

        var isHttpError = false
        var t: Throwable? = error
        while (t != null) {
            if (t is HttpDataSource.InvalidResponseCodeException) {
                if (t.responseCode == 404 || t.responseCode == 403 || t.responseCode >= 400) {
                    isHttpError = true
                    break
                }
            }
            t = t.cause
        }

        val isSourceError = msg.contains("Source error", ignoreCase = true) ||
            msg.contains("Video unavailable", ignoreCase = true) ||
            msg.contains("Response code: 404") ||
            msg.contains("Response code: 403")

        return isBadHttpStatus || isHttpError || isSourceError || isUnspecifiedIo || isIoNetwork || isExplicitJioSaavnError
    }

    fun canFallback(mediaItem: MediaItem?): Boolean {
        if (!isJioSaavnTrack(mediaItem)) return false
        val mediaId = mediaItem?.mediaId ?: return false
        if (!mediaId.startsWith("jiosaavn_") &&
            UpgradedStreamOriginStore.get(mediaId)?.provider.equals("jiosaavn", ignoreCase = true)
        ) {
            return !UpgradedStreamOriginStore.isJioSaavnUpgradeBlocked(mediaId)
        }
        val currentUrl = mediaItem.localConfiguration?.uri?.toString().orEmpty()
        val rawUrl = JioSaavnQualityCache.getRawUrl(mediaId) ?: currentUrl
        if (rawUrl.isBlank()) return false
        return JioSaavnDecryptor.getNextFallback(currentUrl, rawUrl) != null
    }

    fun tryFallback(
        player: Player,
        database: MusicDatabase,
        scope: CoroutineScope,
    ): Boolean {
        val currentItem = player.currentMediaItem ?: return false
        if (!isJioSaavnTrack(currentItem)) return false

        val mediaId = currentItem.mediaId
        val isUpgradedYouTubeTrack = !mediaId.startsWith("jiosaavn_") &&
            UpgradedStreamOriginStore.get(mediaId)?.provider.equals("jiosaavn", ignoreCase = true)

        if (isUpgradedYouTubeTrack) {
            if (UpgradedStreamOriginStore.isJioSaavnUpgradeBlocked(mediaId)) {
                return false
            }
            val now = SystemClock.elapsedRealtime()
            if (lastFallbackMediaId == mediaId && lastFallbackTargetUrl == "yt:$mediaId" && now - lastFallbackAttemptMs.get() < 1000L) {
                return true
            }
            lastFallbackAttemptMs.set(now)
            lastFallbackMediaId = mediaId
            lastFallbackTargetUrl = "yt:$mediaId"

            Timber.tag(TAG).w(
                "Upgraded YouTube track '%s' failed on JioSaavn CDN; marking negative cache & retrying max-bitrate YouTube fallback",
                mediaId,
            )

            // 1. Mark negative cache + degrade tier so next resolution bypasses JioSaavn cleanly
            val title = currentItem.mediaMetadata.title?.toString().orEmpty()
            val artist = currentItem.mediaMetadata.artist?.toString().orEmpty()
            if (title.isNotBlank()) {
                JioSaavnStreamResolver.markNegative(title, artist)
            }
            JioSaavnQualityCache.recordWorkingTier(mediaId, JioSaavnQualityTier.KBPS_160)
            UpgradedStreamOriginStore.markJioSaavnUpgradeFailed(mediaId)

            val currentIndex = player.currentMediaItemIndex
            val currentUrl = currentItem.localConfiguration?.uri?.toString().orEmpty()
            val retryItem = if (currentUrl.contains("saavncdn.com", ignoreCase = true)) {
                currentItem.buildUpon()
                    .setUri(Uri.parse("https://music.youtube.com/watch?v=$mediaId"))
                    .build()
            } else {
                currentItem
            }
            player.replaceMediaItem(currentIndex, retryItem)
            player.prepare()
            player.play()
            return true
        }

        val currentUrl = currentItem.localConfiguration?.uri?.toString()
            ?.takeIf { it.contains("saavncdn.com", ignoreCase = true) }
            ?: UpgradedStreamOriginStore.get(mediaId)?.streamUrl
            ?: currentItem.localConfiguration?.uri?.toString().orEmpty()
        val rawUrl = JioSaavnQualityCache.getRawUrl(mediaId) ?: currentUrl
        if (rawUrl.isBlank()) return false

        val next = JioSaavnDecryptor.getNextFallback(currentUrl, rawUrl) ?: return false
        val (nextTier, nextUrl) = next

        val now = SystemClock.elapsedRealtime()
        if (lastFallbackMediaId == mediaId && lastFallbackTargetUrl == nextUrl && now - lastFallbackAttemptMs.get() < 1000L) {
            return true
        }
        lastFallbackAttemptMs.set(now)
        lastFallbackMediaId = mediaId
        lastFallbackTargetUrl = nextUrl

        Timber.tag(TAG).i(
            "Seamlessly falling back JioSaavn track '%s' from %s to %s (tier=%s)",
            mediaId, currentUrl, nextUrl, nextTier
        )

        // 1. Record working tier in cache so subsequent plays skip failed URLs
        JioSaavnQualityCache.recordWorkingTier(mediaId, nextTier)

        // 2. Update format entity in Room DB with actual fallback bitrate & URL
        val nominalBitrate = when (nextTier) {
            JioSaavnQualityTier.KBPS_320 -> 320000
            JioSaavnQualityTier.KBPS_160 -> 160000
            JioSaavnQualityTier.ORIGINAL -> {
                if (JioSaavnDecryptor.detectTierFromUrl(nextUrl) == JioSaavnQualityTier.KBPS_160) 160000 else 96000
            }
        }

        scope.launch(Dispatchers.IO) {
            val song = database.song(mediaId).firstOrNull()
            val durationSec = song?.song?.duration?.toLong()?.takeIf { it > 0 } ?: 200L
            val contentLength = (nominalBitrate.toLong() / 8L) * durationSec

            val existing = database.getFormatForSource(mediaId, PlaybackSource.FLAC)
                ?: database.getFormatById(mediaId)
            val updated = (existing ?: FormatEntity(
                id = formatIdForSource(mediaId, PlaybackSource.FLAC),
                itag = 0,
                mimeType = "audio/mp4",
                codecs = "mp4a.40.2",
                bitrate = nominalBitrate,
                sampleRate = 44100,
                contentLength = contentLength,
                loudnessDb = null,
                playbackUrl = nextUrl,
                bitsPerSample = 16,
            )).copy(
                bitrate = nominalBitrate,
                playbackUrl = nextUrl,
                contentLength = contentLength,
            )
            database.upsert(updated)
            database.upsert(updated.copy(id = mediaId))
        }

        // 3. Replace player media item and prepare
        val currentIndex = player.currentMediaItemIndex
        val newItem = currentItem.buildUpon().setUri(Uri.parse(nextUrl)).build()
        player.replaceMediaItem(currentIndex, newItem)
        player.prepare()
        player.play()
        return true
    }
}
