/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.social

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewChatSheet(
    repository: ChatRepository,
    onDismiss: () -> Unit,
    onOpenThread: (ChatThread) -> Unit,
    onOpenNearbyLan: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val coroutineScope = rememberCoroutineScope()

    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<OzoneProfile>>(emptyList()) }
    val selectedIds = remember { mutableStateListOf<String>() }

    LaunchedEffect(query) {
        results = repository.searchProfiles(query)
    }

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
            Text(
                text = "New Chat",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = SocialDesignTokens.TextPrimary,
            )
            Text(
                text = if (selectedIds.size >= 2) {
                    "Creating group (${selectedIds.size + 1} members)"
                } else {
                    "Select one or more @usernames"
                },
                style = MaterialTheme.typography.bodySmall,
                color = SocialDesignTokens.TextSecondary,
            )
            Spacer(Modifier.height(SocialDesignTokens.Space2))

            val searchShape = RoundedCornerShape(22.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(searchShape)
                    .background(SocialDesignTokens.GlassSurface)
                    .border(SocialDesignTokens.HairlineWidth, SocialDesignTokens.Hairline, searchShape)
                    .padding(horizontal = SocialDesignTokens.Space3),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = SocialDesignTokens.TextSecondary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(SocialDesignTokens.Space2))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Search @username...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SocialDesignTokens.TextSecondary,
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = SocialDesignTokens.TextPrimary, fontSize = 15.sp),
                        cursorBrush = SolidColor(SocialDesignTokens.Accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Spacer(Modifier.height(SocialDesignTokens.Space2))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 280.dp),
            ) {
                items(items = results, key = { it.uid }) { user ->
                    val isSelected = user.uid in selectedIds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .clip(SocialDesignTokens.InnerShape)
                            .clickable {
                                if (isSelected) selectedIds.remove(user.uid) else selectedIds.add(user.uid)
                            }
                            .padding(horizontal = SocialDesignTokens.Space1),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SocialAvatar(
                            name = user.displayName,
                            avatarUri = user.avatarUri,
                            size = 44.dp,
                        )
                        Spacer(Modifier.width(SocialDesignTokens.Space2 + 4.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = user.displayName,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                color = SocialDesignTokens.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "@${user.username}",
                                style = MaterialTheme.typography.bodySmall,
                                color = SocialDesignTokens.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isSelected) SocialDesignTokens.Accent else SocialDesignTokens.ElevatedSurface,
                                )
                                .border(
                                    width = SocialDesignTokens.HairlineWidth,
                                    color = if (isSelected) SocialDesignTokens.Accent else SocialDesignTokens.Hairline,
                                    shape = CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = SocialDesignTokens.TextPrimary,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(SocialDesignTokens.Space2))

            Button(
                onClick = {
                    coroutineScope.launch {
                        val thread = repository.resolveOrCreateThread(
                            memberIds = selectedIds.toList(),
                        )
                        onOpenThread(thread)
                    }
                },
                enabled = selectedIds.isNotEmpty(),
                shape = SocialDesignTokens.PillShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = SocialDesignTokens.Accent,
                    contentColor = SocialDesignTokens.TextPrimary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Text(
                    text = if (selectedIds.size >= 2) "Open Group Chat" else "Open Chat",
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Spacer(Modifier.height(SocialDesignTokens.Space2))
            HorizontalDivider(
                thickness = SocialDesignTokens.HairlineWidth,
                color = SocialDesignTokens.Hairline,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clickable(onClick = onOpenNearbyLan)
                    .padding(horizontal = SocialDesignTokens.Space1),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Wifi,
                    contentDescription = null,
                    tint = SocialDesignTokens.TextSecondary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(SocialDesignTokens.Space2))
                Text(
                    text = "Nearby LAN (Offline · Port 42117)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SocialDesignTokens.TextSecondary,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = SocialDesignTokens.TextSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
