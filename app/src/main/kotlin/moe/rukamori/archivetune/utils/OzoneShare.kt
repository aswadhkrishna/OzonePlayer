/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.utils

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.widget.Toast
import moe.rukamori.archivetune.R

const val OZONE_PLAYER_DOWNLOAD_URL =
    "https://aswadhkrishna.github.io/OzonePlayer/download/"

private const val OZONE_SHARE_MESSAGE = """🎧 Discover Ozone Player!

Audiophile-grade music with:
• Bit-perfect Lossless FLAC
• YouTube Music catalog
• Dual Play split audio
• Synchronized lyrics
• Free & Open Source

Download Ozone Player:
$OZONE_PLAYER_DOWNLOAD_URL"""

fun shareOzonePlayer(context: Context) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, OZONE_SHARE_MESSAGE)
    }
    val chooser = Intent.createChooser(
        sendIntent,
        context.getString(R.string.share_ozone_player),
    )
    if (context !is Activity) {
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    try {
        context.startActivity(chooser)
    } catch (_: Exception) {
        Toast.makeText(context, R.string.error_unknown, Toast.LENGTH_SHORT).show()
    }
}
