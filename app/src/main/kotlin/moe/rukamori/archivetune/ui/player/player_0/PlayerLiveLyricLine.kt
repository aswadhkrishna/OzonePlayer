/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.player.player_0

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import moe.rukamori.archivetune.lyrics.LrcParser
import moe.rukamori.archivetune.lyrics.LyricsEntry
import moe.rukamori.archivetune.ui.state.PlayerUiState
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily
import moe.rukamori.archivetune.ui.theme.SoftTextShadow
import kotlin.math.roundToLong

/** Lead applied when picking the current line; mirrors NowPlayingMiniLyricsStrip. */
internal const val LIVE_LYRIC_LEAD_MS = 250L

/** Opacity of the not-yet-sung part of the line. */
internal const val LIVE_LYRIC_DIM_ALPHA = 0.35f

/**
 * Index of the entry to show as the live lyric line, or -1 when there is
 * nothing to show (before the first line, or during an instrumental/blank
 * entry). Input is expected to come from the regular lyrics pipeline
 * ([PlayerUiState.lyricsList]); no lyrics are fetched or parsed here.
 */
internal fun findLiveLyricLineIndex(
    entries: List<LyricsEntry>,
    positionMs: Long,
    syncOffsetMs: Int = 0,
): Int {
    if (entries.isEmpty()) return -1
    val adjusted = (positionMs + syncOffsetMs).coerceAtLeast(0L)
    if (adjusted + LIVE_LYRIC_LEAD_MS < entries.first().time) return -1
    val index = LrcParser.findCurrentLineIndex(entries, adjusted, LIVE_LYRIC_LEAD_MS)
    if (index !in entries.indices) return -1
    val entry = entries[index]
    if (entry.time < 0L || entry.isInstrumental || entry.text.isBlank()) return -1
    return index
}

/**
 * Karaoke fill for [entry] at [positionMs]: 0f before the line starts, 1f
 * when it ends. Uses real word timestamps when the entry carries them
 * (interpolating inside the active word, weighted by word length so the
 * fraction tracks horizontal progress); otherwise interpolates across the
 * line's duration, capped the same way [LrcParser.estimateWordTimings] caps
 * a line that has a following entry.
 */
internal fun liveLyricFillFraction(
    entry: LyricsEntry,
    nextEntryTimeMs: Long?,
    positionMs: Long,
    syncOffsetMs: Int = 0,
): Float {
    val adjusted = (positionMs + syncOffsetMs).coerceAtLeast(0L)
    val words = entry.words?.filter { it.text.isNotEmpty() }.orEmpty()
    if (words.isNotEmpty()) {
        val totalChars = words.sumOf { it.text.length }.coerceAtLeast(1)
        var filledChars = 0f
        for (word in words) {
            val startMs = (word.startTime * 1000.0).roundToLong()
            val endMs = (word.endTime * 1000.0).roundToLong()
            when {
                adjusted >= endMs -> filledChars += word.text.length
                adjusted <= startMs -> return (filledChars / totalChars).coerceIn(0f, 1f)
                else -> {
                    val duration = (endMs - startMs).coerceAtLeast(1L)
                    val inWord = ((adjusted - startMs).toFloat() / duration).coerceIn(0f, 1f)
                    filledChars += word.text.length * inWord
                    return (filledChars / totalChars).coerceIn(0f, 1f)
                }
            }
        }
        return (filledChars / totalChars).coerceIn(0f, 1f)
    }

    val start = entry.time
    if (adjusted <= start) return 0f
    val maxSing = (entry.text.trim().length * 120L).coerceIn(800L, 8_000L)
    val end =
        when {
            nextEntryTimeMs != null && nextEntryTimeMs > start ->
                minOf(nextEntryTimeMs - 80L, start + maxSing).coerceAtLeast(start + 300L)
            entry.durationMs > 0L -> start + entry.durationMs
            else -> start + maxSing
        }
    if (adjusted >= end) return 1f
    return ((adjusted - start).toFloat() / (end - start).coerceAtLeast(1L)).coerceIn(0f, 1f)
}

/**
 * The single current lyric line shown directly above the song title,
 * karaoke-filled in sync with playback. Renders nothing (and takes no
 * space) when there are no synced lyrics. Tapping anywhere on the line
 * (text or chevron) opens the full lyrics view via [onClick].
 */
@Composable
internal fun PlayerLiveLyricLine(
    state: PlayerUiState,
    playbackProgress: StateFlow<Long>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val entries = state.lyricsList
    if (!state.isSynced || entries.isEmpty()) return

    val progressMs by playbackProgress.collectAsStateWithLifecycle()
    val currentIndex =
        remember(entries, progressMs, state.lyricsSyncOffset) {
            findLiveLyricLineIndex(entries, progressMs, state.lyricsSyncOffset)
        }

    val fontFamily = LocalArchiveTuneFontFamily.current
    val interactionSource = remember { MutableInteractionSource() }
    var viewportWidthPx by remember { mutableIntStateOf(0) }

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .onSizeChanged { viewportWidthPx = it.width }
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick,
                ),
    ) {
        AnimatedContent(
            targetState = currentIndex.takeIf { it >= 0 },
            transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(300)) },
            label = "PlayerLiveLyricLine",
        ) { visibleIndex ->
            if (visibleIndex == null) return@AnimatedContent
            val entry = entries.getOrNull(visibleIndex) ?: return@AnimatedContent
            val nextEntryTimeMs =
                entries.getOrNull(visibleIndex + 1)?.time?.takeIf { it > entry.time }

            val targetFraction =
                remember(entry, nextEntryTimeMs, progressMs, state.lyricsSyncOffset) {
                    liveLyricFillFraction(entry, nextEntryTimeMs, progressMs, state.lyricsSyncOffset)
                }
            // playbackProgress ticks every ~250ms; tween between ticks (and
            // settle instantly-ish after seeks) so the fill moves smoothly
            // while staying anchored to absolute playback position.
            val fraction by
                animateFloatAsState(
                    targetValue = targetFraction,
                    animationSpec = tween(durationMillis = 280, easing = LinearEasing),
                    label = "PlayerLiveLyricFill",
                )

            var textWidthPx by remember(visibleIndex) { mutableFloatStateOf(0f) }
            val scrollState = rememberScrollState()

            // Keep the fill edge on screen for lines wider than the viewport.
            LaunchedEffect(fraction, textWidthPx, viewportWidthPx) {
                if (textWidthPx > viewportWidthPx && viewportWidthPx > 0) {
                    val maxScroll = textWidthPx - viewportWidthPx
                    val target = (fraction * textWidthPx - viewportWidthPx * 0.55f)
                        .coerceIn(0f, maxScroll)
                    scrollState.scrollTo(target.toInt())
                }
            }

            val porcelainEcho by animateColorAsState(
                targetValue = resolvePorcelainAccent(Color(state.vibrantColor)),
                animationSpec = tween(500),
                label = "LiveLyricPorcelainEcho",
            )
            val activeLyricColor = lerp(Color.White, porcelainEcho, 0.36f).copy(alpha = 0.88f)
            val dimColor = Color.White.copy(alpha = LIVE_LYRIC_DIM_ALPHA)
            val brush =
                if (textWidthPx > 0f) {
                    val f = fraction.coerceIn(0f, 1f)
                    Brush.horizontalGradient(
                        colorStops =
                            arrayOf(
                                0f to activeLyricColor,
                                f to activeLyricColor,
                                f to dimColor,
                                1f to dimColor,
                            ),
                            startX = 0f,
                            endX = textWidthPx,
                        )
                } else {
                    null
                }

            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(scrollState),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    // The brush lives on the SpanStyle (TextStyle's long
                    // constructor has no brush parameter in this Compose
                    // version); the base style carries size/weight/shadow.
                    text =
                        buildAnnotatedString {
                            if (brush != null) {
                                withStyle(SpanStyle(brush = brush)) {
                                    append(entry.text.trim())
                                }
                            } else {
                                append(entry.text.trim())
                            }
                        },
                    style =
                        TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (brush == null) dimColor else Color.White,
                            shadow = SoftTextShadow,
                        ),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Visible,
                    onTextLayout = { textWidthPx = it.size.width.toFloat() },
                )
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = activeLyricColor.copy(alpha = 0.78f),
                    modifier =
                        Modifier
                            .padding(start = 6.dp)
                            .size(18.dp),
                )
            }
        }
    }
}
