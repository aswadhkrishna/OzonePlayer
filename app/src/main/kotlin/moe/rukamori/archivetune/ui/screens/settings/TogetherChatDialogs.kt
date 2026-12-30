/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.settings

import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.together.TogetherChatBubbleStyle
import moe.rukamori.archivetune.together.TogetherChatPeer
import moe.rukamori.archivetune.together.TogetherChatSettingsState
import moe.rukamori.archivetune.together.TogetherChatState
import moe.rukamori.archivetune.together.TogetherChatWallpaperType
import moe.rukamori.archivetune.together.db.TogetherChatRelation
import java.io.File
import kotlin.math.roundToInt

data class WallpaperPreset(
    val id: String,
    val label: String,
)

/**
 * Clean tonal wallpaper presets derived dynamically from [MaterialTheme.colorScheme]
 * (zero hardcoded navy, indigo, teal, or neon hex gradients).
 */
val ChatWallpaperPresets =
    listOf(
        WallpaperPreset("surface", "Surface"),
        WallpaperPreset("warm_primary", "Warm Tint"),
        WallpaperPreset("soft_secondary", "Soft Tone"),
        WallpaperPreset("muted_tertiary", "Ambient"),
    )

@Composable
private fun WallpaperPreset.resolveColors(): List<Color> {
    val scheme = MaterialTheme.colorScheme
    return when (id) {
        "warm_primary" -> listOf(scheme.surface, scheme.primaryContainer.copy(alpha = 0.22f))
        "soft_secondary" -> listOf(scheme.surface, scheme.secondaryContainer.copy(alpha = 0.24f))
        "muted_tertiary" -> listOf(scheme.surface, scheme.tertiaryContainer.copy(alpha = 0.22f))
        else -> listOf(scheme.surface, scheme.surfaceContainerLow)
    }
}

@Composable
fun TogetherChatWallpaperLayer(
    settings: TogetherChatSettingsState,
    threadCustomWallpaperPath: String?,
) {
    val canUseWallpaperBlur =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            moe.rukamori.archivetune.LocalVisualPerformanceMode.current == moe.rukamori.archivetune.VisualPerformanceMode.FULL
    val blurModifier =
        if (canUseWallpaperBlur && settings.wallpaperBlur > 0.5f) {
            Modifier.blur(settings.wallpaperBlur.dp)
        } else {
            Modifier
        }

    val threadFile =
        remember(threadCustomWallpaperPath) {
            threadCustomWallpaperPath?.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() }
        }
    val globalFile =
        remember(settings.wallpaperType, settings.wallpaperValue) {
            if (settings.wallpaperType == TogetherChatWallpaperType.CUSTOM && settings.wallpaperValue.isNotBlank()) {
                File(settings.wallpaperValue).takeIf { it.exists() }
            } else {
                null
            }
        }

    val activeImageFile = threadFile ?: globalFile

    Box(modifier = Modifier.fillMaxSize()) {
        if (activeImageFile != null) {
            AsyncImage(
                model = activeImageFile,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().then(blurModifier),
            )
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = settings.wallpaperDim.coerceIn(0f, 0.85f))),
            )
        } else if (settings.wallpaperType == TogetherChatWallpaperType.PRESET) {
            val preset = ChatWallpaperPresets.firstOrNull { it.id == settings.wallpaperValue }
            if (preset != null) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(preset.resolveColors()))
                            .then(blurModifier),
                )
            } else {
                // Legacy hardcoded presets (e.g. aurora_glass / telegram_night / neon_cyber)
                // cleanly fall back to OzonePlayer's unified warm tonal surface.
                Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface))
            }
        } else {
            Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContactPriorityRelationDialog(
    peer: TogetherChatPeer,
    onSave: (
        relation: TogetherChatRelation,
        customLabel: String?,
        customNickname: String?,
        priorityRank: Int,
        isPinned: Boolean,
    ) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedRelation by remember(peer.peerKey) { mutableStateOf(peer.relation) }
    var customLabel by remember(peer.peerKey) { mutableStateOf(peer.customRelationLabel.orEmpty()) }
    var nickname by remember(peer.peerKey) { mutableStateOf(peer.customNickname.orEmpty()) }
    var priorityRank by remember(peer.peerKey) {
        mutableIntStateOf(if (peer.priorityRank > 0) peer.priorityRank else peer.relation.defaultPriority)
    }
    var isPinned by remember(peer.peerKey) { mutableStateOf(peer.isPinned) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "${peer.effectiveName} • ${stringResource(R.string.together_chat_priority_relation)}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = nickname,
                    onValueChange = { nickname = it },
                    label = { Text(stringResource(R.string.together_chat_nickname_hint)) },
                    placeholder = { Text(peer.displayName) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = stringResource(R.string.together_chat_priority_relation),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TogetherChatRelation.entries.forEach { rel ->
                        val label =
                            if (rel == TogetherChatRelation.NONE) {
                                "Normal"
                            } else {
                                val niceName =
                                    rel.storageKey.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
                                "${rel.emoji} $niceName"
                            }
                        FilterChip(
                            selected = selectedRelation == rel,
                            onClick = {
                                selectedRelation = rel
                                priorityRank = rel.defaultPriority
                            },
                            label = { Text(label, fontSize = 12.sp) },
                        )
                    }
                }

                if (selectedRelation == TogetherChatRelation.CUSTOM) {
                    OutlinedTextField(
                        value = customLabel,
                        onValueChange = { customLabel = it },
                        label = { Text(stringResource(R.string.together_chat_custom_tag_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { isPinned = !isPinned }
                            .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = null,
                            tint = if (isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.together_chat_pin_top),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Switch(checked = isPinned, onCheckedChange = { isPinned = it })
                }

                Column {
                    Text(
                        text = stringResource(R.string.together_chat_priority_level, priorityRank),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Slider(
                        value = priorityRank.toFloat(),
                        onValueChange = { priorityRank = it.roundToInt() },
                        valueRange = 0f..100f,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(selectedRelation, customLabel, nickname, priorityRank, isPinned)
                    onDismiss()
                },
            ) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
fun TogetherChatSettingsDialog(
    chatState: TogetherChatState,
    activeThreadId: String,
    onPickCustomWallpaper: (Uri, String?) -> Unit,
    onSelectPresetWallpaper: (TogetherChatWallpaperType, String) -> Unit,
    onResetThreadWallpaper: (String) -> Unit,
    onUpdateSliders: (dim: Float, blur: Float) -> Unit,
    onUpdatePreferences: (saveHistory: Boolean?, showTyping: Boolean?, bubbleStyle: TogetherChatBubbleStyle?, soundAlerts: Boolean?) -> Unit,
    onEditContactPriority: (TogetherChatPeer) -> Unit,
    onClearThread: (String) -> Unit,
    onClearAllHistory: () -> Unit,
    onShowSecurityInfo: () -> Unit,
    onDismiss: () -> Unit,
) {
    val settings = chatState.settings
    var dimSlider by remember(settings.wallpaperDim) { mutableFloatStateOf(settings.wallpaperDim) }
    var blurSlider by remember(settings.wallpaperBlur) { mutableFloatStateOf(settings.wallpaperBlur) }
    var confirmClearAll by remember { mutableStateOf(false) }

    val globalImagePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) onPickCustomWallpaper(uri, null)
        }
    val threadImagePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) onPickCustomWallpaper(uri, activeThreadId)
        }

    val activeThreadHasCustomWallpaper =
        if (activeThreadId == TogetherChatState.RoomThreadId) {
            !chatState.roomCustomWallpaperPath.isNullOrBlank()
        } else {
            val pk = activeThreadId.removePrefix("dm:")
            !chatState.peers.firstOrNull { it.peerKey == pk }?.customWallpaperPath.isNullOrBlank()
        }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.settings),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Text(stringResource(R.string.together_chat_settings))
            }
        },
        text = {
            Column(
                modifier =
                    Modifier
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Wallpaper Section
                Text(
                    text = stringResource(R.string.together_chat_wallpaper),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )

                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Default none
                    val isNone = settings.wallpaperType == TogetherChatWallpaperType.NONE
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier =
                            Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectPresetWallpaper(TogetherChatWallpaperType.NONE, "") }
                                .padding(4.dp),
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                    .border(
                                        width = if (isNone) 2.dp else 1.dp,
                                        color = if (isNone) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                        shape = RoundedCornerShape(10.dp),
                                    ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isNone) {
                                Icon(
                                    painter = painterResource(R.drawable.check),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text("Theme", fontSize = 11.sp)
                    }

                    ChatWallpaperPresets.forEach { preset ->
                        val selected =
                            settings.wallpaperType == TogetherChatWallpaperType.PRESET &&
                                settings.wallpaperValue == preset.id
                        val swatchColors = preset.resolveColors()
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier =
                                Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        onSelectPresetWallpaper(TogetherChatWallpaperType.PRESET, preset.id)
                                    }.padding(4.dp),
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .size(46.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Brush.verticalGradient(swatchColors))
                                        .border(
                                            width = if (selected) 2.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                            shape = RoundedCornerShape(10.dp),
                                        ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (selected) {
                                    Icon(
                                        painter = painterResource(R.drawable.check),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(preset.label, fontSize = 11.sp)
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        globalImagePicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.image),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.together_chat_wallpaper_pick_global), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                OutlinedButton(
                    onClick = {
                        threadImagePicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.image),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.together_chat_wallpaper_pick_thread), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                if (activeThreadHasCustomWallpaper || settings.wallpaperType != TogetherChatWallpaperType.NONE) {
                    TextButton(
                        onClick = {
                            if (activeThreadHasCustomWallpaper) {
                                onResetThreadWallpaper(activeThreadId)
                            } else {
                                onSelectPresetWallpaper(TogetherChatWallpaperType.NONE, "")
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.together_chat_wallpaper_reset))
                    }
                }

                Column {
                    Text(
                        text = stringResource(R.string.together_chat_wallpaper_dim, (dimSlider * 100).roundToInt()),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Slider(
                        value = dimSlider,
                        onValueChange = { dimSlider = it },
                        onValueChangeFinished = { onUpdateSliders(dimSlider, blurSlider) },
                        valueRange = 0f..0.85f,
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Text(
                            text = stringResource(R.string.together_chat_wallpaper_blur, blurSlider.roundToInt()),
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Slider(
                            value = blurSlider,
                            onValueChange = { blurSlider = it },
                            onValueChangeFinished = { onUpdateSliders(dimSlider, blurSlider) },
                            valueRange = 0f..28f,
                        )
                    }
                }

                HorizontalDivider()

                // Bubble Style
                Text(
                    text = stringResource(R.string.together_chat_bubble_style),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    TogetherChatBubbleStyle.entries.forEach { style ->
                        FilterChip(
                            selected = settings.bubbleStyle == style,
                            onClick = { onUpdatePreferences(null, null, style, null) },
                            label = {
                                Text(
                                    text = style.key.lowercase().replaceFirstChar { it.uppercase() },
                                    fontSize = 12.sp,
                                )
                            },
                        )
                    }
                }

                HorizontalDivider()

                // Toggles
                SettingToggleRow(
                    label = stringResource(R.string.together_chat_save_history),
                    checked = settings.saveHistory,
                    onCheckedChange = { onUpdatePreferences(it, null, null, null) },
                )
                SettingToggleRow(
                    label = stringResource(R.string.together_chat_show_typing),
                    checked = settings.showTypingIndicators,
                    onCheckedChange = { onUpdatePreferences(null, it, null, null) },
                )
                SettingToggleRow(
                    label = stringResource(R.string.together_chat_sound_alerts),
                    checked = settings.soundAlerts,
                    onCheckedChange = { onUpdatePreferences(null, null, null, it) },
                )

                // Contact Priority Quick List
                if (chatState.peers.isNotEmpty()) {
                    HorizontalDivider()
                    Text(
                        text = stringResource(R.string.together_chat_priority_relation),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    chatState.peers.forEach { peer ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onEditContactPriority(peer) },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = peer.effectiveName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = peer.relationBadgeLabel ?: "Normal • Priority ${peer.effectivePriorityScore}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(
                                    painter = painterResource(R.drawable.edit),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }

                HorizontalDivider()

                // Security & Clear Actions
                TextButton(
                    onClick = onShowSecurityInfo,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.lock),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.together_chat_e2ee_info_title))
                }

                TextButton(
                    onClick = { onClearThread(activeThreadId) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.delete),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.together_chat_clear_thread),
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                if (!confirmClearAll) {
                    TextButton(
                        onClick = { confirmClearAll = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.together_chat_clear_all),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                } else {
                    Button(
                        onClick = {
                            onClearAllHistory()
                            confirmClearAll = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Confirm Clear All History")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.got_it))
            }
        },
    )
}

@Composable
private fun SettingToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { onCheckedChange(!checked) }
                .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
