/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.player.player_0

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.LyricsAnimationStyle
import moe.rukamori.archivetune.constants.LyricsAnimationStyleKey
import moe.rukamori.archivetune.lyrics.LrcParser
import moe.rukamori.archivetune.lyrics.LyricsEntry
import moe.rukamori.archivetune.ui.component.lyrics.LyricsEnhanced
import moe.rukamori.archivetune.ui.state.PlayerUiState
import moe.rukamori.archivetune.utils.rememberEnumPreference
import kotlin.math.abs
import kotlin.math.sin

/**
 * True when playback is inside an instrumental entry or a long gap after a
 * vocal line has ended (the parser caps such a line at ~4s). Mirrors the
 * lead/gap conventions already used by [LrcParser.insertInstrumentalBreaks]
 * and LyricsDelegate.findCurrentLineIndex.
 */
internal fun isInstrumentalGapAt(
    entries: List<LyricsEntry>,
    positionMs: Long,
    syncOffsetMs: Int = 0,
): Boolean {
    if (entries.isEmpty()) return false
    val adjusted = (positionMs + syncOffsetMs).coerceAtLeast(0L)
    val index = LrcParser.findCurrentLineIndex(entries, adjusted, 300L)
    val entry = entries.getOrNull(index) ?: return false
    if (entry.time < 0L) return false
    if (entry.isInstrumental || entry.text.isBlank()) return true
    val next = entries.getOrNull(index + 1) ?: return false
    return next.time - entry.time > 5_000L &&
        adjusted >= entry.time + 4_000L &&
        adjusted < next.time
}

/**
 * Lyrics rendered directly over the artwork area (card and immersive/full-bleed
 * layouts both host it via FullPlayerCoverSlot). Reuses the existing
 * [LyricsEnhanced] pipeline (TTML/word sync, romanization, auto-scroll to the
 * upper third, tap-line-to-seek, plain-lyrics fallback) — this composable only
 * adds the dimming scrim, the crossfade, the instrumental dots and the
 * "open full lyrics" affordance. Title/artist/seek/controls live outside the
 * cover slot and therefore stay visible and usable.
 *
 * Word-sync performance is inherited: LyricsEnhanced drives the karaoke view
 * from a single frame-polled position state read in the draw phase, so only
 * the active line/words redraw per frame rather than the whole list.
 */
@Composable
internal fun LyricsOverArtwork(
    state: PlayerUiState,
    playbackProgress: StateFlow<Long>,
    onRetryLyrics: () -> Unit,
    onOpenFullLyrics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val overArtwork = state.isLyricsOverArtwork
    val lyricsStyle by
        rememberEnumPreference(LyricsAnimationStyleKey, LyricsAnimationStyle.TYPE_GARDEN)
    val isTypeGarden = lyricsStyle == LyricsAnimationStyle.TYPE_GARDEN
    val isSakuraGarden = lyricsStyle == LyricsAnimationStyle.SAKURA_GARDEN
    val isSonicGlitch = lyricsStyle == LyricsAnimationStyle.SONIC_GLITCH
    val isConstellation = lyricsStyle == LyricsAnimationStyle.CONSTELLATION
    val isKinetic3D = lyricsStyle == LyricsAnimationStyle.KINETIC_3D
    val isPolarityCut = lyricsStyle == LyricsAnimationStyle.POLARITY_CUT
    val isFullBleedDarkOrPaper = isTypeGarden || isSakuraGarden || isSonicGlitch || isConstellation || isKinetic3D || isPolarityCut
    val isOpaqueCanvasStyle =
        lyricsStyle == LyricsAnimationStyle.BOOK_HIGHLIGHT || isFullBleedDarkOrPaper
    val typeGardenCardCornerRadius =
        if (isFullBleedDarkOrPaper && !state.isImmersiveEnabled) 24.dp else 0.dp
    val alpha by animateFloatAsState(
        targetValue = if (overArtwork) 1f else 0f,
        animationSpec = tween(durationMillis = 450),
        label = "LyricsOverArtworkAlpha",
    )
    if (!overArtwork && alpha <= 0.01f) return

    val lazyListState = rememberLazyListState()
    val sliderPositionProvider = remember { { null } }

    Box(
        modifier = modifier.graphicsLayer { this.alpha = alpha },
    ) {
        // Dimmed scrim: artwork stays visible (blurred by the caller) behind the lyrics.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (typeGardenCardCornerRadius > 0.dp) {
                        Modifier.clip(RoundedCornerShape(typeGardenCardCornerRadius))
                    } else {
                        Modifier
                    },
                )
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.62f),
                            Color.Black.copy(alpha = 0.38f),
                            Color.Black.copy(alpha = 0.58f),
                        ),
                    ),
                ),
        )

        LyricsEnhanced(
            sliderPositionProvider = sliderPositionProvider,
            lyricsSyncOffset = state.lyricsSyncOffset,
            textColorOverride = Color.White,
            accentColorOverride = Color(state.vibrantColor),
            lyricsLineBlurOverride = true,
            isReadyToParse = true,
            isLyricsVisible = true,
            lazyListState = lazyListState,
            onRetryLyrics = onRetryLyrics,
            cardCornerRadius = typeGardenCardCornerRadius,
            isInlineOverlay = true,
            isLoadingLyrics = state.isLoadingLyrics,
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isFullBleedDarkOrPaper) {
                        Modifier
                    } else {
                        Modifier.padding(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 16.dp)
                    },
                ),
        )

        // Book and Type Garden views handle instrumental holds visually on their
        // own canvas (and may use light paper backgrounds).
        if (!isOpaqueCanvasStyle) {
            InstrumentalDotsOverlay(
                entries = state.lyricsList,
                playbackProgress = playbackProgress,
                syncOffsetMs = state.lyricsSyncOffset,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }

        IconButton(
            onClick = onOpenFullLyrics,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .size(48.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.OpenInFull,
                contentDescription = stringResource(R.string.full_lyrics_title),
                // Use dark ink only over light paper styles; Constellation and Sakura Garden are deep dark.
                tint =
                    if (isOpaqueCanvasStyle && !isConstellation && !isSakuraGarden && !isSonicGlitch && !isKinetic3D) Color(0xFF14181F)
                    else Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * Three animated dots shown during instrumental gaps. Reads the playback
 * position through derivedStateOf so only this small overlay recomposes when
 * the gap state flips; the lyrics list itself is untouched.
 */
@Composable
private fun InstrumentalDotsOverlay(
    entries: List<LyricsEntry>,
    playbackProgress: StateFlow<Long>,
    syncOffsetMs: Int,
    modifier: Modifier = Modifier,
) {
    val progressMs by playbackProgress.collectAsStateWithLifecycle()
    val showDots by remember(entries, syncOffsetMs) {
        derivedStateOf { isInstrumentalGapAt(entries, progressMs, syncOffsetMs) }
    }
    if (!showDots) return

    val transition = rememberInfiniteTransition(label = "InstrumentalDots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "InstrumentalDotsPhase",
    )

    Row(
        modifier = modifier.padding(top = 72.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(3) { index ->
            val dotAlpha = 0.35f + 0.65f * abs(sin((phase + index / 3f) * Math.PI.toFloat()))
            Box(
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = dotAlpha)),
            )
        }
    }
}
