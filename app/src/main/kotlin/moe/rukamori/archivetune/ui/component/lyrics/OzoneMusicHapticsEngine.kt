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
 * Strictly zero passive background vibration: callers invoke [onAudioFrame] ONLY while the user
 * actively holds a finger on the canvas (`isHolding && isPlaying && enabled`), and invoke
 * [onHoldReleased] / [cancel] immediately on release, pause, or unmount.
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

    private val supportsThud: Boolean =
        hasHardwareVibrator &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            safeSupportsPrimitive(vibrator, VibrationEffect.Composition.PRIMITIVE_THUD)

    private val supportsLowTick: Boolean =
        hasHardwareVibrator &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            safeSupportsPrimitive(vibrator, VibrationEffect.Composition.PRIMITIVE_LOW_TICK)

    private val supportsTick: Boolean =
        hasHardwareVibrator &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            safeSupportsPrimitive(vibrator, VibrationEffect.Composition.PRIMITIVE_TICK)

    private val mediaAttributes: Any? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            VibrationAttributes.Builder()
                .setUsage(VibrationAttributes.USAGE_MEDIA)
                .build()
        } else {
            null
        }

    private var lastKickCounter: Long = -1L
    private var lastHighCounter: Long = -1L
    private var lastThumpMs: Long = 0L
    private var lastTickMs: Long = 0L
    private var lastSwellMs: Long = 0L
    private var lastFallbackPulseMs: Long = 0L
    private var prevSwellEnergy: Float = 0f

    fun onHoldEngaged(nowMs: Long, snapshot: OzoneAudioEnergySnapshot) {
        if (!enabled || !hasHardwareVibrator) return
        // Seed counters so we only fire on NEW beats after hold engagement.
        lastKickCounter = snapshot.kickCounter
        lastHighCounter = snapshot.highCounter
        lastThumpMs = 0L
        lastTickMs = 0L
        lastSwellMs = 0L
        lastFallbackPulseMs = nowMs
        prevSwellEnergy = snapshot.subBass * 0.65f + snapshot.melodyEnergy * 0.45f

        fireLowTick(scale = 0.28f, fallbackMs = 10L, fallbackAmp = 48)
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
            // Calm breathing low-tick fallback when Bit-Perfect USB DAC bypass skips AudioProcessors.
            return if (nowMs - lastFallbackPulseMs >= 900L) {
                lastFallbackPulseMs = nowMs
                fireLowTick(scale = 0.26f, fallbackMs = 10L, fallbackAmp = 44)
                0.55f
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
                if (snapshot.kickCounter != lastKickCounter && nowMs - lastThumpMs >= 185L) {
                    lastKickCounter = snapshot.kickCounter
                    lastThumpMs = nowMs
                    val scale = (0.28f + snapshot.subBass * 0.40f).coerceIn(0.28f, 0.68f)
                    val amp = (70f + snapshot.subBass * 65f).toInt().coerceIn(70, 135)
                    fireThump(scale = scale, fallbackMs = 14L, fallbackAmp = amp)
                    pulseIntensity = scale
                } else {
                    if (snapshot.kickCounter != lastKickCounter) {
                        lastKickCounter = snapshot.kickCounter
                    }
                    val swell = snapshot.subBass * 0.65f + snapshot.melodyEnergy * 0.45f
                    if (nowMs - lastThumpMs >= 260L &&
                        nowMs - lastSwellMs >= 320L &&
                        swell > 0.34f &&
                        (swell - prevSwellEnergy) > 0.045f
                    ) {
                        lastSwellMs = nowMs
                        val scale = (0.20f + swell * 0.28f).coerceIn(0.20f, 0.48f)
                        val amp = (40f + swell * 38f).toInt().coerceIn(40, 78)
                        fireLowTick(scale = scale, fallbackMs = 10L, fallbackAmp = amp)
                        pulseIntensity = scale * 0.85f
                    }
                    prevSwellEnergy = swell
                }
            }

            HapticProfile.IMPACT_SUBWOOFER -> {
                if (snapshot.kickCounter != lastKickCounter && nowMs - lastThumpMs >= 115L) {
                    lastKickCounter = snapshot.kickCounter
                    lastThumpMs = nowMs
                    val scale = (0.50f + snapshot.subBass * 0.50f).coerceIn(0.50f, 1.0f)
                    val amp = (140f + snapshot.subBass * 95f).toInt().coerceIn(140, 235)
                    fireThump(scale = scale, fallbackMs = 16L, fallbackAmp = amp)
                    pulseIntensity = scale
                } else if (snapshot.kickCounter != lastKickCounter) {
                    lastKickCounter = snapshot.kickCounter
                }

                if (snapshot.highCounter != lastHighCounter) {
                    lastHighCounter = snapshot.highCounter
                    if (snapshot.highTransient > 0.42f &&
                        nowMs - lastThumpMs >= 55L &&
                        nowMs - lastTickMs >= 95L
                    ) {
                        lastTickMs = nowMs
                        val scale = (0.24f + snapshot.highTransient * 0.24f).coerceIn(0.24f, 0.48f)
                        val amp = (55f + snapshot.highTransient * 40f).toInt().coerceIn(55, 95)
                        fireCrispTick(scale = scale, fallbackMs = 8L, fallbackAmp = amp)
                        if (pulseIntensity < scale * 0.8f) {
                            pulseIntensity = scale * 0.8f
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
        } else if (supportsLowTick && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val effect =
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, scale.coerceAtMost(0.85f))
                    .compose()
            perform(effect)
        } else {
            performOneShot(fallbackMs, fallbackAmp)
        }
    }

    private fun fireLowTick(scale: Float, fallbackMs: Long, fallbackAmp: Int) {
        if (supportsLowTick && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val effect =
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, scale)
                    .compose()
            perform(effect)
        } else if (supportsTick && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val effect =
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, scale * 0.85f)
                    .compose()
            perform(effect)
        } else {
            performOneShot(fallbackMs, fallbackAmp)
        }
    }

    private fun fireCrispTick(scale: Float, fallbackMs: Long, fallbackAmp: Int) {
        if (supportsTick && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val effect =
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, scale)
                    .compose()
            perform(effect)
        } else {
            performOneShot(fallbackMs, fallbackAmp)
        }
    }

    private fun performOneShot(durationMs: Long, amplitude: Int) {
        val safeMs = durationMs.coerceIn(6L, 18L)
        val effect =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                VibrationEffect.createOneShot(safeMs, amplitude.coerceIn(1, 255))
            } else {
                @Suppress("DEPRECATION")
                performLegacy(safeMs)
                return
            }
        perform(effect)
    }

    private fun perform(effect: VibrationEffect) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && mediaAttributes is VibrationAttributes) {
                vibrator?.vibrate(effect, mediaAttributes)
            } else {
                vibrator?.vibrate(effect)
            }
        } catch (_: SecurityException) {
            // Ignored on restricted OEM ROMs.
        } catch (_: RuntimeException) {
            // Ignored defensively.
        }
    }

    @Suppress("DEPRECATION")
    private fun performLegacy(durationMs: Long) {
        try {
            vibrator?.vibrate(durationMs)
        } catch (_: SecurityException) {
            // Ignored.
        } catch (_: RuntimeException) {
            // Ignored.
        }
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
