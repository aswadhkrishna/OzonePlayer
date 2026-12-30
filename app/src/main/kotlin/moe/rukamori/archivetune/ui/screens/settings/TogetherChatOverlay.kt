/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package moe.rukamori.archivetune.ui.screens.settings

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.extensions.togglePlayPause
import moe.rukamori.archivetune.models.MediaMetadata
import moe.rukamori.archivetune.together.TOGETHER_KEY_CHANGED_PREFIX
import moe.rukamori.archivetune.together.TogetherChatBubbleStyle
import moe.rukamori.archivetune.together.TogetherChatInvitePayload
import moe.rukamori.archivetune.together.TogetherChatMessageItem
import moe.rukamori.archivetune.together.TogetherChatPeer
import moe.rukamori.archivetune.together.TogetherChatState
import moe.rukamori.archivetune.together.TogetherChatWallpaperType
import moe.rukamori.archivetune.together.TogetherTrack
import moe.rukamori.archivetune.together.db.TogetherChatRelation
import java.text.DateFormat
import java.util.Date

private val QuickReactionEmojis = listOf("❤️", "😂", "🔥", "😍", "👍", "🎧")
private val StarterMessages = listOf("👋 Hey!", "🔥 Fire track!", "🔊 Turn it up!")

@Composable
fun TogetherChatOverlay(
    chatState: TogetherChatState,
    selectedThreadId: String,
    isHostingSession: Boolean,
    initialShowInbox: Boolean = false,
    onSelectThread: (String) -> Unit,
    onClose: () -> Unit,
    onSendMessage: (threadId: String, text: String, replyTo: TogetherChatMessageItem?) -> Boolean,
    onShareCurrentTrack: (threadId: String) -> Unit,
    onToggleReaction: (threadId: String, messageId: String, emoji: String) -> Unit,
    onTypingChanged: (threadId: String, isTyping: Boolean) -> Unit,
    onPlaySharedTrack: (TogetherTrack) -> Unit,
    onSendInviteToPeer: (peerKey: String) -> Unit,
    onJoinFromInvite: (TogetherChatInvitePayload) -> Unit,
    onRefreshInbox: () -> Unit,
    onUpdatePeerPriority: (
        peerKey: String,
        relation: TogetherChatRelation,
        customLabel: String?,
        customNickname: String?,
        priorityRank: Int,
        isPinned: Boolean,
    ) -> Unit,
    onPickWallpaper: (Uri, String?) -> Unit,
    onSelectPresetWallpaper: (TogetherChatWallpaperType, String) -> Unit,
    onResetThreadWallpaper: (String) -> Unit,
    onUpdateWallpaperSliders: (dim: Float, blur: Float) -> Unit,
    onUpdateChatPreferences: (saveHistory: Boolean?, showTyping: Boolean?, bubbleStyle: TogetherChatBubbleStyle?, soundAlerts: Boolean?) -> Unit,
    onClearThreadHistory: (String) -> Unit,
    onClearAllHistory: () -> Unit,
    onCopyText: (Int, String) -> Unit,
    onResetContactKey: (String) -> Unit = {},
) {
    var showInbox by remember(initialShowInbox) { mutableStateOf(initialShowInbox) }

    // Hide the global floating bottom Mini-Player while inside an active Chat Thread
    // so the composer sits cleanly pinned at the bottom with zero overlap.
    DisposableEffect(showInbox) {
        TogetherChatChromeState.isInActiveChatThread.value = !showInbox
        onDispose {
            TogetherChatChromeState.isInActiveChatThread.value = false
        }
    }

    BackHandler {
        if (!showInbox) {
            showInbox = true
        } else {
            onClose()
        }
    }

    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current
    val emptyMetaFlow = remember { MutableStateFlow<MediaMetadata?>(null) }
    val emptyBoolFlow = remember { MutableStateFlow(false) }
    val liveMetadata by (playerConnection?.mediaMetadata ?: emptyMetaFlow).collectAsStateWithLifecycle()
    val liveIsPlaying by (playerConnection?.isPlaying ?: emptyBoolFlow).collectAsStateWithLifecycle()

    val activePeer: TogetherChatPeer? =
        remember(selectedThreadId, chatState.peers) {
            if (selectedThreadId.startsWith("dm:")) {
                val peerKey = selectedThreadId.removePrefix("dm:")
                chatState.peers.firstOrNull { it.peerKey == peerKey }
            } else {
                null
            }
        }
    val effectiveThreadId =
        if (selectedThreadId.startsWith("dm:") && activePeer == null) {
            TogetherChatState.RoomThreadId
        } else {
            selectedThreadId
        }
    val messages = chatState.threads[effectiveThreadId].orEmpty()
    val isLiveEncrypted =
        if (effectiveThreadId == TogetherChatState.RoomThreadId) {
            chatState.active && chatState.roomEncryptedReady
        } else {
            chatState.active && activePeer?.e2eeReady == true
        }
    val canSendOfflineDm = activePeer != null && activePeer.canSendOffline
    val canCompose = isLiveEncrypted || canSendOfflineDm

    val safetyCode =
        if (effectiveThreadId == TogetherChatState.RoomThreadId) {
            chatState.roomSafetyCode
        } else {
            activePeer?.safetyCode
        }

    val activeWallpaperPath =
        if (showInbox) {
            null
        } else if (effectiveThreadId == TogetherChatState.RoomThreadId) {
            chatState.roomCustomWallpaperPath
        } else {
            activePeer?.customWallpaperPath
        }

    var inputText by remember { mutableStateOf("") }
    var replyTarget by remember(effectiveThreadId) { mutableStateOf<TogetherChatMessageItem?>(null) }
    var actionMenuMessage by remember { mutableStateOf<TogetherChatMessageItem?>(null) }
    var showSecurityDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var editingPeerPriority by remember { mutableStateOf<TogetherChatPeer?>(null) }
    var inboxActionPeer by remember { mutableStateOf<TogetherChatPeer?>(null) }

    val listState = rememberLazyListState()
    LaunchedEffect(messages.size, effectiveThreadId, showInbox) {
        if (!showInbox && messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    LaunchedEffect(inputText, effectiveThreadId) {
        if (isLiveEncrypted && inputText.isNotBlank()) {
            onTypingChanged(effectiveThreadId, true)
            delay(2500)
            onTypingChanged(effectiveThreadId, false)
        } else {
            onTypingChanged(effectiveThreadId, false)
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (!showInbox) {
                TogetherChatWallpaperLayer(
                    settings = chatState.settings,
                    threadCustomWallpaperPath = activeWallpaperPath,
                )
            }

            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .then(if (!showInbox) Modifier.imePadding() else Modifier),
            ) {
                if (showInbox) {
                    TogetherChatInboxView(
                        chatState = chatState,
                        isHostingSession = isHostingSession,
                        onBack = onClose,
                        onRefresh = onRefreshInbox,
                        onOpenSettings = { showSettingsDialog = true },
                        onOpenThread = { threadId ->
                            onSelectThread(threadId)
                            showInbox = false
                        },
                        onInvitePeer = onSendInviteToPeer,
                        onLongPressPeer = { peer -> inboxActionPeer = peer },
                    )
                } else {
                    // Single crisp Conversation Header (redundant top avatar strip removed)
                    val headerSubtitle =
                        when {
                            activePeer == null && isLiveEncrypted -> stringResource(R.string.together_chat_live_room)
                            isLiveEncrypted || canSendOfflineDm -> stringResource(R.string.together_chat_encrypted)
                            chatState.active -> stringResource(R.string.together_chat_e2ee_securing)
                            else -> stringResource(R.string.together_chat_offline_badge)
                        }
                    TogetherChatTopBar(
                        title =
                            activePeer?.effectiveName
                                ?: stringResource(R.string.together_chat_room_name),
                        subtitle = headerSubtitle,
                        relationBadge = activePeer?.relationBadgeLabel,
                        isRoom = activePeer == null,
                        isEncryptedReady = isLiveEncrypted || canSendOfflineDm,
                        canInvitePeer = isHostingSession && activePeer != null,
                        onBack = { showInbox = true },
                        onInvitePeer = { activePeer?.let { onSendInviteToPeer(it.peerKey) } },
                        onSecurityClick = { showSecurityDialog = true },
                        onSettingsClick = { showSettingsDialog = true },
                    )

                    HorizontalDivider(
                        thickness = 0.75.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    )

                    // Sleek 44.dp pinned "Now Synced" mini-strip right below top bar when music is loaded
                    val currentMeta = liveMetadata
                    AnimatedVisibility(visible = currentMeta != null) {
                        if (currentMeta != null) {
                            NowSyncedMiniStrip(
                                metadata = currentMeta,
                                isPlaying = liveIsPlaying,
                                onTogglePlayPause = { playerConnection?.player?.togglePlayPause() },
                                onExpandPlayer = { TogetherChatChromeState.requestExpandPlayer() },
                            )
                        }
                    }

                    // Message List
                    Box(
                        modifier =
                            Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                    ) {
                        if (messages.isEmpty()) {
                            TogetherChatEmptyState(
                                peerName = activePeer?.effectiveName,
                                canQuickSend = canCompose,
                                canShareSong = chatState.active && isLiveEncrypted,
                                onQuickSend = { quickText ->
                                    onSendMessage(effectiveThreadId, quickText, null)
                                },
                                onShareSong = { onShareCurrentTrack(effectiveThreadId) },
                            )
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                itemsIndexed(
                                    items = messages,
                                    key = { _, item -> item.messageId },
                                ) { index, item ->
                                    val prev = messages.getOrNull(index - 1)
                                    val next = messages.getOrNull(index + 1)
                                    val sameAsPrev =
                                        prev != null &&
                                            prev.senderId == item.senderId &&
                                            (item.sentAtMs - prev.sentAtMs) < 180_000L
                                    val sameAsNext =
                                        next != null &&
                                            next.senderId == item.senderId &&
                                            (next.sentAtMs - item.sentAtMs) < 180_000L

                                    if (!sameAsPrev && index > 0) {
                                        Spacer(Modifier.height(8.dp))
                                    }

                                    TogetherChatBubbleRow(
                                        message = item,
                                        showSenderHeader = !item.isFromMe && !sameAsPrev && activePeer == null,
                                        showAvatar = !item.isFromMe && !sameAsNext,
                                        showTimestamp = !sameAsNext,
                                        isLastInGroup = !sameAsNext,
                                        onDoubleTap = {
                                            onToggleReaction(effectiveThreadId, item.messageId, "❤️")
                                        },
                                        onLongPress = {
                                            actionMenuMessage = item
                                        },
                                        onReactionClick = { emoji ->
                                            onToggleReaction(effectiveThreadId, item.messageId, emoji)
                                        },
                                        onPlaySharedTrack = onPlaySharedTrack,
                                        onJoinInvite = onJoinFromInvite,
                                    )
                                }
                            }
                        }
                    }

                    // Live Typing Indicator
                    val typingText =
                        remember(activePeer, chatState.roomTypingPeerNames, effectiveThreadId, chatState.settings.showTypingIndicators) {
                            if (!chatState.settings.showTypingIndicators) {
                                null
                            } else if (effectiveThreadId == TogetherChatState.RoomThreadId) {
                                when (chatState.roomTypingPeerNames.size) {
                                    0 -> null
                                    1 -> context.getString(R.string.together_chat_typing_one, chatState.roomTypingPeerNames.first())
                                    else -> context.getString(R.string.together_chat_typing_many, chatState.roomTypingPeerNames.size)
                                }
                            } else if (activePeer?.isTypingInDm == true) {
                                context.getString(R.string.together_chat_typing_one, activePeer.effectiveName)
                            } else {
                                null
                            }
                        }

                    AnimatedVisibility(
                        visible = typingText != null,
                        enter = fadeIn(),
                        exit = fadeOut(),
                    ) {
                        if (typingText != null) {
                            TogetherTypingIndicatorRow(text = typingText)
                        }
                    }

                    // Reply Quote Banner
                    AnimatedVisibility(visible = replyTarget != null) {
                        val target = replyTarget
                        if (target != null) {
                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier =
                                        Modifier
                                            .width(3.dp)
                                            .height(30.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(MaterialTheme.colorScheme.primary),
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.together_chat_replying_to, target.senderName),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text =
                                            target.text.ifBlank {
                                                target.sharedTrack?.title
                                                    ?: target.invitePayload?.hostName
                                                    ?: ""
                                            },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(onClick = { replyTarget = null }, modifier = Modifier.size(32.dp)) {
                                    Icon(
                                        painter = painterResource(R.drawable.close),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Clean bottom composer pinned above navigation bar / IME
                    TogetherChatComposer(
                        value = inputText,
                        onValueChange = { inputText = it },
                        enabled = canCompose,
                        canShareSong = chatState.active && isLiveEncrypted,
                        placeholderText =
                            if (!canCompose && effectiveThreadId == TogetherChatState.RoomThreadId) {
                                stringResource(R.string.together_chat_room_offline_placeholder)
                            } else {
                                stringResource(R.string.together_chat_offline_dm_placeholder)
                            },
                        onShareSong = { onShareCurrentTrack(effectiveThreadId) },
                        onSend = {
                            if (onSendMessage(effectiveThreadId, inputText, replyTarget)) {
                                inputText = ""
                                replyTarget = null
                                onTypingChanged(effectiveThreadId, false)
                            }
                        },
                    )
                }
            }
        }
    }

    // Long-press Inbox row action sheet (Pin / Priority / Invite / Clear Chat)
    val sheetPeer = inboxActionPeer
    if (sheetPeer != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { inboxActionPeer = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = sheetPeer.effectiveName,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                ListItem(
                    headlineContent = {
                        Text(if (sheetPeer.isPinned) "Unpin chat" else stringResource(R.string.together_chat_pin_top))
                    },
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onUpdatePeerPriority(
                                    sheetPeer.peerKey,
                                    sheetPeer.relation,
                                    sheetPeer.customRelationLabel,
                                    sheetPeer.customNickname,
                                    sheetPeer.priorityRank,
                                    !sheetPeer.isPinned,
                                )
                                inboxActionPeer = null
                            },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.together_chat_priority_relation)) },
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                inboxActionPeer = null
                                editingPeerPriority = sheetPeer
                            },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
                if (isHostingSession && sheetPeer.canSendOffline) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.together_chat_invite_to_together)) },
                        leadingContent = {
                            Icon(
                                painter = painterResource(R.drawable.multi_user),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                        },
                        modifier =
                            Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    onSendInviteToPeer(sheetPeer.peerKey)
                                    inboxActionPeer = null
                                },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                }
                ListItem(
                    headlineContent = {
                        Text(
                            text = stringResource(R.string.together_chat_clear_thread),
                            color = MaterialTheme.colorScheme.error,
                        )
                    },
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                        )
                    },
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onClearThreadHistory(TogetherChatState.dmThreadId(sheetPeer.peerKey))
                                inboxActionPeer = null
                            },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
            }
        }
    }

    // Long-press Reaction + Reply + Copy Dialog
    val menuMsg = actionMenuMessage
    if (menuMsg != null) {
        AlertDialog(
            onDismissRequest = { actionMenuMessage = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    QuickReactionEmojis.forEach { emoji ->
                        Text(
                            text = emoji,
                            fontSize = 24.sp,
                            modifier =
                                Modifier
                                    .clip(CircleShape)
                                    .clickable {
                                        onToggleReaction(effectiveThreadId, menuMsg.messageId, emoji)
                                        actionMenuMessage = null
                                    }.padding(6.dp),
                        )
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            replyTarget = menuMsg
                            actionMenuMessage = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.arrow_top_left),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.together_chat_reply))
                    }
                    if (menuMsg.text.isNotBlank()) {
                        TextButton(
                            onClick = {
                                onCopyText(R.string.together_chat_title, menuMsg.text)
                                Toast.makeText(context, R.string.together_chat_copied, Toast.LENGTH_SHORT).show()
                                actionMenuMessage = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.copy),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(android.R.string.copy))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { actionMenuMessage = null }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    // E2EE Safety Code Dialog
    if (showSecurityDialog) {
        AlertDialog(
            onDismissRequest = { showSecurityDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            icon = {
                Icon(
                    painter = painterResource(R.drawable.lock),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            },
            title = { Text(stringResource(R.string.together_chat_e2ee_info_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.together_chat_e2ee_info_body),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (safetyCode != null) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.together_chat_safety_code),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = safetyCode,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (activePeer != null && safetyCode?.startsWith(TOGETHER_KEY_CHANGED_PREFIX) == true) {
                    TextButton(
                        onClick = {
                            onResetContactKey(activePeer.peerKey)
                            showSecurityDialog = false
                        },
                    ) {
                        Text(stringResource(R.string.together_chat_reset_trusted_key))
                    }
                }
                if (safetyCode != null) {
                    TextButton(
                        onClick = {
                            onCopyText(R.string.together_chat_safety_code, safetyCode)
                            showSecurityDialog = false
                        },
                    ) {
                        Text(stringResource(android.R.string.copy))
                    }
                }
                TextButton(onClick = { showSecurityDialog = false }) {
                    Text(stringResource(R.string.got_it))
                }
            },
        )
    }

    // Chat Settings & Wallpaper Dialog
    if (showSettingsDialog) {
        TogetherChatSettingsDialog(
            chatState = chatState,
            activeThreadId = effectiveThreadId,
            onPickCustomWallpaper = onPickWallpaper,
            onSelectPresetWallpaper = onSelectPresetWallpaper,
            onResetThreadWallpaper = onResetThreadWallpaper,
            onUpdateSliders = onUpdateWallpaperSliders,
            onUpdatePreferences = onUpdateChatPreferences,
            onEditContactPriority = { peer ->
                showSettingsDialog = false
                editingPeerPriority = peer
            },
            onClearThread = { tid ->
                onClearThreadHistory(tid)
                showSettingsDialog = false
            },
            onClearAllHistory = {
                onClearAllHistory()
                showSettingsDialog = false
            },
            onShowSecurityInfo = {
                showSettingsDialog = false
                showSecurityDialog = true
            },
            onDismiss = { showSettingsDialog = false },
        )
    }

    // Priority & Relationship Dialog
    val peerToEdit = editingPeerPriority
    if (peerToEdit != null) {
        ContactPriorityRelationDialog(
            peer = peerToEdit,
            onSave = { rel, customLabel, nickname, rank, pinned ->
                onUpdatePeerPriority(peerToEdit.peerKey, rel, customLabel, nickname, rank, pinned)
            },
            onDismiss = { editingPeerPriority = null },
        )
    }
}

@Composable
private fun NowSyncedMiniStrip(
    metadata: MediaMetadata,
    isPlaying: Boolean,
    onTogglePlayPause: () -> Unit,
    onExpandPlayer: () -> Unit,
) {
    Surface(
        onClick = onExpandPlayer,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().height(44.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                if (!metadata.thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = metadata.thumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Box(
                modifier =
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(
                            if (isPlaying) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            },
                        ),
            )

            Text(
                text = stringResource(R.string.together_chat_now_synced),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
            )

            Text(
                text = metadata.title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )

            IconButton(
                onClick = onTogglePlayPause,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
    HorizontalDivider(
        thickness = 0.75.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
    )
}

@Composable
private fun TogetherChatInboxView(
    chatState: TogetherChatState,
    isHostingSession: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenThread: (String) -> Unit,
    onInvitePeer: (String) -> Unit,
    onLongPressPeer: (TogetherChatPeer) -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface),
    ) {
        // Clean flat Inbox TopBar
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    painter = painterResource(R.drawable.arrow_back),
                    contentDescription = null,
                )
            }
            Spacer(Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.together_chat_history_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.together_chat_offline_badge),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onRefresh) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                )
            }
            IconButton(onClick = onOpenSettings) {
                Icon(
                    painter = painterResource(R.drawable.settings),
                    contentDescription = stringResource(R.string.together_chat_settings),
                )
            }
        }

        HorizontalDivider(
            thickness = 0.75.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
        )

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            // Everyone Group Room Row (clean flat list row)
            item(key = TogetherChatState.RoomThreadId) {
                val roomTime =
                    remember(chatState.roomLastMessageAtMs) {
                        chatState.roomLastMessageAtMs?.let {
                            DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it))
                        }
                    }
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clickable { onOpenThread(TogetherChatState.RoomThreadId) }
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(contentAlignment = Alignment.BottomEnd) {
                        Box(
                            modifier =
                                Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.multi_user),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        if (chatState.active && chatState.roomEncryptedReady) {
                            Box(
                                modifier =
                                    Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                        .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(R.string.together_chat_room_name),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (roomTime != null) {
                                Text(
                                    text = roomTime,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text =
                                    chatState.roomLastMessagePreview
                                        ?: stringResource(R.string.together_chat_room_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (chatState.roomUnreadCount > 0) {
                                UnreadBadge(count = chatState.roomUnreadCount)
                            }
                        }
                    }
                }
                HorizontalDivider(
                    thickness = 0.75.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                    modifier = Modifier.padding(start = 78.dp),
                )
            }

            if (chatState.peers.isEmpty()) {
                item(key = "empty_history") {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 32.dp, vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Forum,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        Text(
                            text = stringResource(R.string.together_chat_no_history_yet),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                items(
                    items = chatState.peers,
                    key = { it.peerKey },
                ) { peer ->
                    val dmThreadId = TogetherChatState.dmThreadId(peer.peerKey)
                    val timeLabel =
                        remember(peer.lastMessageAtMs) {
                            peer.lastMessageAtMs?.let {
                                DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it))
                            }
                        }
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = { onOpenThread(dmThreadId) },
                                    onLongClick = { onLongPressPeer(peer) },
                                )
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(contentAlignment = Alignment.BottomEnd) {
                            Box(
                                modifier =
                                    Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (peer.isPinned) {
                                                MaterialTheme.colorScheme.secondaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerHigh
                                            },
                                        ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = peer.effectiveName.trim().firstOrNull()?.uppercase() ?: "L",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 18.sp,
                                    color =
                                        if (peer.isPinned) {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                )
                            }
                            if (peer.isOnlineInSession) {
                                Box(
                                    modifier =
                                        Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                            .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (peer.isPinned) {
                                    Icon(
                                        imageVector = Icons.Rounded.PushPin,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp),
                                    )
                                }
                                Text(
                                    text = peer.effectiveName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (timeLabel != null) {
                                    Text(
                                        text = timeLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }

                            Spacer(Modifier.height(2.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text =
                                        peer.lastMessagePreview
                                            ?: stringResource(R.string.together_chat_empty_dm, peer.effectiveName),
                                    style = MaterialTheme.typography.bodySmall,
                                    color =
                                        if (peer.unreadCount > 0) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    fontWeight = if (peer.unreadCount > 0) FontWeight.Medium else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (peer.unreadCount > 0) {
                                    UnreadBadge(count = peer.unreadCount)
                                } else if (isHostingSession && peer.canSendOffline) {
                                    FilledTonalButton(
                                        onClick = { onInvitePeer(peer.peerKey) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                        modifier = Modifier.height(28.dp),
                                        shape = CircleShape,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.together_chat_invite),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider(
                        thickness = 0.75.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                        modifier = Modifier.padding(start = 78.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun UnreadBadge(count: Int) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primary,
    ) {
        Text(
            text = if (count > 99) "99+" else count.toString(),
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun TogetherChatTopBar(
    title: String,
    subtitle: String,
    relationBadge: String?,
    isRoom: Boolean,
    isEncryptedReady: Boolean,
    canInvitePeer: Boolean,
    onBack: () -> Unit,
    onInvitePeer: () -> Unit,
    onSecurityClick: () -> Unit,
    onSettingsClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                painter = painterResource(R.drawable.arrow_back),
                contentDescription = null,
            )
        }
        Box(
            modifier =
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(
                        if (isRoom) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                    ),
            contentAlignment = Alignment.Center,
        ) {
            if (isRoom) {
                Icon(
                    painter = painterResource(R.drawable.multi_user),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            } else {
                Text(
                    text = title.trim().firstOrNull()?.uppercase() ?: "L",
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (!relationBadge.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Text(
                            text = relationBadge,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.clickable(onClick = onSecurityClick),
            ) {
                Icon(
                    painter = painterResource(if (isEncryptedReady) R.drawable.lock else R.drawable.lock_open),
                    contentDescription = null,
                    tint = if (isEncryptedReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(12.dp),
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (canInvitePeer) {
            FilledTonalButton(
                onClick = onInvitePeer,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                modifier = Modifier.height(32.dp),
                shape = CircleShape,
            ) {
                Text(
                    text = stringResource(R.string.together_chat_invite),
                    fontSize = 11.sp,
                )
            }
        }
        IconButton(onClick = onSettingsClick, modifier = Modifier.size(38.dp)) {
            Icon(
                painter = painterResource(R.drawable.settings),
                contentDescription = stringResource(R.string.together_chat_settings),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun TogetherChatBubbleRow(
    message: TogetherChatMessageItem,
    showSenderHeader: Boolean,
    showAvatar: Boolean,
    showTimestamp: Boolean,
    isLastInGroup: Boolean,
    onDoubleTap: () -> Unit,
    onLongPress: () -> Unit,
    onReactionClick: (String) -> Unit,
    onPlaySharedTrack: (TogetherTrack) -> Unit,
    onJoinInvite: (TogetherChatInvitePayload) -> Unit,
) {
    val isMe = message.isFromMe
    val bubbleShape =
        if (isMe) {
            RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = 18.dp,
                bottomEnd = if (isLastInGroup) 4.dp else 18.dp,
            )
        } else {
            RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomEnd = 18.dp,
                bottomStart = if (isLastInGroup) 4.dp else 18.dp,
            )
        }

    val timeLabel = remember(message.sentAtMs) { DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(message.sentAtMs)) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMe) Alignment.End else Alignment.Start,
    ) {
        if (showSenderHeader) {
            Text(
                text = message.senderName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 38.dp, bottom = 2.dp),
            )
        }

        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = if (isMe) Arrangement.End else Arrangement.Start,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (!isMe) {
                if (showAvatar) {
                    Box(
                        modifier =
                            Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = message.senderName.trim().firstOrNull()?.uppercase() ?: "L",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                } else {
                    Spacer(Modifier.width(28.dp))
                }
                Spacer(Modifier.width(8.dp))
            }

            Column(
                horizontalAlignment = if (isMe) Alignment.End else Alignment.Start,
                modifier = Modifier.widthIn(max = 290.dp),
            ) {
                val bubbleModifier =
                    if (isMe) {
                        Modifier.background(MaterialTheme.colorScheme.primaryContainer)
                    } else {
                        Modifier
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(
                                width = 0.75.dp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                                shape = bubbleShape,
                            )
                    }

                val contentColor =
                    if (isMe) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }

                Box(
                    modifier =
                        Modifier
                            .clip(bubbleShape)
                            .then(bubbleModifier)
                            .combinedClickable(
                                onClick = {},
                                onDoubleClick = onDoubleTap,
                                onLongClick = onLongPress,
                            ).padding(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (message.replyToPreview != null) {
                            Row(
                                modifier =
                                    Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(contentColor.copy(alpha = 0.1f))
                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier =
                                        Modifier
                                            .width(2.5.dp)
                                            .height(22.dp)
                                            .background(contentColor.copy(alpha = 0.65f)),
                                )
                                Spacer(Modifier.width(6.dp))
                                Column {
                                    if (!message.replyToSenderName.isNullOrBlank()) {
                                        Text(
                                            text = message.replyToSenderName,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = contentColor,
                                        )
                                    }
                                    Text(
                                        text = message.replyToPreview,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = contentColor.copy(alpha = 0.8f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        if (message.invitePayload != null) {
                            TogetherInviteCard(
                                invite = message.invitePayload,
                                isFromMe = isMe,
                                contentColor = contentColor,
                                onJoin = { onJoinInvite(message.invitePayload) },
                            )
                        }

                        if (message.sharedTrack != null) {
                            SharedTrackCard(
                                track = message.sharedTrack,
                                contentColor = contentColor,
                                onPlay = { onPlaySharedTrack(message.sharedTrack) },
                            )
                        }

                        if (message.text.isNotBlank()) {
                            Text(
                                text = message.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = contentColor,
                            )
                        }
                    }
                }

                // Reaction Pills
                if (message.reactions.isNotEmpty()) {
                    Row(
                        modifier = Modifier.padding(top = 2.dp, start = 4.dp, end = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        message.reactions.forEach { (emoji, users) ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                modifier =
                                    Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onReactionClick(emoji) },
                            ) {
                                Text(
                                    text = if (users.size > 1) "$emoji ${users.size}" else emoji,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }

                if (showTimestamp) {
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.padding(top = 2.dp, start = 4.dp, end = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TogetherInviteCard(
    invite: TogetherChatInvitePayload,
    isFromMe: Boolean,
    contentColor: Color,
    onJoin: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(contentColor.copy(alpha = 0.1f))
                .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.multi_user),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(R.string.together_chat_invite_card_title),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
            )
        }

        Text(
            text = stringResource(R.string.together_chat_invite_card_host, invite.hostName.ifBlank { "Friend" }),
            style = MaterialTheme.typography.bodySmall,
            color = contentColor.copy(alpha = 0.85f),
        )

        if (!invite.trackTitle.isNullOrBlank()) {
            Text(
                text = invite.trackTitle + (invite.trackArtists?.let { " · $it" }.orEmpty()),
                style = MaterialTheme.typography.labelSmall,
                color = contentColor.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (!isFromMe) {
            Button(
                onClick = onJoin,
                modifier = Modifier.fillMaxWidth().height(36.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                shape = CircleShape,
            ) {
                Icon(
                    painter = painterResource(R.drawable.play),
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.together_chat_invite_join_now),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        } else {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = contentColor.copy(alpha = 0.14f),
            ) {
                Text(
                    text = stringResource(R.string.together_chat_invite_sent_badge),
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun SharedTrackCard(
    track: TogetherTrack,
    contentColor: Color,
    onPlay: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(contentColor.copy(alpha = 0.1f))
                .clickable(onClick = onPlay)
                .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = track.thumbnailUrl,
            contentDescription = track.title,
            contentScale = ContentScale.Crop,
            modifier =
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(contentColor.copy(alpha = 0.12f)),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val artistLabel = track.artists.joinToString(", ")
            if (artistLabel.isNotBlank()) {
                Text(
                    text = artistLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Box(
            modifier =
                Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(contentColor.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.play),
                contentDescription = stringResource(R.string.together_chat_play_next),
                tint = contentColor,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun TogetherTypingIndicatorRow(text: String) {
    val transition = rememberInfiniteTransition(label = "typing")
    val pulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "typing_alpha",
    )
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .size(7.dp)
                    .alpha(pulse)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TogetherChatEmptyState(
    peerName: String?,
    canQuickSend: Boolean,
    canShareSong: Boolean,
    onQuickSend: (String) -> Unit,
    onShareSong: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.lock),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.together_chat_encrypted),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text =
                if (peerName == null) {
                    stringResource(R.string.together_chat_empty_room)
                } else {
                    stringResource(R.string.together_chat_empty_dm, peerName)
                },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (canQuickSend) {
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StarterMessages.forEach { starter ->
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier =
                            Modifier
                                .clip(CircleShape)
                                .clickable { onQuickSend(starter) },
                    ) {
                        Text(
                            text = starter,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
            }
            if (canShareSong) {
                Spacer(Modifier.height(10.dp))
                FilledTonalButton(
                    onClick = onShareSong,
                    shape = CircleShape,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.music_note),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.together_chat_share_song),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun TogetherChatComposer(
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    canShareSong: Boolean,
    placeholderText: String,
    onShareSong: () -> Unit,
    onSend: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val canSend = enabled && value.isNotBlank()
    val sendInteraction = remember { MutableInteractionSource() }
    val sendPressed by sendInteraction.collectIsPressedAsState()
    val sendScale by animateFloatAsState(
        targetValue = if (sendPressed) 0.88f else if (canSend) 1f else 0.94f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "chat_send_scale",
    )

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (canShareSong) {
                IconButton(
                    onClick = onShareSong,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.music_note),
                        contentDescription = stringResource(R.string.together_chat_share_song),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            } else {
                Spacer(Modifier.width(10.dp))
            }
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholderText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = enabled,
                    maxLines = 4,
                    textStyle =
                        MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // Clean circular send button with spring bounce & light haptic tick
        Box(
            modifier =
                Modifier
                    .size(44.dp)
                    .graphicsLayer {
                        scaleX = sendScale
                        scaleY = sendScale
                    }
                    .clip(CircleShape)
                    .background(
                        if (canSend) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                    )
                    .clickable(
                        enabled = canSend,
                        interactionSource = sendInteraction,
                        indication = null,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSend()
                        },
                    ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.arrow_upward),
                contentDescription = stringResource(R.string.together_chat_send),
                tint =
                    if (canSend) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                    },
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
