/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.search

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.shazamkit.Shazam
import moe.rukamori.archivetune.shazamkit.ShazamSignatureGenerator
import moe.rukamori.archivetune.shazamkit.models.RecognitionResult

data class SongMatchResult(
    val title: String,
    val artist: String,
    val album: String? = null,
    val artworkUrl: String? = null,
    val externalUrl: String? = null,
    val isrc: String? = null,
) {
    val searchQuery: String
        get() = "$title $artist".trim()
}

sealed interface SongRecognitionState {
    data object Idle : SongRecognitionState

    data class Listening(
        val amplitude: Float,
        val elapsedSec: Int,
    ) : SongRecognitionState

    data class Matching(
        val elapsedSec: Int,
    ) : SongRecognitionState

    data class Matched(
        val result: SongMatchResult,
    ) : SongRecognitionState

    data class NoMatch(
        val message: String = "Couldn't catch that song",
    ) : SongRecognitionState

    data class Error(
        val message: String,
    ) : SongRecognitionState

    data class NeedsConfiguration(
        val message: String,
    ) : SongRecognitionState
}

interface SongRecognitionEngine {
    fun recognizeFromMicrophone(): Flow<SongRecognitionState>
}

internal fun mapSongRecognitionFailure(throwable: Throwable?): SongRecognitionState {
    val msg = throwable?.message.orEmpty()
    return when {
        msg.contains("no match", ignoreCase = true) || msg.contains("404") ->
            SongRecognitionState.NoMatch("No matching song found. Try holding closer")
        msg.contains("network", ignoreCase = true) || msg.contains("timeout", ignoreCase = true) || msg.contains("host", ignoreCase = true) ->
            SongRecognitionState.Error("Check your internet connection and try again")
        msg.contains("permission", ignoreCase = true) ->
            SongRecognitionState.Error("Microphone permission is required")
        else ->
            SongRecognitionState.Error("Couldn't match that audio right now")
    }
}

/**
 * Song recognition engine wired directly to OzonePlayer's built-in `:shazamkit` module
 * (pure-Kotlin DejaVu audio fingerprinting + Shazam recognition, zero GMS / Apple token required).
 *
 * Streams live 16kHz PCM mono frames from AudioRecord to emit real-time smoothed microphone
 * amplitude for the Sonar Radar Core while buffering the audio fingerprint clip.
 */
class ShazamKitSongRecognitionEngine : SongRecognitionEngine {

    @SuppressLint("MissingPermission")
    override fun recognizeFromMicrophone(): Flow<SongRecognitionState> = flow {
        val sampleRateHz = SAMPLE_RATE_HZ
        val channel = AudioFormat.CHANNEL_IN_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minBufferBytes = AudioRecord
            .getMinBufferSize(sampleRateHz, channel, encoding)
            .coerceAtLeast(MIN_BUFFER_BYTES)

        val audioRecord = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRateHz,
                channel,
                encoding,
                minBufferBytes,
            )
        } catch (e: SecurityException) {
            emit(SongRecognitionState.Error("Microphone permission is required"))
            return@flow
        } catch (e: Throwable) {
            emit(SongRecognitionState.Error("Microphone couldn't be initialized"))
            return@flow
        }

        if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { audioRecord.release() }
            emit(SongRecognitionState.Error("Microphone couldn't be initialized"))
            return@flow
        }

        val targetSamples = ((RECORDING_DURATION_MS * sampleRateHz) / 1_000L).toInt()
        val captured = ShortArray(targetSamples)
        val readBuffer = ShortArray((minBufferBytes / Short.SIZE_BYTES).coerceAtLeast(256))
        var written = 0
        var smoothedAmp = 0.08f
        val startMs = System.currentTimeMillis()
        var lastEmitMs = 0L

        emit(SongRecognitionState.Listening(amplitude = smoothedAmp, elapsedSec = 0))

        try {
            audioRecord.startRecording()
            while (written < targetSamples) {
                currentCoroutineContext().ensureActive()
                val read = audioRecord.read(readBuffer, 0, minOf(readBuffer.size, targetSamples - written))
                if (read < 0) {
                    emit(SongRecognitionState.Error("Microphone read failed. Try again"))
                    return@flow
                }
                if (read == 0) continue

                readBuffer.copyInto(captured, destinationOffset = written, endIndex = read)
                written += read

                val nowMs = System.currentTimeMillis()
                val elapsedSec = ((nowMs - startMs) / 1_000L).toInt()
                val rawAmp = VoiceRmsNormalizer.normalizePcm16Rms(readBuffer, read)
                smoothedAmp = VoiceRmsNormalizer.smoothAmplitude(smoothedAmp, rawAmp, attackAlpha = 0.45f, releaseAlpha = 0.16f)

                if (nowMs - lastEmitMs >= AMPLITUDE_EMIT_INTERVAL_MS) {
                    lastEmitMs = nowMs
                    if (nowMs - startMs >= MATCHING_LABEL_THRESHOLD_MS) {
                        emit(SongRecognitionState.Matching(elapsedSec = elapsedSec))
                    } else {
                        emit(SongRecognitionState.Listening(amplitude = smoothedAmp, elapsedSec = elapsedSec))
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: SecurityException) {
            emit(SongRecognitionState.Error("Microphone permission is required"))
            return@flow
        } catch (e: Throwable) {
            emit(SongRecognitionState.Error("Audio capture interrupted. Try again"))
            return@flow
        } finally {
            runCatching { audioRecord.stop() }
            runCatching { audioRecord.release() }
        }

        val totalElapsedSec = ((System.currentTimeMillis() - startMs) / 1_000L).toInt().coerceAtLeast(1)
        emit(SongRecognitionState.Matching(elapsedSec = totalElapsedSec))

        val samples = captured.copyOf(written)
        val signature = withContext(Dispatchers.Default) {
            runCatching {
                ShazamSignatureGenerator()
                    .apply { feedPcm16Mono(samples) }
                    .nextSignatureOrNull()
            }.getOrNull()
        }

        if (signature == null) {
            emit(SongRecognitionState.NoMatch("Audio was too quiet to fingerprint. Try again"))
            return@flow
        }

        val result = Shazam.recognize(signature.uri, signature.sampleDurationMs)
        result.fold(
            onSuccess = { match ->
                emit(SongRecognitionState.Matched(match.toSongMatchResult()))
            },
            onFailure = { throwable ->
                if (throwable is CancellationException) throw throwable
                emit(mapSongRecognitionFailure(throwable))
            },
        )
    }.flowOn(Dispatchers.IO)

    private fun RecognitionResult.toSongMatchResult(): SongMatchResult =
        SongMatchResult(
            title = title,
            artist = artist,
            album = album?.takeIf { it.isNotBlank() },
            artworkUrl = coverArtHqUrl?.takeIf { it.isNotBlank() } ?: coverArtUrl?.takeIf { it.isNotBlank() },
            externalUrl = appleMusicUrl?.takeIf { it.isNotBlank() } ?: shazamUrl?.takeIf { it.isNotBlank() },
            isrc = isrc?.takeIf { it.isNotBlank() },
        )

    private companion object {
        const val SAMPLE_RATE_HZ = 16_000
        const val RECORDING_DURATION_MS = 4_200L
        const val MATCHING_LABEL_THRESHOLD_MS = 3_000L
        const val MIN_BUFFER_BYTES = 4_096
        const val AMPLITUDE_EMIT_INTERVAL_MS = 45L
    }
}
