/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.home

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.delay
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.utils.shareOzonePlayer

private const val SHARE_PROMPT_PREFS = "ozone_share_prompt"
private const val SHARE_PROMPT_LAST_SHOWN = "last_shown_at"
private const val SHARE_PROMPT_DISABLED = "disabled"
private const val SHARE_PROMPT_COOLDOWN_MS = 7L * 24L * 60L * 60L * 1000L

@Composable
internal fun OzoneSharePrompt(isHomeReady: Boolean) {
    val context = LocalContext.current
    val preferences = remember(context) {
        context.getSharedPreferences(SHARE_PROMPT_PREFS, android.content.Context.MODE_PRIVATE)
    }
    var isVisible by remember { mutableStateOf(false) }

    LaunchedEffect(isHomeReady) {
        if (!isHomeReady) return@LaunchedEffect

        delay(15_000L)

        val now = System.currentTimeMillis()
        val lastShownAt = preferences.getLong(SHARE_PROMPT_LAST_SHOWN, 0L)
        val isDisabled = preferences.getBoolean(SHARE_PROMPT_DISABLED, false)
        if (!isDisabled && now - lastShownAt >= SHARE_PROMPT_COOLDOWN_MS) {
            preferences.edit().putLong(SHARE_PROMPT_LAST_SHOWN, now).apply()
            isVisible = true
        }
    }

    if (isVisible) {
        AlertDialog(
            onDismissRequest = { isVisible = false },
            title = {
                Text(
                    text = stringResource(R.string.share_ozone_prompt_title),
                    style = MaterialTheme.typography.headlineSmall,
                )
            },
            text = {
                Text(stringResource(R.string.share_ozone_prompt_message))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        isVisible = false
                        shareOzonePlayer(context)
                    },
                ) {
                    Text(stringResource(R.string.share_ozone_prompt_share))
                }
            },
            dismissButton = {
                androidx.compose.foundation.layout.Column(
                    horizontalAlignment = androidx.compose.ui.Alignment.End,
                ) {
                    TextButton(onClick = { isVisible = false }) {
                        Text(stringResource(R.string.share_ozone_prompt_later))
                    }
                    TextButton(
                        onClick = {
                            preferences.edit().putBoolean(SHARE_PROMPT_DISABLED, true).apply()
                            isVisible = false
                        },
                    ) {
                        Text(stringResource(R.string.share_ozone_prompt_never))
                    }
                }
            },
            properties = androidx.compose.ui.window.DialogProperties(
                dismissOnBackPress = true,
                dismissOnClickOutside = true,
            ),
        )
    }
}
