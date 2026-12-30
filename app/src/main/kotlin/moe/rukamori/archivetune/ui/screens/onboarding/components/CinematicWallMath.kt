/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.onboarding.components

/**
 * Pure Kotlin math and scheduling helpers for the 8-row alternating cinematic album wall.
 * Zero Android framework dependencies so every calculation is directly JVM unit-testable.
 */
internal data class WallRowSpec(
    val index: Int,
    val direction: Float,
    val speedDpPerSec: Float,
    val startIndexOffset: Int,
)

internal object CinematicWallMath {
    const val ROW_COUNT = 8
    const val TILE_SIZE_DP = 92f
    const val TILE_SPACING_DP = 10f
    const val TILE_CORNER_RADIUS_DP = 14f
    const val WALL_POOL_SIZE = 36
    const val WALL_TILT_DEG = -6.5f
    const val WALL_REST_SCALE = 1.26f
    const val WALL_ENTRANCE_SCALE = 1.34f

    val rowSpecs: List<WallRowSpec> = listOf(
        WallRowSpec(index = 0, direction = -1f, speedDpPerSec = 18f, startIndexOffset = 0),
        WallRowSpec(index = 1, direction = 1f, speedDpPerSec = 24f, startIndexOffset = 7),
        WallRowSpec(index = 2, direction = -1f, speedDpPerSec = 15f, startIndexOffset = 14),
        WallRowSpec(index = 3, direction = 1f, speedDpPerSec = 21f, startIndexOffset = 21),
        WallRowSpec(index = 4, direction = -1f, speedDpPerSec = 16f, startIndexOffset = 28),
        WallRowSpec(index = 5, direction = 1f, speedDpPerSec = 23f, startIndexOffset = 3),
        WallRowSpec(index = 6, direction = -1f, speedDpPerSec = 19f, startIndexOffset = 11),
        WallRowSpec(index = 7, direction = 1f, speedDpPerSec = 17f, startIndexOffset = 19),
    )

    /**
     * Seamless modulo offset for one continuous horizontal row containing two back-to-back
     * identical cycles of width [cycleWidthPx].
     *
     * - Forward/left (`direction < 0f`): returns value in `(-cycleWidthPx, 0f]`
     * - Backward/right (`direction >= 0f`): returns value in `[-cycleWidthPx, 0f)`
     */
    fun computeRowOffsetPx(
        elapsedSeconds: Float,
        speedPxPerSec: Float,
        direction: Float,
        cycleWidthPx: Float,
    ): Float {
        if (!cycleWidthPx.isFinite() || cycleWidthPx <= 0f) return 0f
        if (!elapsedSeconds.isFinite() || !speedPxPerSec.isFinite()) return 0f

        val distance = elapsedSeconds.coerceAtLeast(0f) * speedPxPerSec.coerceAtLeast(0f)
        val wrapped = ((distance % cycleWidthPx) + cycleWidthPx) % cycleWidthPx
        return if (direction < 0f) {
            if (wrapped == 0f) 0f else -wrapped
        } else {
            wrapped - cycleWidthPx
        }
    }

    /**
     * Builds deterministic cover pool indices for one cycle of [tilesPerCycle] tiles,
     * staggered across rows by [WallRowSpec.startIndexOffset] so neither horizontally
     * nor vertically adjacent tiles repeat the same cover index.
     */
    fun buildRowTileIndices(
        rowIndex: Int,
        tilesPerCycle: Int,
        poolSize: Int = WALL_POOL_SIZE,
    ): List<Int> {
        val safePool = poolSize.coerceAtLeast(1)
        val safeCount = tilesPerCycle.coerceAtLeast(1)
        val spec = rowSpecs[rowIndex.mod(rowSpecs.size)]
        val baseOffset = spec.startIndexOffset
        return List(safeCount) { col ->
            (baseOffset + col).mod(safePool)
        }
    }
}

/**
 * Pure Kotlin backdrop state for the shared persistent onboarding album wall.
 */
internal data class OnboardingBackdropState(
    val blurDp: Float,
    val veilAlpha: Float,
    val isMotionPaused: Boolean,
)

internal fun resolveOnboardingBackdropState(
    isWelcomePage: Boolean,
    supportsRenderBlur: Boolean,
): OnboardingBackdropState =
    if (isWelcomePage) {
        OnboardingBackdropState(
            blurDp = 0f,
            veilAlpha = 0f,
            isMotionPaused = false,
        )
    } else if (supportsRenderBlur) {
        OnboardingBackdropState(
            blurDp = 24f,
            veilAlpha = 0.76f,
            isMotionPaused = true,
        )
    } else {
        OnboardingBackdropState(
            blurDp = 0f,
            veilAlpha = 0.86f,
            isMotionPaused = true,
        )
    }

/**
 * Pure Kotlin readiness summary helper for the 4 actionable onboarding permissions.
 */
internal data class PermissionReadinessInput(
    val id: String,
    val isGranted: Boolean,
    val runtimePermission: String? = null,
)

internal data class PermissionsReadinessSummary(
    val grantedCount: Int,
    val totalCount: Int,
    val allGranted: Boolean,
    val remainingRuntimePermissions: List<String>,
)

internal fun computePermissionsReadiness(
    items: List<PermissionReadinessInput>,
): PermissionsReadinessSummary {
    val total = items.size
    val granted = items.count { it.isGranted }
    val remaining = items
        .asSequence()
        .filter { !it.isGranted }
        .mapNotNull { it.runtimePermission?.takeIf(String::isNotBlank) }
        .distinct()
        .toList()
    return PermissionsReadinessSummary(
        grantedCount = granted,
        totalCount = total,
        allGranted = total > 0 && granted == total,
        remainingRuntimePermissions = remaining,
    )
}

/**
 * Pure Kotlin selection helper for the Onboarding Favourite Artists circular grid.
 */
internal data class ArtistSelectionSummary(
    val selectedCount: Int,
    val hasSelection: Boolean,
    val selectedIds: Set<String>,
)

internal object OnboardingArtistSelectionHelper {
    fun summarize(selectedIds: Collection<String>): ArtistSelectionSummary {
        val unique = selectedIds
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toCollection(LinkedHashSet())
        return ArtistSelectionSummary(
            selectedCount = unique.size,
            hasSelection = unique.isNotEmpty(),
            selectedIds = unique,
        )
    }

    fun toggleId(currentIds: List<String>, targetId: String): List<String> {
        val clean = targetId.trim()
        if (clean.isEmpty()) return currentIds.distinct()
        val deduped = currentIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        return if (clean in deduped) {
            deduped - clean
        } else {
            deduped + clean
        }
    }

    fun clearIds(): List<String> = emptyList()
}
