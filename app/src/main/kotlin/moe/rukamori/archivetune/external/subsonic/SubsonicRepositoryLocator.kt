/*
 * Ozone Player (2026)
 * Process-wide singleton locator for SubsonicRepository (shared across MusicService, Cast, ViewModels, and UI).
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.external.subsonic

import android.content.Context

object SubsonicRepositoryLocator {
    @Volatile
    private var instance: SubsonicRepository? = null

    fun get(context: Context): SubsonicRepository =
        instance ?: synchronized(this) {
            instance ?: SubsonicRepository(context.applicationContext).also { instance = it }
        }
}
