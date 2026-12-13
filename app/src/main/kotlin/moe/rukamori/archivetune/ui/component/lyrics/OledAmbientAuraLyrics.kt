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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

// Phase 1 colour tokens — kept as named vals for Phase 2/3 reuse (AGSL silk
// aura uniforms and the continuous pink-glow sweep will read these).
private val OledBlack = Color(0xFF000000)
private val IceBlueStart = Color(0xFF8FB8FF)
private val IceBlueEnd = Color(0xFF5E6BFF)
private val RoseStart = Color(0xFFFF3D81)
private val RoseEnd = Color(0xFFC94BFF)
private val IceWhite = Color(0xFFE2ECFF)
private val IceGradientEnd = Color(0xFFC8D8FF)
private val PinkStart = Color(0xFFFF4588)
private val PinkEnd = Color(0xFFFF6BA8)

private const val OLED_UPCOMING_WORD_ALPHA = 0.22f

/**
 * OLED Ambient Aura lyrics mode.
 *
 * Phase 1 (this file): static layout only — pure-black stage, a static
 * bottom silk aura built from layered Compose radial gradients, and one
 * centred active line. There is intentionally no frame clock here (no
 * `withFrameNanos`), no RuntimeShader/AGSL, and no animation: the active
 * word/line are derived index-wise from [playbackPosition] via
 * `snapshotFlow` + `distinctUntilChanged` (Book/Tunnel Phase-1 pattern),
 * so recomposition happens only when the active word changes.
 *
 * Phase 2 (not implemented here): continuous draw-phase playback reads
 * (`withFrameNanos`) driving a silk-aura flow and the active-word pink
 * glow sweep inside the current word, replacing the index stepping below.
 *
 * Phase 3 (not implemented here): AGSL `RuntimeShader` silk aura on the
 * bottom lobes (guarded API 33+, gradient fallback retained) plus host
 * contrast polish. The lobes below mark the intended insertion layer.
 *
 * Word timing reuses [buildTimedWordsFromLines] from the Z-Axis Tunnel
 * file (same package, no duplicate TimedWord): the active word index is
 * the TimedWord whose `[startMs, endMs)` contains the playback position.
 * Display words are the active line's text split on whitespace; when the
 * TimedWord count for the line does not match the split-word count
 * (e.g. karaoke syllable fragments ≠ words) the pink active-word state is
 * dropped for that line and every word renders ice — a deliberate
 * Phase-1 static fallback, documented here rather than silently
 * mis-highlighting a neighbouring word.
 */
@Composable
internal fun OledAmbientAuraLyricsView(
    lines: List<ISyncedLine>,
    playbackPosition: () -> Int,
    onLineClicked: (ISyncedLine) -> Unit,
    onLinePressed: (ISyncedLine) -> Unit,
    modifier: Modifier = Modifier,
) {
    val timedWords = remember(lines) { buildTimedWordsFromLines(lines) }

    var activeWordIndex by remember(timedWords) { mutableIntStateOf(-1) }

    LaunchedEffect(timedWords) {
        snapshotFlow { playbackPosition() }
            .map { pos -> indexOfActiveOledWord(timedWords, pos) }
            .distinctUntilChanged()
            .collect { activeWordIndex = it }
    }

    val activeLineIndex =
        timedWords.getOrNull(activeWordIndex)?.lineIndex ?: -1
    val activeLine = lines.getOrNull(activeLineIndex)
    val activeText = activeLine?.lineText()?.trim().orEmpty()
    val displayWords =
        if (activeText.isEmpty()) {
            emptyList()
        } else {
            activeText.split(Regex("\\s+")).filter { it.isNotEmpty() }
        }

    // Index of the active word inside the active line, only when the
    // TimedWord list and the split display words agree 1:1 (see KDoc).
    val lineTimedWords = timedWords.filter { it.lineIndex == activeLineIndex }
    val activeWordWithinLine =
        if (activeLineIndex >= 0 && lineTimedWords.size == displayWords.size) {
            lineTimedWords.indexOfFirst { it.index == activeWordIndex }
        } else {
            -1
        }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(OledBlack)
                .combinedClickable(
                    onClick = { activeLine?.let { onLineClicked(it) } },
                    onLongClick = { activeLine?.let { onLinePressed(it) } },
                ),
    ) {
        // Bottom silk aura (Phase 1): two feathered radial-gradient lobes
        // anchored to the bottom edge, together occupying roughly the
        // bottom 40% of the stage; the top stays pure black.
        // Phase 2: flow/drift these lobes with continuous time.
        // Phase 3: replace/augment with the AGSL silk shader layer here.
        Box(
            modifier =
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(0.72f)
                    .fillMaxHeight(0.40f)
                    .background(
                        Brush.radialGradient(
                            colors =
                                listOf(
                                    IceBlueStart.copy(alpha = 0.45f),
                                    IceBlueEnd.copy(alpha = 0.25f),
                                    Color.Transparent,
                                ),
                        ),
                    ),
        )
        Box(
            modifier =
                Modifier
                    .align(Alignment.BottomEnd)
                    .fillMaxWidth(0.72f)
                    .fillMaxHeight(0.40f)
                    .background(
                        Brush.radialGradient(
                            colors =
                                listOf(
                                    RoseStart.copy(alpha = 0.45f),
                                    RoseEnd.copy(alpha = 0.25f),
                                    Color.Transparent,
                                ),
                        ),
                    ),
        )

        // No active/blank line (intro, instrumental gap): render only the
        // black stage + aura above — no stale text.
        if (activeLine != null && displayWords.isNotEmpty()) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(bottom = 64.dp, start = 24.dp, end = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                // Phase 2: continuous pink-glow sweep within the active
                // word and aura breathing on instrumental holds go here.
                if (displayWords.size <= 2) {
                    val fontSize = 62.sp
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        displayWords.forEachIndexed { wordIndex, word ->
                            // Brush lives on the SpanStyle (primary
                            // TextStyle has no brush param — see
                            // oledWordTextStyle); same pattern as the
                            // multi-word branch below.
                            Text(
                                text =
                                    buildAnnotatedString {
                                        withStyle(
                                            oledWordSpanStyle(
                                                wordIndex,
                                                activeWordWithinLine,
                                            ),
                                        ) {
                                            append(word)
                                        }
                                    },
                                style =
                                    oledWordTextStyle(
                                        fontSize = fontSize,
                                        wordIndex = wordIndex,
                                        activeWordWithinLine = activeWordWithinLine,
                                    ),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                } else {
                    val fontSize = 38.sp
                    Text(
                        text =
                            buildAnnotatedString {
                                displayWords.forEachIndexed { wordIndex, word ->
                                    withStyle(oledWordSpanStyle(wordIndex, activeWordWithinLine)) {
                                        append(word)
                                    }
                                    if (wordIndex < displayWords.lastIndex) append(" ")
                                }
                            },
                        style =
                            TextStyle(
                                fontFamily = FontFamily.SansSerif,
                                fontWeight = FontWeight.Black,
                                fontSize = fontSize,
                                lineHeight = (fontSize.value * 1.08f).sp,
                                letterSpacing = (-1.2).sp,
                                color = IceWhite,
                                textAlign = TextAlign.Center,
                            ),
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/** Last TimedWord whose `[startMs, endMs)` contains [posMs], or -1 (before first / in a gap). Local copy of the Tunnel Phase-1 lookup (that one is private to its file). */
private fun indexOfActiveOledWord(
    words: List<TimedWord>,
    posMs: Int,
): Int {
    val pos = posMs.toLong()
    for (index in words.indices) {
        val word = words[index]
        if (pos < word.startMs) return -1
        if (pos < word.endMs) return index
    }
    return -1
}

private fun oledIceBrush(alpha: Float = 1f): Brush =
    Brush.verticalGradient(
        colors =
            listOf(
                Color.White.copy(alpha = alpha),
                IceGradientEnd.copy(alpha = alpha),
            ),
    )

private fun oledPinkBrush(): Brush =
    Brush.verticalGradient(colors = listOf(PinkStart, PinkEnd))

/**
 * Span style for one display word: sung/current words ice ([IceWhite]
 * gradient), the active word pink with a glow shadow, upcoming words ice
 * at [OLED_UPCOMING_WORD_ALPHA]. When [activeWordWithinLine] is -1
 * (Phase-1 fallback, see KDoc) every word is ice.
 */
private fun oledWordSpanStyle(
    wordIndex: Int,
    activeWordWithinLine: Int,
): SpanStyle =
    when {
        activeWordWithinLine >= 0 && wordIndex == activeWordWithinLine ->
            SpanStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Black,
                brush = oledPinkBrush(),
                shadow =
                    Shadow(
                        color = PinkStart.copy(alpha = 0.55f),
                        offset = Offset.Zero,
                        blurRadius = 24f,
                    ),
            )
        activeWordWithinLine >= 0 && wordIndex > activeWordWithinLine ->
            SpanStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Black,
                brush = oledIceBrush(alpha = OLED_UPCOMING_WORD_ALPHA),
            )
        else ->
            SpanStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Black,
                brush = oledIceBrush(),
            )
    }

private fun oledWordTextStyle(
    fontSize: androidx.compose.ui.unit.TextUnit,
    wordIndex: Int,
    activeWordWithinLine: Int,
): TextStyle {
    val spanStyle = oledWordSpanStyle(wordIndex, activeWordWithinLine)
    // Primary TextStyle constructor — it has no `brush` parameter in this
    // Compose version (see PlayerLiveLyricLine), so passing `brush =`
    // resolves to the secondary (brush, textAlign, spanStyle,
    // paragraphStyle) constructor and fails. The brush gradient lives on
    // the SpanStyle applied by the caller via withStyle(...); this base
    // style carries size/weight/spacing/alignment and the span's shadow
    // (which the primary constructor does accept).
    return TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Black,
        fontSize = fontSize,
        lineHeight = (fontSize.value * 1.08f).sp,
        letterSpacing = (-1.2).sp,
        shadow = spanStyle.shadow,
        color = IceWhite,
        textAlign = TextAlign.Center,
    )
}
