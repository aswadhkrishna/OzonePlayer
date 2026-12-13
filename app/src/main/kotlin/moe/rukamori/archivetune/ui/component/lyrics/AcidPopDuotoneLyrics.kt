/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalFoundationApi::class)

package moe.rukamori.archivetune.ui.component.lyrics

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

// Phase 1 colour tokens — private vals for Phase 2/3 reuse (spring slam /
// ghost-scroll animation and host-pill contrast will read these).
private val Cobalt = Color(0xFF0012D8)
private val AcidLime = Color(0xFFC8FF00)

/** Static poster archetypes for Acid Pop Duotone (Phase 1). */
internal enum class AcidPopArchetype {
    TILTED_HERO,
    GIANT_SLAM_INVERT,
    GHOST_ECHO,
    STACKED_PHRASE,
}

/**
 * Deterministic invert rule: every ~5th line inverts, plus isolated
 * single-word lines invert on their own cadence.
 *
 * `lineIndex % 5 == 4 || (wordCount == 1 && lineIndex % 4 == 3)`
 */
internal fun isAcidPopInvert(
    lineIndex: Int,
    wordCount: Int,
): Boolean {
    if (lineIndex < 0 || wordCount <= 0) return false
    return lineIndex % 5 == 4 || (wordCount == 1 && lineIndex % 4 == 3)
}

/**
 * Deterministic archetype picker (pure, no composition state):
 *
 * - [AcidPopArchetype.GIANT_SLAM_INVERT] whenever [isAcidPopInvert] holds
 *   (takes precedence over every other archetype);
 * - [AcidPopArchetype.TILTED_HERO] for a single word when not inverted;
 * - [AcidPopArchetype.GHOST_ECHO] for 5+ words when not inverted;
 * - [AcidPopArchetype.STACKED_PHRASE] otherwise (2–4 words).
 */
internal fun acidPopArchetype(
    lineIndex: Int,
    wordCount: Int,
): AcidPopArchetype =
    when {
        isAcidPopInvert(lineIndex, wordCount) -> AcidPopArchetype.GIANT_SLAM_INVERT
        wordCount == 1 -> AcidPopArchetype.TILTED_HERO
        wordCount >= 5 -> AcidPopArchetype.GHOST_ECHO
        else -> AcidPopArchetype.STACKED_PHRASE
    }

/**
 * Acid Pop Duotone lyrics mode.
 *
 * Phase 1 (this file): static layouts only — no `withFrameNanos`, no AGSL,
 * no spring/ghost-scroll animation. The active line is derived from
 * [playbackPosition] via `snapshotFlow` + `distinctUntilChanged` on the
 * line index (Book Phase-1 pattern), and the archetype/invert state comes
 * from the pure deterministic helpers above, so a given line always picks
 * the same poster layout.
 *
 * Phase 2 (not implemented here): spring "slam" entrance for
 * [AcidPopArchetype.GIANT_SLAM_INVERT] (scale/translate overshoot keyed by
 * line index) and a continuous vertical ghost-scroll trail for
 * [AcidPopArchetype.GHOST_ECHO], both driven by a frame clock and both
 * honouring reduced-motion. Insertion points are marked in the branches
 * below.
 *
 * Phase 3 (not implemented here): host contrast handling in
 * `LyricsContentCard` / `LyricsOverArtwork` pill logic (Phase 1 leaves
 * the hosts untouched — no Book paper-light overrides leak in here), plus
 * any AGSL duotone grain. See the final report TODO markers.
 */
@Composable
internal fun AcidPopDuotoneLyricsView(
    lines: List<ISyncedLine>,
    playbackPosition: () -> Int,
    onLineClicked: (ISyncedLine) -> Unit,
    onLinePressed: (ISyncedLine) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Not seeded from playbackPosition(): reading it during composition
    // would subscribe to the per-frame position state. The snapshotFlow
    // below emits the current position immediately on first collection.
    var activeIndex by remember(lines) { mutableIntStateOf(-1) }

    LaunchedEffect(lines) {
        snapshotFlow { playbackPosition() }
            .map { pos -> indexOfActiveAcidLine(lines, pos) }
            .distinctUntilChanged()
            .collect { activeIndex = it }
    }

    val activeLine = lines.getOrNull(activeIndex)
    val activeText = activeLine?.lineText()?.trim().orEmpty()
    val words =
        if (activeText.isEmpty()) {
            emptyList()
        } else {
            activeText.split(Regex("\\s+")).filter { it.isNotEmpty() }
        }

    val invert = activeIndex >= 0 && words.isNotEmpty() && isAcidPopInvert(activeIndex, words.size)
    val backgroundColor = if (invert) AcidLime else Cobalt
    val foregroundColor = if (invert) Cobalt else AcidLime
    val archetype = acidPopArchetype(activeIndex, words.size)

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(backgroundColor)
                .combinedClickable(
                    onClick = { activeLine?.let { onLineClicked(it) } },
                    onLongClick = { activeLine?.let { onLinePressed(it) } },
                ),
    ) {
        if (activeLine == null || words.isEmpty()) {
            // Instrumental / blank / before-first-line: calm cobalt stage
            // with a single centred acid dot. Never a full lime screen.
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(14.dp)
                            .background(AcidLime, shape = CircleShape),
                )
            }
        } else {
            when (archetype) {
                AcidPopArchetype.TILTED_HERO -> {
                    // Phase 2: spring tilt-settle entrance for the hero word.
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = words.first(),
                            style = acidTextStyle(98.sp, foregroundColor),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier =
                                Modifier
                                    .padding(horizontal = 16.dp)
                                    .graphicsLayer { rotationZ = -7f },
                        )
                    }
                }

                AcidPopArchetype.STACKED_PHRASE -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 20.dp),
                        ) {
                            words.forEach { word ->
                                Text(
                                    text = word,
                                    style = acidTextStyle(43.sp, foregroundColor),
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }

                AcidPopArchetype.GHOST_ECHO -> {
                    // Phase 2: continuous ghost-scroll — echoes drift upward
                    // and fade on a frame clock instead of sitting offset.
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .padding(top = 72.dp, start = 20.dp, end = 20.dp),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = activeText,
                                style = acidTextStyle(40.sp, foregroundColor),
                                textAlign = TextAlign.Center,
                            )
                            listOf(0.28f, 0.14f, 0.06f).forEachIndexed { echoIndex, echoAlpha ->
                                Text(
                                    text = activeText,
                                    style =
                                        acidTextStyle(
                                            40.sp,
                                            foregroundColor.copy(alpha = echoAlpha),
                                        ),
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.offset(y = ((echoIndex + 1) * 4).dp),
                                )
                            }
                        }
                    }
                }

                AcidPopArchetype.GIANT_SLAM_INVERT -> {
                    // Phase 2: spring slam (scale/translate overshoot on the
                    // line change) wraps this branch; Phase 1 is static.
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = activeText,
                            style = acidTextStyle(84.sp, foregroundColor),
                            textAlign = TextAlign.Center,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun acidTextStyle(
    fontSize: TextUnit,
    color: Color,
): TextStyle =
    TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Black,
        fontSize = fontSize,
        lineHeight = (fontSize.value * 1.05f).sp,
        letterSpacing = (-2).sp,
        color = color,
        textAlign = TextAlign.Center,
    )

/**
 * Active line index for [pos], or -1 before the first line / for an empty
 * list / when the active line's text is blank (instrumental marker).
 * Otherwise the last index whose start is at or before [pos] (Book pattern).
 */
private fun indexOfActiveAcidLine(
    lines: List<ISyncedLine>,
    pos: Int,
): Int {
    if (lines.isEmpty() || pos < lines.first().start) return -1
    var active = 0
    for (index in lines.indices) {
        if (lines[index].start <= pos) {
            active = index
        } else {
            break
        }
    }
    val clamped = active.coerceIn(0, lines.lastIndex)
    return if (lines[clamped].lineText().isBlank()) -1 else clamped
}
