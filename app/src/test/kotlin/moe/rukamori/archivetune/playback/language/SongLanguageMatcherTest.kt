/*
 * Ozone Player (2026)
 * Unit tests for SongLanguageMatcher pure-Kotlin dubbed song detection and safe resume clamping
 * GPL-3.0 License
 */

package moe.rukamori.archivetune.playback.language

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SongLanguageMatcherTest {
    @Test
    fun `extractTrackContext parses movie name, cleans title, and detects explicit language`() {
        val ctx =
            SongLanguageMatcher.extractTrackContext(
                title = """Fear Song (From "Devara Part 1") (Telugu) - Full Video""",
                album = "Devara Part 1 (Telugu) (Original Motion Picture Soundtrack)",
                artists = listOf("Anirudh Ravichander"),
                durationMs = 205_000L,
                songId = "te-fear",
            )
        assertEquals("Devara Part 1", ctx.movieName)
        assertEquals("Fear", ctx.cleanTitle)
        assertEquals(AudioLanguage.TELUGU, ctx.currentLanguage)

        val singleQuoteCtx =
            SongLanguageMatcher.extractTrackContext(
                title = "Badass (From 'Leo') (Tamil) Lyrical",
                album = null,
                artists = listOf("Anirudh Ravichander"),
            )
        assertEquals("Leo", singleQuoteCtx.movieName)
        assertEquals(AudioLanguage.TAMIL, singleQuoteCtx.currentLanguage)

        val bracketCtx =
            SongLanguageMatcher.extractTrackContext(
                title = "Bhairava Anthem [From Kalki 2898 AD] (Hindi)",
                album = null,
                artists = listOf("Santhosh Narayanan"),
            )
        assertEquals("Kalki 2898 AD", bracketCtx.movieName)
        assertEquals(AudioLanguage.HINDI, bracketCtx.currentLanguage)

        val pipeCtx =
            SongLanguageMatcher.extractTrackContext(
                title = "Pushpa Pushpa | Pushpa 2 (Malayalam)",
                album = null,
                artists = listOf("Devi Sri Prasad"),
            )
        assertEquals("Pushpa 2", pipeCtx.movieName)
        assertEquals(AudioLanguage.MALAYALAM, pipeCtx.currentLanguage)
    }

    @Test
    fun `extractTrackContext detects all 5 Indic Unicode scripts without false positives`() {
        assertEquals(
            AudioLanguage.MALAYALAM,
            SongLanguageMatcher.extractTrackContext("കരിന്തോൾ", null, listOf("M. M. Keeravaani")).currentLanguage,
        )
        assertEquals(
            AudioLanguage.TAMIL,
            SongLanguageMatcher.extractTrackContext("மாமதுர அன்னக்கொடி", null, listOf("A. R. Rahman")).currentLanguage,
        )
        assertEquals(
            AudioLanguage.TELUGU,
            SongLanguageMatcher.extractTrackContext("నాటు నాటు", null, listOf("M. M. Keeravaani")).currentLanguage,
        )
        assertEquals(
            AudioLanguage.HINDI,
            SongLanguageMatcher.extractTrackContext("नाचो नाचो", null, listOf("M. M. Keeravaani")).currentLanguage,
        )
        assertEquals(
            AudioLanguage.KANNADA,
            SongLanguageMatcher.extractTrackContext("ಹಳ್ಳಿ ನಾಡು", null, listOf("Ravi Basrur")).currentLanguage,
        )

        // Short codes inside normal English words must NEVER trigger a language
        assertEquals(
            null,
            SongLanguageMatcher.extractTrackContext("Animal", "Hotel California", listOf("Tamara", "Kansas")).currentLanguage,
        )
    }

    @Test
    fun `scoreCandidate accepts verified dubbed match and differently-titled soundtrack dub`() {
        val fearTelugu =
            SongLanguageMatcher.extractTrackContext(
                title = """Fear Song (From "Devara Part 1") (Telugu)""",
                album = "Devara Part 1 (Telugu)",
                artists = listOf("Anirudh Ravichander"),
                durationMs = 205_000L,
                songId = "orig-te",
            )
        val fearMalayalam =
            LanguageCandidate(
                songId = "dub-ml",
                title = """Fear Song (From "Devara Part 1") (Malayalam)""",
                artists = listOf("Anirudh Ravichander", "Sushin"),
                album = "Devara Part 1 (Malayalam)",
                durationMs = 206_500L,
            )
        assertTrue(
            SongLanguageMatcher.scoreCandidate(fearTelugu, fearMalayalam, AudioLanguage.MALAYALAM) >=
                SongLanguageMatcher.MIN_ACCEPTANCE_SCORE,
        )

        // Differently-titled dubbed track (Naatu Naatu -> Karinthol Malayalam) via exact duration + composer match
        val naatuTelugu =
            SongLanguageMatcher.extractTrackContext(
                title = """Naatu Naatu (From "RRR")""",
                album = "RRR (Telugu)",
                artists = listOf("M. M. Keeravaani", "Rahul Sipligunj"),
                durationMs = 214_000L,
                songId = "rrr-te",
            )
        val karintholMalayalam =
            LanguageCandidate(
                songId = "rrr-ml",
                title = "Karinthol (Malayalam)",
                artists = listOf("M. M. Keeravaani", "Hesham Abdul Wahab"),
                album = "RRR (Malayalam)",
                durationMs = 215_000L,
            )
        val dubScore = SongLanguageMatcher.scoreCandidate(naatuTelugu, karintholMalayalam, AudioLanguage.MALAYALAM)
        assertTrue("Expected score >= 60 but got $dubScore", dubScore >= SongLanguageMatcher.MIN_ACCEPTANCE_SCORE)
    }

    @Test
    fun `scoreCandidate hard rejects junk tokens, duration mismatches, wrong language, and same id`() {
        val origin =
            SongLanguageMatcher.extractTrackContext(
                title = """Fear Song (From "Devara Part 1") (Telugu)""",
                album = "Devara Part 1 (Telugu)",
                artists = listOf("Anirudh Ravichander"),
                durationMs = 205_000L,
                songId = "orig-id",
            )

        val junkTitles =
            listOf(
                "Fear Song (Malayalam) Slowed + Reverb",
                "Fear Song (Malayalam) Remix DJ",
                "Fear Song (Malayalam) Karaoke",
                "Fear Song (Malayalam) Jukebox",
                "Fear Song (Malayalam) 8D Lofi",
                "Fear Song (Malayalam) Cover",
            )
        for (junkTitle in junkTitles) {
            val cand =
                LanguageCandidate(
                    songId = "junk-${junkTitle.hashCode()}",
                    title = junkTitle,
                    artists = listOf("Anirudh Ravichander"),
                    album = "Devara Part 1 (Malayalam)",
                    durationMs = 205_000L,
                )
            assertEquals("Should reject '$junkTitle'", -1, SongLanguageMatcher.scoreCandidate(origin, cand, AudioLanguage.MALAYALAM))
        }

        val sameId =
            LanguageCandidate(
                songId = "orig-id",
                title = "Fear Song (Malayalam)",
                artists = listOf("Anirudh Ravichander"),
                album = "Devara Part 1 (Malayalam)",
                durationMs = 205_000L,
            )
        assertEquals(-1, SongLanguageMatcher.scoreCandidate(origin, sameId, AudioLanguage.MALAYALAM))

        val wrongDuration =
            LanguageCandidate(
                songId = "long-id",
                title = "Fear Song (Malayalam)",
                artists = listOf("Anirudh Ravichander"),
                album = "Devara Part 1 (Malayalam)",
                durationMs = 212_000L,
            )
        assertEquals(-1, SongLanguageMatcher.scoreCandidate(origin, wrongDuration, AudioLanguage.MALAYALAM))

        val wrongLang =
            LanguageCandidate(
                songId = "wrong-lang",
                title = "Fear Song (Tamil)",
                artists = listOf("Anirudh Ravichander"),
                album = "Devara Part 1 (Tamil)",
                durationMs = 205_000L,
            )
        assertEquals(-1, SongLanguageMatcher.scoreCandidate(origin, wrongLang, AudioLanguage.MALAYALAM))
    }

    @Test
    fun `scoreCandidate rejects unrelated indie tracks even with matching duration`() {
        val indie =
            SongLanguageMatcher.extractTrackContext(
                title = "Midnight Lights",
                album = "Quiet Streets",
                artists = listOf("The Wanderers"),
                durationMs = 200_000L,
                songId = "indie-1",
            )
        val unrelated =
            LanguageCandidate(
                songId = "random-ml",
                title = "Random Track (Malayalam)",
                artists = listOf("Someone Else"),
                album = "Other Movie (Malayalam)",
                durationMs = 200_500L,
            )
        assertEquals(-1, SongLanguageMatcher.scoreCandidate(indie, unrelated, AudioLanguage.MALAYALAM))
        assertFalse(
            SongLanguageMatcher.shouldLookupLanguages(
                songId = "indie-1",
                isLocal = false,
                isDualPlayActive = false,
                durationMs = 200_000L,
                context = indie,
            ),
        )
    }

    @Test
    fun `shouldLookupLanguages blocks local, Dual Play, too short, and too long tracks`() {
        val origin =
            SongLanguageMatcher.extractTrackContext(
                title = """Fear Song (From "Devara Part 1") (Telugu)""",
                album = "Devara Part 1 (Telugu)",
                artists = listOf("Anirudh Ravichander"),
                durationMs = 205_000L,
                songId = "te-1",
            )
        assertTrue(SongLanguageMatcher.shouldLookupLanguages("te-1", isLocal = false, isDualPlayActive = false, durationMs = 205_000L, context = origin))
        assertFalse(SongLanguageMatcher.shouldLookupLanguages("te-1", isLocal = true, isDualPlayActive = false, durationMs = 205_000L, context = origin))
        assertFalse(SongLanguageMatcher.shouldLookupLanguages("te-1", isLocal = false, isDualPlayActive = true, durationMs = 205_000L, context = origin))
        assertFalse(SongLanguageMatcher.shouldLookupLanguages("te-1", isLocal = false, isDualPlayActive = false, durationMs = 30_000L, context = origin))
        assertFalse(SongLanguageMatcher.shouldLookupLanguages("te-1", isLocal = false, isDualPlayActive = false, durationMs = 900_000L, context = origin))
    }

    @Test
    fun `computeSafeResumePositionMs preserves mid-song timestamp and clamps safely near end`() {
        assertEquals(65_432L, SongLanguageMatcher.computeSafeResumePositionMs(65_432L, 200_000L))
        assertEquals(198_500L, SongLanguageMatcher.computeSafeResumePositionMs(199_800L, 200_000L))
        assertEquals(0L, SongLanguageMatcher.computeSafeResumePositionMs(-500L, 200_000L))
        assertEquals(0L, SongLanguageMatcher.computeSafeResumePositionMs(5_000L, 1_000L))
        assertEquals(42_000L, SongLanguageMatcher.computeSafeResumePositionMs(42_000L, 0L))
    }

    @Test
    fun `maamadura accepts Kannada phonetic match and rejects Telugu and Hindi different soundtrack songs`() {
        val origin =
            SongLanguageMatcher.extractTrackContext(
                title = "Maamadura",
                album = "Jigarthanda DoubleX (Original Motion Picture Soundtrack)",
                artists = listOf("Raghava Lawrence", "S.J. Suryah", "Santhosh Narayanan"),
                durationMs = 169_000L,
                songId = "ta-maamadura",
            )
        val knMaMadire =
            LanguageCandidate(
                songId = "kn-mamadire",
                title = "Ma Madire",
                artists = listOf("Pavithra Chari", "Santosh Hariharan"),
                album = "Jigarthanda DoubleX (Kannada)",
                durationMs = 169_000L,
            )
        val teBujjiPataka =
            LanguageCandidate(
                songId = "te-bujji",
                title = "Bujji pataka",
                artists = listOf("Santhosh Narayanan", "Vijaynarain"),
                album = "Jigarthanda DoubleX (Telugu)",
                durationMs = 174_000L,
            )
        val hiPatakha =
            LanguageCandidate(
                songId = "hi-patakha",
                title = "Patakha",
                artists = listOf("Santhosh Narayanan", "Mayank Kapri"),
                album = "Jigarthanda DoubleX (Hindi)",
                durationMs = 174_000L,
            )

        assertTrue(
            SongLanguageMatcher.computePhoneticTitleSimilarity("Maamadura", "Ma Madire") >= 0.75f,
        )
        assertTrue(
            SongLanguageMatcher.scoreCandidate(origin, knMaMadire, AudioLanguage.KANNADA) >=
                SongLanguageMatcher.MIN_ACCEPTANCE_SCORE,
        )
        assertEquals(-1, SongLanguageMatcher.scoreCandidate(origin, teBujjiPataka, AudioLanguage.TELUGU))
        assertEquals(-1, SongLanguageMatcher.scoreCandidate(origin, hiPatakha, AudioLanguage.HINDI))
    }

    @Test
    fun `pickBestVersions rejects ambiguous different-title collision within 1_5s`() {
        val origin =
            SongLanguageMatcher.extractTrackContext(
                title = "Maamadura",
                album = "Jigarthanda DoubleX (Original Motion Picture Soundtrack)",
                artists = listOf("Santhosh Narayanan"),
                durationMs = 169_000L,
                songId = "ta-maamadura",
            )
        val songAlpha =
            LanguageCandidate(
                songId = "te-alpha",
                title = "Song Alpha (Telugu)",
                artists = listOf("Santhosh Narayanan"),
                album = "Jigarthanda DoubleX (Telugu)",
                durationMs = 169_000L,
            )
        val songBeta =
            LanguageCandidate(
                songId = "te-beta",
                title = "Song Beta (Telugu)",
                artists = listOf("Santhosh Narayanan"),
                album = "Jigarthanda DoubleX (Telugu)",
                durationMs = 169_500L,
            )
        val versions =
            SongLanguageMatcher.pickBestVersions(
                origin = origin,
                candidatesByLanguage = mapOf(AudioLanguage.TELUGU to listOf(songAlpha, songBeta)),
            )
        assertTrue("Expected ambiguous Mode B collision to be rejected, got $versions", versions.isEmpty())
    }
}
