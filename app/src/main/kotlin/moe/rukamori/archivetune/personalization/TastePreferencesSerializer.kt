/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.personalization

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Migration-safe serializer for [MusicTastePreferences] and [RecommendationFeedbackState].
 * Handles missing schemas, v0 legacy field names, invalid codes, and corrupt JSON safely
 * without crashing or wiping existing user preferences.
 */
object TastePreferencesSerializer {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
        coerceInputValues = true
    }

    @Serializable
    private data class LegacyTastePreferencesV0(
        val languages: List<String> = emptyList(),
        val primaryLanguage: String? = null,
        val moods: List<String> = emptyList(),
        val genres: List<String> = emptyList(),
        val eras: List<String> = emptyList(),
        val artists: List<PreferredArtist> = emptyList(),
        val updatedAt: Long = 0L,
    )

    fun encodeTastePreferences(prefs: MusicTastePreferences): String =
        json.encodeToString(prefs.normalized())

    fun decodeAndMigrateTastePreferences(
        rawJson: String?,
        storedVersion: Int = 0,
    ): MusicTastePreferences {
        if (rawJson.isNullOrBlank()) return MusicTastePreferences.EMPTY

        val element = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() as? JsonObject
            ?: return MusicTastePreferences.EMPTY

        val detectedVersion = element["schemaVersion"]?.jsonPrimitive?.intOrNull ?: storedVersion
        if (detectedVersion >= MusicTastePreferences.CURRENT_SCHEMA_VERSION &&
            (element.containsKey("selectedLanguageCodes") ||
                element.containsKey("moodIds") ||
                element.containsKey("genreIds") ||
                element.containsKey("eraIds") ||
                element.containsKey("favouriteArtists"))
        ) {
            val decoded = runCatching { json.decodeFromString<MusicTastePreferences>(rawJson) }.getOrNull()
            if (decoded != null) {
                return decoded.normalized()
            }
        }

        // Legacy v0 fallback migration path: map legacy keys without discarding valid selections.
        val legacy = runCatching { json.decodeFromString<LegacyTastePreferencesV0>(rawJson) }.getOrNull()
        val migratedLanguages =
            (element["selectedLanguageCodes"] as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                ?: legacy?.languages
                ?: emptyList()
        val migratedPrimary =
            element["primaryLanguageCode"]?.jsonPrimitive?.contentOrNull
                ?: legacy?.primaryLanguage
        val migratedMoods =
            (element["moodIds"] as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                ?: legacy?.moods
                ?: emptyList()
        val migratedGenres =
            (element["genreIds"] as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                ?: legacy?.genres
                ?: emptyList()
        val migratedEras =
            (element["eraIds"] as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                ?: legacy?.eras
                ?: emptyList()
        val migratedUpdatedAt =
            element["updatedAtEpochMs"]?.jsonPrimitive?.longOrNull
                ?: legacy?.updatedAt
                ?: 0L
        val skippedLanguages =
            element["languagesSkippedOrNotSure"]?.jsonPrimitive?.booleanOrNull
                ?: false

        return MusicTastePreferences(
            schemaVersion = MusicTastePreferences.CURRENT_SCHEMA_VERSION,
            selectedLanguageCodes = migratedLanguages,
            primaryLanguageCode = migratedPrimary,
            languagesSkippedOrNotSure = skippedLanguages,
            moodIds = migratedMoods,
            genreIds = migratedGenres,
            eraIds = migratedEras,
            favouriteArtists = legacy?.artists.orEmpty(),
            updatedAtEpochMs = migratedUpdatedAt,
        ).normalized()
    }

    fun encodeFeedback(feedback: RecommendationFeedbackState): String =
        json.encodeToString(feedback)

    fun decodeFeedback(rawJson: String?): RecommendationFeedbackState {
        if (rawJson.isNullOrBlank()) return RecommendationFeedbackState.EMPTY
        return runCatching { json.decodeFromString<RecommendationFeedbackState>(rawJson) }
            .getOrDefault(RecommendationFeedbackState.EMPTY)
    }
}
