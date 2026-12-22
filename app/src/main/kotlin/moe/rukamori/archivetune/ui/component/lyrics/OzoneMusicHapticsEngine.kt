/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.component.lyrics

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import moe.rukamori.archivetune.playback.OzoneAudioEnergySnapshot

internal enum class HapticProfile {
    SPACE_HEARTBEAT,
    IMPACT_SUBWOOFER,
}

/**
 * Hardware-aware, hold-only tactile music engine for the Dual-Engine Non-Lyrics Sanctuary.
 *
 * Uses [VibrationAttributes.USAGE_TOUCH] on API 33+ so OEM ROMs never silently mute beat haptics,
 * checks [Vibrator.hasAmplitudeControl] on one-shot fallbacks, and strictly fires ONLY while the
 * user actively holds a finger on the canvas (`isHolding && isPlaying && enabled`).
 */
internal class OzoneMusicHapticsController(
    context: Context,
    var enabled: Boolean,
) {
    private val vibrator: Vibrator? = resolveVibrator(context.applicationContext)
    private val hasHardwareVibrator: Boolean =
        try {
            vibrator?.hasVibrator() == true
        } catch (_: RuntimeException) {
            false
        }
    private val hasAmplitudeControl: Boolean =
        hasHardwareVibrator &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            try {
                vibrator?.hasAmplitudeControl() == true
            } catch (_: RuntimeException) {
                false
            }

    private val supportsThud: Boolean =
        hasHardwareVibrator &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            safeSupportsPrimitive(vibrator, VibrationEffect.Composition.PRIMITIVE_THUD)

    private val supportsClick: Boolean =
        hasHardwareVibrator &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            safeSupportsPrimitive(vibrator, VibrationEffect.Composition.PRIMITIVE_CLICK)

    private val supportsLowTick: Boolean =
        hasHardwareVibrator &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            safeSupportsPrimitive(vibrator, VibrationEffect.Composition.PRIMITIVE_LOW_TICK)

    private val supportsTick: Boolean =
        hasHardwareVibrator &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            safeSupportsPrimitive(vibrator, VibrationEffect.Composition.PRIMITIVE_TICK)

    // USAGE_TOUCH is never silently muted by OEM ROMs (unlike USAGE_MEDIA on Android 13–16).
    private val touchAttributes: Any? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            VibrationAttributes.Builder()
                .setUsage(VibrationAttributes.USAGE_TOUCH)
                .build()
        } else {
            null
        }

    private var lastKickCounter: Long = -1L
    private var lastHighCounter: Long = -1L
    private var lastThumpMs: Long = 0L
    private var lastTickMs: Long = 0L
    private var lastSwellMs: Long = 0L
    private var lastSustainedMs: Long = 0L
    private var lastFallbackPulseMs: Long = 0L
    private var prevSwellEnergy: Float = 0f

    fun onHoldEngaged(
        nowMs: Long,
        snapshot: OzoneAudioEnergySnapshot,
        view: View? = null,
    ) {
        if (!enabled) return
        lastKickCounter = snapshot.kickCounter
        lastHighCounter = snapshot.highCounter
        lastThumpMs = nowMs
        lastTickMs = 0L
        lastSwellMs = 0L
        lastSustainedMs = nowMs
        lastFallbackPulseMs = nowMs
        prevSwellEnergy = snapshot.subBass * 0.65f + snapshot.melodyEnergy * 0.45f

        if (!hasHardwareVibrator) {
            view?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            return
        }

        val fired =
            when {
                supportsThud && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                    perform(
                        VibrationEffect.startComposition()
                            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.72f)
                            .compose(),
                    )
                }
                supportsClick && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                    perform(
                        VibrationEffect.startComposition()
                            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.85f)
                            .compose(),
                    )
                }
                else -> performOneShot(22L, 190)
            }
        if (!fired) {
            view?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
    }

    /**
     * Evaluates a single frame while held & playing. Returns a `0f..1f` visual pulse intensity
     * whenever a tactile impulse fires so the fingertip contact ring stays in exact lock.
     */
    fun onAudioFrame(
        nowMs: Long,
        snapshot: OzoneAudioEnergySnapshot,
        profile: HapticProfile,
    ): Float {
        if (!enabled || !hasHardwareVibrator) return 0f

        if (!snapshot.isLive) {
            // Responsive fallback pulse (~650ms) when Bit-Perfect USB DAC bypass skips AudioProcessors.
            return if (nowMs - lastFallbackPulseMs >= 650L) {
                lastFallbackPulseMs = nowMs
                fireLowTickOrClick(scale = 0.56f, fallbackMs = 16L, fallbackAmp = 150)
                0.65f
            } else {
                0f
            }
        }

        if (lastKickCounter < 0L) {
            lastKickCounter = snapshot.kickCounter
            lastHighCounter = snapshot.highCounter
        }

        var pulseIntensity = 0f
        when (profile) {
            HapticProfile.SPACE_HEARTBEAT -> {
                if (snapshot.kickCounter != lastKickCounter && nowMs - lastThumpMs >= 165L) {
                    lastKickCounter = snapshot.kickCounter
                    lastThumpMs = nowMs
                    lastSustainedMs = nowMs
                    val scale = (0.55f + snapshot.subBass * 0.45f).coerceIn(0.55f, 1.0f)
                    val amp = (140f + snapshot.subBass * 100f).toInt().coerceIn(140, 240)
                    fireThump(scale = scale, fallbackMs = 18L, fallbackAmp = amp)
                    pulseIntensity = scale
                } else {
                    if (snapshot.kickCounter != lastKickCounter) {
                        lastKickCounter = snapshot.kickCounter
                    }
                    val swell = snapshot.subBass * 0.65f + snapshot.melodyEnergy * 0.45f
                    val surgeFired =
                        nowMs - lastThumpMs >= 220L &&
                            nowMs - lastSwellMs >= 280L &&
                            swell > 0.22f &&
                            (swell - prevSwellEnergy) > 0.022f
                    val sustainedFired =
                        !surgeFired &&
                            (snapshot.subBass > 0.35f || snapshot.melodyEnergy > 0.35f) &&
                            nowMs - lastSustainedMs >= 420L &&
                            nowMs - lastThumpMs >= 240L

                    if (surgeFired || sustainedFired) {
                        lastSwellMs = nowMs
                        lastSustainedMs = nowMs
                        val scale = (0.52f + swell * 0.48f).coerceIn(0.52f, 1.0f)
                        val amp = (105f + swell * 95f).toInt().coerceIn(105, 200)
                        fireLowTickOrClick(scale = scale, fallbackMs = 14L, fallbackAmp = amp)
                        pulseIntensity = scale * 0.90f
                    }
                    prevSwellEnergy = swell
                }
            }

            HapticProfile.IMPACT_SUBWOOFER -> {
                if (snapshot.kickCounter != lastKickCounter && nowMs - lastThumpMs >= 105L) {
                    lastKickCounter = snapshot.kickCounter
                    lastThumpMs = nowMs
                    lastSustainedMs = nowMs
                    val scale = (0.72f + snapshot.subBass * 0.28f).coerceIn(0.72f, 1.0f)
                    fireThump(scale = scale, fallbackMs = 24L, fallbackAmp = 245)
                    pulseIntensity = scale
                } else if (snapshot.kickCounter != lastKickCounter) {
                    lastKickCounter = snapshot.kickCounter
                }

                if (snapshot.highCounter != lastHighCounter) {
                    lastHighCounter = snapshot.highCounter
                    if (snapshot.highTransient > 0.34f &&
                        nowMs - lastThumpMs >= 50L &&
                        nowMs - lastTickMs >= 90L
                    ) {
                        lastTickMs = nowMs
                        val scale = (0.55f + snapshot.highTransient * 0.45f).coerceIn(0.55f, 1.0f)
                        fireCrispTickOrClick(scale = scale, fallbackMs = 12L, fallbackAmp = 175)
                        if (pulseIntensity < scale * 0.85f) {
                            pulseIntensity = scale * 0.85f
                        }
                    }
                }
            }
        }
        return pulseIntensity
    }

    fun onHoldReleased() {
        cancel()
    }

    fun cancel() {
        lastKickCounter = -1L
        lastHighCounter = -1L
        lastThumpMs = 0L
        lastTickMs = 0L
        lastSwellMs = 0L
        lastSustainedMs = 0L
        prevSwellEnergy = 0f
        if (!hasHardwareVibrator) return
        try {
            vibrator?.cancel()
        } catch (_: SecurityException) {
            // Ignored on restricted OEM ROMs.
        } catch (_: RuntimeException) {
            // Ignored defensively.
        }
    }

    private fun fireThump(scale: Float, fallbackMs: Long, fallbackAmp: Int) {
        if (supportsThud && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val effect =
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, scale)
                    .compose()
            perform(effect)
        } else if (supportsClick && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val effect =
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, scale)
                    .compose()
            perform(effect)
        } else {
            performOneShot(fallbackMs, fallbackAmp)
        }
    }

    private fun fireLowTickOrClick(scale: Float, fallbackMs: Long, fallbackAmp: Int) {
        if (supportsLowTick && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val effect =
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, scale)
                    .compose()
            perform(effect)
        } else if (supportsClick && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val effect =
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, scale)
                    .compose()
            perform(effect)
        } else {
            performOneShot(fallbackMs, fallbackAmp)
        }
    }

    private fun fireCrispTickOrClick(scale: Float, fallbackMs: Long, fallbackAmp: Int) {
        if (supportsClick && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val effect =
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, scale)
                    .compose()
            perform(effect)
        } else if (supportsTick && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val effect =
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, scale)
                    .compose()
            perform(effect)
        } else {
            performOneShot(fallbackMs, fallbackAmp)
        }
    }

    private fun performOneShot(durationMs: Long, amplitude: Int): Boolean {
        val safeMs = durationMs.coerceIn(8L, 28L)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val safeAmp = if (hasAmplitudeControl) amplitude.coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE
            perform(VibrationEffect.createOneShot(safeMs, safeAmp))
        } else {
            performLegacy(safeMs)
        }
    }

    private fun perform(effect: VibrationEffect): Boolean =
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && touchAttributes is VibrationAttributes) {
                vibrator?.vibrate(effect, touchAttributes)
            } else {
                vibrator?.vibrate(effect)
            }
            true
        } catch (_: SecurityException) {
            false
        } catch (_: RuntimeException) {
            false
        }

    @Suppress("DEPRECATION")
    private fun performLegacy(durationMs: Long): Boolean =
        try {
            vibrator?.vibrate(durationMs)
            true
        } catch (_: SecurityException) {
            false
        } catch (_: RuntimeException) {
            false
        }

    private companion object {
        fun resolveVibrator(context: Context): Vibrator? =
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    context.getSystemService(VibratorManager::class.java)?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
            } catch (_: RuntimeException) {
                null
            }

        fun safeSupportsPrimitive(vibrator: Vibrator?, primitiveId: Int): Boolean =
            try {
                if (vibrator != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    vibrator.areAllPrimitivesSupported(primitiveId)
                } else {
                    false
                }
            } catch (_: RuntimeException) {
                false
            }
    }
}

@Composable
internal fun rememberMusicHapticsController(enabled: Boolean): OzoneMusicHapticsController {
    val context = LocalContext.current
    val controller = remember(context) { OzoneMusicHapticsController(context, enabled) }
    controller.enabled = enabled
    DisposableEffect(controller, enabled) {
        if (!enabled) controller.cancel()
        onDispose { controller.cancel() }
    }
    return controller
}
