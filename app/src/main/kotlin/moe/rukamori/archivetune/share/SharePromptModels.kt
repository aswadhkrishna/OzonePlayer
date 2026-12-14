/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.share

import java.util.concurrent.TimeUnit

data class SharePromptConfig(
    val minHomeVisits: Int = DEFAULT_MIN_HOME_VISITS,
    val minUsageAgeMs: Long = DEFAULT_MIN_USAGE_AGE_MS,
    val dismissCooldownMs: Long = DEFAULT_DISMISS_COOLDOWN_MS,
    val shareCooldownMs: Long = DEFAULT_SHARE_COOLDOWN_MS,
    val homeSettleDelayMs: Long = DEFAULT_HOME_SETTLE_DELAY_MS,
) {
    companion object {
        const val DEFAULT_MIN_HOME_VISITS = 5
        val DEFAULT_MIN_USAGE_AGE_MS: Long = TimeUnit.DAYS.toMillis(3)
        val DEFAULT_DISMISS_COOLDOWN_MS: Long = TimeUnit.DAYS.toMillis(14)
        val DEFAULT_SHARE_COOLDOWN_MS: Long = TimeUnit.DAYS.toMillis(60)
        const val DEFAULT_HOME_SETTLE_DELAY_MS: Long = 1_500L

        val DEFAULT = SharePromptConfig()
    }
}

data class SharePromptState(
    val homeVisitCount: Int = 0,
    val firstUsageTimestampMs: Long = 0L,
    val lastPopupDisplayTimestampMs: Long = 0L,
    val lastDismissedTimestampMs: Long = 0L,
    val lastShareTimestampMs: Long = 0L,
    val hasInteracted: Boolean = false,
)

data class SharePromptContext(
    val isHomeRoute: Boolean,
    val isHomeResumed: Boolean,
    val isSplashDone: Boolean,
    val isPlayerExpanded: Boolean,
    val isLyricsActive: Boolean,
    val isQueueVisible: Boolean,
    val isSearchActive: Boolean,
    val isOtherModalActive: Boolean,
) {
    val canPresent: Boolean
        get() =
            isHomeRoute &&
                isHomeResumed &&
                isSplashDone &&
                !isPlayerExpanded &&
                !isLyricsActive &&
                !isQueueVisible &&
                !isSearchActive &&
                !isOtherModalActive

    companion object {
        val HOME_CLEAR =
            SharePromptContext(
                isHomeRoute = true,
                isHomeResumed = true,
                isSplashDone = true,
                isPlayerExpanded = false,
                isLyricsActive = false,
                isQueueVisible = false,
                isSearchActive = false,
                isOtherModalActive = false,
            )
    }
}

object SharePromptPolicy {
    fun isEligible(
        state: SharePromptState,
        nowMs: Long,
        config: SharePromptConfig = SharePromptConfig.DEFAULT,
        promptContext: SharePromptContext = SharePromptContext.HOME_CLEAR,
    ): Boolean {
        if (!promptContext.canPresent) return false
        if (state.firstUsageTimestampMs <= 0L) return false
        if (state.homeVisitCount < config.minHomeVisits) return false
        if (nowMs - state.firstUsageTimestampMs < config.minUsageAgeMs) return false

        if (state.lastShareTimestampMs > 0L && (nowMs - state.lastShareTimestampMs) < config.shareCooldownMs) {
            return false
        }

        if (state.lastDismissedTimestampMs > 0L && (nowMs - state.lastDismissedTimestampMs) < config.dismissCooldownMs) {
            return false
        }

        if (state.lastPopupDisplayTimestampMs > 0L && (nowMs - state.lastPopupDisplayTimestampMs) < config.dismissCooldownMs) {
            return false
        }

        return true
    }
}
