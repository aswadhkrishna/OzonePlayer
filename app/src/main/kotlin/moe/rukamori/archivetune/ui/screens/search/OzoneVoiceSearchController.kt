/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.search

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.log10
import kotlin.math.sqrt

enum class VoiceSearchLocale(
    val languageTag: String,
    val shortLabel: String,
) {
    EN_IN("en-IN", "EN-IN"),
    ML_IN("ml-IN", "ML"),
    EN_US("en-US", "EN-US"),
    ;

    companion object {
        fun fromTag(tag: String?): VoiceSearchLocale =
            entries.firstOrNull { it.languageTag.equals(tag, ignoreCase = true) } ?: EN_IN
    }
}

internal object VoiceLocaleStore {
    private const val PREFS_NAME = "ozone_voice_search"
    private const val KEY_LOCALE = "voice_locale_tag"

    fun load(context: Context): VoiceSearchLocale {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LOCALE, null)
        return VoiceSearchLocale.fromTag(raw)
    }

    fun save(
        context: Context,
        locale: VoiceSearchLocale,
    ) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LOCALE, locale.languageTag)
            .apply()
    }
}

sealed interface VoiceSearchStatus {
    data object Idle : VoiceSearchStatus

    data object PermissionNeeded : VoiceSearchStatus

    data object Listening : VoiceSearchStatus

    data object Processing : VoiceSearchStatus

    data class Error(
        val message: String,
        val canUseSystemFallback: Boolean = false,
    ) : VoiceSearchStatus
}

data class VoiceSearchState(
    val rmsDb: Float = 0f,
    val partialText: String = "",
    val finalText: String = "",
    val locale: VoiceSearchLocale = VoiceSearchLocale.EN_IN,
    val status: VoiceSearchStatus = VoiceSearchStatus.Idle,
)

/**
 * Pure math helpers for normalizing and smoothing live microphone amplitude signals.
 */
object VoiceRmsNormalizer {
    /**
     * Maps Android SpeechRecognizer rmsdB (typically -2f..10f dB) into a clamped 0f..1f range.
     */
    fun normalizeSpeechRmsDb(rmsdB: Float): Float {
        if (!rmsdB.isFinite()) return 0f
        return ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
    }

    /**
     * Computes RMS level from PCM 16-bit mono samples and maps dBFS (-55..-6 dB) to 0f..1f.
     */
    fun normalizePcm16Rms(
        samples: ShortArray,
        sampleCount: Int = samples.size,
    ): Float {
        val count = sampleCount.coerceIn(0, samples.size)
        if (count == 0) return 0f
        var sumSquares = 0.0
        for (i in 0 until count) {
            val normalized = samples[i] / 32768.0
            sumSquares += normalized * normalized
        }
        val rms = sqrt(sumSquares / count)
        if (rms <= 1e-6) return 0f
        val dbfs = 20.0 * log10(rms)
        return ((dbfs + 55.0) / 49.0).toFloat().coerceIn(0f, 1f)
    }

    /**
     * Fast-attack, gentle-release exponential smoother for fluid 120fps visual response.
     */
    fun smoothAmplitude(
        previous: Float,
        target: Float,
        attackAlpha: Float = 0.42f,
        releaseAlpha: Float = 0.14f,
    ): Float {
        val clampedPrev = previous.coerceIn(0f, 1f)
        val clampedTarget = target.coerceIn(0f, 1f)
        val alpha = if (clampedTarget >= clampedPrev) attackAlpha else releaseAlpha
        return (clampedPrev + (clampedTarget - clampedPrev) * alpha).coerceIn(0f, 1f)
    }

    fun formatElapsedTimer(elapsedSec: Int): String {
        val safe = elapsedSec.coerceAtLeast(0)
        val mins = safe / 60
        val secs = safe % 60
        return "%02d:%02d".format(mins, secs)
    }
}

internal fun mapSpeechRecognizerError(errorCode: Int): VoiceSearchStatus.Error =
    when (errorCode) {
        SpeechRecognizer.ERROR_AUDIO ->
            VoiceSearchStatus.Error("Couldn't read microphone audio")
        SpeechRecognizer.ERROR_CLIENT ->
            VoiceSearchStatus.Error("Voice listener was interrupted")
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
            VoiceSearchStatus.Error("Microphone permission is required")
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
        ->
            VoiceSearchStatus.Error("Check your connection and try again")
        SpeechRecognizer.ERROR_NO_MATCH ->
            VoiceSearchStatus.Error("Didn't catch that. Try again")
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
            VoiceSearchStatus.Error("Voice search is busy. Tap to retry")
        SpeechRecognizer.ERROR_SERVER ->
            VoiceSearchStatus.Error("Voice service is temporarily unavailable")
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
            VoiceSearchStatus.Error("No speech detected. Tap to speak")
        else ->
            VoiceSearchStatus.Error("Couldn't hear that clearly")
    }

/**
 * Lifecycle-safe headless wrapper around Android's SpeechRecognizer so voice search runs
 * inside OzonePlayer's custom OLED overlay instead of the stock Google popup dialog.
 */
class OzoneVoiceSearchController(
    context: Context,
) {
    private val appContext = context.applicationContext
    private var speechRecognizer: SpeechRecognizer? = null
    private var isListeningActive = false

    private val _state = MutableStateFlow(
        VoiceSearchState(locale = VoiceLocaleStore.load(appContext)),
    )
    val state: StateFlow<VoiceSearchState> = _state.asStateFlow()

    val isRecognitionAvailable: Boolean
        get() = runCatching { SpeechRecognizer.isRecognitionAvailable(appContext) }.getOrDefault(false)

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            isListeningActive = true
            _state.update {
                it.copy(
                    status = VoiceSearchStatus.Listening,
                    rmsDb = 0.08f,
                )
            }
        }

        override fun onBeginningOfSpeech() {
            _state.update { it.copy(status = VoiceSearchStatus.Listening) }
        }

        override fun onRmsChanged(rmsdB: Float) {
            val normalized = VoiceRmsNormalizer.normalizeSpeechRmsDb(rmsdB)
            _state.update { current ->
                current.copy(
                    rmsDb = VoiceRmsNormalizer.smoothAmplitude(current.rmsDb, normalized),
                )
            }
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            isListeningActive = false
            _state.update {
                it.copy(
                    status = if (it.finalText.isNotBlank()) it.status else VoiceSearchStatus.Processing,
                    rmsDb = 0f,
                )
            }
        }

        override fun onError(error: Int) {
            isListeningActive = false
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                _state.update { it.copy(status = VoiceSearchStatus.PermissionNeeded, rmsDb = 0f) }
                return
            }
            _state.update {
                it.copy(
                    status = mapSpeechRecognizerError(error),
                    rmsDb = 0f,
                )
            }
        }

        override fun onResults(results: Bundle?) {
            isListeningActive = false
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            val best = matches.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
            if (best.isEmpty()) {
                _state.update {
                    it.copy(
                        status = VoiceSearchStatus.Error("Didn't catch that. Try again"),
                        rmsDb = 0f,
                    )
                }
            } else {
                _state.update {
                    it.copy(
                        partialText = best,
                        finalText = best,
                        rmsDb = 0f,
                        status = VoiceSearchStatus.Processing,
                    )
                }
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull { it.isNotBlank() }
                ?.trim()
                .orEmpty()
            if (partial.isNotEmpty()) {
                _state.update { it.copy(partialText = partial) }
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    fun markPermissionNeeded() {
        stop()
        _state.update {
            it.copy(
                status = VoiceSearchStatus.PermissionNeeded,
                rmsDb = 0f,
            )
        }
    }

    fun setLocale(locale: VoiceSearchLocale, restartIfListening: Boolean = true) {
        VoiceLocaleStore.save(appContext, locale)
        val shouldRestart = restartIfListening && (
            isListeningActive ||
                _state.value.status is VoiceSearchStatus.Listening ||
                _state.value.status is VoiceSearchStatus.Error
            )
        _state.update { it.copy(locale = locale, partialText = "", finalText = "") }
        if (shouldRestart) {
            stop()
            start()
        }
    }

    fun start() {
        if (!isRecognitionAvailable) {
            _state.update {
                it.copy(
                    status = VoiceSearchStatus.Error(
                        message = "Voice recognition isn't available on this device",
                        canUseSystemFallback = true,
                    ),
                    rmsDb = 0f,
                )
            }
            return
        }

        val recognizer = speechRecognizer ?: runCatching {
            SpeechRecognizer.createSpeechRecognizer(appContext).also {
                it.setRecognitionListener(recognitionListener)
                speechRecognizer = it
            }
        }.getOrElse {
            _state.update {
                it.copy(
                    status = VoiceSearchStatus.Error(
                        message = "Voice recognition couldn't start",
                        canUseSystemFallback = true,
                    ),
                    rmsDb = 0f,
                )
            }
            return
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, _state.value.locale.languageTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, _state.value.locale.languageTag)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
        }

        _state.update {
            it.copy(
                partialText = "",
                finalText = "",
                rmsDb = 0.05f,
                status = VoiceSearchStatus.Listening,
            )
        }

        runCatching {
            recognizer.startListening(intent)
            isListeningActive = true
        }.onFailure {
            isListeningActive = false
            _state.update {
                it.copy(
                    status = VoiceSearchStatus.Error(
                        message = "Couldn't start listening. Tap to retry",
                        canUseSystemFallback = true,
                    ),
                    rmsDb = 0f,
                )
            }
        }
    }

    fun stop() {
        isListeningActive = false
        speechRecognizer?.let { recognizer ->
            runCatching { recognizer.stopListening() }
            runCatching { recognizer.cancel() }
        }
        _state.update {
            it.copy(
                rmsDb = 0f,
                status = if (it.status is VoiceSearchStatus.Listening) VoiceSearchStatus.Idle else it.status,
            )
        }
    }

    fun destroy() {
        isListeningActive = false
        speechRecognizer?.let { recognizer ->
            runCatching { recognizer.cancel() }
            runCatching { recognizer.destroy() }
        }
        speechRecognizer = null
        _state.value = VoiceSearchState(locale = _state.value.locale)
    }
}
