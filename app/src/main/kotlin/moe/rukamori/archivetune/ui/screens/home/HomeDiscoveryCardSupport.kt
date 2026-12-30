/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.home

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.bitmapConfig
import coil3.request.crossfade
import coil3.size.Precision
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.WatchEndpoint
import moe.rukamori.archivetune.innertube.pages.HomePage
import moe.rukamori.archivetune.innertube.pages.toPlaylistItem
import moe.rukamori.archivetune.lowdata.LowDataManager
import moe.rukamori.archivetune.playback.queues.YouTubeQueue
import moe.rukamori.archivetune.ui.haptics.rememberOzoneHaptics
import moe.rukamori.archivetune.ui.menu.YouTubePlaylistMenu
import moe.rukamori.archivetune.ui.theme.extractThemeColor
import moe.rukamori.archivetune.ui.utils.resize
import moe.rukamori.archivetune.ui.utils.resolveHighResArtworkUrl

internal val EditorialOledSurface = Color(0xFF101216)
internal val WarmIvorySurface = Color(0xFFF5F3EE)
internal val DeepOledInk = Color(0xFF0B0C0E)
internal val EditorialPrimaryText = Color(0xFFF5F4F2)
internal val EditorialSecondaryText = Color(0xFF9A9FA9)
internal val FallbackMutedHue = Color(0xFF1E222B)

private object MutedArtworkTintCache {
    private val cache = LruCache<String, Int>(48)

    fun get(url: String): Color? = cache.get(url)?.let(::Color)

    fun put(url: String, color: Color) {
        cache.put(url, color.toArgb())
    }
}

private fun Color.clampForMutedOledWash(): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(toArgb(), hsv)
    hsv[1] = hsv[1].coerceAtMost(0.42f)
    hsv[2] = hsv[2].coerceAtMost(0.55f)
    var candidate = Color(android.graphics.Color.HSVToColor(hsv))
    while (candidate.luminance() > 0.35f && hsv[2] > 0.08f) {
        hsv[2] *= 0.85f
        candidate = Color(android.graphics.Color.HSVToColor(hsv))
    }
    return candidate
}

@Composable
internal fun rememberMutedArtworkTint(
    artworkUrl: String?,
    fallback: Color = FallbackMutedHue,
): State<Color> {
    val context = LocalContext.current
    val resolvedUrl = remember(artworkUrl) {
        artworkUrl?.takeIf { it.isNotBlank() }?.resolveHighResArtworkUrl(targetPx = 544)
    }
    var targetColor by remember(resolvedUrl) {
        mutableStateOf(resolvedUrl?.let(MutedArtworkTintCache::get) ?: fallback)
    }

    LaunchedEffect(resolvedUrl) {
        val url = resolvedUrl ?: return@LaunchedEffect
        MutedArtworkTintCache.get(url)?.let {
            targetColor = it
            return@LaunchedEffect
        }
        val bitmap =
            runCatching {
                context.imageLoader
                    .execute(
                        ImageRequest
                            .Builder(context)
                            .data(url)
                            .size(64, 64)
                            .precision(Precision.INEXACT)
                            .bitmapConfig(Bitmap.Config.ARGB_8888)
                            .allowHardware(false)
                            .build(),
                    ).image
                    ?.toBitmap()
            }.getOrNull() ?: return@LaunchedEffect

        val muted = withContext(Dispatchers.Default) {
            bitmap.extractThemeColor().clampForMutedOledWash()
        }
        MutedArtworkTintCache.put(url, muted)
        targetColor = muted
    }

    return animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = 360),
        label = "DiscoveryMutedArtworkTint",
    )
}

internal data class FeaturedCardActions(
    val onOpen: () -> Unit,
    val onPlay: () -> Unit,
    val onMore: () -> Unit,
)

@Composable
internal fun rememberFeaturedCardActions(
    card: HomePage.Section.FeaturedCard,
    songs: List<SongItem>,
    mediaContext: HomeFeedMediaContext,
): FeaturedCardActions {
    val playlist = remember(card) { card.toPlaylistItem() }
    val openPlaylist = remember(playlist.id, mediaContext.navController) {
        { mediaContext.navController.navigate("online_playlist/${playlist.id}") }
    }
    val sequentialEndpoint = remember(card.playEndpoint, card.id) {
        card.playEndpoint ?: WatchEndpoint(playlistId = card.id)
    }
    val playPlaylist = remember(sequentialEndpoint, mediaContext.playerConnection) {
        { mediaContext.playerConnection.playQueue(YouTubeQueue.playlist(sequentialEndpoint)) }
    }
    val showPlaylistMenu = remember(playlist, songs, mediaContext.menuState, mediaContext.scope) {
        {
            mediaContext.menuState.show {
                YouTubePlaylistMenu(
                    playlist = playlist,
                    songs = songs,
                    coroutineScope = mediaContext.scope,
                    onDismiss = mediaContext.menuState::dismiss,
                )
            }
        }
    }
    return FeaturedCardActions(
        onOpen = openPlaylist,
        onPlay = playPlaylist,
        onMore = showPlaylistMenu,
    )
}

@Composable
internal fun WarmIvoryPlayButton(
    buttonSize: Dp,
    iconSize: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberOzoneHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1.0f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
        label = "WarmIvoryPlayScale",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(buttonSize)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(CircleShape)
            .background(WarmIvorySurface)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    haptics.click()
                    onClick()
                },
            ),
    ) {
        Icon(
            painter = painterResource(R.drawable.play),
            contentDescription = stringResource(R.string.play),
            tint = DeepOledInk,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
internal fun HdDiscoveryArtwork(
    url: String?,
    sizeDp: Dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val isLowData = LowDataManager.isLowDataModeActive.value
    val normalizedUrl = remember(url, isLowData) {
        url?.takeIf { it.isNotBlank() }?.let { raw ->
            if (isLowData) raw.resize(150, 150) else raw.resolveHighResArtworkUrl(targetPx = 544)
        }
    }
    var activeModelUrl by remember(normalizedUrl) { mutableStateOf(normalizedUrl) }
    val decodePx = remember(density, sizeDp, isLowData) {
        if (isLowData) 150 else with(density) { maxOf(sizeDp.roundToPx(), 256).coerceAtMost(720) }
    }
    val request = remember(activeModelUrl, decodePx, context) {
        ImageRequest.Builder(context)
            .data(activeModelUrl)
            .size(decodePx, decodePx)
            .precision(Precision.INEXACT)
            .bitmapConfig(Bitmap.Config.ARGB_8888)
            .allowHardware(true)
            .crossfade(true)
            .build()
    }

    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        filterQuality = FilterQuality.High,
        onError = {
            if (activeModelUrl?.contains("hq720.jpg", ignoreCase = true) == true) {
                activeModelUrl = activeModelUrl?.replace("hq720.jpg", "hqdefault.jpg", ignoreCase = true)
            }
        },
        modifier = modifier.fillMaxSize(),
    )
}
