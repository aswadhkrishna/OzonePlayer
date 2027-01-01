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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

// Phase 1 colour tokens — private vals for Phase 2/3 reuse (animations and
// host contrast will read these).
private val EditorialGalleryBg = Color(0xFFF0F3F8)
private val EditorialInk = Color(0xFF0D0F14)
private val EditorialNoirBg = Color(0xFF06070A)
private val EditorialSwissBg = Color(0xFFEEF2FA)
private val EditorialSwissInk = Color(0xFF181B22)

/** Static poster archetypes for Editorial Swiss & Ghost-Echo (Phase 1). */
internal enum class EditorialArchetype {
    GALLERY_WHITE,
    NOIR,
    SWISS_GHOST,
}

/**
 * Deterministic archetype picker (pure, no composition state):
 *
 * - [EditorialArchetype.NOIR] for 1–2 word lines, plus every 4th line
 *   (`lineIndex % 4 == 3`);
 * - [EditorialArchetype.SWISS_GHOST] for 5+ word lines, plus every line
 *   with `lineIndex % 3 == 1`;
 * - [EditorialArchetype.GALLERY_WHITE] otherwise, and for the empty stage
 *   (`lineIndex < 0` or no words, e.g. intro / instrumental gaps).
 */
internal fun editorialArchetype(
    lineIndex: Int,
    wordCount: Int,
): EditorialArchetype =
    when {
        lineIndex < 0 || wordCount <= 0 -> EditorialArchetype.GALLERY_WHITE
        wordCount in 1..2 -> EditorialArchetype.NOIR
        lineIndex % 4 == 3 -> EditorialArchetype.NOIR
        wordCount >= 5 || lineIndex % 3 == 1 -> EditorialArchetype.SWISS_GHOST
        else -> EditorialArchetype.GALLERY_WHITE
    }

/**
 * Editorial Swiss & Ghost-Echo lyrics mode.
 *
 * Phase 1 (this file): STATIC layouts only for the three archetypes above —
 * no `withFrameNanos` frame clock, no drawing-phase clock reads, no
 * `RuntimeShader`/AGSL, and no animations. The active line is derived from
 * [playbackPosition] via `snapshotFlow` + `distinctUntilChanged` on the
 * line index (Book/Acid Phase-1 coarse pattern), and the archetype comes
 * from the pure deterministic [editorialArchetype] helper, so a given line
 * always picks the same poster layout. Each archetype caps its static text
 * (Gallery/noir/swiss show at most 3/3/4 words); the full line is deferred
 * to Phase 2 chunking, not truncated here by design beyond that cap.
 *
 * - Gallery White (`EditorialGalleryBg`): stretched bold serif rows
 *   (3-word chunks, max 3 rows). The whole column sits in ONE
 *   `graphicsLayer { scaleX = 0.56; scaleY = 1.55 }` so rows cannot
 *   overlap; layout width is compensated with `requiredWidth(maxWidth *
 *   1.52)` — `requiredWidth` ignores parent coercion, unlike `width()` —
 *   so the visual width is ~85% of the stage (1.52 * 0.56 ≈ 0.85) after
 *   the `graphicsLayer` scale. An empty stage (intro / blank line) shows
 *   a single small ink dot.
 * - Noir (`EditorialNoirBg`): tall condensed white serif caps
 *   (`scaleX = 0.58; scaleY = 1.45`, layout width
 *   `requiredWidth(maxWidth * 1.45)`, visual ≈ 84%), at most 3 words in
 *   2-word rows.
 * - Swiss Ghost (`EditorialSwissBg`): light sans phrase (natural case, at
 *   most 4 words) over a 2.6× blurred ghost echo at 12% ink alpha.
 *
 * Phase 2 deferrals (not implemented here): `withFrameNanos` word-progress
 * chunking using the same-package `buildTimedWordsFromLines` / `TimedWord`
 * from `ZAxisTunnelLyrics.kt` to filter chunks by sung progress (Phase 1
 * deliberately does not call it — syllable fragments would corrupt phrase
 * text), the noir micro-settle scale animation, ghost-echo drift, and the
 * outgoing ghost fade.
 *
 * Phase 3 deferrals (not implemented here): AGSL grain on API 33+, and
 * dynamic control contrast in `LyricsContentCard` / `LyricsOverArtwork`
 * (Phase 1 leaves those hosts untouched).
 *
 * Font note: there is no bundled serif/light font in `res/font` (only
 * google_sans / poppins / sfprodisplaybold, and no lyrics mode uses
 * `R.font`), so the platform `FontFamily.Serif` / `FontFamily.SansSerif`
 * used here — mirroring Book Highlight — is intentional for Phase 1.
 */
@Composable
internal fun EditorialSwissLyricsView(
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
            .map { pos -> indexOfActiveEditorialLine(lines, pos) }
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

    // Archetype (and therefore background) is computed before the root box
    // so the background swaps atomically with the line change.
    val archetype = editorialArchetype(activeIndex, words.size)
    val backgroundColor =
        when (archetype) {
            EditorialArchetype.GALLERY_WHITE -> EditorialGalleryBg
            EditorialArchetype.NOIR -> EditorialNoirBg
            EditorialArchetype.SWISS_GHOST -> EditorialSwissBg
        }

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .background(backgroundColor)
                .combinedClickable(
                    onClick = { activeLine?.let { onLineClicked(it) } },
                    onLongClick = { activeLine?.let { onLinePressed(it) } },
                ),
    ) {
        // Captured here, where the BoxWithConstraints receiver is still in
        // scope: the nested inner Box scopes below shadow it, so maxWidth
        // cannot be read at the requiredWidth call sites.
        val containerMaxWidth = maxWidth
        if (words.isEmpty()) {
            // Empty stage (before first line / blank active line): calm
            // Gallery White stage with a single small ink dot. Never crash.
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(8.dp)
                            .background(EditorialInk.copy(alpha = 0.35f), shape = CircleShape),
                )
            }
        } else {
            when (archetype) {
                EditorialArchetype.GALLERY_WHITE -> {
                    // Phase 2: outgoing ghost fade for the previous chunk.
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier =
                                Modifier
                                    .requiredWidth(containerMaxWidth * 1.52f)
                                    .padding(vertical = 24.dp)
                                    .graphicsLayer {
                                        scaleX = 0.56f
                                        scaleY = 1.55f
                                        clip = false
                                    },
                        ) {
                            words.chunked(3).take(3).forEach { chunk ->
                                Text(
                                    text = chunk.joinToString(" ").uppercase(),
                                    fontFamily = FontFamily.Serif,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 46.sp,
                                    lineHeight = 50.sp,
                                    letterSpacing = 0.5.sp,
                                    color = EditorialInk,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }

                EditorialArchetype.NOIR -> {
                    // Phase 2: micro-settle scale animation on line change.
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        val fontSize = if (words.size <= 2) 64.sp else 48.sp
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier =
                                Modifier
                                    .requiredWidth(containerMaxWidth * 1.45f)
                                    .graphicsLayer {
                                        scaleX = 0.58f
                                        scaleY = 1.45f
                                        clip = false
                                    },
                        ) {
                            words.take(3).chunked(2).forEach { chunk ->
                                Text(
                                    text = chunk.joinToString(" ").uppercase(),
                                    fontFamily = FontFamily.Serif,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = fontSize,
                                    lineHeight = fontSize,
                                    color = Color.White,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }

                EditorialArchetype.SWISS_GHOST -> {
                    // Phase 2: ghost-echo drift on a frame clock.
                    val phrase = words.take(4).joinToString(" ")
                    val fontSize = if (words.size <= 2) 44.sp else 36.sp
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        // Ghost echo behind the foreground phrase (z-order:
                        // ghost first, foreground on top). Soften alpha on API < 31 / CINEMA_LITE
                        // where Modifier.blur is a no-op so watermark stays editorial.
                        val canBlurGhost =
                            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
                                moe.rukamori.archivetune.LocalVisualPerformanceMode.current == moe.rukamori.archivetune.VisualPerformanceMode.FULL
                        Text(
                            text = phrase,
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.Light,
                            fontSize = fontSize,
                            letterSpacing = (-0.3).sp,
                            color = EditorialSwissInk.copy(alpha = if (canBlurGhost) 0.12f else 0.12f * 0.30f),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            modifier =
                                Modifier
                                    .graphicsLayer {
                                        scaleX = 2.6f
                                        scaleY = 2.6f
                                        clip = false
                                    }
                                    .then(if (canBlurGhost) Modifier.blur(5.dp) else Modifier),
                        )
                        Text(
                            text = phrase,
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.Light,
                            fontSize = fontSize,
                            letterSpacing = (-0.3).sp,
                            color = EditorialSwissInk,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 20.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Active line index for [pos], or -1 before the first line / for an empty
 * list / when the active line's text is blank (instrumental marker).
 * Otherwise the last index whose start is at or before [pos] (Book pattern,
 * but calm-empty before the first line instead of Book's show-first-line).
 */
private fun indexOfActiveEditorialLine(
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
