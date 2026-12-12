/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.utils.resolver

import android.net.ConnectivityManager
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import moe.rukamori.archivetune.constants.AudioQuality
import moe.rukamori.archivetune.constants.PlayerStreamClient
import moe.rukamori.archivetune.innertube.PlaybackAuthState
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.response.PlayerResponse
import moe.rukamori.archivetune.utils.YTPlayerUtils
import moe.rukamori.archivetune.utils.YTPlayerUtils.BotDetectionPlaybackException
import moe.rukamori.archivetune.utils.YTPlayerUtils.LoginRequiredForPlaybackException
import moe.rukamori.archivetune.utils.YTPlayerUtils.PlaybackData
import moe.rukamori.archivetune.utils.resolver.fetcher.PlaybackFallbackLadderResolver
import moe.rukamori.archivetune.utils.resolver.fetcher.PlaybackMetadataFetcher
import timber.log.Timber

internal class InFlightRequestCoalescer<K : Any, V>(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val inFlightRequests = ConcurrentHashMap<K, InFlightRequest<K, V>>()

    private class InFlightRequest<K : Any, V>(
        private val key: K,
        private val requests: ConcurrentHashMap<K, InFlightRequest<K, V>>,
        val deferred: Deferred<V>,
    ) {
        private val activeWaiters = AtomicInteger(1)

        fun tryAcquire(): Boolean {
            while (true) {
                val current = activeWaiters.get()
                if (current <= 0) return false
                if (activeWaiters.compareAndSet(current, current + 1)) return true
            }
        }

        fun release() {
            if (activeWaiters.decrementAndGet() == 0) {
                requests.remove(key, this)
                deferred.cancel()
            }
        }
    }

    suspend fun coalesce(
        key: K,
        block: suspend () -> V,
    ): V {
        while (true) {
            val existing = inFlightRequests[key]
            if (existing != null && existing.tryAcquire()) {
                return try {
                    existing.deferred.await()
                } finally {
                    existing.release()
                }
            }

            lateinit var entry: InFlightRequest<K, V>
            val job =
                scope.async(start = CoroutineStart.LAZY) {
                    try {
                        block()
                    } finally {
                        inFlightRequests.remove(key, entry)
                    }
                }
            entry = InFlightRequest(key, inFlightRequests, job)
            val raced = inFlightRequests.putIfAbsent(key, entry)
            if (raced == null) {
                job.start()
                return try {
                    job.await()
                } finally {
                    entry.release()
                }
            } else {
                job.cancel()
                if (raced.tryAcquire()) {
                    return try {
                        raced.deferred.await()
                    } finally {
                        raced.release()
                    }
                }
            }
        }
    }
}

object PlaybackStreamFetcher {
    private const val logTag = "PlaybackStreamFetcher"
    private val coalescer = InFlightRequestCoalescer<String, Result<PlaybackData>>()

    /**
     * Custom player response intended to use for playback.
     * Metadata like audioConfig and videoDetails are from [PlaybackClientSelector.MAIN_CLIENT].
     * Format & stream can be from [PlaybackClientSelector.MAIN_CLIENT] or [PlaybackClientSelector.STREAM_FALLBACK_CLIENTS].
     */
    suspend fun playerResponseForPlayback(
        videoId: String,
        playlistId: String? = null,
        audioQuality: AudioQuality,
        connectivityManager: ConnectivityManager,
        preferredStreamClient: PlayerStreamClient = PlayerStreamClient.ANDROID_VR,
        // if provided, this preference overrides ConnectivityManager.isActiveNetworkMetered
        networkMetered: Boolean? = null,
    ): Result<PlaybackData> =
        coalescer.coalesce("$videoId:$audioQuality") {
            fetchPlayerResponseForPlayback(
                videoId = videoId,
                playlistId = playlistId,
                audioQuality = audioQuality,
                connectivityManager = connectivityManager,
                preferredStreamClient = preferredStreamClient,
                networkMetered = networkMetered,
            )
        }

    private suspend fun fetchPlayerResponseForPlayback(
        videoId: String,
        playlistId: String?,
        audioQuality: AudioQuality,
        connectivityManager: ConnectivityManager,
        preferredStreamClient: PlayerStreamClient,
        networkMetered: Boolean?,
    ): Result<PlaybackData> {
        return try {
            val attempts =
                when (audioQuality) {
                    AudioQuality.HIGHEST -> listOf(AudioQuality.HIGHEST, AudioQuality.HIGH, AudioQuality.LOW)
                    AudioQuality.HIGH -> listOf(AudioQuality.HIGH, AudioQuality.LOW)
                    AudioQuality.AUTO -> listOf(AudioQuality.AUTO, AudioQuality.HIGH, AudioQuality.LOW)
                    AudioQuality.LOW -> listOf(AudioQuality.LOW, AudioQuality.HIGH, AudioQuality.AUTO)
                }.distinct()

            var lastError: Throwable? = null
            var didRefreshIpRotationAfterBotDetection = false
            for ((attemptIndex, attempt) in attempts.withIndex()) {
                val attemptResult =
                    try {
                        Result.success(
                            playerResponseForPlaybackOnce(
                                videoId = videoId,
                                playlistId = playlistId,
                                audioQuality = attempt,
                                connectivityManager = connectivityManager,
                                preferredStreamClient = preferredStreamClient,
                                networkMetered = networkMetered,
                            )
                        )
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        Result.failure(e)
                    }
                if (attemptResult.isSuccess) return Result.success(attemptResult.getOrThrow())
                lastError = attemptResult.exceptionOrNull()
                if (lastError is kotlinx.coroutines.CancellationException) {
                    throw lastError
                }
                if (
                    !didRefreshIpRotationAfterBotDetection &&
                    lastError is BotDetectionPlaybackException &&
                    PlaybackAuthCoordinator.refreshIpRotationForBotDetection(videoId, lastError)
                ) {
                    didRefreshIpRotationAfterBotDetection = true
                    val rotatedAttemptResult =
                        try {
                            Result.success(
                                playerResponseForPlaybackOnce(
                                    videoId = videoId,
                                    playlistId = playlistId,
                                    audioQuality = attempt,
                                    connectivityManager = connectivityManager,
                                    preferredStreamClient = preferredStreamClient,
                                    networkMetered = networkMetered,
                                )
                            )
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            Result.failure(e)
                        }
                    if (rotatedAttemptResult.isSuccess) return Result.success(rotatedAttemptResult.getOrThrow())
                    lastError = rotatedAttemptResult.exceptionOrNull()
                    if (lastError is kotlinx.coroutines.CancellationException) {
                        throw lastError
                    }
                }

                val isTerminalLogin = lastError is LoginRequiredForPlaybackException ||
                    lastError is YTPlayerUtils.InvalidPlaybackLoginContextException

                if (isTerminalLogin) {
                    if (attemptIndex < attempts.lastIndex) {
                        if (moe.rukamori.archivetune.BuildConfig.DEBUG) {
                            moe.rukamori.archivetune.playback.PlaybackTiming.log(
                                "FALLBACK_LADDER_TERMINAL_LOGIN",
                                attemptId = moe.rukamori.archivetune.playback.PlaybackTiming.getAttemptId(videoId),
                                mediaId = videoId,
                                extra = "prevented_rerun=${attemptIndex + 1} remaining=${attempts.size - attemptIndex - 1} reason=${lastError.message.orEmpty()}",
                            )
                        }
                    }
                    break
                }

                if (lastError is BotDetectionPlaybackException) {
                    break
                }

                if (attemptIndex >= 1 && attemptIndex < attempts.lastIndex) {
                    if (moe.rukamori.archivetune.BuildConfig.DEBUG) {
                        moe.rukamori.archivetune.playback.PlaybackTiming.log(
                            "FALLBACK_LADDER_RETRY_BOUNDED",
                            attemptId = moe.rukamori.archivetune.playback.PlaybackTiming.getAttemptId(videoId),
                            mediaId = videoId,
                            extra = "prevented_rerun=${attemptIndex + 1} err=${lastError?.javaClass?.simpleName}",
                        )
                    }
                    break
                }
            }
            throw lastError ?: IllegalStateException("Failed to resolve stream")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    suspend fun playerResponseForDownload(
        videoId: String,
        playlistId: String? = null,
        audioQuality: AudioQuality,
        connectivityManager: ConnectivityManager,
        networkMetered: Boolean? = null,
    ): Result<PlaybackData> {
        return try {
            Timber.tag(logTag).i("Fetching download response for videoId: $videoId, playlistId: $playlistId")
            var lastError: Throwable? = null

            for (preferredStreamClient in PlaybackClientSelector.downloadPreferredStreamClientAttempts) {
                val attemptResult =
                    playerResponseForPlayback(
                        videoId = videoId,
                        playlistId = playlistId,
                        audioQuality = audioQuality,
                        connectivityManager = connectivityManager,
                        preferredStreamClient = preferredStreamClient,
                        networkMetered = networkMetered,
                    )

                if (attemptResult.isSuccess) return Result.success(attemptResult.getOrThrow())

                lastError = attemptResult.exceptionOrNull()
                if (lastError is kotlinx.coroutines.CancellationException) {
                    throw lastError
                }
                Timber.tag(logTag).w(
                    lastError,
                    "Download stream resolution failed with preferred client %s for %s",
                    preferredStreamClient.name,
                    videoId,
                )
            }

            throw lastError ?: IllegalStateException("Failed to resolve download stream for $videoId")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    internal suspend fun playerResponseForPlaybackOnce(
        videoId: String,
        playlistId: String?,
        audioQuality: AudioQuality,
        connectivityManager: ConnectivityManager,
        preferredStreamClient: PlayerStreamClient,
        networkMetered: Boolean?,
    ): PlaybackData {
        return PlaybackFallbackLadderResolver.resolve(
            videoId = videoId,
            playlistId = playlistId,
            audioQuality = audioQuality,
            connectivityManager = connectivityManager,
            preferredStreamClient = preferredStreamClient,
            networkMetered = networkMetered,
        )
    }

    /**
     * Simple player response intended to use for metadata only.
     * Stream URLs of this response might not work so don't use them.
     */
    suspend fun playerResponseForMetadata(
        videoId: String,
        playlistId: String? = null,
        authState: PlaybackAuthState = YouTube.currentPlaybackAuthState(),
    ): Result<PlayerResponse> {
        return PlaybackMetadataFetcher.fetchMetadataOnly(
            videoId = videoId,
            playlistId = playlistId,
            authState = authState,
        )
    }
}
