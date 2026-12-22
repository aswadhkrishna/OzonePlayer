/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.component.lyrics

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeSyllable
import kotlin.math.abs
import kotlin.math.pow

private val GlitchCyanGhost = Color(0xFF00F0FF)
private val GlitchCrimsonGhost = Color(0xFFFF1744)

/**
 * Computes continuous non-linear glitch power from ear-synced audio energy.
 * Quiet/calm passages stay cleanly at 0f (zero jitter, zero slices, crisp text).
 */
internal fun computeBeatGlitchPower(
    beatImpact: Float,
    highBurst: Float,
): Float {
    val rawPower = ((beatImpact - 0.14f) / 0.86f).coerceIn(0f, 1f)
    return (rawPower.pow(1.30f) + highBurst.coerceIn(0f, 1f) * 0.42f).coerceIn(0f, 1f)
}

private fun glitchHash(seed: Int): Float {
    var x = seed * 374761393 + 668265263
    x = (x xor (x ushr 13)) * 1274126177
    val v = (x xor (x ushr 16)) and 0x7FFFFFFF
    return (v.toFloat() / 0x7FFFFFFF.toFloat()) * 2f - 1f
}

/**
 * Reusable intensity-scaled glitch text modifier (zero allocations, all Android APIs).
 * Works cleanly across Latin, Malayalam, Japanese, Korean, and Romanized scripts.
 */
internal fun Modifier.beatGlitchEffect(
    glitchPower: Float,
    highBurst: Float,
    impactFlash: Float,
    recoilSign: Float,
    glitchTick: Int,
    accentColor: Color = GlitchCrimsonGhost,
): Modifier {
    val p = glitchPower.coerceIn(0f, 1f)
    if (p < 0.04f && impactFlash < 0.15f) return this

    val cyanTint = GlitchCyanGhost
    val rightTint = if (accentColor.alpha > 0.1f) accentColor else GlitchCrimsonGhost
    return this
        .graphicsLayer {
            scaleX = 1.0f + p * 0.095f
            scaleY = 1.0f + p * 0.095f
            rotationZ = recoilSign * p * 1.9f
            translationY = -p * 3.dp.toPx()
        }
        .drawWithContent {
            val w = size.width
            val h = size.height
            if (w <= 1f || h <= 1f) {
                drawContent()
                return@drawWithContent
            }

            // Intensity-scaled RGB chromatic split ghosts (cyan left, crimson/accent right).
            if (p >= 0.04f) {
                val splitPx = p * 10.dp.toPx()
                val vShift = p * 2.dp.toPx()
                val ghostAlpha = (p * 0.68f).coerceIn(0f, 0.72f)

                translate(left = -splitPx, top = -vShift) {
                    drawRect(
                        color = cyanTint.copy(alpha = ghostAlpha * 0.18f),
                        topLeft = Offset(0f, h * 0.25f),
                        size = Size(w, (1.5.dp.toPx()).coerceAtLeast(1f)),
                    )
                }
                translate(left = splitPx, top = vShift) {
                    drawRect(
                        color = rightTint.copy(alpha = ghostAlpha * 0.18f),
                        topLeft = Offset(0f, h * 0.72f),
                        size = Size(w, (1.5.dp.toPx()).coerceAtLeast(1f)),
                    )
                }
            }

            // Dynamic 4-strip horizontal slice-tear bands on medium-to-strong beats.
            if (p >= 0.22f) {
                val stripH = h * 0.25f
                val maxTearPx = p * 16.dp.toPx()
                for (s in 0..3) {
                    val hVal = glitchHash(glitchTick * 31 + s * 17)
                    val threshold = if (p > 0.65f) 0.18f else 0.48f
                    val offsetX = if (abs(hVal) > threshold) hVal * maxTearPx else 0f
                    val yTop = s * stripH
                    val yBot = if (s == 3) h else yTop + stripH
                    clipRect(left = -maxTearPx * 1.4f, top = yTop, right = w + maxTearPx * 1.4f, bottom = yBot) {
                        translate(left = offsetX, top = 0f) {
                            this@drawWithContent.drawContent()
                        }
                    }
                }
            } else {
                drawContent()
            }

            // Snare / vocal chop razor cut-lines slicing cleanly across active lyrics.
            if (highBurst > 0.42f) {
                val cutAlpha = ((highBurst - 0.42f) / 0.58f).coerceIn(0f, 1f) * 0.85f
                val cutStroke = 1.dp.toPx().coerceAtLeast(1f)
                val y1 = h * (0.28f + 0.16f * glitchHash(glitchTick * 13 + 3))
                drawRect(
                    color = Color.White.copy(alpha = cutAlpha),
                    topLeft = Offset(-4.dp.toPx(), y1),
                    size = Size(w + 8.dp.toPx(), cutStroke),
                )
                if (highBurst > 0.72f) {
                    val y2 = h * (0.68f + 0.14f * glitchHash(glitchTick * 19 + 7))
                    drawRect(
                        color = cyanTint.copy(alpha = cutAlpha * 0.85f),
                        topLeft = Offset(-4.dp.toPx(), y2),
                        size = Size(w + 8.dp.toPx(), cutStroke),
                    )
                }
            }

            // Rare Sakuga impact frame pure-white luminance bloom.
            if (impactFlash > 0.15f) {
                drawRect(
                    color = Color.White.copy(alpha = (impactFlash * 0.28f).coerceIn(0f, 0.30f)),
                    topLeft = Offset.Zero,
                    size = size,
                )
            }
        }
}

/**
 * Beat-intensity-scaled glitch lyric typography with real-time RGB split ghosts,
 * 4-strip horizontal slice tears, optional word-by-word highlight, and Sakuga flash.
 */
@Composable
internal fun BeatGlitchLyricsText(
    text: String,
    currentPositionMs: Long,
    beatImpact: Float,
    highBurst: Float,
    impactFlash: Float,
    textStyle: TextStyle,
    baseColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier,
    words: List<KaraokeSyllable>? = null,
    recoilSign: Float = 1f,
    glitchTick: Int = 0,
    textAlign: TextAlign = TextAlign.Center,
    maxLines: Int = 6,
) {
    val density = LocalDensity.current
    val glitchPower = computeBeatGlitchPower(beatImpact, highBurst)
    val splitPx = with(density) { (glitchPower * 10f).dp.toPx() }
    val vShiftPx = with(density) { (glitchPower * 2f).dp.toPx() }
    val ghostAlpha = (glitchPower * 0.68f).coerceIn(0f, 0.72f)

    val annotated: AnnotatedString =
        remember(text, words, currentPositionMs, baseColor, accentColor, impactFlash) {
            if (words.isNullOrEmpty()) {
                AnnotatedString(text)
            } else {
                buildAnnotatedString {
                    for (syl in words) {
                        val isActive = currentPositionMs >= syl.start && currentPositionMs <= syl.end + 120L
                        val isPast = currentPositionMs > syl.end + 120L
                        val col =
                            when {
                                impactFlash > 0.15f -> Color.White
                                isActive -> Color.White
                                isPast -> baseColor.copy(alpha = 0.88f)
                                else -> baseColor.copy(alpha = 0.44f)
                            }
                        pushStyle(SpanStyle(color = col))
                        append(syl.content)
                        pop()
                    }
                }
            }
        }

    val mainColor = if (impactFlash > 0.15f) Color.White else baseColor

    androidx.compose.foundation.layout.Box(
        modifier = modifier,
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        // Left Cyan & Right Crimson/Accent RGB chromatic split ghosts (strictly scaled to glitchPower).
        if (glitchPower >= 0.04f) {
            Text(
                text = text,
                style = textStyle,
                color = GlitchCyanGhost.copy(alpha = ghostAlpha),
                textAlign = textAlign,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
                modifier =
                    Modifier.graphicsLayer {
                        translationX = -splitPx
                        translationY = -vShiftPx
                        scaleX = 1.0f + glitchPower * 0.095f
                        scaleY = 1.0f + glitchPower * 0.095f
                        rotationZ = recoilSign * glitchPower * 1.9f
                    },
            )
            Text(
                text = text,
                style = textStyle,
                color = accentColor.copy(alpha = ghostAlpha),
                textAlign = textAlign,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
                modifier =
                    Modifier.graphicsLayer {
                        translationX = splitPx
                        translationY = vShiftPx
                        scaleX = 1.0f + glitchPower * 0.095f
                        scaleY = 1.0f + glitchPower * 0.095f
                        rotationZ = recoilSign * glitchPower * 1.9f
                    },
            )
        }

        // Foreground sliced glitch text layer.
        Text(
            text = annotated,
            style = textStyle,
            color = mainColor,
            textAlign = textAlign,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier =
                Modifier.beatGlitchEffect(
                    glitchPower = glitchPower,
                    highBurst = highBurst,
                    impactFlash = impactFlash,
                    recoilSign = recoilSign,
                    glitchTick = glitchTick,
                    accentColor = accentColor,
                ),
        )
    }
}
