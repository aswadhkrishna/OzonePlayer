/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.personalization

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import moe.rukamori.archivetune.constants.ListeningSignalsResetAtKey
import moe.rukamori.archivetune.constants.MusicTasteFeedbackJsonKey
import moe.rukamori.archivetune.constants.MusicTasteProfileJsonKey
import moe.rukamori.archivetune.constants.MusicTasteSchemaVersionKey
import moe.rukamori.archivetune.constants.MusicTasteSurveyDismissCountKey
import moe.rukamori.archivetune.constants.MusicTasteSurveyDismissedAtKey
import moe.rukamori.archivetune.constants.MusicTasteSurveySnoozeUntilKey
import moe.rukamori.archivetune.constants.MusicTasteSurveyStatusKey
import moe.rukamori.archivetune.utils.dataStore
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local-first repository for explicit music taste preferences, existing-user survey
 * dismissal/completion state, and recommendation feedback ("More like this" / "Not interested").
 *
 * Stored data (non-sensitive DataStore preferences):
 * - [MusicTasteProfileJsonKey] + [MusicTasteSchemaVersionKey]: selected languages, optional primary
 *   language, moods, genres, eras, and favourite artist IDs/names.
 * - [MusicTasteSurveyStatusKey] & dismissal/snooze timestamps: ensures existing users are not
 *   nagged repeatedly after dismissing the optional survey.
 * - [MusicTasteFeedbackJsonKey]: user-initiated "Not interested" suppressions and "More like this" seeds.
 * - [ListeningSignalsResetAtKey]: timestamp boundary allowing personalization reset without deleting
 *   Room playback history or music library data.
 */
@Singleton
class TastePreferencesRepository(
    private val dataStore: DataStore<Preferences>,
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() },
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(context.dataStore)

    val tastePreferences: Flow<MusicTastePreferences> =
        dataStore.data
            .map { prefs ->
                val raw = prefs[MusicTasteProfileJsonKey]
                val version = prefs[MusicTasteSchemaVersionKey] ?: 0
                TastePreferencesSerializer.decodeAndMigrateTastePreferences(raw, version)
            }.distinctUntilChanged()

    val surveyState: Flow<TasteSurveyState> =
        dataStore.data
            .map { prefs ->
                val status = prefs[MusicTasteSurveyStatusKey]
                    ?.let { raw -> runCatching { TasteSurveyStatus.valueOf(raw) }.getOrNull() }
                    ?: TasteSurveyStatus.NOT_PROMPTED
                TasteSurveyState(
                    status = status,
                    dismissCount = prefs[MusicTasteSurveyDismissCountKey] ?: 0,
                    dismissedAtEpochMs = prefs[MusicTasteSurveyDismissedAtKey] ?: 0L,
                    snoozedUntilEpochMs = prefs[MusicTasteSurveySnoozeUntilKey] ?: 0L,
                )
            }.distinctUntilChanged()

    val feedbackState: Flow<RecommendationFeedbackState> =
        dataStore.data
            .map { prefs ->
                TastePreferencesSerializer.decodeFeedback(prefs[MusicTasteFeedbackJsonKey])
            }.distinctUntilChanged()

    val signalsResetAtEpochMs: Flow<Long> =
        dataStore.data
            .map { prefs -> prefs[ListeningSignalsResetAtKey] ?: 0L }
            .distinctUntilChanged()

    suspend fun currentTastePreferences(): MusicTastePreferences = tastePreferences.first()

    suspend fun currentFeedbackState(): RecommendationFeedbackState = feedbackState.first()

    /**
     * Shows the non-blocking existing-user taste survey banner only when:
     * - First-run onboarding is already completed ([isOnboardingCompleted] == true)
     * - User has NOT already configured taste preferences or completed the survey
     * - User has NOT permanently dismissed it, and any snooze window has elapsed.
     */
    fun shouldShowHomeSurveyPrompt(
        isOnboardingCompleted: Boolean?,
    ): Flow<Boolean> =
        combine(tastePreferences, surveyState) { taste, survey ->
            if (isOnboardingCompleted != true) return@combine false
            if (taste.hasExplicitPreferences || taste.hasCompletedTasteSetup) return@combine false
            when (survey.status) {
                TasteSurveyStatus.COMPLETED,
                TasteSurveyStatus.DISMISSED,
                -> false
                TasteSurveyStatus.SNOOZED -> nowMsProvider() >= survey.snoozedUntilEpochMs
                TasteSurveyStatus.NOT_PROMPTED -> true
            }
        }.distinctUntilChanged()

    suspend fun updatePreferences(
        markSurveyDone: Boolean = false,
        transform: (MusicTastePreferences) -> MusicTastePreferences,
    ) {
        val now = nowMsProvider()
        dataStore.edit { prefs ->
            val current = TastePreferencesSerializer.decodeAndMigrateTastePreferences(
                prefs[MusicTasteProfileJsonKey],
                prefs[MusicTasteSchemaVersionKey] ?: 0,
            )
            val updated = transform(current)
                .copy(
                    schemaVersion = MusicTastePreferences.CURRENT_SCHEMA_VERSION,
                    updatedAtEpochMs = now,
                )
                .normalized()
            prefs[MusicTasteProfileJsonKey] = TastePreferencesSerializer.encodeTastePreferences(updated)
            prefs[MusicTasteSchemaVersionKey] = MusicTastePreferences.CURRENT_SCHEMA_VERSION
            if (markSurveyDone || updated.hasExplicitPreferences) {
                prefs[MusicTasteSurveyStatusKey] = TasteSurveyStatus.COMPLETED.name
            }
        }
    }

    suspend fun saveLanguages(
        selectedCodes: List<String>,
        primaryCode: String?,
        skippedOrNotSure: Boolean,
    ) {
        updatePreferences { current ->
            current.copy(
                selectedLanguageCodes = if (skippedOrNotSure) emptyList() else selectedCodes,
                primaryLanguageCode = if (skippedOrNotSure) null else primaryCode,
                languagesSkippedOrNotSure = skippedOrNotSure,
            )
        }
    }

    suspend fun saveMoodsAndGenres(
        moodIds: List<String>,
        genreIds: List<String>,
    ) {
        updatePreferences { current ->
            current.copy(
                moodIds = moodIds,
                genreIds = genreIds,
            )
        }
    }

    suspend fun saveEras(eraIds: List<String>) {
        updatePreferences { current ->
            current.copy(eraIds = eraIds)
        }
    }

    suspend fun saveFavouriteArtists(artists: List<PreferredArtist>) {
        updatePreferences { current ->
            current.copy(favouriteArtists = artists)
        }
    }

    suspend fun markSurveyCompleted() {
        val now = nowMsProvider()
        dataStore.edit { prefs ->
            val current = TastePreferencesSerializer.decodeAndMigrateTastePreferences(
                prefs[MusicTasteProfileJsonKey],
                prefs[MusicTasteSchemaVersionKey] ?: 0,
            )
            if (current.updatedAtEpochMs == 0L) {
                val stamped = current.copy(updatedAtEpochMs = now).normalized()
                prefs[MusicTasteProfileJsonKey] = TastePreferencesSerializer.encodeTastePreferences(stamped)
                prefs[MusicTasteSchemaVersionKey] = MusicTastePreferences.CURRENT_SCHEMA_VERSION
            }
            prefs[MusicTasteSurveyStatusKey] = TasteSurveyStatus.COMPLETED.name
        }
    }

    /**
     * Dismisses the existing-user survey invitation.
     * First dismissal snoozes for 14 days; subsequent dismissal permanently suppresses
     * the Home card so users are never nagged. The survey always remains accessible in Settings.
     */
    suspend fun dismissSurvey() {
        val now = nowMsProvider()
        dataStore.edit { prefs ->
            val count = (prefs[MusicTasteSurveyDismissCountKey] ?: 0) + 1
            prefs[MusicTasteSurveyDismissCountKey] = count
            prefs[MusicTasteSurveyDismissedAtKey] = now
            if (count == 1) {
                prefs[MusicTasteSurveyStatusKey] = TasteSurveyStatus.SNOOZED.name
                prefs[MusicTasteSurveySnoozeUntilKey] = now + SNOOZE_DURATION_MS
            } else {
                prefs[MusicTasteSurveyStatusKey] = TasteSurveyStatus.DISMISSED.name
                prefs[MusicTasteSurveySnoozeUntilKey] = Long.MAX_VALUE
            }
        }
    }

    suspend fun markTrackNotInterested(
        trackId: String,
        artistName: String?,
    ) {
        val cleanId = trackId.trim()
        if (cleanId.isEmpty()) return
        val cleanArtist = artistName?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
        dataStore.edit { prefs ->
            val current = TastePreferencesSerializer.decodeFeedback(prefs[MusicTasteFeedbackJsonKey])
            val updated = current.copy(
                notInterestedTrackIds = (current.notInterestedTrackIds + cleanId).takeLastSet(MAX_FEEDBACK_TRACKS),
                notInterestedArtistKeys = if (cleanArtist != null) {
                    (current.notInterestedArtistKeys + cleanArtist).takeLastSet(MAX_FEEDBACK_ARTISTS)
                } else {
                    current.notInterestedArtistKeys
                },
            )
            prefs[MusicTasteFeedbackJsonKey] = TastePreferencesSerializer.encodeFeedback(updated)
        }
    }

    suspend fun addMoreLikeThisSeed(
        trackId: String,
        title: String,
        artistName: String,
    ) {
        val cleanId = trackId.trim()
        if (cleanId.isEmpty()) return
        val now = nowMsProvider()
        dataStore.edit { prefs ->
            val current = TastePreferencesSerializer.decodeFeedback(prefs[MusicTasteFeedbackJsonKey])
            val filtered = current.moreLikeThisSeeds.filterNot { it.trackId == cleanId }
            val updated = current.copy(
                notInterestedTrackIds = current.notInterestedTrackIds - cleanId,
                moreLikeThisSeeds = (listOf(FeedbackSeed(cleanId, title.trim(), artistName.trim(), now)) + filtered)
                    .take(MAX_MORE_LIKE_THIS_SEEDS),
            )
            prefs[MusicTasteFeedbackJsonKey] = TastePreferencesSerializer.encodeFeedback(updated)
        }
    }

    /**
     * Resets personalization preferences and feedback without touching the user's
     * Room music library, liked songs, playlists, or listen history events.
     */
    suspend fun resetPersonalization(clearExplicitTaste: Boolean = true) {
        val now = nowMsProvider()
        dataStore.edit { prefs ->
            if (clearExplicitTaste) {
                prefs.remove(MusicTasteProfileJsonKey)
                prefs[MusicTasteSchemaVersionKey] = MusicTastePreferences.CURRENT_SCHEMA_VERSION
                prefs[MusicTasteSurveyStatusKey] = TasteSurveyStatus.NOT_PROMPTED.name
                prefs.remove(MusicTasteSurveyDismissCountKey)
                prefs.remove(MusicTasteSurveyDismissedAtKey)
                prefs.remove(MusicTasteSurveySnoozeUntilKey)
            }
            prefs.remove(MusicTasteFeedbackJsonKey)
            prefs[ListeningSignalsResetAtKey] = now
        }
    }

    /**
     * Explicit upgrade/migration check safe to invoke on old installations.
     */
    suspend fun ensureMigrated() {
        dataStore.edit { prefs ->
            val raw = prefs[MusicTasteProfileJsonKey]
            val version = prefs[MusicTasteSchemaVersionKey] ?: 0
            if (raw != null && version < MusicTastePreferences.CURRENT_SCHEMA_VERSION) {
                val migrated = TastePreferencesSerializer.decodeAndMigrateTastePreferences(raw, version)
                prefs[MusicTasteProfileJsonKey] = TastePreferencesSerializer.encodeTastePreferences(migrated)
                prefs[MusicTasteSchemaVersionKey] = MusicTastePreferences.CURRENT_SCHEMA_VERSION
            }
        }
    }

    private fun Set<String>.takeLastSet(limit: Int): Set<String> =
        if (size <= limit) this else toList().takeLast(limit).toSet()

    companion object {
        const val SNOOZE_DURATION_MS = 14L * 24 * 60 * 60 * 1000 // 14 days
        private const val MAX_FEEDBACK_TRACKS = 200
        private const val MAX_FEEDBACK_ARTISTS = 60
        private const val MAX_MORE_LIKE_THIS_SEEDS = 15
    }
}
