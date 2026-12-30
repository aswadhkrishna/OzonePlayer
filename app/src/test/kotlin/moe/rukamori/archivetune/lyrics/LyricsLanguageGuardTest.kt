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

    @Test
    fun level1ExplicitDubLock_hardRejectsConflictingHindiLyrics() {
        val expectation =
            LyricsLanguageGuard.resolveExpectation(
                title = """Badass (From "Leo (Malayalam)")""",
                album = null,
                softMetadataLanguage = "hindi",
            )
        assertEquals(LanguageEnforcementLevel.EXPLICIT_LOCK, expectation.level)
        assertEquals("malayalam", expectation.language)

        val hindiLyrics = "मच जाए तब अफरा तफरी\nगुंडे खाली सारे कर दे इलाक़े"
        assertEquals(
            ScriptDecision.HARD_REJECT,
            LyricsLanguageGuard.evaluateScriptDecision(expectation, hindiLyrics),
        )
        val picked =
            LyricsLanguageGuard.selectBestTieredCandidate(
                listOf(
                    TieredLyricsCandidate(
                        providerName = "BetterLyrics",
                        providerIndex = 0,
                        lyrics = hindiLyrics,
                        quality = 2,
                        decision = ScriptDecision.HARD_REJECT,
                    ),
                ),
            )
        assertEquals(null, picked)
    }

    @Test
    fun level2SoftHint_prefersMatchingScriptAndFallsBackInsteadOfReturningEmpty() {
        val expectation =
            LyricsLanguageGuard.resolveExpectation(
                title = "Maamadura",
                album = "Jigarthanda DoubleX",
                softMetadataLanguage = "hindi",
            )
        assertEquals(LanguageEnforcementLevel.SOFT_HINT, expectation.level)
        assertEquals("hindi", expectation.language)

        val tamilLyrics = "மாமதுர அன்னக்கொடி வந்தாச்சு பாருங்கோ எல்லாம் ஆடுங்கோ"
        val hindiLyrics = "मच जाए तब अफरा तफरी\nगुंडे खाली सारे कर दे इलाक़े"
        val deferredDecision = LyricsLanguageGuard.evaluateScriptDecision(expectation, tamilLyrics)
        assertEquals(ScriptDecision.DEFER_FALLBACK, deferredDecision)

        // When no matching-script candidate exists, return deferred Tamil lyrics instead of empty.
        val fallbackPicked =
            LyricsLanguageGuard.selectBestTieredCandidate(
                listOf(
                    TieredLyricsCandidate(
                        providerName = "LrcLib",
                        providerIndex = 2,
                        lyrics = tamilLyrics,
                        quality = 1,
                        decision = deferredDecision,
                    ),
                ),
            )
        assertEquals(tamilLyrics, fallbackPicked?.lyrics)

        // When a matching-script candidate exists, prefer ACCEPT over DEFER_FALLBACK.
        val acceptPicked =
            LyricsLanguageGuard.selectBestTieredCandidate(
                listOf(
                    TieredLyricsCandidate(
                        providerName = "BetterLyrics",
                        providerIndex = 0,
                        lyrics = tamilLyrics,
                        quality = 2,
                        decision = ScriptDecision.DEFER_FALLBACK,
                    ),
                    TieredLyricsCandidate(
                        providerName = "LrcLib",
                        providerIndex = 2,
                        lyrics = hindiLyrics,
                        quality = 1,
                        decision = LyricsLanguageGuard.evaluateScriptDecision(expectation, hindiLyrics),
                    ),
                ),
            )
        assertEquals(hindiLyrics, acceptPicked?.lyrics)
    }

    @Test
    fun buildCleanFallbackQuery_stripsNestedMovieTagsAndNoise() {
        val clean =
            LyricsLanguageGuard.buildCleanFallbackQuery(
                rawTitle = """Badass (From "Leo (Malayalam)") - Full Video""",
                rawArtists = "Anirudh Ravichander, Sri Krishna, Sai Charan",
                rawAlbum = "Leo (Malayalam)",
            )
        assertEquals(
            CleanFallbackQuery(
                title = "Badass",
                artist = "Anirudh Ravichander",
                album = null,
            ),
            clean,
        )

        // Already-clean query returns null so no redundant Pass 2 runs.
        assertEquals(
            null,
            LyricsLanguageGuard.buildCleanFallbackQuery(
                rawTitle = "Blinding Lights",
                rawArtists = "The Weeknd",
                rawAlbum = null,
            ),
        )
    }

    @Test
    fun extractExpectedLanguage_matchesDelimitedShortCodesWithoutFalsePositives() {
        assertEquals("malayalam", LyricsLanguageGuard.extractExpectedLanguage("Badass (MAL)", null))
        assertEquals("tamil", LyricsLanguageGuard.extractExpectedLanguage("Leo - TAM", null))
        assertEquals("telugu", LyricsLanguageGuard.extractExpectedLanguage("Devara [TEL]", null))
        assertEquals("kannada", LyricsLanguageGuard.extractExpectedLanguage("KGF | KAN", null))
        assertEquals("hindi", LyricsLanguageGuard.extractExpectedLanguage("Pathaan / HIN", null))

        // Must NEVER false-trigger on substrings inside regular English words.
        assertEquals(null, LyricsLanguageGuard.extractExpectedLanguage("Animal", null))
        assertEquals(null, LyricsLanguageGuard.extractExpectedLanguage("Normal Love", null))
        assertEquals(null, LyricsLanguageGuard.extractExpectedLanguage("Hotel California", null))
        assertEquals(null, LyricsLanguageGuard.extractExpectedLanguage("Stamp On It", null))
        assertEquals(null, LyricsLanguageGuard.extractExpectedLanguage("Kanye West Tribute", null))
        assertEquals(null, LyricsLanguageGuard.extractExpectedLanguage("Behind Closed Doors", null))
    }
}
