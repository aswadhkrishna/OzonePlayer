/*
 * Ozone Player (2026)
 * Unit tests for LyricsLanguageGuard script compatibility and language extraction
 * GPL-3.0 License
 */

package moe.rukamori.archivetune.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsLanguageGuardTest {
    @Test
    fun extractExpectedLanguage_parsesNestedFromParenthesesBeforeCleaning() {
        assertEquals(
            "malayalam",
            LyricsLanguageGuard.extractExpectedLanguage(
                title = """Badass (From "Leo (Malayalam)")""",
                album = null,
            ),
        )
        assertEquals(
            "Leo (Malayalam)",
            LyricsLanguageGuard.resolveEffectiveAlbum(
                title = """Badass (From "Leo (Malayalam)")""",
                album = null,
            ),
        )
        assertEquals(
            "Leo (Malayalam)",
            LyricsLanguageGuard.resolveEffectiveAlbum(
                title = """Badass (From "Leo (Malayalam)")""",
                album = "Leo",
            ),
        )
    }

    @Test
    fun isScriptCompatible_rejectsHindiDevanagariForMalayalamTrack() {
        val hindiLyrics = "मच जाए तब अफरा तफरी\nगुंडे खाली सारे कर दे इलाक़े"
        assertFalse(LyricsLanguageGuard.isScriptCompatible("malayalam", hindiLyrics))
        assertTrue(LyricsLanguageGuard.isScriptCompatible("hindi", hindiLyrics))
        assertTrue(LyricsLanguageGuard.isScriptCompatible(null, hindiLyrics))
    }

    @Test
    fun isScriptCompatible_acceptsMalayalamAndRomanizedLyricsForMalayalamTrack() {
        val malayalamLyrics = "[00:10.00]<00:10.00>മലയാളം <00:11.00>പാട്ടിന്റെ <00:12.00>വരികൾ ഇവിടെ തുടങ്ങുന്നു"
        assertTrue(LyricsLanguageGuard.isScriptCompatible("malayalam", malayalamLyrics))
        assertFalse(LyricsLanguageGuard.isScriptCompatible("hindi", malayalamLyrics))

        val manglishLyrics = "Badass mr Leo Das is a badass\nKandu pidikkan pattumo nee nokku"
        assertTrue(LyricsLanguageGuard.isScriptCompatible("malayalam", manglishLyrics))
    }

    @Test
    fun isScriptCompatible_rejectsTamilScriptForMalayalamTrack() {
        val tamilLyrics = "மாமதுர அன்னக்கொடி வந்தாச்சு பாருங்கோ எல்லாம் ஆடுங்கோ"
        assertFalse(LyricsLanguageGuard.isScriptCompatible("malayalam", tamilLyrics))
        assertTrue(LyricsLanguageGuard.isScriptCompatible("tamil", tamilLyrics))
    }
}
