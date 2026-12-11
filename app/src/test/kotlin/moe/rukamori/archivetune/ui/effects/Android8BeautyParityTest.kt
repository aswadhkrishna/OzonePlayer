/*
 * Ozone Player (2026)
 * Unit tests for Android 8+ (API 26-32) software shader & ripple parity helpers.
 * GPL-3.0 License
 */

package moe.rukamori.archivetune.ui.effects

import moe.rukamori.archivetune.home.effects.renderLavaMetaballPixels
import moe.rukamori.archivetune.ui.player.player_0.WAVE_AMP_PX
import moe.rukamori.archivetune.ui.player.player_0.WAVE_LEN_PX
import moe.rukamori.archivetune.ui.player.player_0.computeRippleDisplacement
import moe.rukamori.archivetune.ui.screens.settings.account.header.renderAvatarGlowPixels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Android8BeautyParityTest {

    @Test
    fun lavaMetaballRenderer_rendersBlobCoreAndRespectsZeroAlpha() {
        val w = 32
        val h = 32
        val pixels = IntArray(w * h)
        val bx = floatArrayOf(16f)
        val by = floatArrayOf(16f)
        val br2 = floatArrayOf(36f)
        val invStretchSq = floatArrayOf(1f)
        val cr = floatArrayOf(1f)
        val cg = floatArrayOf(0.4f)
        val cb = floatArrayOf(0.2f)

        renderLavaMetaballPixels(
            pixels = pixels,
            width = w,
            height = h,
            bx = bx,
            by = by,
            br2 = br2,
            invStretchSq = invStretchSq,
            cr = cr,
            cg = cg,
            cb = cb,
            alpha = 0.5f,
        )

        val centerAlpha = (pixels[16 * w + 16] ushr 24) and 0xFF
        val cornerAlpha = (pixels[0] ushr 24) and 0xFF
        assertTrue("Expected visible alpha at blob center", centerAlpha > 100)
        assertEquals("Expected transparent alpha far from blob", 0, cornerAlpha)

        renderLavaMetaballPixels(
            pixels = pixels,
            width = w,
            height = h,
            bx = bx,
            by = by,
            br2 = br2,
            invStretchSq = invStretchSq,
            cr = cr,
            cg = cg,
            cb = cb,
            alpha = 0f,
        )
        assertEquals(0, (pixels[16 * w + 16] ushr 24) and 0xFF)
    }

    @Test
    fun avatarGlowRenderer_producesTopGlowAndFadesAtBottom() {
        val w = 32
        val h = 32
        val pixels = IntArray(w * h)

        renderAvatarGlowPixels(
            pixels = pixels,
            width = w,
            height = h,
            time = 0.75f,
            baseR = 42,
            baseG = 171,
            baseB = 238,
            sampler = null,
        )

        val topCenterAlpha = (pixels[7 * w + 16] ushr 24) and 0xFF
        val bottomAlpha = (pixels[30 * w + 16] ushr 24) and 0xFF
        assertTrue("Expected visible warped glow near dome center", topCenterAlpha > 40)
        assertEquals("Expected smooth fade-out below FADE_END", 0, bottomAlpha)
    }

    @Test
    fun rippleDisplacement_returnsZeroAtBoundsAndDisplacesAtWavefront() {
        val atStart = computeRippleDisplacement(
            px = 250f,
            py = 200f,
            width = 1000f,
            height = 1000f,
            originX = 200f,
            originY = 200f,
            progress = 0f,
            directionSign = 1f,
            amp = WAVE_AMP_PX,
            waveLen = WAVE_LEN_PX,
        )
        assertEquals(0f, atStart.first, 0.0001f)
        assertEquals(0f, atStart.second, 0.0001f)

        val atEnd = computeRippleDisplacement(
            px = 250f,
            py = 200f,
            width = 1000f,
            height = 1000f,
            originX = 200f,
            originY = 200f,
            progress = 1f,
            directionSign = 1f,
            amp = WAVE_AMP_PX,
            waveLen = WAVE_LEN_PX,
        )
        assertEquals(0f, atEnd.first, 0.0001f)
        assertEquals(0f, atEnd.second, 0.0001f)

        // With originX=200, dir=+1, progress=0.4: center=(300,200), front=220; sample near wavefront crest
        val atWavefront = computeRippleDisplacement(
            px = 542f,
            py = 200f,
            width = 1000f,
            height = 1000f,
            originX = 200f,
            originY = 200f,
            progress = 0.4f,
            directionSign = 1f,
            amp = WAVE_AMP_PX,
            waveLen = WAVE_LEN_PX,
        )
        assertTrue("Expected non-zero horizontal wave displacement", kotlin.math.abs(atWavefront.first) > 0.5f)
        assertEquals(0f, atWavefront.second, 0.0001f)
    }
}
