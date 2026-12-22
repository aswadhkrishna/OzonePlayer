/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.component.lyrics

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeSyllable
import com.mocharealm.accompanist.lyrics.core.model.synced.SyncedLine
import java.util.Locale
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.KineticLyricsScriptMode

/**
 * Inspects enriched [lines] to determine which script/language modes meaningfully exist.
 * Single-language tracks (e.g. English-only) return only `[ORIGINAL]` so the switcher stays hidden.
 */
internal fun detectAvailableKineticScriptModes(
    lines: List<ISyncedLine>,
): List<KineticLyricsScriptMode> {
    var hasRomanized = false
    var hasTranslated = false

    for (line in lines) {
        val origNorm = extractOriginalLineText(line).trim().lowercase(Locale.ROOT)
        if (origNorm.isEmpty()) continue

        val romText = extractRomanizedLineText(line)?.trim().orEmpty()
        val romNorm = romText.lowercase(Locale.ROOT)
        if (romNorm.isNotEmpty() && romNorm != origNorm) {
            hasRomanized = true
        }

        val transText = extractTranslatedLineText(line)?.trim().orEmpty()
        val transNorm = transText.lowercase(Locale.ROOT)
        if (transNorm.isNotEmpty() && transNorm != origNorm && transNorm != romNorm) {
            hasTranslated = true
        }

        if (hasRomanized && hasTranslated) break
    }

    val modes = mutableListOf(KineticLyricsScriptMode.ORIGINAL)
    if (hasRomanized) modes += KineticLyricsScriptMode.ROMANIZED
    if (hasTranslated) modes += KineticLyricsScriptMode.TRANSLATED
    return modes
}

internal fun resolveEffectiveKineticScriptMode(
    preferred: KineticLyricsScriptMode,
    available: List<KineticLyricsScriptMode>,
): KineticLyricsScriptMode =
    when {
        preferred in available -> preferred
        preferred == KineticLyricsScriptMode.TRANSLATED && KineticLyricsScriptMode.ROMANIZED in available ->
            KineticLyricsScriptMode.ROMANIZED
        else -> KineticLyricsScriptMode.ORIGINAL
    }

/**
 * Maps [lines] to the requested [effectiveMode] while preserving word-level timestamps
 * for ALL 5 Kinetic Lyrics modes automatically.
 */
internal fun resolveKineticLines(
    lines: List<ISyncedLine>,
    effectiveMode: KineticLyricsScriptMode,
): List<ISyncedLine> {
    if (effectiveMode == KineticLyricsScriptMode.ORIGINAL || lines.isEmpty()) {
        return lines
    }
    return lines.map { line ->
        when (effectiveMode) {
            KineticLyricsScriptMode.ROMANIZED -> mapLineToRomanized(line)
            KineticLyricsScriptMode.TRANSLATED -> mapLineToTranslated(line)
            KineticLyricsScriptMode.ORIGINAL -> line
        }
    }
}

private fun mapLineToRomanized(line: ISyncedLine): ISyncedLine {
    if (line is KaraokeLine && line.syllables.isNotEmpty()) {
        val hasPerWordRom = line.syllables.any { !it.phonetic.isNullOrBlank() }
        if (hasPerWordRom) {
            val syllables = line.syllables
            val newSyllables =
                syllables.mapIndexed { idx, s ->
                    if (s.content.isBlank()) {
                        KaraokeSyllable(
                            content = " ",
                            start = s.start,
                            end = s.end,
                            phonetic = null,
                        )
                    } else {
                        val trimmedRom = s.phonetic?.trim()?.takeIf { it.isNotEmpty() }
                        val core = trimmedRom ?: s.content.trim()
                        val hadLeadingSpace = s.content.firstOrNull()?.isWhitespace() == true
                        val hadTrailingSpace = s.content.lastOrNull()?.isWhitespace() == true
                        val next = syllables.getOrNull(idx + 1)
                        val nextNeedsSeparator =
                            next != null &&
                                next.content.isNotBlank() &&
                                next.content.firstOrNull()?.isWhitespace() != true &&
                                (trimmedRom != null || !next.phonetic.isNullOrBlank())
                        val content =
                            buildString {
                                if (hadLeadingSpace && idx > 0) append(' ')
                                append(core)
                                if (idx < syllables.lastIndex && (hadTrailingSpace || nextNeedsSeparator)) {
                                    append(' ')
                                }
                            }
                        KaraokeSyllable(
                            content = content,
                            start = s.start,
                            end = s.end,
                            phonetic = null,
                        )
                    }
                }
            return replaceKaraokeSyllables(line, newSyllables)
        }
        val romLine = line.phonetic?.trim()?.takeIf { it.isNotEmpty() } ?: return line
        return replaceKaraokeWithTokens(line, romLine)
    }
    val romText = extractRomanizedLineText(line)?.trim()?.takeIf { it.isNotEmpty() } ?: return line
    return SyncedLine(
        content = romText,
        translation = extractTranslatedLineText(line),
        start = line.start,
        end = line.end,
    )
}

private fun mapLineToTranslated(line: ISyncedLine): ISyncedLine {
    val transText = extractTranslatedLineText(line)?.trim()?.takeIf { it.isNotEmpty() } ?: return line
    if (line is KaraokeLine && line.syllables.isNotEmpty()) {
        return replaceKaraokeWithTokens(line, transText)
    }
    return SyncedLine(
        content = transText,
        translation = null,
        start = line.start,
        end = line.end,
    )
}

private fun replaceKaraokeWithTokens(
    line: KaraokeLine,
    targetText: String,
): KaraokeLine {
    val tokens = targetText.split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return line
    val origSyllables = line.syllables

    val newSyllables =
        if (tokens.size == origSyllables.size) {
            origSyllables.mapIndexed { idx, s ->
                val text = if (idx < tokens.lastIndex) "${tokens[idx]} " else tokens[idx]
                KaraokeSyllable(content = text, start = s.start, end = s.end, phonetic = null)
            }
        } else {
            val lineStart = origSyllables.first().start
            val lineEnd = origSyllables.last().end.coerceAtLeast(lineStart + tokens.size * 120)
            val span = (lineEnd - lineStart).coerceAtLeast(tokens.size * 120)
            val totalWeight = tokens.sumOf { it.length.coerceAtLeast(1) }.toFloat()
            var cursor = lineStart.toFloat()
            tokens.mapIndexed { idx, token ->
                val dur = span * (token.length.coerceAtLeast(1) / totalWeight)
                val s = cursor.toInt()
                val e = (cursor + dur).toInt().coerceAtLeast(s + 1)
                cursor += dur
                val text = if (idx < tokens.lastIndex) "$token " else token
                KaraokeSyllable(content = text, start = s, end = e, phonetic = null)
            }
        }
    return replaceKaraokeSyllables(line, newSyllables)
}

private fun replaceKaraokeSyllables(
    line: KaraokeLine,
    newSyllables: List<KaraokeSyllable>,
): KaraokeLine =
    when (line) {
        is KaraokeLine.AccompanimentKaraokeLine ->
            KaraokeLine.AccompanimentKaraokeLine(
                syllables = newSyllables,
                translation = line.translation,
                alignment = line.alignment,
                start = line.start,
                end = line.end,
                phonetic = null,
            )
        is KaraokeLine.MainKaraokeLine ->
            KaraokeLine.MainKaraokeLine(
                syllables = newSyllables,
                translation = line.translation,
                alignment = line.alignment,
                start = line.start,
                end = line.end,
                phonetic = null,
                accompanimentLines = line.accompanimentLines,
            )
        else -> line
    }

private fun extractOriginalLineText(line: ISyncedLine): String =
    when (line) {
        is KaraokeLine -> line.syllables.joinToString("") { it.content }
        is SyncedLine -> line.content
        else -> line.lineText()
    }

private fun extractRomanizedLineText(line: ISyncedLine): String? =
    when (line) {
        is KaraokeLine -> {
            val fromSyllables =
                line.syllables.mapNotNull { it.phonetic?.trim()?.takeIf(String::isNotEmpty) }
            if (fromSyllables.isNotEmpty()) {
                fromSyllables.joinToString(" ")
            } else {
                line.phonetic?.trim()?.takeIf(String::isNotEmpty)
            }
        }
        else -> null
    }

private fun extractTranslatedLineText(line: ISyncedLine): String? =
    when (line) {
        is KaraokeLine -> line.translation
        is SyncedLine -> line.translation
        else -> null
    }?.trim()?.takeIf(String::isNotEmpty)

/**
 * Lightweight reactive snapshot hoisted from [LyricsDisplayView] so the inline
 * script toggle can sit cleanly beside the Like button in `PlayerMetadata`, and
 * the full-screen toggle can sit beside the `⋮` button in `LyricsHeader`,
 * keeping the kinetic lyrics canvas 100% clean.
 */
@Immutable
internal data class KineticScriptSwitcherSnapshot(
    val activeMode: KineticLyricsScriptMode,
    val accentColor: Color?,
    val onCycle: () -> Unit,
)

internal object KineticScriptSwitcherBridge {
    var inlineSnapshot by mutableStateOf<KineticScriptSwitcherSnapshot?>(null)
    var fullscreenSnapshot by mutableStateOf<KineticScriptSwitcherSnapshot?>(null)
}

/**
 * Compact capsule script toggle placed beside the Like (heart) button on the
 * Player action row or beside the `⋮` icon in the full-screen lyrics header.
 */
@Composable
internal fun KineticScriptActionButton(
    snapshot: KineticScriptSwitcherSnapshot,
    modifier: Modifier = Modifier,
) {
    val label =
        when (snapshot.activeMode) {
            KineticLyricsScriptMode.ORIGINAL -> stringResource(R.string.kinetic_script_original)
            KineticLyricsScriptMode.ROMANIZED -> stringResource(R.string.kinetic_script_romanized)
            KineticLyricsScriptMode.TRANSLATED -> stringResource(R.string.kinetic_script_translated)
        }
    val desc = stringResource(R.string.kinetic_script_switch_desc)
    val isAlternate = snapshot.activeMode != KineticLyricsScriptMode.ORIGINAL
    val accent = snapshot.accentColor
    val bgColor =
        when {
            isAlternate && accent != null -> accent.copy(alpha = 0.24f)
            isAlternate -> Color.White.copy(alpha = 0.24f)
            else -> Color.White.copy(alpha = 0.12f)
        }
    val borderColor =
        when {
            isAlternate && accent != null -> accent.copy(alpha = 0.58f)
            isAlternate -> Color.White.copy(alpha = 0.42f)
            else -> Color.White.copy(alpha = 0.18f)
        }
    val contentTint = Color.White.copy(alpha = if (isAlternate) 0.96f else 0.86f)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        modifier =
            modifier
                .height(30.dp)
                .clip(RoundedCornerShape(50))
                .background(bgColor)
                .border(0.75.dp, borderColor, RoundedCornerShape(50))
                .semantics { contentDescription = desc }
                .clickable(onClick = snapshot.onCycle)
                .padding(horizontal = 8.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Translate,
            contentDescription = null,
            tint = contentTint,
            modifier = Modifier.size(13.dp),
        )
        Text(
            text = label,
            color = contentTint,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}
