package moe.rukamori.archivetune.ui.state

import androidx.compose.runtime.Immutable
import androidx.media3.common.Timeline
import moe.rukamori.archivetune.playback.queue.SongVibe
import moe.rukamori.archivetune.playback.queue.VibeLockMode

@Immutable
data class QueueUiState(
    val queueWindows: List<Timeline.Window> = emptyList(),
    val currentWindowIndex: Int = -1,
    val title: String? = null,
    val songCount: Int = 0,
    val queueDurationMs: Long = 0L,
    val vibeLockMode: VibeLockMode = VibeLockMode.AUTO_SMART,
    val detectedSessionVibe: SongVibe? = null,
    val isRefreshingQueue: Boolean = false,
)
