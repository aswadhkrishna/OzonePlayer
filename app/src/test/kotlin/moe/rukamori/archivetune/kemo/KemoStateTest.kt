package moe.rukamori.archivetune.kemo

import moe.rukamori.archivetune.constants.KemoDisplayMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KemoStateTest {

    @Test
    fun musicPlayingAndNotDragged_returnsDance() {
        val state = nextKemoState(
            KemoStateInputs(
                mode = KemoDisplayMode.WHILE_MUSIC_PLAYS,
                isDragging = false,
                activeOneShot = null,
                isMusicPlaying = true,
                isSleepTimeoutReached = false,
            ),
        )
        assertEquals(KemoState.DANCE, state)

        // Also test nextState overload
        assertEquals(
            KemoState.DANCE,
            nextState(
                mode = KemoDisplayMode.WHILE_MUSIC_PLAYS,
                isDragging = false,
                activeOneShot = null,
                isMusicPlaying = true,
                isSleepTimeoutReached = false,
            ),
        )
    }

    @Test
    fun dragged_returnsHeld() {
        // Dragging takes priority over music playback
        val state = nextKemoState(
            KemoStateInputs(
                mode = KemoDisplayMode.WHILE_MUSIC_PLAYS,
                isDragging = true,
                activeOneShot = null,
                isMusicPlaying = true,
                isSleepTimeoutReached = false,
            ),
        )
        assertEquals(KemoState.HELD, state)

        // Dragging also takes priority over one-shot
        val stateDuringOneShot = nextKemoState(
            KemoStateInputs(
                mode = KemoDisplayMode.WHILE_MUSIC_PLAYS,
                isDragging = true,
                activeOneShot = KemoState.HOP,
                isMusicPlaying = true,
                isSleepTimeoutReached = false,
            ),
        )
        assertEquals(KemoState.HELD, stateDuringOneShot)
    }

    @Test
    fun droppedWhileMusicPlays_returnsHopThenDance() {
        // 1. On drop: isDragging is cleared, one-shot HOP begins
        val onDropState = nextKemoState(
            KemoStateInputs(
                mode = KemoDisplayMode.WHILE_MUSIC_PLAYS,
                isDragging = false,
                activeOneShot = KemoState.HOP,
                isMusicPlaying = true,
                isSleepTimeoutReached = false,
            ),
        )
        assertEquals(KemoState.HOP, onDropState)

        // 2. Once the one-shot HOP finishes (activeOneShot = null), transitions back to DANCE
        val afterHopState = nextKemoState(
            KemoStateInputs(
                mode = KemoDisplayMode.WHILE_MUSIC_PLAYS,
                isDragging = false,
                activeOneShot = null,
                isMusicPlaying = true,
                isSleepTimeoutReached = false,
            ),
        )
        assertEquals(KemoState.DANCE, afterHopState)
    }

    @Test
    fun musicStops_sleepsAfterDelay() {
        // 1. Music stops: before delay is reached -> IDLE (walk/idle)
        val beforeDelayState = nextKemoState(
            KemoStateInputs(
                mode = KemoDisplayMode.ALWAYS,
                isDragging = false,
                activeOneShot = null,
                isMusicPlaying = false,
                isSleepTimeoutReached = false,
            ),
        )
        assertEquals(KemoState.IDLE, beforeDelayState)

        // 2. After sleep delay is reached -> SLEEP
        val afterDelayState = nextKemoState(
            KemoStateInputs(
                mode = KemoDisplayMode.ALWAYS,
                isDragging = false,
                activeOneShot = null,
                isMusicPlaying = false,
                isSleepTimeoutReached = true,
            ),
        )
        assertEquals(KemoState.SLEEP, afterDelayState)
    }

    @Test
    fun modeOff_returnsNothing() {
        // Mode OFF always returns null (nothing composed or rendered)
        val state = nextKemoState(
            KemoStateInputs(
                mode = KemoDisplayMode.OFF,
                isDragging = false,
                activeOneShot = null,
                isMusicPlaying = true,
                isSleepTimeoutReached = false,
            ),
        )
        assertNull(state)

        // Even if dragged while off: still nothing
        val stateDragged = nextKemoState(
            KemoStateInputs(
                mode = KemoDisplayMode.OFF,
                isDragging = true,
                activeOneShot = null,
                isMusicPlaying = true,
                isSleepTimeoutReached = false,
            ),
        )
        assertNull(stateDragged)
    }

    @Test
    fun customPhotoTransform_hopLiftsAndLeansInDirection() {
        val midHopRight = computeKemoPhotoTransform(
            state = KemoState.HOP,
            animElapsedTimeMs = 185L,
            totalAnimDurationMs = 370L,
            facingLeft = false,
            isDragging = false,
        )
        assertTrue("Hop midpoint should lift upward", midHopRight.dySpritePx < -8f)
        assertTrue("Hopping right should lean positive", midHopRight.rotationDeg > 5f)
        assertTrue("Hopping should stretch vertically", midHopRight.scaleY > 1.0f)

        val midHopLeft = computeKemoPhotoTransform(
            state = KemoState.HOP,
            animElapsedTimeMs = 185L,
            totalAnimDurationMs = 370L,
            facingLeft = true,
            isDragging = false,
        )
        assertTrue("Hopping left should lean negative", midHopLeft.rotationDeg < -5f)
    }

    @Test
    fun customPhotoTransform_danceSwaysAndBouncesOnBeat() {
        val leftBeat = computeKemoPhotoTransform(
            state = KemoState.DANCE,
            animElapsedTimeMs = 240L,
            totalAnimDurationMs = 960L,
            facingLeft = false,
            isDragging = false,
        )
        val rightBeat = computeKemoPhotoTransform(
            state = KemoState.DANCE,
            animElapsedTimeMs = 720L,
            totalAnimDurationMs = 960L,
            facingLeft = false,
            isDragging = false,
        )
        assertTrue("Dance beat should bounce upward", leftBeat.dySpritePx < -4f)
        assertTrue("Dance should sway right on first half", leftBeat.rotationDeg > 5f)
        assertTrue("Dance should sway left on second half", rightBeat.rotationDeg < -5f)
    }

    @Test
    fun customPhotoTransform_blinkSquishesAndHeldTiltsWithDrag() {
        val blinkMid = computeKemoPhotoTransform(
            state = KemoState.BLINK,
            animElapsedTimeMs = 60L,
            totalAnimDurationMs = 120L,
            facingLeft = false,
            isDragging = false,
        )
        assertTrue("Blink should squish vertically", blinkMid.scaleY < 0.9f)
        assertTrue("Blink should widen horizontally", blinkMid.scaleX > 1.05f)

        val heldDragged = computeKemoPhotoTransform(
            state = KemoState.HELD,
            animElapsedTimeMs = 0L,
            totalAnimDurationMs = 480L,
            facingLeft = false,
            isDragging = true,
            dragDeltaX = 100f,
        )
        assertEquals(-3f, heldDragged.dySpritePx, 0.001f)
        assertEquals(18f, heldDragged.rotationDeg, 0.001f)
    }

    @Test
    fun customPhotoTransform_sleepDimsAndRespectsDisabledAnimations() {
        val sleep = computeKemoPhotoTransform(
            state = KemoState.SLEEP,
            animElapsedTimeMs = 500L,
            totalAnimDurationMs = 2000L,
            facingLeft = false,
            isDragging = false,
            canAnimate = true,
        )
        assertTrue("Sleep should dim slightly", sleep.alphaMultiplier < 1f)
        assertTrue("Sleep should tilt cozily", sleep.rotationDeg > 5f)

        val staticIdle = computeKemoPhotoTransform(
            state = KemoState.DANCE,
            animElapsedTimeMs = 240L,
            totalAnimDurationMs = 960L,
            facingLeft = false,
            isDragging = false,
            canAnimate = false,
        )
        assertEquals(0f, staticIdle.dySpritePx, 0.001f)
        assertEquals(1f, staticIdle.scaleX, 0.001f)
        assertEquals(0f, staticIdle.rotationDeg, 0.001f)
    }
}
