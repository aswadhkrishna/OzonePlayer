/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.lockscreen

import android.app.PendingIntent
import android.content.Context
import androidx.compose.ui.graphics.ImageBitmap
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LockNotificationItem(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val count: Int,
    val iconBitmap: ImageBitmap?,
    val contentIntent: PendingIntent?,
    val isTemplateMonochrome: Boolean = true,
) {
    fun displayLabel(): String =
        if (count > 1) "$count $appLabel" else appLabel
}

/**
 * In-process bridge exposing grouped, non-ongoing clearable notification summaries
 * collected by [OzoneLockNotificationListener] for minimal lock-screen pills.
 */
object LockNotificationBridge {
    private val _notifications = MutableStateFlow<List<LockNotificationItem>>(emptyList())
    val notifications: StateFlow<List<LockNotificationItem>> = _notifications.asStateFlow()

    fun isNotificationAccessEnabled(context: Context): Boolean =
        runCatching {
            NotificationManagerCompat
                .getEnabledListenerPackages(context)
                .contains(context.packageName)
        }.getOrDefault(false)

    fun updateNotifications(items: List<LockNotificationItem>) {
        _notifications.value = items
    }

    fun clear() {
        _notifications.value = emptyList()
    }
}
