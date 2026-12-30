/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.utils

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import timber.log.Timber

class AppUpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        Timber.d("AppUpdateInstallReceiver: status=$status")
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmationIntent =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(Intent.EXTRA_INTENT)
                    }
                if (confirmationIntent != null) {
                    confirmationIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (AppUpdateInstaller.isAppInForeground()) {
                        runCatching {
                            context.startActivity(confirmationIntent)
                            AppUpdateInstaller.onPendingUserActionLaunched(context)
                        }.onFailure { e ->
                            Timber.e(e, "Failed to launch PackageInstaller confirmation intent")
                            AppUpdateInstaller.onInstallFailure(
                                context = context,
                                status = PackageInstaller.STATUS_FAILURE,
                                statusMessage = e.message ?: "Could not open install confirmation screen.",
                            )
                        }
                    } else {
                        Timber.i("AppUpdateInstallReceiver: app backgrounded; deferring installer confirmation intent")
                        AppUpdateInstaller.onPendingUserActionDeferred(context, confirmationIntent)
                    }
                } else {
                    AppUpdateInstaller.onInstallFailure(
                        context = context,
                        status = PackageInstaller.STATUS_FAILURE,
                        statusMessage = "System installer returned no confirmation screen.",
                    )
                }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                Timber.i("AppUpdateInstallReceiver: Update installed successfully")
                AppUpdateInstaller.onInstallSuccess()
            }

            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                Timber.w("AppUpdateInstallReceiver: Installation finished with status=$status, message=$msg")
                AppUpdateInstaller.onInstallFailure(
                    context = context,
                    status = status,
                    statusMessage = msg,
                )
            }
        }
    }

    companion object {
        const val ACTION_INSTALL_STATUS = "moe.rukamori.archivetune.ACTION_INSTALL_STATUS"
    }
}
