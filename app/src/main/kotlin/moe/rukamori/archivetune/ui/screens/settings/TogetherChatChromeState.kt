/*
 * Ozone Player (2026)
 * Lightweight shared chrome state so the global floating Mini-Player hides cleanly
 * while an active Together Chat thread is open, and expands smoothly when requested
 * from the pinned top "Now Synced" strip.
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.settings

import kotlinx.coroutines.flow.MutableStateFlow

object TogetherChatChromeState {
    val isInActiveChatThread = MutableStateFlow(false)
    val expandPlayerRequestCount = MutableStateFlow(0L)

    fun requestExpandPlayer() {
        expandPlayerRequestCount.value += 1L
    }
}
