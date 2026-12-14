/*
 * Ozone Player (2026) | Bit-Perfect USB DAC Output Controller
 * Adapted for OzonePlayer from OpenTune's BitPerfectUsb architecture
 * GNU General Public License v3.0
 */

package moe.rukamori.archivetune.playback.dsp

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.media3.common.C
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber
import kotlin.math.pow

/**
 * Exclusive, bit-perfect output to a USB DAC on Android 14+ (API 34+) via
 * [AudioManager.setPreferredMixerAttributes] with
 * [AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT].
 *
 * When Dual Play is engaged, [suspendForDualPlay] immediately clears any applied
 * USB mixer attribute and zeroes software gain ownership so Dual Play owns
 * deck gains and Player A's AudioTrack can be reconfigured onto the shared mixer.
 */
object BitPerfectUsbController {

    sealed interface Status {
        data object Off : Status
        data object Unsupported : Status
        data object NoDac : Status
        data object SuspendedForDualPlay : Status
        data object SuspendedForCast : Status
        data class NoMatch(val sampleRate: Int, val bits: Int = 0) : Status
        data class Active(
            val deviceName: String,
            val sampleRate: Int,
            val bits: Int,
            val formatLabel: String = "",
            val encoding: Int = C.ENCODING_INVALID,
        ) : Status
    }

    private const val TAG = "BitPerfectUsb"
    const val SILENT_DB = -120f

    private val _status = MutableStateFlow<Status>(Status.Off)
    val status: StateFlow<Status> = _status.asStateFlow()

    val isActive: Boolean
        get() = _status.value is Status.Active && !suspendedForDualPlay && !suspendedForCast

    val isSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

    @Volatile
    var wanted: Boolean = false
        private set

    @Volatile
    var floatOutputWanted: Boolean = false

    @Volatile
    var suspendedForDualPlay: Boolean = false
        private set

    @Volatile
    var suspendedForCast: Boolean = false
        private set

    @Volatile
    var sourceEncoding: Int = C.ENCODING_PCM_16BIT

    private val mediaAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
    }

    @Volatile
    private var audioManager: AudioManager? = null

    private var appliedDevice: AudioDeviceInfo? = null
    private var appliedKey: Triple<Int, Int, Int>? = null

    fun init(am: AudioManager) {
        audioManager = am
        refreshIdleStatus()
    }

    fun setWanted(enabled: Boolean) {
        wanted = enabled
        refreshIdleStatus()
    }

    @Synchronized
    fun suspendForDualPlay() {
        suspendedForDualPlay = true
        audioManager?.let(::clearAppliedMixer)
        _status.value = if (wanted) Status.SuspendedForDualPlay else Status.Off
        Timber.tag(TAG).i("Bit-perfect USB suspended for Dual Play (software gain zeroed)")
    }

    @Synchronized
    fun resumeFromDualPlay() {
        suspendedForDualPlay = false
        refreshIdleStatus()
        Timber.tag(TAG).i("Bit-perfect USB resumed after Dual Play")
    }

    @Synchronized
    fun suspendForCast() {
        suspendedForCast = true
        audioManager?.let(::clearAppliedMixer)
        _status.value = when {
            !wanted -> Status.Off
            suspendedForDualPlay -> Status.SuspendedForDualPlay
            else -> Status.SuspendedForCast
        }
        Timber.tag(TAG).i("Bit-perfect USB suspended for Cast/DLNA session")
    }

    @Synchronized
    fun resumeFromCast() {
        suspendedForCast = false
        refreshIdleStatus()
        Timber.tag(TAG).i("Bit-perfect USB resumed after Cast/DLNA session")
    }

    @Synchronized
    fun devicesChanged() {
        val am = audioManager ?: return
        if (!wanted || suspendedForDualPlay || suspendedForCast || !isSupported) return
        if (findUsbDac(am) == null) {
            clearAppliedMixer(am)
            _status.value = Status.NoDac
        }
    }

    /**
     * Returns whether Hi-Res float transport should remain enabled to carry
     * >16-bit integer PCM losslessly to the USB DAC without premature 16-bit dither.
     */
    fun shouldCarryHiResFloat(inputEncoding: Int): Boolean {
        if (!wanted || suspendedForDualPlay || suspendedForCast || !isSupported) return false
        val am = audioManager ?: return false
        if (findUsbDac(am) == null) return false
        return inputEncoding == C.ENCODING_PCM_24BIT ||
            inputEncoding == C.ENCODING_PCM_32BIT ||
            inputEncoding == C.ENCODING_PCM_FLOAT
    }

    /**
     * Configures the USB DAC mixer for [sampleRate] and [channels] before the
     * Android [android.media.AudioTrack] opens. Returns the chosen PCM encoding,
     * or null to use Android's standard mixer.
     */
    @Synchronized
    fun prepare(sampleRate: Int, channels: Int): Int? {
        val am = audioManager ?: return null
        if (!wanted) {
            clearAppliedMixer(am)
            _status.value = Status.Off
            return null
        }
        if (suspendedForDualPlay) {
            clearAppliedMixer(am)
            _status.value = Status.SuspendedForDualPlay
            return null
        }
        if (suspendedForCast) {
            clearAppliedMixer(am)
            _status.value = Status.SuspendedForCast
            return null
        }
        if (!isSupported) {
            _status.value = Status.Unsupported
            return null
        }
        return prepareApi34(am, sampleRate, channels, sourceEncoding)
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun prepareApi34(
        am: AudioManager,
        sampleRate: Int,
        channels: Int,
        source: Int,
    ): Int? {
        val dac = findUsbDac(am)
        if (dac == null) {
            clearAppliedMixer(am)
            _status.value = Status.NoDac
            return null
        }
        val mask = channelMask(channels)
        if (mask == null) {
            clearAppliedMixer(am)
            _status.value = Status.NoMatch(sampleRate, bitsOf(source))
            return null
        }
        val offered = runCatching { am.getSupportedMixerAttributes(dac) }
            .getOrDefault(emptyList())
            .filter {
                it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT &&
                    it.format.sampleRate == sampleRate &&
                    it.format.channelMask == mask
            }

        val choice = carriers(source).firstNotNullOfOrNull { encoding ->
            offered.firstOrNull { it.format.encoding == encoding }
        }
        if (choice == null) {
            clearAppliedMixer(am)
            _status.value = Status.NoMatch(sampleRate, bitsOf(source))
            return null
        }

        val key = Triple(dac.id, sampleRate, choice.format.encoding)
        if (key != appliedKey || appliedDevice?.id != dac.id) {
            val ok = runCatching { am.setPreferredMixerAttributes(mediaAttributes, dac, choice) }
                .onFailure { Timber.tag(TAG).w(it, "Failed to set bit-perfect USB mixer attributes") }
                .getOrDefault(false)
            if (!ok) {
                clearAppliedMixer(am)
                _status.value = Status.NoMatch(sampleRate, bitsOf(source))
                return null
            }
            appliedDevice = dac
            appliedKey = key
        }

        val encoding = choice.format.encoding
        val deviceName = dac.productName?.toString()?.takeIf { it.isNotBlank() } ?: "USB DAC"
        _status.value = Status.Active(
            deviceName = deviceName,
            sampleRate = sampleRate,
            bits = bitsOf(encoding),
            formatLabel = label(encoding),
            encoding = encoding,
        )
        Timber.tag(TAG).i(
            "Bit-perfect USB active: device=%s rate=%dHz format=%s",
            deviceName,
            sampleRate,
            label(encoding),
        )
        return encoding
    }

    @Synchronized
    fun clear() {
        audioManager?.let(::clearAppliedMixer)
        refreshIdleStatus()
    }

    private fun refreshIdleStatus() {
        val am = audioManager
        _status.value = when {
            !wanted -> {
                am?.let(::clearAppliedMixer)
                Status.Off
            }
            suspendedForDualPlay -> {
                am?.let(::clearAppliedMixer)
                Status.SuspendedForDualPlay
            }
            suspendedForCast -> {
                am?.let(::clearAppliedMixer)
                Status.SuspendedForCast
            }
            !isSupported -> Status.Unsupported
            am == null || findUsbDac(am) == null -> {
                am?.let(::clearAppliedMixer)
                Status.NoDac
            }
            else -> _status.value.takeIf { it is Status.Active } ?: Status.NoDac
        }
    }

    private fun clearAppliedMixer(am: AudioManager) {
        val dac = appliedDevice ?: return
        if (isSupported) {
            runCatching { clearApi34(am, dac) }
        }
        appliedDevice = null
        appliedKey = null
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun clearApi34(am: AudioManager, dac: AudioDeviceInfo) {
        am.clearPreferredMixerAttributes(mediaAttributes, dac)
    }

    private fun findUsbDac(am: AudioManager): AudioDeviceInfo? =
        am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
            it.isSink &&
                (it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET)
        }

    internal fun channelMask(channels: Int): Int? = when (channels) {
        1 -> AudioFormat.CHANNEL_OUT_MONO
        2 -> AudioFormat.CHANNEL_OUT_STEREO
        3 -> AudioFormat.CHANNEL_OUT_STEREO or AudioFormat.CHANNEL_OUT_FRONT_CENTER
        4 -> AudioFormat.CHANNEL_OUT_QUAD
        5 -> AudioFormat.CHANNEL_OUT_QUAD or AudioFormat.CHANNEL_OUT_FRONT_CENTER
        6 -> AudioFormat.CHANNEL_OUT_5POINT1
        7 -> AudioFormat.CHANNEL_OUT_5POINT1 or AudioFormat.CHANNEL_OUT_BACK_CENTER
        8 -> AudioFormat.CHANNEL_OUT_7POINT1_SURROUND
        else -> null
    }

    internal fun carriers(source: Int): List<Int> = when (source) {
        C.ENCODING_PCM_8BIT, C.ENCODING_PCM_16BIT ->
            listOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_24BIT, C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT)
        C.ENCODING_PCM_24BIT ->
            listOf(C.ENCODING_PCM_24BIT, C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT)
        C.ENCODING_PCM_32BIT ->
            listOf(C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT)
        else ->
            listOf(C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_32BIT, C.ENCODING_PCM_24BIT)
    }

    internal fun bitsOf(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_8BIT -> 8
        C.ENCODING_PCM_16BIT -> 16
        C.ENCODING_PCM_24BIT -> 24
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 32
        else -> 0
    }

    internal fun label(encoding: Int): String = when (encoding) {
        C.ENCODING_PCM_16BIT -> "16-bit PCM"
        C.ENCODING_PCM_24BIT -> "24-bit PCM"
        C.ENCODING_PCM_32BIT -> "32-bit PCM"
        C.ENCODING_PCM_FLOAT -> "32-bit Float"
        else -> "PCM"
    }

    /**
     * Perceptual software volume attenuation when Android's bit-perfect USB mixer
     * bypasses system volume scaling. Returns 0 dB at maximum volume (bit-exact),
     * and ALWAYS returns 0 dB while Dual Play is active or bit-perfect is inactive.
     */
    fun softwareGainDb(am: AudioManager? = audioManager): Float {
        if (suspendedForDualPlay || suspendedForCast || !isActive || am == null) return 0f
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val v = am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
        if (v <= 0f) return SILENT_DB
        return (-62f + 62f * v.pow(0.75f)).coerceAtMost(0f)
    }

    fun softwareGainLinear(am: AudioManager? = audioManager): Float {
        val db = softwareGainDb(am)
        if (db >= -0.001f) return 1f
        if (db <= SILENT_DB) return 0f
        return 10.0.pow(db / 20.0).toFloat().coerceIn(0f, 1f)
    }
}
