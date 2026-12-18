package moe.rukamori.archivetune.kemo

import kotlinx.serialization.Serializable
import moe.rukamori.archivetune.constants.KemoDisplayMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@Serializable
data class KemoStepSpec(
    val f: Int = 0,
    val ms: Long = 200L,
    val dy: Int = 0,
    val flip: Boolean = false,
)

@Serializable
data class KemoAnimationSpec(
    val loop: Boolean = true,
    val steps: List<KemoStepSpec> = emptyList(),
)

@Serializable
data class KemoParticlesSpec(
    val file: String = "kemo_particles.png",
    val cell: Int = 16,
    val items: List<String> = emptyList(),
)

@Serializable
data class KemoSpec(
    val frameWidth: Int = 64,
    val frameHeight: Int = 96,
    val anchor: String = "bottomCenter",
    val facing: String = "right",
    val frames: Map<String, Int> = emptyMap(),
    val animations: Map<String, KemoAnimationSpec> = emptyMap(),
    val particles: KemoParticlesSpec = KemoParticlesSpec(),
)

enum class KemoState {
    IDLE,
    BLINK,
    HOP,
    DANCE,
    SLEEP,
    HAPPY,
    HELD,
}

data class KemoStateInputs(
    val mode: KemoDisplayMode = KemoDisplayMode.WHILE_MUSIC_PLAYS,
    val isDragging: Boolean = false,
    val activeOneShot: KemoState? = null,
    val isMusicPlaying: Boolean = false,
    val isSleepTimeoutReached: Boolean = false,
)

/**
 * Pure function determining the active KemoState with strict priority:
 * 1. Mode OFF: returns null (nothing composed/rendered)
 * 2. Held (while being dragged): returns [KemoState.HELD]
 * 3. One-shot animation (hop / happy / blink): returns [activeOneShot]
 * 4. Dance (music is playing): returns [KemoState.DANCE]
 * 5. Sleep (nothing playing for the sleep delay): returns [KemoState.SLEEP]
 * 6. Idle / Walk: returns [KemoState.IDLE]
 */
fun nextKemoState(inputs: KemoStateInputs): KemoState? {
    if (inputs.mode == KemoDisplayMode.OFF) return null
    if (inputs.isDragging) return KemoState.HELD
    if (inputs.activeOneShot != null) return inputs.activeOneShot
    if (inputs.isMusicPlaying) return KemoState.DANCE
    if (inputs.isSleepTimeoutReached) return KemoState.SLEEP
    return KemoState.IDLE
}

fun nextKemoState(
    mode: KemoDisplayMode = KemoDisplayMode.WHILE_MUSIC_PLAYS,
    isDragging: Boolean = false,
    activeOneShot: KemoState? = null,
    isMusicPlaying: Boolean = false,
    isSleepTimeoutReached: Boolean = false,
): KemoState? = nextKemoState(
    KemoStateInputs(
        mode = mode,
        isDragging = isDragging,
        activeOneShot = activeOneShot,
        isMusicPlaying = isMusicPlaying,
        isSleepTimeoutReached = isSleepTimeoutReached,
    ),
)

fun nextState(inputs: KemoStateInputs): KemoState? = nextKemoState(inputs)

fun nextState(
    mode: KemoDisplayMode = KemoDisplayMode.WHILE_MUSIC_PLAYS,
    isDragging: Boolean = false,
    activeOneShot: KemoState? = null,
    isMusicPlaying: Boolean = false,
    isSleepTimeoutReached: Boolean = false,
): KemoState? = nextKemoState(mode, isDragging, activeOneShot, isMusicPlaying, isSleepTimeoutReached)

data class KemoPhotoTransform(
    val dySpritePx: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val rotationDeg: Float = 0f,
    val alphaMultiplier: Float = 1f,
)

/**
 * Computes procedural squash-and-stretch, bounce, tilt, and sleepy dimming
 * so a user's custom photo mimics Kemo's animated actions across every state.
 */
fun computeKemoPhotoTransform(
    state: KemoState,
    animElapsedTimeMs: Long,
    totalAnimDurationMs: Long,
    facingLeft: Boolean,
    isDragging: Boolean,
    dragDeltaX: Float = 0f,
    canAnimate: Boolean = true,
): KemoPhotoTransform {
    if (!canAnimate) {
        return when {
            isDragging || state == KemoState.HELD -> KemoPhotoTransform(dySpritePx = -3f)
            state == KemoState.SLEEP -> KemoPhotoTransform(alphaMultiplier = 0.88f)
            else -> KemoPhotoTransform()
        }
    }

    if (isDragging || state == KemoState.HELD) {
        val tilt = (dragDeltaX * 0.8f).coerceIn(-18f, 18f)
        return KemoPhotoTransform(
            dySpritePx = -3f,
            rotationDeg = tilt,
        )
    }

    val safeElapsed = animElapsedTimeMs.coerceAtLeast(0L)
    return when (state) {
        KemoState.IDLE -> {
            val periodMs = 1800L
            val phase = ((safeElapsed % periodMs).toFloat() / periodMs) * (2f * PI.toFloat())
            val breath = sin(phase)
            KemoPhotoTransform(
                dySpritePx = -1.2f * ((breath + 1f) * 0.5f),
                scaleX = 1f - 0.02f * breath,
                scaleY = 1f + 0.03f * breath,
                rotationDeg = 1.5f * sin(phase * 0.5f),
            )
        }
        KemoState.BLINK -> {
            val duration = totalAnimDurationMs.coerceAtLeast(1L).toFloat()
            val p = (safeElapsed.toFloat() / duration).coerceIn(0f, 1f)
            val pulse = sin(PI.toFloat() * p)
            KemoPhotoTransform(
                dySpritePx = 1.5f * pulse,
                scaleX = 1f + 0.10f * pulse,
                scaleY = 1f - 0.18f * pulse,
            )
        }
        KemoState.HOP -> {
            val duration = totalAnimDurationMs.coerceAtLeast(1L).toFloat()
            val p = (safeElapsed.toFloat() / duration).coerceIn(0f, 1f)
            val jump = 4f * p * (1f - p)
            val stretch = sin(PI.toFloat() * p)
            val leanDir = if (facingLeft) -1f else 1f
            KemoPhotoTransform(
                dySpritePx = -10f * jump,
                scaleX = 1.05f - 0.09f * stretch,
                scaleY = 0.94f + 0.14f * stretch,
                rotationDeg = leanDir * 8f * jump,
            )
        }
        KemoState.DANCE -> {
            val duration = totalAnimDurationMs.coerceAtLeast(960L)
            val p = (safeElapsed % duration).toFloat() / duration.toFloat()
            val angle = 2f * PI.toFloat() * p
            val bounce = abs(sin(angle))
            val sway = sin(angle)
            KemoPhotoTransform(
                dySpritePx = -5.5f * bounce,
                scaleX = 1.05f - 0.08f * bounce,
                scaleY = 0.94f + 0.12f * bounce,
                rotationDeg = 10f * sway,
            )
        }
        KemoState.HAPPY -> {
            val duration = totalAnimDurationMs.coerceAtLeast(480L).toFloat()
            val p = (safeElapsed.toFloat() / duration).coerceIn(0f, 1f)
            val bounce = abs(sin(2f * PI.toFloat() * p))
            val wiggle = sin(4f * PI.toFloat() * p)
            KemoPhotoTransform(
                dySpritePx = -7f * bounce,
                scaleX = 1.05f - 0.08f * bounce,
                scaleY = 0.94f + 0.14f * bounce,
                rotationDeg = 11f * wiggle,
            )
        }
        KemoState.SLEEP -> {
            val periodMs = 2000L
            val phase = ((safeElapsed % periodMs).toFloat() / periodMs) * (2f * PI.toFloat())
            val breath = sin(phase)
            KemoPhotoTransform(
                dySpritePx = 1.5f + 1.2f * breath,
                scaleX = 1.03f - 0.02f * breath,
                scaleY = 0.95f + 0.025f * breath,
                rotationDeg = 8f + 2f * breath,
                alphaMultiplier = 0.88f,
            )
        }
        KemoState.HELD -> KemoPhotoTransform(dySpritePx = -3f)
    }
}
