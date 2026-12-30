/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:Suppress("DEPRECATION")

package moe.rukamori.archivetune.playback.engine

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import moe.rukamori.archivetune.audiodsp.AudioDeck
import moe.rukamori.archivetune.audiodsp.CrossfadeTarget
import moe.rukamori.archivetune.audiodsp.DeckController
import moe.rukamori.archivetune.audiodsp.DjFilterAudioProcessor
import moe.rukamori.archivetune.audiodsp.DualForwardingPlayer
import moe.rukamori.archivetune.audiodsp.DualPlayerRoleHolder
import moe.rukamori.archivetune.playback.dsp.BitPerfectUsbController
import moe.rukamori.archivetune.playback.dsp.ExclusiveUsbAudioOutputProvider
import moe.rukamori.archivetune.playback.dsp.PipelineTelemetry
import moe.rukamori.archivetune.playback.dsp.PrecisionAudioSink
import moe.rukamori.archivetune.playback.processor.AcousticVibeAudioProcessor
import moe.rukamori.archivetune.playback.processor.AutoEqAudioProcessor
import moe.rukamori.archivetune.playback.processor.Dither16OutputProcessor
import moe.rukamori.archivetune.playback.processor.EnhanceAudioProcessor
import com.ozone.player.dsp.OzoneRustAudioProcessor
import moe.rukamori.archivetune.playback.processor.GraphicEqAudioProcessor
import moe.rukamori.archivetune.playback.processor.SoftwareGainAudioProcessor
import moe.rukamori.archivetune.playback.processor.SpatialProcessor
import moe.rukamori.archivetune.playback.dualplay.ProcessorSide
import moe.rukamori.archivetune.playback.dualplay.ChannelSplitProcessor
import moe.rukamori.archivetune.extensions.setOffloadEnabled
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.playback.ExoDeckController
import moe.rukamori.archivetune.playback.OzoneAudioEnergyBus
import moe.rukamori.archivetune.playback.OzoneEnergyAudioProcessor
import moe.rukamori.archivetune.playback.PlaybackConstants
import moe.rukamori.archivetune.playback.flacCacheKey
import moe.rukamori.archivetune.playback.flacStreamCacheKey
import moe.rukamori.archivetune.playback.ytStreamCacheKey
import moe.rukamori.archivetune.constants.PlaybackSource
import moe.rukamori.archivetune.moriextractor.StreamingExtractionManager
import moe.rukamori.archivetune.playback.resolvers.StreamUrlCache
import moe.rukamori.archivetune.utils.StreamUrlCache as YouTubeStreamUrlCache
import moe.rukamori.archivetune.utils.AuthScopedCacheValue
import moe.rukamori.archivetune.utils.ProxyAuth
import moe.rukamori.archivetune.utils.StreamClientUtils
import okhttp3.OkHttpClient
import java.net.Proxy
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

@UnstableApi
class PlayerEngineHolder {
    lateinit var localPlayer: ExoPlayer
    lateinit var player: Player
    lateinit var controller: DeckController

    val isControllerInitialized: Boolean get() = ::controller.isInitialized
    val activeDeck: AudioDeck get() = controller.activeDeck
    val transitionDeck: AudioDeck? get() = if (isControllerInitialized) controller.transitionDeck else null

    val dualForwardingPlayer: DualForwardingPlayer
        get() = (controller as ExoDeckController).dualForwardingPlayer
    val dualPlayerRoleHolder: DualPlayerRoleHolder
        get() = if (isControllerInitialized) (controller as ExoDeckController).dualPlayerRoleHolder else DualPlayerRoleHolder()
    val secondaryCrossfadePlayer: ExoPlayer?
        get() = if (isControllerInitialized) (controller as? ExoDeckController)?.secondaryCrossfadePlayer else null
    var secondaryCrossfadeTarget: CrossfadeTarget?
        get() = if (isControllerInitialized) (controller as? ExoDeckController)?.secondaryCrossfadeTarget else null
        set(value) { if (isControllerInitialized) (controller as? ExoDeckController)?.secondaryCrossfadeTarget = value }
    val reserveCrossfadePlayer: ExoPlayer?
        get() = if (isControllerInitialized) (controller as? ExoDeckController)?.reserveCrossfadePlayer else null

    val djFilterByPlayer = ConcurrentHashMap<ExoPlayer, DjFilterAudioProcessor>()

    val mediaOkHttpClient: OkHttpClient by lazy {
        OkHttpClient
            .Builder()
            .eventListener(object : okhttp3.EventListener() {
                private var startNs = 0L
                override fun responseBodyStart(call: okhttp3.Call) {
                    startNs = System.nanoTime()
                }
                override fun responseBodyEnd(call: okhttp3.Call, byteCount: Long) {
                    val durationMs = (System.nanoTime() - startNs) / 1_000_000L
                    moe.rukamori.archivetune.lowdata.LowDataManager.reportThroughputSample(byteCount, durationMs)
                }
            })
            .proxy(YouTube.streamOkHttpProxy)
            .proxyAuthenticator(ProxyAuth.proxyAuthenticator)
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val request = chain.request()
                val host = request.url.host
                val isYouTubeMediaHost =
                    host.endsWith("googlevideo.com") ||
                        host.endsWith("googleusercontent.com") ||
                        host.endsWith("youtube.com") ||
                        host.endsWith("youtube-nocookie.com") ||
                        host.endsWith("ytimg.com")

                if (!isYouTubeMediaHost) return@addInterceptor chain.proceed(request)

                val requestProfile = StreamClientUtils.resolveRequestProfile(request.url)
                chain.proceed(
                    StreamClientUtils
                        .applyRequestProfile(
                            request.newBuilder(),
                            requestProfile,
                        ).build(),
                )
            }.build()
    }

    val extractorMediaOkHttpClient: OkHttpClient by lazy {
        OkHttpClient
            .Builder()
            .proxy(Proxy.NO_PROXY)
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val request =
                    chain
                        .request()
                        .newBuilder()
                        .header(
                            "User-Agent",
                            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
                        ).header("Accept", "*/*")
                        .build()
                chain.proceed(request)
            }.build()
    }

    fun evictMediaConnectionPools() {
        runCatching { mediaOkHttpClient.connectionPool.evictAll() }
        runCatching { extractorMediaOkHttpClient.connectionPool.evictAll() }
    }

    val losslessUrlCache = StreamUrlCache()
    val extractorPlaybackUrlCache = ConcurrentHashMap<String, AuthScopedCacheValue>()
    val remotePlaybackTrackingUrlCache = ConcurrentHashMap<String, String>()
    val contentLengthCache = ConcurrentHashMap<String, Long>()

    fun invalidatePlaybackUrlCache(mediaId: String) {
        YouTubeStreamUrlCache.invalidateCachedStreamUrls(mediaId)
    }

    fun invalidateLosslessUrlCache(mediaId: String) {
        losslessUrlCache.remove(mediaId)
        losslessUrlCache.remove("${mediaId}_${PlaybackSource.YT_MUSIC.name}")
        losslessUrlCache.remove(flacCacheKey(mediaId))
        losslessUrlCache.remove(ytStreamCacheKey(mediaId))
        losslessUrlCache.remove(flacStreamCacheKey(mediaId))
        losslessUrlCache.remove("${mediaId}_${PlaybackSource.FLAC.name}")
    }

    val streamingExtractionManager by lazy {
        StreamingExtractionManager(
            bearerToken = moe.rukamori.archivetune.BuildConfig.EXTRACTOR_BEARER,
        )
    }

    fun djFilterFor(player: ExoPlayer?): DjFilterAudioProcessor? = player?.let { djFilterByPlayer[it] }

    fun resetDjFilters(vararg players: ExoPlayer?) {
        for (player in players) {
            djFilterFor(player)?.clearAutomation()
        }
    }

    fun removeDjFilterFromLocalPlayer() {
        runCatching { djFilterByPlayer.remove(localPlayer) }
    }

    fun transferAudioEffects(to: ExoPlayer, listener: Player.Listener) {
        localPlayer.removeListener(listener)
        to.addListener(listener)
    }

    private fun applyAudioOffloadMode(
        target: ExoPlayer,
        targetMode: Int,
        effectiveEnabled: Boolean,
    ) {
        val currentParams = target.trackSelectionParameters
        val currentMode = currentParams.audioOffloadPreferences.audioOffloadMode
        if (currentMode != targetMode) {
            val offloadPrefs =
                AudioOffloadPreferences
                    .Builder()
                    .setAudioOffloadMode(targetMode)
                    .build()
            target.trackSelectionParameters =
                currentParams
                    .buildUpon()
                    .setAudioOffloadPreferences(offloadPrefs)
                    .build()

            // Force ExoPlayer to exit an already-running hardware offload AudioTrack immediately
            // when transitioning ENABLED -> DISABLED mid-track so live PCM flows to PrecisionAudioSink.
            if (currentMode == AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED &&
                targetMode == AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED &&
                target.playbackState == Player.STATE_READY &&
                target.isPlaying
            ) {
                target.seekTo(target.currentPosition)
            }
        }
        target.setOffloadEnabled(effectiveEnabled)
    }

    fun updateAudioOffload(enabled: Boolean, crossfadeEnabled: Boolean) {
        val dspActive =
            OzoneAudioEnergyBus.visualizerTapActive ||
                SpatialProcessor.globalEnabled ||
                AutoEqAudioProcessor.instance.enabled ||
                GraphicEqAudioProcessor.isEffectivelyActive ||
                EnhanceAudioProcessor.isEffectivelyActive ||
                OzoneRustAudioProcessor.instance.needsProcessing ||
                BitPerfectUsbController.floatOutputWanted
        val effectiveEnabled = enabled && !crossfadeEnabled && !dspActive
        val targetMode =
            if (effectiveEnabled) {
                AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED
            } else {
                AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
            }

        applyAudioOffloadMode(localPlayer, targetMode, effectiveEnabled)
        secondaryCrossfadePlayer?.let { secondary ->
            applyAudioOffloadMode(secondary, AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED, false)
        }
        reserveCrossfadePlayer?.let { reserve ->
            applyAudioOffloadMode(reserve, AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED, false)
        }
    }

    fun createPrimaryLoadControl(): DefaultLoadControl =
        DefaultLoadControl
            .Builder()
            .setBufferDurationsMs(
                PlaybackConstants.PRIMARY_MIN_BUFFER_MS,
                PlaybackConstants.PRIMARY_MAX_BUFFER_MS,
                PlaybackConstants.PRIMARY_BUFFER_FOR_PLAYBACK_MS,
                PlaybackConstants.PRIMARY_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS,
            ).setPrioritizeTimeOverSizeThresholds(true)
            .build()

    fun createCrossfadeLoadControl(): DefaultLoadControl =
        DefaultLoadControl
            .Builder()
            .setBufferDurationsMs(
                PlaybackConstants.CROSSFADE_MIN_BUFFER_MS,
                PlaybackConstants.CROSSFADE_MAX_BUFFER_MS,
                PlaybackConstants.CROSSFADE_MIN_BUFFER_BEFORE_START_MS.toInt(),
                PlaybackConstants.CROSSFADE_MIN_BUFFER_BEFORE_START_MS.toInt(),
            ).setPrioritizeTimeOverSizeThresholds(true)
            .build()

    fun createRenderersFactory(
        context: Context,
        djFilter: DjFilterAudioProcessor,
        allowExclusiveUsb: Boolean = true,
        acousticVibeProcessor: AcousticVibeAudioProcessor? = null,
    ) =
        object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink {
                val deckId = System.identityHashCode(djFilter)
                // Run OzonePlayer's custom AudioProcessor chain inside PrecisionAudioSink BEFORE
                // DefaultAudioSink so Media3's shouldUseFloatOutput() check can never skip DSP or
                // Dual Play ChannelSplitProcessor on PCM_FLOAT / high-res streams.
                val customProcessors =
                    buildList {
                        if (acousticVibeProcessor != null) add(acousticVibeProcessor)
                        add(AutoEqAudioProcessor())
                        add(GraphicEqAudioProcessor())
                        add(EnhanceAudioProcessor())
                        add(OzoneRustAudioProcessor())
                        add(SpatialProcessor())
                        add(djFilter)
                        add(ChannelSplitProcessor(ProcessorSide.LEFT))
                        // Fallback tap only when PrecisionAudioSink isn't actively tapping PCM.
                        add(
                            OzoneEnergyAudioProcessor(
                                sourceId = deckId,
                                isActiveSource = { OzoneAudioEnergyBus.isActiveSource(deckId) },
                            ),
                        )
                        add(SoftwareGainAudioProcessor(isPrimaryDeck = allowExclusiveUsb))
                        add(Dither16OutputProcessor(isPrimaryDeck = allowExclusiveUsb))
                    }
                val delegate = DefaultAudioSink
                    .Builder(context)
                    .setEnableFloatOutput(true)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(emptyArray())
                    .apply {
                        if (allowExclusiveUsb) {
                            setAudioOutputProvider(
                                ExclusiveUsbAudioOutputProvider(
                                    AudioTrackAudioOutputProvider.Builder(context).build(),
                                ),
                            )
                        }
                    }
                    .build()

                return PrecisionAudioSink(
                    delegate = delegate,
                    isPrimaryDeck = allowExclusiveUsb,
                    sinkId = deckId,
                    audioProcessors = customProcessors,
                    isBypassEligible = { sourceEncoding ->
                        val dspBypassed =
                            !AutoEqAudioProcessor.instance.enabled &&
                                !GraphicEqAudioProcessor.isEffectivelyActive &&
                                !EnhanceAudioProcessor.isEffectivelyActive &&
                                !OzoneRustAudioProcessor.instance.needsProcessing &&
                                !SpatialProcessor.globalEnabled &&
                                djFilter.isBypassed
                        val gainBypassed = SoftwareGainAudioProcessor.sharedGainLinear >= 0.999f
                        val floatOverride =
                            sourceEncoding == C.ENCODING_PCM_16BIT && BitPerfectUsbController.floatOutputWanted
                        dspBypassed && gainBypassed && !floatOverride
                    },
                    onConfiguredTelemetry = { sourceEnc, sinkEnc, sr, ch, isBypass ->
                        PipelineTelemetry.updatePrecisionStage(
                            sourceEncoding = sourceEnc,
                            sinkInputEncoding = sinkEnc,
                            sampleRate = sr,
                            channels = ch,
                            isBitExactBypass = isBypass,
                        )
                        PipelineTelemetry.updateSink(context, sinkSampleRate = sr, sinkChannels = ch)
                    },
                )
            }
        }

    fun releaseReserveAndTransitionDecks() {
        if (isControllerInitialized) {
            (controller as? ExoDeckController)?.releaseReserveDeck()
            (controller as? ExoDeckController)?.releaseTransitionDeck()
        }
    }

    fun releasePlayer() {
        player.release()
    }
}
