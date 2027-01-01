/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.player.player_0

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.transformations
import coil3.size.Size
import coil3.transform.Transformation
import moe.rukamori.archivetune.utils.ImageBlurUtils
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

@Composable
fun PlayerCoverGlow(
    coverUrl: String?,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!enabled || coverUrl.isNullOrBlank()) return

    val context = LocalContext.current
    val visualMode = moe.rukamori.archivetune.LocalVisualPerformanceMode.current
    val isNativeBlurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val useFullGlowBlur =
        isNativeBlurSupported &&
            visualMode == moe.rukamori.archivetune.VisualPerformanceMode.FULL

    if (!useFullGlowBlur) {
        // Lightweight radial glow fallback strictly for API < 31 or CINEMA_LITE / REDUCED_MOTION.
        val fallbackColor = androidx.compose.ui.graphics.Color(0xFFFFFFFF).copy(alpha = 0.14f)
        Box(
            modifier = modifier
                .graphicsLayer {
                    scaleX = 1.08f
                    scaleY = 1.08f
                }
                .background(
                    brush = androidx.compose.ui.graphics.Brush.radialGradient(
                        colors = listOf(fallbackColor, androidx.compose.ui.graphics.Color.Transparent),
                    ),
                    shape = RoundedCornerShape(26.dp),
                ),
        )
        return
    }
    val glowRequest = remember(coverUrl, isNativeBlurSupported) {
        ImageRequest.Builder(context)
            .data(coverUrl)
            .memoryCacheKey(if (isNativeBlurSupported) "cover-glow:$coverUrl" else "cover-glow-sw:$coverUrl")
            .diskCacheKey("palette:$coverUrl")
            .size(128, 128)
            .allowHardware(isNativeBlurSupported)
            .apply {
                if (!isNativeBlurSupported) {
                    transformations(SoftAmbientGlowTransformation(blurRadius = 20f))
                }
            }
            .build()
    }

    val glowShape = remember { RoundedCornerShape(26.dp) }

    val glowColorFilter = remember {
        ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    1.25f, 0f, 0f, 0f, 0f,
                    0f, 1.25f, 0f, 0f, 0f,
                    0f, 0f, 1.25f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f,
                )
            )
        )
    }

    Box(
        modifier = modifier
            .then(
                if (isNativeBlurSupported) {
                    Modifier.blur(
                        radius = 32.dp,
                        edgeTreatment = BlurredEdgeTreatment.Unbounded,
                    )
                } else {
                    Modifier
                }
            )
            .graphicsLayer {
                alpha = 0.95f
                scaleX = if (isNativeBlurSupported) 1.02f else 1.12f
                scaleY = if (isNativeBlurSupported) 1.02f else 1.12f
            }
    ) {
        AsyncImage(
            model = glowRequest,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            colorFilter = glowColorFilter,
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isNativeBlurSupported) {
                        Modifier
                            .padding(8.dp)
                            .clip(glowShape)
                    } else {
                        Modifier
                    }
                ),
        )
    }
}

private class SoftAmbientGlowTransformation(
    private val blurRadius: Float,
) : Transformation() {
    override val cacheKey: String = "${SoftAmbientGlowTransformation::class.qualifiedName}-$blurRadius"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val w = input.width.coerceAtLeast(1)
        val h = input.height.coerceAtLeast(1)
        val blurred = ImageBlurUtils.blur(input, blurRadius)
        val out = blurred.copy(Bitmap.Config.ARGB_8888, true) ?: return blurred
        val pixels = IntArray(w * h)
        out.getPixels(pixels, 0, w, 0, 0, w, h)

        val invHalfW = 2f / w.coerceAtLeast(2).toFloat()
        val invHalfH = 2f / h.coerceAtLeast(2).toFloat()
        for (y in 0 until h) {
            val ny = abs(y * invHalfH - 1f)
            val nyPow = ny.toDouble().pow(2.4).toFloat()
            val rowOffset = y * w
            for (x in 0 until w) {
                val nx = abs(x * invHalfW - 1f)
                val d = max(nx.toDouble().pow(2.4).toFloat(), nyPow)
                val t = ((1.0f - d) / (1.0f - 0.42f)).coerceIn(0f, 1f)
                val feather = t * t * (3f - 2f * t)
                val argb = pixels[rowOffset + x]
                val origA = (argb ushr 24) and 0xFF
                val newA = (origA * feather).roundToInt().coerceIn(0, 255)
                pixels[rowOffset + x] = (newA shl 24) or (argb and 0x00FFFFFF)
            }
        }
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    override fun equals(other: Any?): Boolean =
        other is SoftAmbientGlowTransformation && other.blurRadius == blurRadius

    override fun hashCode(): Int = blurRadius.hashCode()
}