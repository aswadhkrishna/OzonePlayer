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
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import moe.rukamori.archivetune.playback.OzoneAudioEnergyBus
import moe.rukamori.archivetune.playback.dualplay.ChannelMode
import moe.rukamori.archivetune.playback.dualplay.DualPlayChannelState
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Wraps [DefaultAudioSink] to eliminate premature 24-bit/32-bit -> 16-bit
 * decoder truncation when DSP is active, while preserving 100% bit-exact
 * zero-copy passthrough when all DSP effects are bypassed and Dual Play is off.
 *
 * Guardrails:
 * - Bit-exact bypass is strictly disabled when Dual Play is active so
 *   `ChannelSplitProcessor` never gets bypassed.
 * - [configure] locks `convertToFloat` per stream session so buffers never
 *   mismatch the delegate's configured encoding mid-track.
 */
@OptIn(UnstableApi::class)
class PrecisionAudioSink(
    private val delegate: AudioSink,
    private val isPrimaryDeck: Boolean = true,
    private val sinkId: Int = System.identityHashCode(delegate),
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

    private var precise: Boolean = false
    private var convertToFloat: Boolean = false
    private var inputEncoding: Int = C.ENCODING_INVALID
    private var channels: Int = 2
    private var sampleRate: Int = 44100

    private var floatScratch: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
    private var pendingConverted: ByteBuffer? = null
    private var pendingTimeUs: Long = 0L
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
        pendingConverted = null
        forwardedUntouched = null
        precise = readable(inputFormat)

        if (!precise) {
            convertToFloat = false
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

        val sinkInputEncoding: Int
        if (bypassAllowed && (inputEncoding == C.ENCODING_PCM_16BIT || inputEncoding == C.ENCODING_PCM_FLOAT)) {
            convertToFloat = false
            sinkInputEncoding = inputEncoding
        } else if (inputEncoding == C.ENCODING_PCM_FLOAT) {
            convertToFloat = false
            sinkInputEncoding = C.ENCODING_PCM_FLOAT
        } else {
            convertToFloat = true
            sinkInputEncoding = C.ENCODING_PCM_FLOAT
        }

        val isBitExactBypass = bypassAllowed && (!convertToFloat || inputEncoding == C.ENCODING_PCM_24BIT)

        if (isPrimaryDeck) {
            primaryBypassActive = isBitExactBypass
            onConfiguredTelemetry(inputEncoding, sinkInputEncoding, sampleRate, channels, isBitExactBypass)
        }

        val configuredFormat = if (sinkInputEncoding == inputEncoding) {
            inputFormat
        } else {
            inputFormat.buildUpon().setPcmEncoding(sinkInputEncoding).build()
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

    override fun playToEndOfStream() {
        pendingConverted?.let { pending ->
            if (!super.handleBuffer(pending, pendingTimeUs, 1)) return
            pendingConverted = null
        }
        super.playToEndOfStream()
    }

    override fun isEnded(): Boolean = pendingConverted == null && super.isEnded()

    override fun hasPendingData(): Boolean = pendingConverted != null || super.hasPendingData()

    override fun flush() {
        pendingConverted = null
        forwardedUntouched = null
        if (OzoneAudioEnergyBus.isActiveSource(sinkId)) {
            OzoneAudioEnergyBus.onFlush()
        }
        super.flush()
    }

    override fun reset() {
        pendingConverted = null
        forwardedUntouched = null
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
