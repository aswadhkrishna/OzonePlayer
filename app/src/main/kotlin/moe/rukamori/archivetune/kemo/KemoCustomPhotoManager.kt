package moe.rukamori.archivetune.kemo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

object KemoCustomPhotoManager {
    private const val KEMO_DIR_NAME = "kemo"
    private const val CUSTOM_PHOTO_FILE_NAME = "custom_kemo_photo.png"
    private const val MAX_PHOTO_DIMENSION_PX = 512

    fun photoFile(context: Context): File =
        File(File(context.filesDir, KEMO_DIR_NAME), CUSTOM_PHOTO_FILE_NAME)

    fun hasCustomPhoto(context: Context): Boolean {
        val file = photoFile(context)
        return file.exists() && file.length() > 0L
    }

    suspend fun saveCustomPhotoFromUri(context: Context, uri: Uri): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val resolver = context.contentResolver
                val exifOrientation = try {
                    resolver.openInputStream(uri)?.use { stream ->
                        ExifInterface(stream).getAttributeInt(
                            ExifInterface.TAG_ORIENTATION,
                            ExifInterface.ORIENTATION_NORMAL,
                        )
                    } ?: ExifInterface.ORIENTATION_NORMAL
                } catch (_: Exception) {
                    ExifInterface.ORIENTATION_NORMAL
                }

                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, bounds)
                }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    return@withContext false
                }

                val sampleSize = calculateInSampleSize(
                    width = bounds.outWidth,
                    height = bounds.outHeight,
                    maxEdge = MAX_PHOTO_DIMENSION_PX,
                )

                val decodeOptions = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val decoded = resolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOptions)
                } ?: return@withContext false

                val oriented = applyExifOrientation(decoded, exifOrientation)
                if (oriented !== decoded) {
                    decoded.recycle()
                }

                val finalBitmap = downscaleIfNeeded(oriented, MAX_PHOTO_DIMENSION_PX)
                if (finalBitmap !== oriented) {
                    oriented.recycle()
                }

                val targetFile = photoFile(context)
                targetFile.parentFile?.mkdirs()
                val tmpFile = File(targetFile.parentFile, "$CUSTOM_PHOTO_FILE_NAME.tmp")

                try {
                    FileOutputStream(tmpFile).use { out ->
                        if (!finalBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                            tmpFile.delete()
                            return@withContext false
                        }
                        out.flush()
                    }
                    if (targetFile.exists()) {
                        targetFile.delete()
                    }
                    if (!tmpFile.renameTo(targetFile)) {
                        tmpFile.copyTo(targetFile, overwrite = true)
                        tmpFile.delete()
                    }
                    true
                } finally {
                    finalBitmap.recycle()
                }
            } catch (e: Exception) {
                Timber.e(e, "Failed to save custom Kemo photo")
                false
            }
        }

    fun loadCustomPhotoBitmap(context: Context): ImageBitmap? {
        val file = photoFile(context)
        if (!file.exists() || file.length() <= 0L) return null
        return try {
            BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
        } catch (e: Exception) {
            Timber.e(e, "Failed to decode custom Kemo photo")
            null
        }
    }

    suspend fun deleteCustomPhoto(context: Context): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val file = photoFile(context)
                if (file.exists()) file.delete() else true
            } catch (e: Exception) {
                Timber.e(e, "Failed to delete custom Kemo photo")
                false
            }
        }

    private fun calculateInSampleSize(width: Int, height: Int, maxEdge: Int): Int {
        var inSampleSize = 1
        val maxSide = max(width, height)
        if (maxSide > maxEdge) {
            while ((maxSide / inSampleSize) >= maxEdge * 2) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun downscaleIfNeeded(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val currentMax = max(bitmap.width, bitmap.height)
        if (currentMax <= maxEdge) return bitmap
        val scale = maxEdge.toFloat() / currentMax.toFloat()
        val targetWidth = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val targetHeight = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true)
    }
}
