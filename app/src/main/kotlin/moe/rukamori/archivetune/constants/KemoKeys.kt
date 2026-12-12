package moe.rukamori.archivetune.constants

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey

enum class KemoDisplayMode {
    OFF,
    ALWAYS,
    WHILE_MUSIC_PLAYS,
}

enum class KemoSize(val scale: Int) {
    SMALL(1),
    NORMAL(2),
    LARGE(3),
}

enum class KemoCharacterStyle {
    DEFAULT,
    CUSTOM_PHOTO,
}

enum class KemoPhotoShape {
    CIRCLE,
    ROUNDED_SQUARE,
    ORIGINAL,
}

val KemoDisplayModeKey = stringPreferencesKey("kemo_display_mode")
val KemoSizeKey = stringPreferencesKey("kemo_size")
val KemoCharacterStyleKey = stringPreferencesKey("kemo_character_style")
val KemoPhotoShapeKey = stringPreferencesKey("kemo_photo_shape")
val KemoCustomPhotoVersionKey = longPreferencesKey("kemo_custom_photo_version")
val KemoSingLyricsKey = booleanPreferencesKey("kemo_sing_lyrics")
