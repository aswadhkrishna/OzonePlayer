/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.component.carousel

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure Kotlin procedural PCM synthesizer for the Home "Pick a track / Roll" wheel.
 * Zero external audio assets, zero Android framework dependencies, 100% JVM unit-testable.
 */
internal object RollWheelPcmSynthesizer {
    const val SAMPLE_RATE = 44_100
    const val TICK_DURATION_MS = 14
    const val CHIME_DURATION_MS = 220
    const val DEFAULT_TICK_DEBOUNCE_MS = 28L
    const val MIN_TICK_FREQ_HZ = 1_100f
    const val MAX_TICK_FREQ_HZ = 1_550f
    const val DEFAULT_TICK_GAIN = 0.24f
    const val DEFAULT_CHIME_GAIN = 0.28f

    private const val CHIME_NOTE_1_HZ = 523.25 // C5
    private const val CHIME_NOTE_2_HZ = 783.99 // G5
    private const val CHIME_STAGGER_MS = 45.0

    fun tickFrequencyForSpeed(speedRatio: Float): Float {
        val clamped = speedRatio.coerceIn(0f, 1f)
        return MIN_TICK_FREQ_HZ + (MAX_TICK_FREQ_HZ - MIN_TICK_FREQ_HZ) * clamped
    }

    fun shouldEmitTick(
        nowMs: Long,
        lastTickMs: Long,
        minIntervalMs: Long = DEFAULT_TICK_DEBOUNCE_MS,
    ): Boolean {
        if (lastTickMs < 0L) return true
        return (nowMs - lastTickMs) >= minIntervalMs
    }

    /**
     * Synthesizes a crisp, warm ~14ms damped mechanical/wooden click inspired by a precision
     * watch crown / roulette detent. Includes a gentle 2ms raised-sine transient impulse and
     * smooth start/end fade-to-zero to eliminate speaker clicks.
     */
    fun generateTickPcm(
        speedRatio: Float = 0.5f,
        gain: Float = DEFAULT_TICK_GAIN,
        sampleRate: Int = SAMPLE_RATE,
    ): ShortArray {
        val safeRate = sampleRate.coerceAtLeast(8_000)
        val count = ((safeRate * TICK_DURATION_MS) / 1000.0).roundToInt().coerceAtLeast(1)
        val freq = tickFrequencyForSpeed(speedRatio).toDouble()
        val harmonicFreq = freq * 1.92
        val safeGain = gain.coerceIn(0f, 1f).toDouble()

        val buffer = DoubleArray(count)
        var peak = 0.0
        val attackSamples = max(1, (safeRate * 0.0006).roundToInt())
        val releaseSamples = max(1, (safeRate * 0.0020).roundToInt())
        val transientWindowSec = 0.0020

        for (i in 0 until count) {
            val t = i.toDouble() / safeRate.toDouble()
            val bodyEnv = exp(-t * 320.0)
            val harmonicEnv = exp(-t * 540.0)
            val woodBody = sin(2.0 * PI * freq * t) * bodyEnv +
                0.22 * sin(2.0 * PI * harmonicFreq * t) * harmonicEnv

            val transient = if (t < transientWindowSec) {
                val u = t / transientWindowSec
                val window = sin(PI * u)
                0.38 * window * sin(2.0 * PI * (freq * 2.45) * t)
            } else {
                0.0
            }

            val attackGain = if (i < attackSamples) i.toDouble() / attackSamples.toDouble() else 1.0
            val releaseGain = if (i >= count - releaseSamples) {
                (count - 1 - i).toDouble() / releaseSamples.toDouble()
            } else {
                1.0
            }

            val sample = (woodBody + transient) * attackGain * releaseGain
            buffer[i] = sample
            val absSample = kotlin.math.abs(sample)
            if (absSample > peak) peak = absSample
        }

        val scale = if (peak > 1e-6) (safeGain / peak) else 0.0
        return ShortArray(count) { i ->
            val v = (buffer[i] * scale).coerceIn(-1.0, 1.0)
            (v * Short.MAX_VALUE).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    /**
     * Synthesizes a refined, warm ~220ms two-note harmonic marimba/glass chime (C5 -> G5
     * staggered by 45ms) played right as the wheel locks onto the winning track.
     */
    fun generateLandingChimePcm(
        gain: Float = DEFAULT_CHIME_GAIN,
        sampleRate: Int = SAMPLE_RATE,
    ): ShortArray {
        val safeRate = sampleRate.coerceAtLeast(8_000)
        val count = ((safeRate * CHIME_DURATION_MS) / 1000.0).roundToInt().coerceAtLeast(1)
        val staggerSec = CHIME_STAGGER_MS / 1000.0
        val safeGain = gain.coerceIn(0f, 1f).toDouble()

        val buffer = DoubleArray(count)
        var peak = 0.0
        val releaseSamples = max(1, (safeRate * 0.018).roundToInt())

        for (i in 0 until count) {
            val t = i.toDouble() / safeRate.toDouble()
            val note1 = chimeNoteSample(t, CHIME_NOTE_1_HZ, decayRate = 17.5, secondHarmonicWeight = 0.18)
            val note2 = if (t >= staggerSec) {
                chimeNoteSample(t - staggerSec, CHIME_NOTE_2_HZ, decayRate = 15.0, secondHarmonicWeight = 0.22) * 0.92
            } else {
                0.0
            }
            val tailFade = if (i >= count - releaseSamples) {
                (count - 1 - i).toDouble() / releaseSamples.toDouble()
            } else {
                1.0
            }
            val sample = (note1 + note2) * tailFade
            buffer[i] = sample
            val absSample = kotlin.math.abs(sample)
            if (absSample > peak) peak = absSample
        }

        val scale = if (peak > 1e-6) (safeGain / peak) else 0.0
        return ShortArray(count) { i ->
            val v = (buffer[i] * scale).coerceIn(-1.0, 1.0)
            (v * Short.MAX_VALUE).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private fun chimeNoteSample(
        elapsedSec: Double,
        freqHz: Double,
        decayRate: Double,
        secondHarmonicWeight: Double,
    ): Double {
        if (elapsedSec < 0.0) return 0.0
        val attackSec = 0.004
        val attack = if (elapsedSec < attackSec) elapsedSec / attackSec else 1.0
        val fundamental = sin(2.0 * PI * freqHz * elapsedSec) * exp(-elapsedSec * decayRate)
        val overtone = sin(2.0 * PI * (freqHz * 2.0) * elapsedSec) * exp(-elapsedSec * (decayRate * 1.9)) * secondHarmonicWeight
        return (fundamental + overtone) * attack
    }
}

/**
 * Lightweight, zero-dependency, low-latency AudioTrack sound engine for the Home Roll wheel.
 * Respects device silent mode and media volume, never requests AudioFocus, and safely guards
 * every AudioTrack operation so audio driver quirks can never crash the UI.
 */
internal class RollWheelSoundEngine(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = runCatching {
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }.getOrNull()

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "RollWheelSoundEngine").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY
        }
    }

    private val lock = Any()
    private val tickTracks = arrayOfNulls<AudioTrack>(TICK_POOL_SIZE)
    private var chimeTrack: AudioTrack? = null
    private var tickPoolIndex = 0

    @Volatile
    private var initialized = false

    @Volatile
    private var released = false

    @Volatile
    private var lastTickUptimeMs = -1L

    init {
        runCatching {
            executor.execute {
                initTracksLocked()
            }
        }
    }

    private fun initTracksLocked() {
        if (released) return
        val baseTickPcm = RollWheelPcmSynthesizer.generateTickPcm(speedRatio = 0.25f)
        val chimePcm = RollWheelPcmSynthesizer.generateLandingChimePcm()
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(RollWheelPcmSynthesizer.SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()

        synchronized(lock) {
            if (released) return
            for (i in 0 until TICK_POOL_SIZE) {
                tickTracks[i] = createStaticTrack(attributes, format, baseTickPcm)
            }
            chimeTrack = createStaticTrack(attributes, format, chimePcm)
            initialized = true
        }
    }

    private fun createStaticTrack(
        attributes: AudioAttributes,
        format: AudioFormat,
        pcm: ShortArray,
    ): AudioTrack? = runCatching {
        val byteSize = pcm.size * 2
        val track = AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(format)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(byteSize)
            .build()
        val written = track.write(pcm, 0, pcm.size)
        if (written <= 0) {
            runCatching { track.release() }
            null
        } else {
            track
        }
    }.getOrNull()

    private fun isAudioOutputAllowed(): Boolean {
        val manager = audioManager ?: return false
        return runCatching {
            manager.ringerMode != AudioManager.RINGER_MODE_SILENT &&
                manager.getStreamVolume(AudioManager.STREAM_MUSIC) > 0
        }.getOrDefault(false)
    }

    fun playTick(speedRatio: Float) {
        if (released || !initialized || !isAudioOutputAllowed()) return
        val now = SystemClock.uptimeMillis()
        if (!RollWheelPcmSynthesizer.shouldEmitTick(now, lastTickUptimeMs)) return
        lastTickUptimeMs = now

        val pitchMultiplier = (RollWheelPcmSynthesizer.tickFrequencyForSpeed(speedRatio) /
            RollWheelPcmSynthesizer.tickFrequencyForSpeed(0.25f))
            .coerceIn(0.88f, 1.32f)
        val targetRate = (RollWheelPcmSynthesizer.SAMPLE_RATE * pitchMultiplier).roundToInt()

        runCatching {
            executor.execute {
                synchronized(lock) {
                    if (released) return@execute
                    val track = tickTracks[tickPoolIndex] ?: return@execute
                    tickPoolIndex = (tickPoolIndex + 1) % TICK_POOL_SIZE
                    runCatching {
                        if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                            track.stop()
                        }
                        track.reloadStaticData()
                        track.setPlaybackRate(targetRate)
                        track.play()
                    }
                }
            }
        }
    }

    fun playLandingChime() {
        if (released || !initialized || !isAudioOutputAllowed()) return
        runCatching {
            executor.execute {
                synchronized(lock) {
                    if (released) return@execute
                    val track = chimeTrack ?: return@execute
                    runCatching {
                        if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                            track.stop()
                        }
                        track.reloadStaticData()
                        track.play()
                    }
                }
            }
        }
    }

    fun stopAll() {
        if (released) return
        runCatching {
            executor.execute {
                synchronized(lock) {
                    tickTracks.forEach { track ->
                        runCatching {
                            if (track?.playState == AudioTrack.PLAYSTATE_PLAYING) {
                                track.stop()
                            }
                        }
                    }
                    runCatching {
                        if (chimeTrack?.playState == AudioTrack.PLAYSTATE_PLAYING) {
                            chimeTrack?.stop()
                        }
                    }
                }
            }
        }
    }

    fun release() {
        if (released) return
        released = true
        synchronized(lock) {
            tickTracks.forEachIndexed { index, track ->
                runCatching {
                    track?.stop()
                    track?.release()
                }
                tickTracks[index] = null
            }
            runCatching {
                chimeTrack?.stop()
                chimeTrack?.release()
            }
            chimeTrack = null
            initialized = false
        }
        runCatching { executor.shutdownNow() }
    }

    private companion object {
        const val TICK_POOL_SIZE = 3
    }
}

@Composable
internal fun rememberRollWheelSoundEngine(): RollWheelSoundEngine {
    val context = LocalContext.current
    val engine = remember(context) { RollWheelSoundEngine(context) }
    DisposableEffect(engine) {
        onDispose { engine.release() }
    }
    return engine
}
