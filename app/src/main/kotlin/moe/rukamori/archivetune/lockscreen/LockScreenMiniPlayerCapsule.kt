/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.lockscreen

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import java.util.Locale
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.LockScreenLyricsMode

private val StabiloYellowColor = Color(0xFFFFE854)
private val WarmIvoryGlass = Color(0xFFF7F3EA)
private val LightInk = Color(0xFF161214)
private val DarkInk = Color(0xFFFFFFFF)
private val LikedRoseBook = Color(0xFFE03A4E)

/**
 * Chapter-adaptive frosted glass mini-player capsule anchored at the bottom lock-screen zone.
 * Displays artwork thumbnail, marquee title, artist + live timestamp, interactive seek bar,
 * and Previous / Play-Pause / Next / Favorite actions.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LockScreenMiniPlayerCapsule(
    title: String,
    artist: String,
    artworkUrl: String?,
    isPlaying: Boolean,
    isLiked: Boolean,
    positionMs: Long,
    durationMs: Long,
    resolvedMode: LockScreenLyricsMode,
    chapterBgColor: Color,
    chapterRoseColor: Color,
    isLightTheme: Boolean,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleLike: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val resolvedTitle = title.ifBlank { stringResource(R.string.lock_screen_sample_title) }
    val resolvedArtist = artist.ifBlank { stringResource(R.string.lock_screen_sample_artist) }

    val capsuleBg =
        if (isLightTheme) {
            lerp(WarmIvoryGlass, chapterBgColor, 0.35f).copy(alpha = 0.86f)
        } else {
            lerp(chapterBgColor, Color.White, 0.08f).copy(alpha = 0.78f)
        }
    val capsuleBorder =
        if (isLightTheme) {
            LightInk.copy(alpha = 0.14f)
        } else {
            DarkInk.copy(alpha = 0.16f)
        }
    val primaryInk = if (isLightTheme) LightInk else DarkInk
    val secondaryInk = primaryInk.copy(alpha = 0.68f)

    val progressFillColor =
        if (resolvedMode == LockScreenLyricsMode.BOOK_HIGHLIGHT) {
            StabiloYellowColor
        } else {
            chapterRoseColor
        }
    val progressTrackColor =
        if (resolvedMode == LockScreenLyricsMode.BOOK_HIGHLIGHT) {
            LightInk.copy(alpha = 0.16f)
        } else {
            primaryInk.copy(alpha = 0.18f)
        }
    val likedTint =
        if (resolvedMode == LockScreenLyricsMode.BOOK_HIGHLIGHT) {
            LikedRoseBook
        } else {
            chapterRoseColor
        }

    val safeDurationMs = durationMs.coerceAtLeast(1L)
    val safePosMs = positionMs.coerceIn(0L, safeDurationMs)
    val progressFraction = (safePosMs.toFloat() / safeDurationMs.toFloat()).coerceIn(0f, 1f)

    val artRequest =
        remember(artworkUrl, context) {
            artworkUrl?.let { url ->
                ImageRequest.Builder(context)
                    .data(url)
                    .crossfade(true)
                    .build()
            }
        }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .then(
                    if (isLightTheme) {
                        Modifier.shadow(
                            elevation = 10.dp,
                            shape = RoundedCornerShape(24.dp),
                            ambientColor = LightInk.copy(alpha = 0.14f),
                            spotColor = LightInk.copy(alpha = 0.14f),
                        )
                    } else {
                        Modifier
                    },
                )
                .clip(RoundedCornerShape(24.dp))
                .background(capsuleBg)
                .border(1.dp, capsuleBorder, RoundedCornerShape(24.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left: Rounded 46.dp album artwork with clean music-note fallback.
            Box(
                modifier =
                    Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(primaryInk.copy(alpha = 0.10f))
                        .border(1.dp, primaryInk.copy(alpha = 0.12f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.music_note),
                    contentDescription = null,
                    tint = secondaryInk,
                    modifier = Modifier.size(22.dp),
                )
                if (artRequest != null) {
                    AsyncImage(
                        model = artRequest,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Center: Marquee title + artist + live mm:ss / mm:ss timestamp.
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = resolvedTitle,
                    color = primaryInk,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.basicMarquee(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = resolvedArtist,
                        color = secondaryInk,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Text(
                        text = "• ${formatDurationMmSs(safePosMs)} / ${formatDurationMmSs(durationMs)}",
                        color = secondaryInk.copy(alpha = 0.85f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Right: Tactile transport + favorite buttons.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                CapsuleIconButton(
                    iconRes = R.drawable.skip_previous,
                    contentDescription = stringResource(R.string.lock_screen_prev_desc),
                    tint = primaryInk,
                    onClick = onSkipPrevious,
                )

                Box(
                    modifier =
                        Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(primaryInk.copy(alpha = if (isLightTheme) 0.10f else 0.16f))
                            .clickable(onClick = onPlayPause),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(if (isPlaying) R.drawable.pause else R.drawable.play),
                        contentDescription = stringResource(R.string.lock_screen_play_pause_desc),
                        tint = primaryInk,
                        modifier = Modifier.size(19.dp),
                    )
                }

                CapsuleIconButton(
                    iconRes = R.drawable.skip_next,
                    contentDescription = stringResource(R.string.lock_screen_next_desc),
                    tint = primaryInk,
                    onClick = onSkipNext,
                )

                CapsuleIconButton(
                    iconRes = if (isLiked) R.drawable.favorite else R.drawable.favorite_border,
                    contentDescription = stringResource(R.string.lock_screen_like_desc),
                    tint = if (isLiked) likedTint else secondaryInk,
                    iconSize = 17.dp,
                    onClick = onToggleLike,
                )
            }
        }

        // Slim interactive scrub/progress track.
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .pointerInput(safeDurationMs) {
                        detectTapGestures { offset ->
                            if (size.width > 0 && durationMs > 0L) {
                                val fraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                onSeekTo((fraction * durationMs.toFloat()).toLong())
                            }
                        }
                    }
                    .pointerInput(safeDurationMs) {
                        detectHorizontalDragGestures { change, _ ->
                            change.consume()
                            if (size.width > 0 && durationMs > 0L) {
                                val fraction = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                onSeekTo((fraction * durationMs.toFloat()).toLong())
                            }
                        }
                    },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(progressTrackColor),
            ) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(fraction = progressFraction)
                            .clip(CircleShape)
                            .background(progressFillColor),
                )
            }
        }
    }
}

@Composable
private fun CapsuleIconButton(
    iconRes: Int,
    contentDescription: String,
    tint: Color,
    iconSize: androidx.compose.ui.unit.Dp = 19.dp,
    onClick: () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .size(32.dp)
                .clip(CircleShape)
                .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

private fun formatDurationMmSs(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}
