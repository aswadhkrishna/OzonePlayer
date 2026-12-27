/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.player.player_0

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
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
 * The single current lyric preview line shown directly above the song title.
 * Long lines are split strictly on word boundaries via [LyricLineChunker]
 * (maxWords = 7, maxChars = 42, orphan merge <= 46) and page vertically
 * chunk-by-chunk with ZERO horizontal marquee scrolling. Inside each chunk,
 * words illuminate kinetically in sync with playback position.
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
    val currentProgressMs by rememberUpdatedState(progressMs)

    // Smooth frame-rate playback clock anchored to playbackProgress ticks (~250ms)
    var anchorProgressMs by remember { mutableLongStateOf(progressMs) }
    var anchorNanos by remember { mutableLongStateOf(0L) }
    var smoothPositionMs by remember { mutableLongStateOf(progressMs) }

    LaunchedEffect(progressMs) {
        anchorProgressMs = progressMs
        anchorNanos = System.nanoTime()
        smoothPositionMs = progressMs
    }

    LaunchedEffect(state.isPlaying) {
        if (!state.isPlaying) {
            smoothPositionMs = currentProgressMs
            return@LaunchedEffect
        }
        while (true) {
            withFrameNanos {
                val now = System.nanoTime()
                val elapsedMs = if (anchorNanos > 0L) {
                    ((now - anchorNanos) / 1_000_000L).coerceIn(0L, 450L)
                } else {
                    0L
                }
                smoothPositionMs = anchorProgressMs + elapsedMs
            }
        }
    }

    val currentIndex =
        remember(entries, progressMs, state.lyricsSyncOffset) {
            findLiveLyricLineIndex(entries, progressMs, state.lyricsSyncOffset)
        }
    val entry = entries.getOrNull(currentIndex) ?: return
    val nextEntryTimeMs =
        entries.getOrNull(currentIndex + 1)?.time?.takeIf { it > entry.time }
    val chunks =
        remember(entry, nextEntryTimeMs) {
            LyricLineChunker.buildChunks(entry, nextEntryTimeMs)
        }
    if (chunks.isEmpty()) return

    val activeChunkIndex =
        remember(chunks, smoothPositionMs, state.lyricsSyncOffset) {
            LyricLineChunker.resolveActiveChunkIndex(chunks, smoothPositionMs, state.lyricsSyncOffset)
        }
    val pageKey = Pair(currentIndex, activeChunkIndex)

    val fontFamily = LocalArchiveTuneFontFamily.current
    val interactionSource = remember { MutableInteractionSource() }
    val porcelainEcho by animateColorAsState(
        targetValue = resolvePorcelainAccent(Color(state.vibrantColor)),
        animationSpec = tween(500),
        label = "LiveLyricPorcelainEcho",
    )
    val contentColor = lerp(Color.White, porcelainEcho, 0.36f)
    val adjustedSmoothMs = (smoothPositionMs + state.lyricsSyncOffset).coerceAtLeast(0L)

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick,
                ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedContent(
                targetState = pageKey,
                transitionSpec = {
                    (slideInVertically(tween(240, easing = FastOutSlowInEasing)) { it / 2 } +
                        fadeIn(tween(220))) togetherWith
                        (slideOutVertically(tween(200, easing = FastOutSlowInEasing)) { -it / 2 } +
                            fadeOut(tween(160)))
                },
                label = "PlayerLiveLyricChunk",
                modifier = Modifier.weight(1f, fill = false),
            ) { (lineIdx, chunkIdx) ->
                val targetEntry = entries.getOrNull(lineIdx) ?: return@AnimatedContent
                val targetNextTimeMs =
                    entries.getOrNull(lineIdx + 1)?.time?.takeIf { it > targetEntry.time }
                val targetChunks =
                    remember(targetEntry, targetNextTimeMs) {
                        LyricLineChunker.buildChunks(targetEntry, targetNextTimeMs)
                    }
                val chunk = targetChunks.getOrNull(chunkIdx) ?: return@AnimatedContent

                val annotated =
                    buildAnnotatedString {
                        chunk.words.forEachIndexed { wIdx, word ->
                            if (wIdx > 0) append(' ')
                            val wordProgress = LyricLineChunker.computeWordProgress(word, adjustedSmoothMs)
                            val spanStyle = when {
                                wordProgress <= 0f ->
                                    SpanStyle(
                                        color = contentColor.copy(alpha = 0.38f),
                                        fontWeight = FontWeight.Medium,
                                        shadow = SoftTextShadow,
                                    )
                                wordProgress >= 1f ->
                                    SpanStyle(
                                        color = contentColor.copy(alpha = 0.94f),
                                        fontWeight = FontWeight.SemiBold,
                                        shadow = SoftTextShadow,
                                    )
                                else -> {
                                    val activeAlpha = 0.55f + (1.0f - 0.55f) * wordProgress
                                    SpanStyle(
                                        color = contentColor.copy(alpha = activeAlpha),
                                        fontWeight = FontWeight.SemiBold,
                                        shadow = Shadow(
                                            color = contentColor.copy(alpha = 0.35f * wordProgress),
                                            offset = Offset(0f, 1f),
                                            blurRadius = 8f,
                                        ),
                                    )
                                }
                            }
                            withStyle(spanStyle) {
                                append(word.text)
                            }
                        }
                    }

                Text(
                    text = annotated,
                    style =
                        TextStyle(
                            fontFamily = fontFamily,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = contentColor.copy(alpha = 0.38f),
                            shadow = SoftTextShadow,
                        ),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = contentColor.copy(alpha = 0.78f),
                modifier =
                    Modifier
                        .padding(start = 6.dp)
                        .size(18.dp),
            )
        }
    }
}
