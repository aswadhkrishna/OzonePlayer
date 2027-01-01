/*
 * Ozone Player (2026) | 32-Bit Float Precision Audio Sink
 * Adapted for OzonePlayer from OpenTune's PrecisionAudioSink
 * GNU General Public License v3.0
 */

package moe.rukamori.archivetune.playback.dsp

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.google.common.collect.ImmutableList
import moe.rukamori.archivetune.playback.OzoneAudioEnergyBus
import moe.rukamori.archivetune.playback.dualplay.ChannelMode
import moe.rukamori.archivetune.playback.dualplay.DualPlayChannelState
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Wraps [DefaultAudioSink] to:
 * 1. Eliminate premature 24-bit/32-bit -> 16-bit decoder truncation when DSP is active.
 * 2. Execute OzonePlayer's custom [AudioProcessingPipeline] BEFORE [DefaultAudioSink]
 *    so Media3's `DefaultAudioSink.shouldUseFloatOutput()` check can NEVER bypass
 *    `ChannelSplitProcessor`, Rust DSP, EQ, Spatial, or Dither16 on `PCM_FLOAT` streams.
 * 3. Preserve 100% bit-exact zero-copy passthrough when all DSP effects are bypassed
 *    and Dual Play is off.
 *
 * Guardrails:
 * - Bit-exact bypass is strictly disabled when Dual Play is active so
 *   `ChannelSplitProcessor` never gets bypassed.
 * - [configure] locks `convertToFloat` and `pipelineActive` per stream session so
 *   buffers never mismatch the delegate's configured encoding mid-track.
 * - [handleBuffer] retains `pendingProcessed` on delegate backpressure (`false`)
 *   so stateful processors execute strictly ONCE per input frame.
 */
@OptIn(UnstableApi::class)
class PrecisionAudioSink(
    private val delegate: AudioSink,
    private val isPrimaryDeck: Boolean = true,
    private val sinkId: Int = System.identityHashCode(delegate),
    audioProcessors: List<AudioProcessor> = emptyList(),
    private val isBypassEligible: (sourceEncoding: Int) -> Boolean,
    private val shouldAcceptFloatDecoder: () -> Boolean = {
        BitPerfectUsbController.floatOutputWanted ||
            (isPrimaryDeck && BitPerfectUsbController.shouldCarryHiResFloat(BitPerfectUsbController.sourceEncoding))
    },
    private val onConfiguredTelemetry: (
        sourceEncoding: Int,
        sinkInputEncoding: Int,
        sampleRate: Int,
        channels: Int,
        isBitExactBypass: Boolean,
    ) -> Unit = { _, _, _, _, _ -> },
) : ForwardingAudioSink(delegate) {

    private val pipeline: AudioProcessingPipeline? =
        if (audioProcessors.isNotEmpty()) {
            AudioProcessingPipeline(ImmutableList.copyOf(audioProcessors))
        } else {
            null
        }

    private var precise: Boolean = false
    private var convertToFloat: Boolean = false
    private var pipelineActive: Boolean = false
    private var pipelineEnded: Boolean = false
    private var inputEncoding: Int = C.ENCODING_INVALID
    private var channels: Int = 2
    private var sampleRate: Int = 44100

    private var floatScratch: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
    private var pendingConverted: ByteBuffer? = null
    private var pendingTimeUs: Long = 0L
    private var pendingProcessed: ByteBuffer? = null
    private var pendingProcessedTimeUs: Long = 0L
    private var pendingInputPcm: ByteBuffer? = null
    private var forwardedUntouched: ByteBuffer? = null

    private fun readable(format: Format): Boolean =
        MimeTypes.AUDIO_RAW == format.sampleMimeType && format.pcmEncoding in READABLE

    override fun getFormatSupport(format: Format): Int =
        if (readable(format) && (format.pcmEncoding != C.ENCODING_PCM_FLOAT || shouldAcceptFloatDecoder())) {
            AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
        } else {
            super.getFormatSupport(format)
        }

    override fun supportsFormat(format: Format): Boolean =
        getFormatSupport(format) != AudioSink.SINK_FORMAT_UNSUPPORTED

    override fun configure(
        inputFormat: Format,
        specifiedBufferSize: Int,
        outputChannels: IntArray?,
    ) {
        clearPendingBuffers()
        pipelineEnded = false
        pipelineActive = false
        precise = readable(inputFormat)

        if (!precise) {
            convertToFloat = false
            pipeline?.reset()
            if (isPrimaryDeck) {
                primaryBypassActive = false
            }
            super.configure(inputFormat, specifiedBufferSize, outputChannels)
            return
        }

        inputEncoding = inputFormat.pcmEncoding
        channels = inputFormat.channelCount
        sampleRate = inputFormat.sampleRate

        if (isPrimaryDeck) {
            BitPerfectUsbController.sourceEncoding = inputEncoding
        }

        val dualPlayActive = DualPlayChannelState.mode != ChannelMode.OFF
        val bypassAllowed = !dualPlayActive && isBypassEligible(inputEncoding)

        val pipelineInputEncoding: Int
        if (bypassAllowed && (inputEncoding == C.ENCODING_PCM_16BIT || inputEncoding == C.ENCODING_PCM_FLOAT)) {
            convertToFloat = false
            pipelineInputEncoding = inputEncoding
        } else if (inputEncoding == C.ENCODING_PCM_FLOAT) {
            convertToFloat = false
            pipelineInputEncoding = C.ENCODING_PCM_FLOAT
        } else {
            convertToFloat = true
            pipelineInputEncoding = C.ENCODING_PCM_FLOAT
        }

        val isBitExactBypass = bypassAllowed && (!convertToFloat || inputEncoding == C.ENCODING_PCM_24BIT)

        var delegateEncoding = pipelineInputEncoding
        var delegateChannels = channels
        var delegateSampleRate = sampleRate

        val activePipeline = pipeline
        if (activePipeline != null && !isBitExactBypass) {
            val inAudioFormat = AudioProcessor.AudioFormat(sampleRate, channels, pipelineInputEncoding)
            val outAudioFormat =
                try {
                    activePipeline.configure(inAudioFormat)
                } catch (_: AudioProcessor.UnhandledAudioFormatException) {
                    AudioProcessor.AudioFormat.NOT_SET
                }
            if (outAudioFormat != AudioProcessor.AudioFormat.NOT_SET) {
                activePipeline.flush()
                pipelineActive = activePipeline.isOperational
                if (pipelineActive) {
                    delegateEncoding = outAudioFormat.encoding
                    delegateChannels = outAudioFormat.channelCount
                    delegateSampleRate = outAudioFormat.sampleRate
                }
            } else {
                activePipeline.reset()
            }
        } else {
            activePipeline?.reset()
        }

        if (isPrimaryDeck) {
            primaryBypassActive = isBitExactBypass
            onConfiguredTelemetry(
                inputEncoding,
                delegateEncoding,
                delegateSampleRate,
                delegateChannels,
                isBitExactBypass,
            )
        }

        val configuredFormat =
            if (
                delegateEncoding == inputEncoding &&
                delegateChannels == channels &&
                delegateSampleRate == sampleRate
            ) {
                inputFormat
            } else {
                inputFormat.buildUpon()
                    .setSampleRate(delegateSampleRate)
                    .setChannelCount(delegateChannels)
                    .setPcmEncoding(delegateEncoding)
                    .build()
            }
        super.configure(configuredFormat, specifiedBufferSize, outputChannels)
    }

    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int,
    ): Boolean {
        if (!precise) {
            return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        }

        val activePipeline = pipeline
        if (pipelineActive && activePipeline != null) {
            // Backpressure retry: finish pushing previously processed bytes and any unconsumed
            // remainder of the current PCM chunk without re-running DSP on already-processed data.
            val unconsumed = pendingInputPcm
            if (pendingProcessed != null || unconsumed != null) {
                if (!flushPendingProcessed()) return false
                if (!drainPipeline(pendingProcessedTimeUs)) return false
                if (unconsumed != null) {
                    if (!feedPipeline(activePipeline, unconsumed, buffer, pendingProcessedTimeUs)) {
                        return false
                    }
                    pendingInputPcm = null
                }
                buffer.position(buffer.limit())
                return true
            }

            if (!drainPipeline(presentationTimeUs)) return false
            if (!buffer.hasRemaining()) return true

            if (OzoneAudioEnergyBus.visualizerTapActive) {
                OzoneAudioEnergyBus.tapLinearPcm(
                    buffer = buffer,
                    encoding = inputEncoding,
                    sampleRate = sampleRate,
                    channelCount = channels,
                    sinkId = sinkId,
                )
            }

            val pcm = if (convertToFloat) convertToFloatBuffer(buffer) else buffer
            pendingProcessedTimeUs = presentationTimeUs
            if (!feedPipeline(activePipeline, pcm, buffer, presentationTimeUs)) {
                return false
            }

            pendingInputPcm = null
            buffer.position(buffer.limit())
            return true
        }

        pendingConverted?.let { pending ->
            if (!super.handleBuffer(pending, pendingTimeUs, 1)) return false
            pendingConverted = null
        }

        if (forwardedUntouched != null) {
            if (buffer === forwardedUntouched) {
                if (!super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)) return false
                forwardedUntouched = null
                return true
            }
            forwardedUntouched = null
        }

        if (!buffer.hasRemaining()) return true

        // Zero-allocation sink-level PCM tap for live beat-reactive visualizers.
        // Captures 8/16/24/32-bit & 32-bit float PCM even during bit-exact bypass or DSP bypass.
        if (OzoneAudioEnergyBus.visualizerTapActive) {
            OzoneAudioEnergyBus.tapLinearPcm(
                buffer = buffer,
                encoding = inputEncoding,
                sampleRate = sampleRate,
                channelCount = channels,
                sinkId = sinkId,
            )
        }

        if (!convertToFloat) {
            if (super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)) return true
            forwardedUntouched = buffer
            return false
        }

        val made = convertToFloatBuffer(buffer)
        pendingConverted = made
        pendingTimeUs = presentationTimeUs
        if (!super.handleBuffer(made, presentationTimeUs, 1)) return false
        pendingConverted = null
        return true
    }

    private fun flushPendingProcessed(): Boolean {
        val pending = pendingProcessed ?: return true
        if (pending.hasRemaining()) {
            if (!super.handleBuffer(pending, pendingProcessedTimeUs, 1)) {
                return false
            }
            if (pending.hasRemaining()) {
                pending.position(pending.limit())
            }
        }
        pendingProcessed = null
        return true
    }

    private fun drainPipeline(presentationTimeUs: Long): Boolean {
        val activePipeline = pipeline ?: return true
        while (true) {
            val out = activePipeline.output
            if (!out.hasRemaining()) return true
            if (!super.handleBuffer(out, presentationTimeUs, 1)) {
                pendingProcessed = out
                pendingProcessedTimeUs = presentationTimeUs
                return false
            }
            if (out.hasRemaining()) {
                out.position(out.limit())
            }
        }
    }

    private fun convertToFloatBuffer(input: ByteBuffer): ByteBuffer {
        val width = bytesPerSample(inputEncoding)
        val inFrameBytes = width * channels
        if (inFrameBytes <= 0) return ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())

        val frames = input.remaining() / inFrameBytes
        val samples = frames * channels
        val outBytes = samples * 4
        if (floatScratch.capacity() < outBytes) {
            floatScratch = ByteBuffer.allocateDirect(outBytes).order(ByteOrder.nativeOrder())
        } else {
            floatScratch.clear()
        }

        val src = input.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        decodeToFloat(src, samples, inputEncoding, floatScratch)
        input.position(input.limit())
        floatScratch.flip()
        return floatScratch
    }

    private fun feedPipeline(
        activePipeline: AudioProcessingPipeline,
        pcm: ByteBuffer,
        originalBuffer: ByteBuffer,
        presentationTimeUs: Long,
    ): Boolean {
        while (pcm.hasRemaining()) {
            val beforeRemaining = pcm.remaining()
            activePipeline.queueInput(pcm)
            if (!drainPipeline(presentationTimeUs)) {
                if (pcm.hasRemaining()) {
                    pendingInputPcm = pcm
                } else {
                    pendingInputPcm = null
                    originalBuffer.position(originalBuffer.limit())
                }
                return false
            }
            if (pcm.remaining() == beforeRemaining) {
                // Safety guard against stalling processor.
                break
            }
        }
        return true
    }

    private fun clearPendingBuffers() {
        pendingConverted = null
        pendingProcessed = null
        pendingInputPcm = null
        forwardedUntouched = null
    }

    override fun playToEndOfStream() {
        if (pipelineActive && pipeline != null) {
            if (!flushPendingProcessed()) return
            if (!pipelineEnded) {
                pipeline.queueEndOfStream()
                pipelineEnded = true
            }
            if (!drainPipeline(pendingProcessedTimeUs)) return
        } else {
            pendingConverted?.let { pending ->
                if (!super.handleBuffer(pending, pendingTimeUs, 1)) return
                pendingConverted = null
            }
        }
        super.playToEndOfStream()
    }

    override fun isEnded(): Boolean =
        pendingConverted == null &&
            pendingProcessed == null &&
            pendingInputPcm == null &&
            (!pipelineActive || pipeline == null || pipeline.isEnded) &&
            super.isEnded()

    override fun hasPendingData(): Boolean =
        pendingConverted != null ||
            pendingProcessed != null ||
            pendingInputPcm != null ||
            super.hasPendingData()

    override fun flush() {
        clearPendingBuffers()
        pipelineEnded = false
        if (pipelineActive) {
            pipeline?.flush()
        }
        if (OzoneAudioEnergyBus.isActiveSource(sinkId)) {
            OzoneAudioEnergyBus.onFlush()
        }
        super.flush()
    }

    override fun reset() {
        clearPendingBuffers()
        pipelineEnded = false
        pipelineActive = false
        pipeline?.reset()
        precise = false
        convertToFloat = false
        if (isPrimaryDeck) {
            primaryBypassActive = false
        }
        if (OzoneAudioEnergyBus.isActiveSource(sinkId)) {
            OzoneAudioEnergyBus.onFlush()
        }
        super.reset()
    }

    companion object {
        @Volatile
        var primaryBypassActive: Boolean = false
            private set

        private val READABLE = setOf(
            C.ENCODING_PCM_8BIT,
            C.ENCODING_PCM_16BIT,
            C.ENCODING_PCM_24BIT,
            C.ENCODING_PCM_32BIT,
            C.ENCODING_PCM_FLOAT,
        )

        internal fun bytesPerSample(encoding: Int): Int = when (encoding) {
            C.ENCODING_PCM_8BIT -> 1
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
            else -> 0
        }

        internal fun decodeToFloat(
            src: ByteBuffer,
            samples: Int,
            encoding: Int,
            into: ByteBuffer,
        ) {
            when (encoding) {
                C.ENCODING_PCM_8BIT -> repeat(samples) {
                    into.putFloat(((src.get().toInt() and 0xFF) - 128) / 128f)
                }
                C.ENCODING_PCM_16BIT -> repeat(samples) {
                    into.putFloat(src.getShort() / 32768f)
                }
                C.ENCODING_PCM_24BIT -> repeat(samples) {
                    val v = (src.get().toInt() and 0xFF) or
                        ((src.get().toInt() and 0xFF) shl 8) or
                        (src.get().toInt() shl 16)
                    into.putFloat(v / 8388608f)
                }
                C.ENCODING_PCM_32BIT -> repeat(samples) {
                    into.putFloat((src.getInt() / 2147483648.0).toFloat())
                }
                C.ENCODING_PCM_FLOAT -> repeat(samples) {
                    into.putFloat(src.getFloat())
                }
            }
        }
    }
}
