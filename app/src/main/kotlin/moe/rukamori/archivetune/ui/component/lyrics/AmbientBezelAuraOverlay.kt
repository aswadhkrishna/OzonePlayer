/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.component.lyrics

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlin.math.sin

internal val DefaultAuraIceBlue = Color(0xFF7DD3FC)
internal val DefaultAuraSoftViolet = Color(0xFFA78BFA)
internal val DefaultAuraPearlWhite = Color(0xFFF8FAFC)

/**
 * Reusable sweeping 4-edge ambient bezel aura overlay.
 *
 * Hugs all four edges and rounded corners of its container with a luminous
 * orbiting plasma/nebula ribbon while keeping the center canvas dark for high
 * typography contrast.
 *
 * Driven purely by an external monotonic [clockSeconds] value so pausing
 * playback smoothly coasts the orbit to a freeze at its exact angle without
 * resetting or running idle background frames.
 *
 * On Android 13+ (API 33+) uses a single lightweight AGSL [RuntimeShader]
 * with a rounded-box SDF for silky banding-free perimeter bloom; on older
 * Android versions (or if shader compile fails) falls back cleanly to a
 * layered Compose sweep-gradient rounded-rect stroke.
 */
@Composable
internal fun AmbientBezelAuraOverlay(
    clockSeconds: Float,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 0.dp,
    bloomDepth: Dp = 28.dp,
    intensity: Float = 1f,
    primaryColor: Color = DefaultAuraIceBlue,
    secondaryColor: Color = DefaultAuraSoftViolet,
    highlightColor: Color = DefaultAuraPearlWhite,
    accentTint: Color? = null,
) {
    val density = LocalDensity.current

    val resolvedPrimary =
        remember(primaryColor, accentTint) {
            blendRichAuraTint(primaryColor, accentTint, fraction = 0.18f)
        }
    val resolvedSecondary =
        remember(secondaryColor, accentTint) {
            blendRichAuraTint(secondaryColor, accentTint, fraction = 0.16f)
        }
    val resolvedHighlight =
        remember(highlightColor, accentTint) {
            blendRichAuraTint(highlightColor, accentTint, fraction = 0.08f)
        }

    val shaderHolder =
        remember {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                runCatching { AmbientBezelAuraShaderHolder() }.getOrNull()
            } else {
                null
            }
        }

    val clampedIntensity = intensity.coerceIn(0f, 1.5f)
    val cornerRadiusPx = with(density) { cornerRadius.toPx() }.coerceAtLeast(0f)
    val bloomPx = with(density) { bloomDepth.toPx() }.coerceAtLeast(8f)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shaderHolder != null) {
        Canvas(modifier = modifier.fillMaxSize()) {
            if (size.width <= 1f || size.height <= 1f || clampedIntensity <= 0.001f) return@Canvas
            val maxRadius = min(size.width, size.height) * 0.45f
            val effectiveRadius =
                if (cornerRadiusPx > 0.5f) {
                    cornerRadiusPx.coerceAtMost(maxRadius)
                } else {
                    with(density) { 26.dp.toPx() }.coerceAtMost(maxRadius)
                }
            val brush =
                shaderHolder.updateAndBuildBrush(
                    width = size.width,
                    height = size.height,
                    timeSeconds = clockSeconds,
                    cornerRadiusPx = effectiveRadius,
                    bloomPx = bloomPx,
                    intensity = clampedIntensity,
                    colorA = resolvedPrimary,
                    colorB = resolvedSecondary,
                    colorC = resolvedHighlight,
                )
            drawRect(brush = brush)
        }
    } else {
        // Clean Compose fallback for API < 33 (or shader compile failure).
        val wideStrokePx = with(density) { 26.dp.toPx() }
        val midStrokePx = with(density) { 12.dp.toPx() }
        val rimStrokePx = with(density) { 2.2.dp.toPx() }
        val wideStroke = remember(wideStrokePx) { Stroke(width = wideStrokePx) }
        val midStroke = remember(midStrokePx) { Stroke(width = midStrokePx) }
        val rimStroke = remember(rimStrokePx) { Stroke(width = rimStrokePx) }

        val sweepColors =
            remember(resolvedPrimary, resolvedSecondary, resolvedHighlight) {
                listOf(
                    resolvedPrimary.copy(alpha = 0.28f),
                    resolvedPrimary,
                    resolvedHighlight,
                    resolvedSecondary,
                    resolvedSecondary.copy(alpha = 0.22f),
                    resolvedPrimary.copy(alpha = 0.28f),
                )
            }

        Canvas(modifier = modifier.fillMaxSize()) {
            if (size.width <= 1f || size.height <= 1f || clampedIntensity <= 0.001f) return@Canvas
            val maxRadius = min(size.width, size.height) * 0.45f
            val effectiveRadius =
                if (cornerRadiusPx > 0.5f) {
                    cornerRadiusPx.coerceAtMost(maxRadius)
                } else {
                    with(density) { 24.dp.toPx() }.coerceAtMost(maxRadius)
                }
            val cr = CornerRadius(effectiveRadius, effectiveRadius)
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            val angleDeg = (clockSeconds * 34f) % 360f
            val breath = 0.90f + 0.10f * sin(clockSeconds * 0.95f)
            val effectiveIntensity = clampedIntensity * breath

            val brush = Brush.sweepGradient(colors = sweepColors, center = center)
            rotate(degrees = angleDeg, pivot = center) {
                drawRoundRect(
                    brush = brush,
                    topLeft = Offset.Zero,
                    size = size,
                    cornerRadius = cr,
                    alpha = (0.18f * effectiveIntensity).coerceIn(0f, 1f),
                    style = wideStroke,
                )
                drawRoundRect(
                    brush = brush,
                    topLeft = Offset(rimStrokePx * 0.5f, rimStrokePx * 0.5f),
                    size = Size(
                        (size.width - rimStrokePx).coerceAtLeast(1f),
                        (size.height - rimStrokePx).coerceAtLeast(1f),
                    ),
                    cornerRadius = cr,
                    alpha = (0.38f * effectiveIntensity).coerceIn(0f, 1f),
                    style = midStroke,
                )
                drawRoundRect(
                    brush = brush,
                    topLeft = Offset(1f, 1f),
                    size = Size(
                        (size.width - 2f).coerceAtLeast(1f),
                        (size.height - 2f).coerceAtLeast(1f),
                    ),
                    cornerRadius = cr,
                    alpha = (0.88f * effectiveIntensity).coerceIn(0f, 1f),
                    style = rimStroke,
                )
            }
        }
    }
}

private fun blendRichAuraTint(
    base: Color,
    accent: Color?,
    fraction: Float,
): Color {
    if (accent == null || accent.alpha <= 0.05f) return base
    // Keep luminance luminous so dark/muddy album colors never dull the bezel aura.
    val liftedAccent =
        if (accent.luminance() < 0.35f) {
            lerp(accent, Color.White, 0.45f)
        } else {
            accent
        }
    return lerp(base, liftedAccent.copy(alpha = 1f), fraction.coerceIn(0f, 0.35f))
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class AmbientBezelAuraShaderHolder {
    private val shader = RuntimeShader(AMBIENT_BEZEL_AURA_AGSL)
    private val shaderBrush = ShaderBrush(shader)

    fun updateAndBuildBrush(
        width: Float,
        height: Float,
        timeSeconds: Float,
        cornerRadiusPx: Float,
        bloomPx: Float,
        intensity: Float,
        colorA: Color,
        colorB: Color,
        colorC: Color,
    ): ShaderBrush {
        shader.setFloatUniform("uResolution", width, height)
        shader.setFloatUniform("uTime", timeSeconds)
        shader.setFloatUniform("uCornerRadius", cornerRadiusPx)
        shader.setFloatUniform("uBloomPx", bloomPx)
        shader.setFloatUniform("uIntensity", intensity)
        shader.setFloatUniform("uColorA", colorA.red, colorA.green, colorA.blue)
        shader.setFloatUniform("uColorB", colorB.red, colorB.green, colorB.blue)
        shader.setFloatUniform("uColorC", colorC.red, colorC.green, colorC.blue)
        return shaderBrush
    }
}

private const val AMBIENT_BEZEL_AURA_AGSL = """
uniform float2 uResolution;
uniform float uTime;
uniform float uCornerRadius;
uniform float uBloomPx;
uniform float uIntensity;
uniform float3 uColorA;
uniform float3 uColorB;
uniform float3 uColorC;

float roundedBoxSdf(float2 p, float2 halfSize, float radius) {
    float2 q = abs(p) - halfSize + float2(radius);
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
}

half4 main(float2 fragCoord) {
    float2 halfRes = uResolution * 0.5;
    float2 p = fragCoord - halfRes;
    float distToEdge = max(0.0, -roundedBoxSdf(p, halfRes, uCornerRadius));

    float normDist = distToEdge / max(uBloomPx, 1.0);
    // Razor-crisp white-hot outer edge rim (~1.8-2.5dp) + rich ice-blue/violet inward bloom.
    float rimHot = exp(-pow(distToEdge / 2.2, 2.0));
    float rimHalo = exp(-pow(normDist * 4.8, 2.0));
    float innerBloom = exp(-normDist * 2.1);

    // High-contrast traveling light arc orbiting all 4 rounded corners.
    float angle = atan(p.y, p.x);
    float orbit = angle - uTime * 0.58;
    float oppositeOrbit = angle - uTime * 0.58 + 3.14159265;
    float arcPrimary = pow(0.5 + 0.5 * sin(orbit), 2.4);
    float arcCounter = pow(0.5 + 0.5 * sin(oppositeOrbit * 1.0 + 0.8), 3.0);
    float whiteHotPeak = pow(0.5 + 0.5 * sin(orbit - 0.55), 5.0);
    float shimmer = 0.5 + 0.5 * sin(angle * 2.0 + uTime * 0.82);

    float colorMix = clamp(0.15 + 0.85 * (0.5 + 0.5 * sin(angle * 1.0 + uTime * 0.38)), 0.0, 1.0);
    float3 plasmaCol = mix(uColorA, uColorB, colorMix);
    float3 edgeCol = mix(plasmaCol, uColorC, clamp(whiteHotPeak * 0.92 + arcCounter * 0.25, 0.0, 1.0));

    float travelContrast = 0.28 + 0.72 * clamp(arcPrimary * 0.95 + arcCounter * 0.55 + shimmer * 0.14, 0.0, 1.25);
    float breath = 0.90 + 0.10 * sin(uTime * 1.05 + shimmer * 1.2);

    float rimAlpha = rimHot * (0.34 + 0.62 * whiteHotPeak + 0.24 * arcPrimary);
    float glowAlpha = (rimHalo * 0.42 + innerBloom * 0.26) * travelContrast;
    float alpha = (rimAlpha + glowAlpha) * breath * uIntensity;

    float cutoff = smoothstep(uBloomPx * 2.4, 0.0, distToEdge);
    alpha = clamp(alpha * cutoff, 0.0, 0.94);

    return half4(edgeCol * alpha, alpha);
}
"""
