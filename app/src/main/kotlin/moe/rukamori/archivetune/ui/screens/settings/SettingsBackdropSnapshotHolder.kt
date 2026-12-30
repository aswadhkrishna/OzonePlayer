/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.settings

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.core.common.math.stackBlurPixels
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

/**
 * Triggers a 1-shot downscaled capture of the active Home / Search / Library tab,
 * runs an off-main-thread StackBlur pass, and invokes [onCaptured] right after the
 * source snapshot is grabbed so Settings opens immediately with zero perceived lag.
 */
val LocalSettingsBackdropCapture = staticCompositionLocalOf<((onCaptured: () -> Unit) -> Unit)?> { null }

/**
 * Lightweight singleton holding a single tiny (~144px wide, <250 KB) pre-blurred
 * snapshot of the active Home / Search / Library root content for Settings screens.
 *
 * Strictly zero AGSL / RuntimeShader / RenderEffect / continuous GPU blur loops.
 */
object SettingsBackdropSnapshotHolder {
    private const val TARGET_WIDTH_PX = 144
    private const val MIN_HEIGHT_PX = 64
    private const val MAX_HEIGHT_PX = 360
    private const val BLUR_RADIUS = 20

    private val generation = AtomicInteger(0)
    private val _blurredSnapshot = MutableStateFlow<ImageBitmap?>(null)
    val blurredSnapshot: StateFlow<ImageBitmap?> = _blurredSnapshot.asStateFlow()

    /**
     * Captures a single downscaled bitmap from [layer] (preferred when recording is active)
     * or falls back to a scaled-matrix `View.draw(Canvas)` snapshot of [fallbackView].
     * Invokes [onCaptured] immediately after capturing so navigation never blocks on blur.
     */
    fun captureAndBlurAsync(
        scope: CoroutineScope,
        layer: GraphicsLayer?,
        useLayerCapture: Boolean,
        fallbackView: View?,
        appBackgroundColor: Int,
        onCaptured: () -> Unit,
    ) {
        val myGen = generation.incrementAndGet()
        scope.launch(Dispatchers.Main.immediate) {
            val capturedBitmap: Bitmap? =
                if (useLayerCapture && layer != null && layer.size.width > 0 && layer.size.height > 0) {
                    runCatching { layer.toImageBitmap().asAndroidBitmap() }
                        .getOrNull()
                        ?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
                } else {
                    null
                }

            val sourceBitmap: Bitmap? =
                capturedBitmap ?: captureViewDownscaled(fallbackView, appBackgroundColor)

            // Navigate immediately once the frame is captured (blur runs on Dispatchers.Default).
            onCaptured()

            if (sourceBitmap == null || sourceBitmap.isRecycled) return@launch
            val shouldRecycleSource = sourceBitmap !== capturedBitmap

            withContext(Dispatchers.Default) {
                val blurred =
                    runCatching {
                        downscaleAndStackBlur(
                            source = sourceBitmap,
                            targetWidth = TARGET_WIDTH_PX,
                            radius = BLUR_RADIUS,
                            appBackgroundColor = appBackgroundColor,
                        )
                    }.getOrNull()

                if (shouldRecycleSource && sourceBitmap !== blurred && !sourceBitmap.isRecycled) {
                    sourceBitmap.recycle()
                }

                if (blurred == null) return@withContext

                if (generation.get() == myGen) {
                    _blurredSnapshot.value = blurred.asImageBitmap()
                } else if (!blurred.isRecycled) {
                    blurred.recycle()
                }
            }
        }
    }

    /**
     * Releases the cached blurred snapshot reference when leaving Settings back to
     * Home / Search / Library so memory is reclaimed cleanly without recycling a
     * bitmap that Compose may still be finishing drawing on the current frame.
     */
    fun clear() {
        generation.incrementAndGet()
        _blurredSnapshot.value = null
    }

    private fun captureViewDownscaled(
        view: View?,
        appBackgroundColor: Int,
    ): Bitmap? {
        if (view == null || view.width <= 0 || view.height <= 0) return null
        return runCatching {
            val scale = TARGET_WIDTH_PX.toFloat() / view.width.toFloat()
            val targetWidth = TARGET_WIDTH_PX
            val targetHeight = (view.height * scale).roundToInt().coerceIn(MIN_HEIGHT_PX, MAX_HEIGHT_PX)
            val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(appBackgroundColor)
            val scaleX = targetWidth.toFloat() / view.width.toFloat()
            val scaleY = targetHeight.toFloat() / view.height.toFloat()
            canvas.scale(scaleX, scaleY)
            view.draw(canvas)
            bitmap
        }.getOrNull()
    }

    private fun downscaleAndStackBlur(
        source: Bitmap,
        targetWidth: Int,
        radius: Int,
        appBackgroundColor: Int,
    ): Bitmap? {
        if (source.isRecycled || source.width <= 0 || source.height <= 0) return null

        val aspectRatio = source.height.toFloat() / source.width.toFloat()
        val width = targetWidth.coerceAtMost(source.width).coerceAtLeast(16)
        val height = (width * aspectRatio).roundToInt().coerceIn(MIN_HEIGHT_PX, MAX_HEIGHT_PX)

        val softSource: Bitmap =
            if (source.config == Bitmap.Config.HARDWARE || source.config != Bitmap.Config.ARGB_8888) {
                source.copy(Bitmap.Config.ARGB_8888, false) ?: return null
            } else {
                source
            }

        val working: Bitmap =
            if (softSource.width == width && softSource.height == height && softSource.isMutable) {
                softSource.copy(Bitmap.Config.ARGB_8888, true) ?: return null
            } else {
                val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(out)
                canvas.drawColor(appBackgroundColor)
                val srcRect = android.graphics.Rect(0, 0, softSource.width, softSource.height)
                val dstRect = android.graphics.Rect(0, 0, width, height)
                val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(softSource, srcRect, dstRect, paint)
                out
            }

        if (softSource !== source && !softSource.isRecycled) {
            softSource.recycle()
        }

        val pixels = IntArray(width * height)
        working.getPixels(pixels, 0, width, 0, 0, width, height)
        val safeRadius = radius.coerceIn(1, 24)
        stackBlurPixels(pixels, width, height, safeRadius)
        working.setPixels(pixels, 0, width, 0, 0, width, height)
        return working
    }
}
