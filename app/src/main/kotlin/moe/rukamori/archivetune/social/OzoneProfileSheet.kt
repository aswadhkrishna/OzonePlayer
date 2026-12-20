/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.social

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OzoneProfileSheet(
    initialProfile: OzoneProfile,
    onDismiss: () -> Unit,
    onSave: suspend (OzoneProfile) -> Result<OzoneProfile>,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val coroutineScope = rememberCoroutineScope()

    var avatarUri by remember(initialProfile.uid) { mutableStateOf(initialProfile.avatarUri) }
    var username by remember(initialProfile.uid) { mutableStateOf(initialProfile.username) }
    var displayName by remember(initialProfile.uid) { mutableStateOf(initialProfile.displayName) }
    var bio by remember(initialProfile.uid) { mutableStateOf(initialProfile.bio) }
    var invitePolicy by remember(initialProfile.uid) { mutableStateOf(initialProfile.invitePolicy) }
    var saveError by remember { mutableStateOf<String?>(null) }

    val normalizedUsername = OzoneProfile.normalizeUsername(username)
    val isUsernameValid = OzoneProfile.isValidUsername(normalizedUsername)

    val pickAvatarLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            avatarUri = uri.toString()
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = SocialDesignTokens.Accent,
        unfocusedBorderColor = SocialDesignTokens.Hairline,
        errorBorderColor = SocialDesignTokens.Destructive,
        focusedTextColor = SocialDesignTokens.TextPrimary,
        unfocusedTextColor = SocialDesignTokens.TextPrimary,
        focusedLabelColor = SocialDesignTokens.Accent,
        unfocusedLabelColor = SocialDesignTokens.TextSecondary,
        cursorColor = SocialDesignTokens.Accent,
    )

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
                text = "Ozone Social Profile",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = SocialDesignTokens.TextPrimary,
            )
            Text(
                text = "Separate from your YouTube login.",
                style = MaterialTheme.typography.bodySmall,
                color = SocialDesignTokens.TextSecondary,
            )
            Spacer(Modifier.height(SocialDesignTokens.Space3))

            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .clickable {
                        pickAvatarLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
            ) {
                SocialAvatar(
                    name = displayName.ifBlank { username },
                    avatarUri = avatarUri,
                    size = 76.dp,
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(SocialDesignTokens.Accent)
                        .border(2.dp, SocialDesignTokens.SheetSurface, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CameraAlt,
                        contentDescription = "Choose avatar",
                        tint = SocialDesignTokens.TextPrimary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }

            Spacer(Modifier.height(SocialDesignTokens.Space3))

            OutlinedTextField(
                value = username,
                onValueChange = {
                    username = it
                    saveError = null
                },
                label = { Text("@username") },
                prefix = { Text("@", color = SocialDesignTokens.TextSecondary) },
                isError = username.isNotEmpty() && !isUsernameValid,
                supportingText = {
                    val hint = when {
                        saveError != null -> saveError!!
                        username.isNotEmpty() && !isUsernameValid -> "Use 3-20 lowercase letters, numbers, _ or ."
                        else -> "Lowercase letters, numbers, _ and . (3-20 chars)"
                    }
                    Text(
                        text = hint,
                        color = if (saveError != null || (username.isNotEmpty() && !isUsernameValid)) {
                            SocialDesignTokens.Destructive
                        } else {
                            SocialDesignTokens.TextSecondary
                        },
                    )
                },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(SocialDesignTokens.Space2))

            OutlinedTextField(
                value = displayName,
                onValueChange = { displayName = it },
                label = { Text("Display name") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(SocialDesignTokens.Space2))

            OutlinedTextField(
                value = bio,
                onValueChange = { if (it.length <= 120) bio = it },
                label = { Text("Bio (optional)") },
                maxLines = 3,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(SocialDesignTokens.Space3))

            Text(
                text = "Who can invite",
                style = MaterialTheme.typography.labelLarge,
                color = SocialDesignTokens.TextSecondary,
            )
            Spacer(Modifier.height(SocialDesignTokens.Space2))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SocialDesignTokens.Space2),
            ) {
                InvitePolicyOption(
                    label = "Everyone",
                    selected = invitePolicy == InvitePolicy.EVERYONE,
                    onClick = { invitePolicy = InvitePolicy.EVERYONE },
                    modifier = Modifier.weight(1f),
                )
                InvitePolicyOption(
                    label = "Mutuals",
                    selected = invitePolicy == InvitePolicy.MUTUALS,
                    onClick = { invitePolicy = InvitePolicy.MUTUALS },
                    modifier = Modifier.weight(1f),
                )
                InvitePolicyOption(
                    label = "Nobody",
                    selected = invitePolicy == InvitePolicy.NOBODY,
                    onClick = { invitePolicy = InvitePolicy.NOBODY },
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(SocialDesignTokens.Space4))

            Button(
                onClick = {
                    coroutineScope.launch {
                        val updated = initialProfile.copy(
                            username = normalizedUsername,
                            displayName = displayName.trim().ifBlank { normalizedUsername },
                            avatarUri = avatarUri,
                            bio = bio.trim(),
                            invitePolicy = invitePolicy,
                        )
                        val result = onSave(updated)
                        if (result.isFailure) {
                            saveError = result.exceptionOrNull()?.message ?: "Could not save profile."
                        }
                    }
                },
                enabled = isUsernameValid,
                shape = SocialDesignTokens.PillShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = SocialDesignTokens.Accent,
                    contentColor = SocialDesignTokens.TextPrimary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Text("Save Profile", fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(SocialDesignTokens.Space2))
        }
    }
}

@Composable
private fun InvitePolicyOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = SocialDesignTokens.ChipShape
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) SocialDesignTokens.Accent.copy(alpha = 0.2f) else SocialDesignTokens.ElevatedSurface)
            .border(
                width = SocialDesignTokens.HairlineWidth,
                color = if (selected) SocialDesignTokens.Accent else SocialDesignTokens.Hairline,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) SocialDesignTokens.Accent else SocialDesignTokens.TextSecondary,
        )
    }
}
