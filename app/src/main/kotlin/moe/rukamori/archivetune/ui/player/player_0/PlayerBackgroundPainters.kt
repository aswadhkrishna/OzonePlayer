package moe.rukamori.archivetune.ui.player.player_0

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.request.transformations

internal data class PlayerBackgroundPainters(
    val currentClearPainter: Painter?,
    val currentBlurPainter: Painter?
)

@Composable
internal fun rememberPlayerBackgroundPainters(
    targetUrl: String?,
    needsBlur: Boolean,
    cacheKey: String? = null,
    disableCrossfade: Boolean = false,
    preBlurOffline: Boolean = false,
): PlayerBackgroundPainters {
    val context = LocalContext.current
    val resolvedCacheKey = cacheKey?.takeIf { it.isNotBlank() } ?: targetUrl

    val clearImageRequest = remember(targetUrl, resolvedCacheKey, disableCrossfade) {
        ImageRequest.Builder(context)
            .data(targetUrl)
            .size(1080)
            .apply {
                if (resolvedCacheKey != null && targetUrl != null) {
                    memoryCacheKey(resolvedCacheKey)
                    placeholderMemoryCacheKey(resolvedCacheKey)
                    diskCacheKey(targetUrl)
                }
                if (disableCrossfade) {
                    crossfade(false)
                } else {
                    crossfade(500)
                }
            }
            .build()
    }

    val clearPainter = rememberAsyncImagePainter(model = clearImageRequest)
    var currentClearPainter by remember(resolvedCacheKey) { mutableStateOf<Painter?>(null) }

    LaunchedEffect(clearPainter, targetUrl, resolvedCacheKey) {
        if (targetUrl == null) {
            currentClearPainter = null
            return@LaunchedEffect
        }
        clearPainter.state.collect { s ->
            when (s) {
                is AsyncImagePainter.State.Success -> {
                    if (s.result.request.data == targetUrl) {
                        currentClearPainter = s.painter
                    }
                }
                is AsyncImagePainter.State.Error -> {
                    // Keep the previous valid frame when transient errors occur during sheet overlays
                    if (currentClearPainter == null) {
                        currentClearPainter = null
                    }
                }
                else -> {}
            }
        }
    }

    var activeBlurPainter by remember(resolvedCacheKey) { mutableStateOf<Painter?>(null) }

    val blurPainter = if (needsBlur) {
        val blurImageRequest = remember(targetUrl, resolvedCacheKey, disableCrossfade, preBlurOffline) {
            ImageRequest.Builder(context)
                .data(targetUrl)
                .apply {
                    val keySuffix = if (preBlurOffline) "preblur:" else "blur:"
                    if (resolvedCacheKey != null && targetUrl != null) {
                        memoryCacheKey("$keySuffix$resolvedCacheKey")
                        placeholderMemoryCacheKey("$keySuffix$resolvedCacheKey")
                        diskCacheKey(targetUrl)
                    }
                    if (preBlurOffline) {
                        transformations(moe.rukamori.archivetune.utils.FastBlurTransformation(radius = 20, sampling = 4f))
                    }
                    if (disableCrossfade) {
                        crossfade(false)
                    } else {
                        crossfade(400)
                    }
                }
                .size(if (preBlurOffline) 200 else 300)
                .allowHardware(!preBlurOffline)
                .build()
        }
        rememberAsyncImagePainter(model = blurImageRequest)
    } else {
        null
    }

    LaunchedEffect(blurPainter, resolvedCacheKey) {
        blurPainter?.state?.collect { s ->
            if (s is AsyncImagePainter.State.Success) {
                activeBlurPainter = s.painter
            }
        }
    }

    val currentBlurPainter = activeBlurPainter ?: currentClearPainter

    return remember(currentClearPainter, currentBlurPainter) {
        PlayerBackgroundPainters(
            currentClearPainter = currentClearPainter,
            currentBlurPainter = currentBlurPainter
        )
    }
}
