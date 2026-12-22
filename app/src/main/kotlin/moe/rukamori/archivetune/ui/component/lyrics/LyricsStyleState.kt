/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.component.lyrics

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.sp
import moe.rukamori.archivetune.constants.LyricsAnimationStyle
import moe.rukamori.archivetune.constants.LyricsAnimationStyleKey
import moe.rukamori.archivetune.constants.LyricsClickKey
import moe.rukamori.archivetune.constants.LyricsLineBlurKey
import moe.rukamori.archivetune.constants.LyricsLineSpacingKey
import moe.rukamori.archivetune.constants.LyricsRomanizeChineseKey
import moe.rukamori.archivetune.constants.LyricsRomanizeHindiKey
import moe.rukamori.archivetune.constants.LyricsRomanizeJapaneseKey
import moe.rukamori.archivetune.constants.LyricsRomanizeKannadaKey
import moe.rukamori.archivetune.constants.LyricsRomanizeKoreanKey
import moe.rukamori.archivetune.constants.LyricsRomanizeMalayalamKey
import moe.rukamori.archivetune.constants.LyricsRomanizeOtherLanguagesKey
import moe.rukamori.archivetune.constants.LyricsRomanizeTamilKey
import moe.rukamori.archivetune.constants.LyricsRomanizeTeluguKey
import moe.rukamori.archivetune.constants.LyricsTextSizeKey
import moe.rukamori.archivetune.constants.PlayerBackgroundStyle
import moe.rukamori.archivetune.constants.PlayerBackgroundStyleKey
import moe.rukamori.archivetune.lyrics.LyricsRomanizationPreferences
import moe.rukamori.archivetune.ui.theme.rememberArchiveTuneLyricsFontFamily
import moe.rukamori.archivetune.utils.rememberEnumPreference
import moe.rukamori.archivetune.utils.rememberPreference

@Stable
internal class LyricsStyleState(
    val lyricsStyle: LyricsAnimationStyle,
    val lyricsClick: Boolean,
    val lyricsTextSize: Float,
    val lyricsLineSpacing: Float,
    val lyricsLineBlur: Boolean,
    val romanizationPreferences: LyricsRomanizationPreferences,
    val textColor: Color,
    val normalTextStyle: TextStyle,
    val accompanimentTextStyle: TextStyle,
    val phoneticTextStyle: TextStyle,
)

@Composable
internal fun rememberLyricsStyleState(
    textColorOverride: Color?,
    lyricsLineBlurOverride: Boolean?,
): LyricsStyleState {
    val (lyricsClick) = rememberPreference(LyricsClickKey, defaultValue = true)
    val (lyricsTextSize) = rememberPreference(LyricsTextSizeKey, defaultValue = 26f)
    val (lyricsLineSpacing) = rememberPreference(LyricsLineSpacingKey, defaultValue = 1.3f)
    val (lyricsLineBlurPreference) = rememberPreference(LyricsLineBlurKey, defaultValue = true)
    val (romanizeChinese) = rememberPreference(LyricsRomanizeChineseKey, defaultValue = true)
    val (romanizeHindi) = rememberPreference(LyricsRomanizeHindiKey, defaultValue = true)
    val (romanizeJapanese) = rememberPreference(LyricsRomanizeJapaneseKey, defaultValue = true)
    val (romanizeKorean) = rememberPreference(LyricsRomanizeKoreanKey, defaultValue = true)
    val (romanizeMalayalam) = rememberPreference(LyricsRomanizeMalayalamKey, defaultValue = true)
    val (romanizeTamil) = rememberPreference(LyricsRomanizeTamilKey, defaultValue = true)
    val (romanizeTelugu) = rememberPreference(LyricsRomanizeTeluguKey, defaultValue = true)
    val (romanizeKannada) = rememberPreference(LyricsRomanizeKannadaKey, defaultValue = true)
    val (romanizeOtherLanguages) = rememberPreference(LyricsRomanizeOtherLanguagesKey, defaultValue = true)

    val romanizationPreferences =
        remember(
            romanizeJapanese,
            romanizeKorean,
            romanizeChinese,
            romanizeHindi,
            romanizeMalayalam,
            romanizeTamil,
            romanizeTelugu,
            romanizeKannada,
            romanizeOtherLanguages,
        ) {
            LyricsRomanizationPreferences(
                romanizeJapanese = romanizeJapanese,
                romanizeKorean = romanizeKorean,
                romanizeChinese = romanizeChinese,
                romanizeHindi = romanizeHindi,
                romanizeMalayalam = romanizeMalayalam,
                romanizeTamil = romanizeTamil,
                romanizeTelugu = romanizeTelugu,
                romanizeKannada = romanizeKannada,
                romanizeOther = romanizeOtherLanguages,
            )
        }

    val lyricsFontFamily = rememberArchiveTuneLyricsFontFamily()
    val rawLyricsStyle by rememberEnumPreference(LyricsAnimationStyleKey, LyricsAnimationStyle.TYPE_GARDEN)
    // Coerce legacy removed styles cleanly so existing installs always land on an active style.
    val lyricsStyle =
        when (rawLyricsStyle) {
            LyricsAnimationStyle.LETTER_MOTION,
            LyricsAnimationStyle.FLOW,
            LyricsAnimationStyle.HALO,
            LyricsAnimationStyle.APPLE,
            LyricsAnimationStyle.GLOW,
            LyricsAnimationStyle.ACID_POP_DUOTONE,
            LyricsAnimationStyle.EDITORIAL_SWISS,
            -> LyricsAnimationStyle.TYPE_GARDEN
            else -> rawLyricsStyle
        }
    val playerBackground by rememberEnumPreference(PlayerBackgroundStyleKey, PlayerBackgroundStyle.DEFAULT)
    val textColor =
        textColorOverride ?: if (playerBackground == PlayerBackgroundStyle.DEFAULT) {
            MaterialTheme.colorScheme.onBackground
        } else {
            Color.White
        }
    val lyricsLineBlur =
        when (lyricsStyle) {
            LyricsAnimationStyle.HALO -> true
            LyricsAnimationStyle.NONE -> false
            LyricsAnimationStyle.BOOK_HIGHLIGHT, LyricsAnimationStyle.Z_AXIS_TUNNEL,
            LyricsAnimationStyle.OLED_AMBIENT_AURA, LyricsAnimationStyle.ACID_POP_DUOTONE,
            LyricsAnimationStyle.EDITORIAL_SWISS, LyricsAnimationStyle.TYPE_GARDEN,
            LyricsAnimationStyle.SAKURA_GARDEN,
            LyricsAnimationStyle.SONIC_GLITCH,
            LyricsAnimationStyle.CONSTELLATION, LyricsAnimationStyle.KINETIC_3D,
            LyricsAnimationStyle.POLARITY_CUT -> false
            else -> lyricsLineBlurOverride ?: lyricsLineBlurPreference
        }

    val styleLineHeightMultiplier =
        when (lyricsStyle) {
            LyricsAnimationStyle.FLOW -> maxOf(lyricsLineSpacing, 1.33f)
            LyricsAnimationStyle.HALO -> maxOf(lyricsLineSpacing, 1.38f)
            else -> lyricsLineSpacing
        }
    val styleLetterSpacing =
        when (lyricsStyle) {
            LyricsAnimationStyle.HALO -> (-0.7).sp
            LyricsAnimationStyle.FLOW -> (-0.4).sp
            else -> (-0.5).sp
        }
    val activeShadow =
        when (lyricsStyle) {
            LyricsAnimationStyle.HALO -> Shadow(textColor.copy(alpha = 0.36f), Offset.Zero, 18f)
            LyricsAnimationStyle.FLOW -> Shadow(Color.Black.copy(alpha = 0.42f), Offset(0f, 3f), 14f)
            LyricsAnimationStyle.GLOW, LyricsAnimationStyle.LETTER_MOTION, LyricsAnimationStyle.KARAOKE, LyricsAnimationStyle.APPLE ->
                Shadow(textColor.copy(alpha = 0.22f), Offset.Zero, 12f)
            LyricsAnimationStyle.BOOK_HIGHLIGHT, LyricsAnimationStyle.Z_AXIS_TUNNEL,
            LyricsAnimationStyle.OLED_AMBIENT_AURA, LyricsAnimationStyle.ACID_POP_DUOTONE,
            LyricsAnimationStyle.EDITORIAL_SWISS, LyricsAnimationStyle.TYPE_GARDEN,
            LyricsAnimationStyle.SAKURA_GARDEN,
            LyricsAnimationStyle.SONIC_GLITCH,
            LyricsAnimationStyle.CONSTELLATION, LyricsAnimationStyle.KINETIC_3D,
            LyricsAnimationStyle.POLARITY_CUT -> null
            else -> null
        }

    val typography = MaterialTheme.typography
    val normalTextStyle =
        remember(lyricsTextSize, styleLineHeightMultiplier, styleLetterSpacing, activeShadow, lyricsFontFamily, typography, lyricsStyle) {
            typography.headlineMedium.copy(
                fontSize = (lyricsTextSize * if (lyricsStyle == LyricsAnimationStyle.HALO) 1.04f else 1f).sp,
                lineHeight = (lyricsTextSize * styleLineHeightMultiplier).sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = styleLetterSpacing,
                fontFamily = lyricsFontFamily,
                shadow = activeShadow,
                textMotion =
                    if (lyricsStyle == LyricsAnimationStyle.NONE ||
                        lyricsStyle == LyricsAnimationStyle.BOOK_HIGHLIGHT ||
                        lyricsStyle == LyricsAnimationStyle.Z_AXIS_TUNNEL ||
                        lyricsStyle == LyricsAnimationStyle.OLED_AMBIENT_AURA ||
                        lyricsStyle == LyricsAnimationStyle.ACID_POP_DUOTONE ||
                        lyricsStyle == LyricsAnimationStyle.EDITORIAL_SWISS ||
                        lyricsStyle == LyricsAnimationStyle.TYPE_GARDEN ||
                        lyricsStyle == LyricsAnimationStyle.SAKURA_GARDEN ||
                        lyricsStyle == LyricsAnimationStyle.SONIC_GLITCH ||
                        lyricsStyle == LyricsAnimationStyle.CONSTELLATION ||
                        lyricsStyle == LyricsAnimationStyle.KINETIC_3D ||
                        lyricsStyle == LyricsAnimationStyle.POLARITY_CUT
                    ) {
                        TextMotion.Static
                    } else {
                        TextMotion.Animated
                    },
            )
        }
    val accompanimentTextStyle =
        remember(lyricsTextSize, lyricsLineSpacing, lyricsFontFamily, typography, textColor) {
            typography.titleLarge.copy(
                fontSize = (lyricsTextSize * 0.82f).sp,
                lineHeight = (lyricsTextSize * 0.82f * lyricsLineSpacing).sp,
                fontFamily = lyricsFontFamily,
                color = textColor.copy(alpha = 0.70f),
            )
        }
    val phoneticTextStyle =
        remember(lyricsTextSize, lyricsLineSpacing, typography) {
            typography.bodyMedium.copy(
                fontSize = (lyricsTextSize * 0.55f).sp,
                lineHeight = (lyricsTextSize * 0.55f * lyricsLineSpacing).sp,
                fontWeight = FontWeight.Normal,
            )
        }

    return remember(
        lyricsStyle,
        lyricsClick,
        lyricsTextSize,
        lyricsLineSpacing,
        lyricsLineBlur,
        romanizationPreferences,
        textColor,
        normalTextStyle,
        accompanimentTextStyle,
        phoneticTextStyle,
    ) {
        LyricsStyleState(
            lyricsStyle = lyricsStyle,
            lyricsClick = lyricsClick,
            lyricsTextSize = lyricsTextSize,
            lyricsLineSpacing = lyricsLineSpacing,
            lyricsLineBlur = lyricsLineBlur,
            romanizationPreferences = romanizationPreferences,
            textColor = textColor,
            normalTextStyle = normalTextStyle,
            accompanimentTextStyle = accompanimentTextStyle,
            phoneticTextStyle = phoneticTextStyle,
        )
    }
}
