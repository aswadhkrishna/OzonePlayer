/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.lockscreen

import android.app.Notification
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Optional [NotificationListenerService] aggregating clearable non-media notifications
 * into compact lock-screen pills without crashing or prompting if permission is revoked.
 */
class OzoneLockNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var refreshJob: Job? = null

    private data class CachedIcon(
        val key: String,
        val bitmap: ImageBitmap,
    )

    private val iconCache = LruCache<String, CachedIcon>(ICON_CACHE_MAX_ENTRIES)

    override fun onListenerConnected() {
        super.onListenerConnected()
        scheduleRefresh()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        scheduleRefresh()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        scheduleRefresh()
    }

    override fun onListenerDisconnected() {
        refreshJob?.cancel()
        LockNotificationBridge.clear()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        refreshJob?.cancel()
        scope.cancel()
        LockNotificationBridge.clear()
        super.onDestroy()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int = START_STICKY

    private fun scheduleRefresh() {
        refreshJob?.cancel()
        refreshJob =
            scope.launch {
                delay(DEBOUNCE_MS)
                val items = buildGroupedItems()
                LockNotificationBridge.updateNotifications(items)
            }
    }

    private fun buildGroupedItems(): List<LockNotificationItem> {
        val active = runCatching { activeNotifications }.getOrNull() ?: return emptyList()
        if (active.isEmpty()) return emptyList()

        val ownPackage = packageName
        val pm = packageManager

        val filtered =
            active.filter { sbn ->
                val notification = sbn.notification ?: return@filter false
                if (sbn.packageName == ownPackage) return@filter false
                if (sbn.isOngoing || !sbn.isClearable) return@filter false
                if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return@filter false
                if (notification.category == Notification.CATEGORY_TRANSPORT) return@filter false
                val hasMediaSession =
                    runCatching {
                        notification.extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true
                    }.getOrDefault(false)
                !hasMediaSession
            }

        if (filtered.isEmpty()) return emptyList()

        val grouped =
            filtered
                .groupBy { it.packageName }
                .entries
                .sortedByDescending { (_, list) -> list.maxOfOrNull { it.postTime } ?: 0L }
                .take(MAX_LOCK_PILLS)

        return grouped.map { (pkg, pkgNotifications) ->
            val latest = pkgNotifications.maxByOrNull { it.postTime } ?: pkgNotifications.first()
            val label = resolveAppLabel(pm, pkg)
            val icon = resolveBoundedIcon(pm, pkg, latest.notification)
            val intent = pkgNotifications.sortedByDescending { it.postTime }.firstNotNullOfOrNull { it.notification.contentIntent }
            LockNotificationItem(
                key = pkg,
                packageName = pkg,
                appLabel = label,
                count = pkgNotifications.size,
                iconBitmap = icon.first,
                contentIntent = intent,
                isTemplateMonochrome = icon.second,
            )
        }
    }

    private fun resolveAppLabel(
        pm: android.content.pm.PackageManager,
        pkg: String,
    ): String =
        runCatching {
            val info = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(info).toString().takeIf { it.isNotBlank() }
        }.getOrNull() ?: pkg.substringAfterLast('.')

    private fun resolveBoundedIcon(
        pm: android.content.pm.PackageManager,
        pkg: String,
        notification: Notification,
    ): Pair<ImageBitmap?, Boolean> {
        val smallIconResId =
            runCatching {
                val icon = notification.smallIcon ?: return@runCatching 0
                if (icon.type == android.graphics.drawable.Icon.TYPE_RESOURCE) icon.resId else 0
            }.getOrDefault(0)
        val cacheKey = if (smallIconResId != 0) "$pkg:$smallIconResId" else pkg
        iconCache.get(cacheKey)?.let { return it.bitmap to (smallIconResId != 0) }

        val smallDrawable =
            runCatching {
                notification.smallIcon?.loadDrawable(this)
            }.getOrNull()
        if (smallDrawable != null) {
            val bmp = rasterizeBoundedBitmap(smallDrawable)
            if (bmp != null) {
                if (smallIconResId != 0) {
                    iconCache.put(cacheKey, CachedIcon(cacheKey, bmp))
                }
                return bmp to true
            }
        }

        val appDrawable = runCatching { pm.getApplicationIcon(pkg) }.getOrNull()
        val fallbackBmp = appDrawable?.let { rasterizeBoundedBitmap(it) }
        if (fallbackBmp != null) {
            iconCache.put(pkg, CachedIcon(pkg, fallbackBmp))
        }
        return fallbackBmp to false
    }

    private fun rasterizeBoundedBitmap(drawable: Drawable): ImageBitmap? =
        runCatching {
            val targetPx = MAX_ICON_PX
            val bitmap = Bitmap.createBitmap(targetPx, targetPx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, targetPx, targetPx)
            drawable.draw(canvas)
            bitmap.asImageBitmap()
        }.getOrNull()

    companion object {
        private const val DEBOUNCE_MS = 120L
        private const val MAX_LOCK_PILLS = 4
        private const val MAX_ICON_PX = 48
        private const val ICON_CACHE_MAX_ENTRIES = 24
    }
}
