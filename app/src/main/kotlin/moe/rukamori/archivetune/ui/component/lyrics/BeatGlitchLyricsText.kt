/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.component.lyrics

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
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

private val AuraSilverGhost = Color(0xFFE4E8F0)

internal fun detectIsBluetoothAudioOutput(context: Context): Boolean =
    try {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val devices = am?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
        devices.any { dev ->
            val t = dev.type
            t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && t == AudioDeviceInfo.TYPE_BLE_HEADSET) ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && t == AudioDeviceInfo.TYPE_BLE_SPEAKER)
        }
    } catch (_: RuntimeException) {
        false
    }

@Composable
internal fun rememberIsBluetoothAudioOutput(): Boolean {
    val context = LocalContext.current
    var isBluetoothOutput by remember(context) {
        mutableStateOf(detectIsBluetoothAudioOutput(context))
    }
    DisposableEffect(context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val callback =
            if (am != null) {
                object : AudioDeviceCallback() {
                    override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                        isBluetoothOutput = detectIsBluetoothAudioOutput(context)
                    }

                    override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                        isBluetoothOutput = detectIsBluetoothAudioOutput(context)
                    }
                }
            } else {
                null
            }
        if (am != null && callback != null) {
            am.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        }
        onDispose {
            if (am != null && callback != null) {
                runCatching { am.unregisterAudioDeviceCallback(callback) }
            }
        }
    }
    return isBluetoothOutput
}

/**
 * Pure non-rainbow Aura glitch power derived from ear-synced subwoofer beat energy.
 * Quiet/weak passages (< 0.06f) stay 100% razor-sharp with zero jitter or slice tears.
 */
internal fun computeBeatGlitchPower(
    beatImpact: Float,
    highBurst: Float,
): Float {
    val rawPower = ((beatImpact - 0.10f) / 0.90f).coerceIn(0f, 1f)
    return (rawPower.pow(1.20f) + highBurst.coerceIn(0f, 1f) * 0.44f).coerceIn(0f, 1f)
}

private fun glitchHash(seed: Int): Float {
    var x = seed * 374761393 + 668265263
    x = (x xor (x ushr 13)) * 1274126177
    val v = (x xor (x ushr 16)) and 0x7FFFFFFF
    return (v.toFloat() / 0x7FFFFFFF.toFloat()) * 2f - 1f
}

/**
 * Pure monochrome Aura Glitch + Subwoofer beat-thump modifier (ZERO rainbow colors!).
 * Applies springy beat scale, subtle micro-shake on hard kicks, and 4-strip horizontal
 * slice-tear bands stepped via [glitchTick] (~34ms). Works on ALL scripts & API levels.
 */
internal fun Modifier.beatGlitchEffect(
    glitchPower: Float,
    beatImpact: Float,
    recoilSign: Float,
    glitchTick: Int,
): Modifier {
    val p = glitchPower.coerceIn(0f, 1f)
    val impact = beatImpact.coerceIn(0f, 1f)
    if (p < 0.06f && impact < 0.06f) return this

    return this
        .graphicsLayer {
            val scale = 1.0f + impact * 0.14f
            scaleX = scale
            scaleY = scale
            if (impact > 0.30f) {
                val shake = ((impact - 0.30f) / 0.70f) * 4.5.dp.toPx()
                translationX = recoilSign * shake
                translationY = -shake * 0.45f
            }
        }
        .drawWithContent {
            val w = size.width
            val h = size.height
            if (w <= 1f || h <= 1f) {
                drawContent()
                return@drawWithContent
            }

            if (p >= 0.14f) {
                val stripH = h * 0.25f
                val maxTearPx = p * 16.dp.toPx()
                for (s in 0..3) {
                    val hVal = glitchHash(glitchTick * 31 + s * 17)
                    val threshold = if (p > 0.56f) 0.14f else 0.40f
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

            // Clean monochrome Aura exposure pop on strong hits (zero rainbow).
            if (p > 0.50f) {
                drawRect(
                    color = Color.White.copy(alpha = ((p - 0.50f) / 0.50f).coerceIn(0f, 1f) * 0.14f),
                )
            }
        }
}

/**
 * Beat-intensity-scaled monochrome Aura glitch lyric typography with pure white/silver
 * ghost echoes, 4-strip horizontal slice tears, subwoofer beat scale-thump, and optional
 * word-by-word highlight. Zero cyan/red rainbow colors.
 */
@Composable
internal fun BeatGlitchLyricsText(
    text: String,
    currentPositionMs: Long,
    beatImpact: Float,
    highBurst: Float,
    textStyle: TextStyle,
    baseColor: Color,
    modifier: Modifier = Modifier,
    words: List<KaraokeSyllable>? = null,
    recoilSign: Float = 1f,
    glitchTick: Int = 0,
    glitchPowerOverride: Float? = null,
    textAlign: TextAlign = TextAlign.Center,
    maxLines: Int = 6,
) {
    val density = LocalDensity.current
    val impact = beatImpact.coerceIn(0f, 1f)
    val glitchPower = (glitchPowerOverride ?: computeBeatGlitchPower(impact, highBurst)).coerceIn(0f, 1f)
    val ghostShiftPx = with(density) { (glitchPower * 8.5f).dp.toPx() }
    val ghostAlpha = (glitchPower * 0.36f).coerceIn(0f, 0.38f)
    val shakePx = if (impact > 0.30f) with(density) { (((impact - 0.30f) / 0.70f) * 4.5f).dp.toPx() } else 0f
    val mainColor = if (glitchPower > 0.50f) Color.White else baseColor

    val annotated: AnnotatedString =
        remember(text, words, currentPositionMs, mainColor) {
            if (words.isNullOrEmpty()) {
                AnnotatedString(text)
            } else {
                buildAnnotatedString {
                    for (syl in words) {
                        val isActive = currentPositionMs >= syl.start && currentPositionMs <= syl.end + 120L
                        val isPast = currentPositionMs > syl.end + 120L
                        val col =
                            when {
                                isActive -> Color.White
                                isPast -> mainColor.copy(alpha = 0.88f)
                                else -> mainColor.copy(alpha = 0.44f)
                            }
                        pushStyle(SpanStyle(color = col))
                        append(syl.content)
                        pop()
                    }
                }
            }
        }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        // Pure monochrome white / cool-silver translucent Aura ghost echoes (ZERO rainbow!).
        if (glitchPower >= 0.06f) {
            Text(
                text = text,
                style = textStyle,
                color = Color.White.copy(alpha = ghostAlpha),
                textAlign = textAlign,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
                modifier =
                    Modifier.graphicsLayer {
                        val scale = 1.0f + impact * 0.14f
                        scaleX = scale
                        scaleY = scale
                        translationX = -ghostShiftPx + recoilSign * shakePx
                        translationY = -shakePx * 0.45f
                    },
            )
            Text(
                text = text,
                style = textStyle,
                color = AuraSilverGhost.copy(alpha = ghostAlpha * 0.85f),
                textAlign = textAlign,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
                modifier =
                    Modifier.graphicsLayer {
                        val scale = 1.0f + impact * 0.14f
                        scaleX = scale
                        scaleY = scale
                        translationX = ghostShiftPx + recoilSign * shakePx
                        translationY = -shakePx * 0.45f
                    },
            )
        }

        // Foreground sliced monochrome Aura glitch text layer.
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
                    beatImpact = impact,
                    recoilSign = recoilSign,
                    glitchTick = glitchTick,
                ),
        )
    }
}
