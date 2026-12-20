/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.social

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomControlsSheet(
    thread: ChatThread,
    participants: List<OzoneProfile>,
    isHost: Boolean,
    isLanMode: Boolean,
    onDismiss: () -> Unit,
    onEndOrLeaveSession: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isLive = thread.activeSessionId != null

    var guestsCanAddSongs by remember { mutableStateOf(true) }
    var guestsCanControlPlayback by remember { mutableStateOf(false) }
    var requireApproval by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = SocialDesignTokens.SheetShape,
        containerColor = SocialDesignTokens.SheetSurface,
        dragHandle = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                HorizontalDivider(
                    thickness = SocialDesignTokens.HairlineWidth,
                    color = SocialDesignTokens.Hairline,
                )
                Box(
                    modifier = Modifier
                        .padding(top = 12.dp, bottom = 8.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .clip(SocialDesignTokens.PillShape)
                        .background(SocialDesignTokens.Hairline),
                )
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = SocialDesignTokens.Space3, vertical = SocialDesignTokens.Space2),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Room Controls",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = SocialDesignTokens.TextPrimary,
                )
                Box(
                    modifier = Modifier
                        .clip(SocialDesignTokens.PillShape)
                        .background(
                            if (isLanMode) SocialDesignTokens.ElevatedSurface else SocialDesignTokens.Live.copy(alpha = 0.16f),
                        )
                        .border(
                            SocialDesignTokens.HairlineWidth,
                            if (isLanMode) SocialDesignTokens.Hairline else SocialDesignTokens.Live.copy(alpha = 0.5f),
                            SocialDesignTokens.PillShape,
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = if (isLanMode) "LAN · 42117" else "Online",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isLanMode) SocialDesignTokens.TextSecondary else SocialDesignTokens.Live,
                    )
                }
            }

            Spacer(Modifier.height(SocialDesignTokens.Space3))

            Text(
                text = "Listening Now (${participants.size})",
                style = MaterialTheme.typography.labelLarge,
                color = SocialDesignTokens.TextSecondary,
            )
            Spacer(Modifier.height(SocialDesignTokens.Space2))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(SocialDesignTokens.Space3),
            ) {
                items(items = participants, key = { it.uid }) { member ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.width(60.dp),
                    ) {
                        SocialAvatar(
                            name = member.displayName,
                            avatarUri = member.avatarUri,
                            size = 48.dp,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = member.displayName,
                            style = MaterialTheme.typography.labelSmall,
                            color = SocialDesignTokens.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(Modifier.height(SocialDesignTokens.Space3))

            PermissionSwitchRow(
                title = "Guests can add songs",
                checked = guestsCanAddSongs,
                enabled = isHost,
                onCheckedChange = { guestsCanAddSongs = it },
            )
            PermissionSwitchRow(
                title = "Guests can control playback",
                checked = guestsCanControlPlayback,
                enabled = isHost,
                onCheckedChange = { guestsCanControlPlayback = it },
            )
            PermissionSwitchRow(
                title = "Require approval",
                checked = requireApproval,
                enabled = isHost,
                onCheckedChange = { requireApproval = it },
            )

            if (!isHost) {
                Text(
                    text = "Only the host can change room permissions.",
                    style = MaterialTheme.typography.labelSmall,
                    color = SocialDesignTokens.TextSecondary,
                    modifier = Modifier.padding(top = SocialDesignTokens.Space1),
                )
            }

            if (isLive) {
                Spacer(Modifier.height(SocialDesignTokens.Space3))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(SocialDesignTokens.PillShape)
                        .background(SocialDesignTokens.Destructive.copy(alpha = 0.16f))
                        .border(
                            SocialDesignTokens.HairlineWidth,
                            SocialDesignTokens.Destructive.copy(alpha = 0.6f),
                            SocialDesignTokens.PillShape,
                        )
                        .clickable(onClick = onEndOrLeaveSession),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (isHost) "End Session" else "Leave Session",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = SocialDesignTokens.Destructive,
                    )
                }
            }

            Spacer(Modifier.height(SocialDesignTokens.Space2))
        }
    }
}

@Composable
private fun PermissionSwitchRow(
    title: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) SocialDesignTokens.TextPrimary else SocialDesignTokens.TextSecondary,
        )
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = SocialDesignTokens.TextPrimary,
                checkedTrackColor = SocialDesignTokens.Accent,
                uncheckedThumbColor = SocialDesignTokens.TextSecondary,
                uncheckedTrackColor = SocialDesignTokens.ElevatedSurface,
                uncheckedBorderColor = SocialDesignTokens.Hairline,
            ),
        )
    }
}
