/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.home

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.home.HomeAction
import moe.rukamori.archivetune.home.trending.TrendingTrack
import moe.rukamori.archivetune.ui.component.DefaultDialog
import moe.rukamori.archivetune.ui.component.MenuState
import moe.rukamori.archivetune.ui.menu.YouTubeSongMenu
import moe.rukamori.archivetune.ui.theme.ozoneClickable

@Composable
internal fun RecommendationActionsDialog(
    track: TrendingTrack,
    navController: NavController,
    menuState: MenuState,
    onAction: (HomeAction) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var showWhyDetail by remember { mutableStateOf(false) }

    if (showWhyDetail) {
        val reasonText = track.reasonLabel?.takeIf { it.isNotBlank() }
            ?: stringResource(R.string.trending_around_you)
        DefaultDialog(
            onDismiss = {
                showWhyDetail = false
                onDismiss()
            },
            content = {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.for_you_why_dialog_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "${track.title} · ${track.artist}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = reasonText,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            buttons = {
                TextButton(
                    onClick = {
                        showWhyDetail = false
                        onDismiss()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            },
        )
        return
    }

    DefaultDialog(
        onDismiss = onDismiss,
        content = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 6.dp),
                )

                if (!track.reasonLabel.isNullOrBlank()) {
                    DialogActionRow(
                        iconRes = R.drawable.auto_awesome,
                        label = stringResource(R.string.for_you_why_recommendation),
                        onClick = { showWhyDetail = true },
                    )
                }

                DialogActionRow(
                    iconRes = R.drawable.favorite,
                    label = stringResource(R.string.for_you_more_like_this),
                    onClick = {
                        onAction(HomeAction.MoreLikeThisTrack(track))
                        Toast.makeText(
                            context,
                            context.getString(R.string.for_you_more_like_this_added),
                            Toast.LENGTH_SHORT,
                        ).show()
                        onDismiss()
                    },
                )

                DialogActionRow(
                    iconRes = R.drawable.close,
                    label = stringResource(R.string.for_you_not_interested),
                    onClick = {
                        onAction(HomeAction.NotInterestedTrack(track))
                        Toast.makeText(
                            context,
                            context.getString(R.string.for_you_not_interested_done),
                            Toast.LENGTH_SHORT,
                        ).show()
                        onDismiss()
                    },
                )

                DialogActionRow(
                    iconRes = R.drawable.ic_refresh,
                    label = stringResource(R.string.for_you_refresh),
                    onClick = {
                        onAction(HomeAction.RefreshForYou)
                        onDismiss()
                    },
                )

                DialogActionRow(
                    iconRes = R.drawable.tune,
                    label = stringResource(R.string.for_you_edit_taste),
                    onClick = {
                        onDismiss()
                        navController.navigate("settings/personalization")
                    },
                )

                val ytItem = track.youtubeSongItem
                if (ytItem != null) {
                    DialogActionRow(
                        iconRes = R.drawable.more_vert,
                        label = stringResource(R.string.more_options),
                        onClick = {
                            onDismiss()
                            menuState.show {
                                YouTubeSongMenu(
                                    song = ytItem,
                                    navController = navController,
                                    onDismiss = menuState::dismiss,
                                )
                            }
                        },
                    )
                }
            }
        },
        buttons = {
            TextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun DialogActionRow(
    iconRes: Int,
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .ozoneClickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}
