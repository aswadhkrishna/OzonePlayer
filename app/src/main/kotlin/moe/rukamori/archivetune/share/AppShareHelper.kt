/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.share

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.widget.Toast
import moe.rukamori.archivetune.R

data class ShareIntentSpec(
    val action: String,
    val mimeType: String,
    val text: String,
    val chooserTitle: CharSequence?,
)

object AppShareHelper {
    const val OFFICIAL_DOWNLOAD_URL = "https://aswadhkrishna.github.io/OzonePlayer/download/"
    const val SHARE_MIME_TYPE = "text/plain"

    val DEFAULT_SHARE_MESSAGE_TEMPLATE: String =
        """
        Discover Ozone Player!

        Enjoy audiophile-grade music with:

        - Bit-perfect Lossless FLAC
        - YouTube Music catalogue
        - Dual Play split audio
        - Beautiful synchronized lyrics
        - Free and Open Source

        Download Ozone Player:
        %1${'$'}s
        """.trimIndent()

    fun buildShareMessage(
        template: String = DEFAULT_SHARE_MESSAGE_TEMPLATE,
        downloadUrl: String = OFFICIAL_DOWNLOAD_URL,
    ): String = String.format(template, downloadUrl)

    fun buildSharePayload(
        chooserTitle: CharSequence? = null,
        template: String = DEFAULT_SHARE_MESSAGE_TEMPLATE,
        downloadUrl: String = OFFICIAL_DOWNLOAD_URL,
    ): ShareIntentSpec =
        ShareIntentSpec(
            action = Intent.ACTION_SEND,
            mimeType = SHARE_MIME_TYPE,
            text = buildShareMessage(template = template, downloadUrl = downloadUrl),
            chooserTitle = chooserTitle,
        )

    fun buildSharePayload(context: Context): ShareIntentSpec {
        val message = context.getString(R.string.share_app_message, OFFICIAL_DOWNLOAD_URL)
        val chooserTitle = context.getString(R.string.share_with_friends_chooser_title)
        return ShareIntentSpec(
            action = Intent.ACTION_SEND,
            mimeType = SHARE_MIME_TYPE,
            text = message,
            chooserTitle = chooserTitle,
        )
    }

    fun createChooserIntent(
        spec: ShareIntentSpec,
        intentFactory: (String) -> Intent = { action -> Intent(action) },
        chooserFactory: (Intent, CharSequence?) -> Intent = { target, title ->
            Intent.createChooser(target, title)
        },
    ): Intent {
        val sendIntent =
            intentFactory(spec.action).apply {
                type = spec.mimeType
                putExtra(Intent.EXTRA_TEXT, spec.text)
            }
        return chooserFactory(sendIntent, spec.chooserTitle)
    }

    fun shareApp(context: Context): Boolean {
        val spec = buildSharePayload(context)
        val chooserIntent = createChooserIntent(spec)
        val activity = context.findActivity()
        return try {
            if (activity != null) {
                activity.startActivity(chooserIntent)
            } else {
                chooserIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(chooserIntent)
            }
            true
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                context,
                context.getString(R.string.share_no_app_found),
                Toast.LENGTH_SHORT,
            ).show()
            false
        }
    }

    private tailrec fun Context.findActivity(): Activity? =
        when (this) {
            is Activity -> this
            is ContextWrapper -> baseContext.findActivity()
            else -> null
        }
}
