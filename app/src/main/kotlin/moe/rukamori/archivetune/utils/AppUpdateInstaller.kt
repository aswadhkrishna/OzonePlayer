/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.utils

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Browser-based update launcher.
 * Routes all release downloads to the system browser (GitHub Releases) without
 * requesting [android.Manifest.permission.REQUEST_INSTALL_PACKAGES] or running
 * an in-app APK installer.
 */
object AppUpdateInstaller {
    private const val DEFAULT_RELEASES_URL = "https://github.com/aswadhkrishna/OzonePlayer/releases/latest"

    fun openReleaseInBrowser(
        context: Context,
        url: String,
    ): Result<Unit> =
        runCatching {
            val targetUrl =
                url.trim().takeIf {
                    it.startsWith("https://", ignoreCase = true) ||
                        it.startsWith("http://", ignoreCase = true)
                } ?: DEFAULT_RELEASES_URL
            val intent =
                Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
}
