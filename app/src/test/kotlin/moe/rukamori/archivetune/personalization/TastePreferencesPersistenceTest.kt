/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.personalization

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.rukamori.archivetune.constants.MusicTasteProfileJsonKey
import moe.rukamori.archivetune.constants.MusicTasteSchemaVersionKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class InMemoryPreferencesDataStore(
    initial: Preferences = emptyPreferences(),
) : DataStore<Preferences> {
    private val state = MutableStateFlow(initial)
    override val data: Flow<Preferences> = state.asStateFlow()

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
        val next = transform(state.value)
        state.value = next
        return next
    }
}

class TastePreferencesPersistenceTest {
    @Test
    fun multipleLanguagesPersistAndReloadWithOptionalPrimaryInvariant() = runTest {
        val store = InMemoryPreferencesDataStore()
        var now = 1_000L
        val repo = TastePreferencesRepository(store) { now }

        repo.saveLanguages(
            selectedCodes = listOf("ml", "ta", "en"),
            primaryCode = "ml",
            skippedOrNotSure = false,
        )

        val loaded = repo.currentTastePreferences()
        assertEquals(listOf("ml", "ta", "en"), loaded.selectedLanguageCodes)
        assertEquals("ml", loaded.primaryLanguageCode)
        assertFalse(loaded.languagesSkippedOrNotSure)

        // Setting a primary language not in selectedLanguageCodes is safely cleared
        repo.saveLanguages(
            selectedCodes = listOf("ta", "en"),
            primaryCode = "ml",
            skippedOrNotSure = false,
        )
        val reloaded = repo.currentTastePreferences()
        assertEquals(listOf("ta", "en"), reloaded.selectedLanguageCodes)
        assertNull(reloaded.primaryLanguageCode)
    }

    @Test
    fun moodGenreEraAndArtistPreferencesPersistAndReload() = runTest {
        val store = InMemoryPreferencesDataStore()
        val repo = TastePreferencesRepository(store) { 5_000L }

        repo.saveMoodsAndGenres(
            moodIds = listOf("romantic", "chill"),
            genreIds = listOf("melody", "indie"),
        )
        repo.saveEras(listOf("1990s", "2000s"))
        repo.saveFavouriteArtists(
            listOf(
                PreferredArtist(id = "UC123", name = "Sushin Shyam", provider = PreferredArtist.PROVIDER_YOUTUBE),
                PreferredArtist(id = "UC456", name = "A.R. Rahman", provider = PreferredArtist.PROVIDER_YOUTUBE),
            ),
        )

        val reloaded = TastePreferencesRepository(store).currentTastePreferences()
        assertEquals(listOf("romantic", "chill"), reloaded.moodIds)
        assertEquals(listOf("melody", "indie"), reloaded.genreIds)
        assertEquals(listOf("1990s", "2000s"), reloaded.eraIds)
        assertEquals(2, reloaded.favouriteArtists.size)
        assertEquals("Sushin Shyam", reloaded.favouriteArtists[0].name)
    }

    @Test
    fun oldInstallationWithNoPreferencesLoadsSafely() = runTest {
        val store = InMemoryPreferencesDataStore()
        val repo = TastePreferencesRepository(store)

        val prefs = repo.currentTastePreferences()
        assertEquals(MusicTastePreferences.EMPTY, prefs)
        assertFalse(prefs.hasExplicitPreferences)
        assertFalse(prefs.hasCompletedTasteSetup)
    }

    @Test
    fun schemaUpgradePreservesLegacyV0DataAndHandlesCorruptJson() = runTest {
        val store = InMemoryPreferencesDataStore()
        store.edit { prefs ->
            prefs[MusicTasteProfileJsonKey] =
                """
                {
                  "languages": ["ml", "hi"],
                  "primaryLanguage": "ml",
                  "moods": ["romantic"],
                  "genres": ["melody"],
                  "eras": ["2000s"],
                  "artists": [{"id": "UC_1", "name": "Yesudas"}],
                  "updatedAt": 42000
                }
                """.trimIndent()
            prefs[MusicTasteSchemaVersionKey] = 0
        }

        val repo = TastePreferencesRepository(store)
        repo.ensureMigrated()

        val upgraded = repo.currentTastePreferences()
        assertEquals(MusicTastePreferences.CURRENT_SCHEMA_VERSION, upgraded.schemaVersion)
        assertEquals(listOf("ml", "hi"), upgraded.selectedLanguageCodes)
        assertEquals("ml", upgraded.primaryLanguageCode)
        assertEquals(listOf("romantic"), upgraded.moodIds)
        assertEquals(listOf("melody"), upgraded.genreIds)
        assertEquals(listOf("2000s"), upgraded.eraIds)
        assertEquals(listOf("Yesudas"), upgraded.favouriteArtists.map { it.name })

        // Corrupt JSON never crashes
        val corrupt = TastePreferencesSerializer.decodeAndMigrateTastePreferences("{not-valid-json", 0)
        assertEquals(MusicTastePreferences.EMPTY, corrupt)
    }

    @Test
    fun surveyDismissalSnoozeAndCompletionBehavior() = runTest {
        val store = InMemoryPreferencesDataStore()
        var now = 1_000_000L
        val repo = TastePreferencesRepository(store) { now }

        // Not shown during onboarding
        assertFalse(repo.shouldShowHomeSurveyPrompt(isOnboardingCompleted = false).first())
        // Shown to existing user with no taste prefs
        assertTrue(repo.shouldShowHomeSurveyPrompt(isOnboardingCompleted = true).first())

        // First dismiss snoozes for 14 days
        repo.dismissSurvey()
        assertFalse(repo.shouldShowHomeSurveyPrompt(isOnboardingCompleted = true).first())
        assertEquals(TasteSurveyStatus.SNOOZED, repo.surveyState.first().status)

        // Before 14 days elapse, still hidden
        now += TastePreferencesRepository.SNOOZE_DURATION_MS - 1_000L
        assertFalse(repo.shouldShowHomeSurveyPrompt(isOnboardingCompleted = true).first())

        // After 14 days elapse, prompt becomes eligible again
        now += 2_000L
        assertTrue(repo.shouldShowHomeSurveyPrompt(isOnboardingCompleted = true).first())

        // Second dismiss suppresses permanently
        repo.dismissSurvey()
        assertEquals(TasteSurveyStatus.DISMISSED, repo.surveyState.first().status)
        now += TastePreferencesRepository.SNOOZE_DURATION_MS * 10
        assertFalse(repo.shouldShowHomeSurveyPrompt(isOnboardingCompleted = true).first())

        // Reset restores clean state; completing taste hides prompt
        repo.resetPersonalization(clearExplicitTaste = true)
        assertTrue(repo.shouldShowHomeSurveyPrompt(isOnboardingCompleted = true).first())
        repo.markSurveyCompleted()
        assertFalse(repo.shouldShowHomeSurveyPrompt(isOnboardingCompleted = true).first())
    }
}
