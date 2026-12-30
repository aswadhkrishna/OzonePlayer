/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.home.effects

/**
 * Pure Kotlin one-time migration rule for transitioning Home background default from MESH to OFF (None).
 * Zero Android framework dependencies so it is directly JVM unit-testable.
 */
internal object HomeBackgroundMigrationLogic {
    const val NONE_VALUE = "OFF"
    const val MESH_VALUE = "MESH"

    fun shouldResetToNone(
        currentValue: String?,
        alreadyMigrated: Boolean,
    ): Boolean {
        if (alreadyMigrated) return false
        return currentValue.isNullOrBlank() || currentValue.equals(MESH_VALUE, ignoreCase = true)
    }
}
