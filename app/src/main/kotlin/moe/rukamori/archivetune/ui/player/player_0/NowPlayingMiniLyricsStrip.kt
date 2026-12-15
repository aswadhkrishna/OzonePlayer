/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.player.player_0

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.ShowNowPlayingMiniLyricsKey
import moe.rukamori.archivetune.db.entities.LyricsEntity.Companion.LYRICS_NOT_FOUND
import moe.rukamori.archivetune.lyrics.LrcParser
import moe.rukamori.archivetune.lyrics.LyricsEntry
import moe.rukamori.archivetune.ui.state.PlayerUiState
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily
import moe.rukamori.archivetune.utils.rememberPreference

internal fun findMiniLyricsLineText(
    entries: List<LyricsEntry>,
    positionMs: Long,
    syncOffsetMs: Int = 0,
): String? {
    if (entries.isEmpty()) return null
    val adjusted = (positionMs + syncOffsetMs).coerceAtLeast(0L)
    val index = LrcParser.findCurrentLineIndex(entries, adjusted, 250L)
    val line = entries.getOrNull(index) ?: return null
    return line.text.trim().takeIf { it.isNotBlank() }
}

@Composable
internal fun NowPlayingMiniLyricsStrip(
    state: PlayerUiState,
    playbackProgress: StateFlow<Long>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (enabled) = rememberPreference(ShowNowPlayingMiniLyricsKey, defaultValue = true)
    if (!enabled) return

    val playerConnection = LocalPlayerConnection.current ?: return
    val currentLyrics by playerConnection.currentLyrics.collectAsState(initial = null)
    val metadata by playerConnection.mediaMetadata.collectAsState()
    val rawLyrics =
        remember(currentLyrics, metadata?.id) {
            currentLyrics?.takeIf { it.id == metadata?.id }?.lyrics
        }
    val hasSynced =
        remember(rawLyrics) {
            rawLyrics != null &&
                rawLyrics != LYRICS_NOT_FOUND &&
                (LrcParser.isLineSyncedLrc(rawLyrics) || LrcParser.isTtml(rawLyrics))
        }
    if (!hasSynced || rawLyrics == null) return

    val entries by produceState(initialValue = emptyList(), rawLyrics, state.durationMs) {
        value =
            withContext(Dispatchers.Default) {
                when {
                    LrcParser.isTtml(rawLyrics) -> LrcParser.parseTtml(rawLyrics, (state.durationMs / 1000L).toInt())
                    LrcParser.isLineSyncedLrc(rawLyrics) -> LrcParser.parseLyrics(rawLyrics, state.durationMs)
                    else -> emptyList()
                }.filter { it.time >= 0L && it.text.isNotBlank() }
            }
    }
    if (entries.isEmpty()) return

    val progressMs by playbackProgress.collectAsStateWithLifecycle()
    val activeText =
        remember(entries, progressMs, state.lyricsSyncOffset) {
            findMiniLyricsLineText(entries, progressMs, state.lyricsSyncOffset)
        } ?: return

    val fontFamily = LocalArchiveTuneFontFamily.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.White.copy(alpha = 0.08f),
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                ),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 34.dp)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.lyrics),
                contentDescription = null,
                tint = Color(state.vibrantColor).copy(alpha = 0.88f),
                modifier = Modifier.size(14.dp),
            )
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                AnimatedContent(
                    targetState = activeText,
                    transitionSpec = {
                        (slideInVertically { it / 2 } + fadeIn()) togetherWith
                            (slideOutVertically { -it / 2 } + fadeOut())
                    },
                    label = "NowPlayingMiniLyricText",
                ) { lineText ->
                    Text(
                        text = lineText,
                        style =
                            TextStyle(
                                fontFamily = fontFamily,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White.copy(alpha = 0.92f),
                                shadow = Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 1.5f), 4f),
                            ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Start,
                    )
                }
            }
        }
    }
}
