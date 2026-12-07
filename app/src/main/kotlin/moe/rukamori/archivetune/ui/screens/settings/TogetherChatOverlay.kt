/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.settings

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.R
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

    BackHandler {
        if (!showInbox) {
            showInbox = true
        } else {
            onClose()
        }
    }

    val context = LocalContext.current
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

    // Reserve bottom space for whichever is taller: the MiniPlayer song pill OR the soft keyboard (IME)
    val playerBottomInsets = LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom)
    val imeInsets = WindowInsets.ime
    val combinedBottomInsets =
        remember(playerBottomInsets, imeInsets) {
            playerBottomInsets.union(imeInsets)
        }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            TogetherChatWallpaperLayer(
                settings = chatState.settings,
                threadCustomWallpaperPath = activeWallpaperPath,
            )

            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .windowInsetsPadding(combinedBottomInsets),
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
                        onEditPeerPriority = { peer -> editingPeerPriority = peer },
                    )
                } else {
                    // Conversation Header
                    TogetherChatTopBar(
                        title =
                            activePeer?.effectiveName
                                ?: stringResource(R.string.together_chat_room_name),
                        subtitle =
                            when {
                                isLiveEncrypted -> stringResource(R.string.together_chat_e2ee_badge)
                                canSendOfflineDm -> stringResource(R.string.together_chat_offline_badge)
                                chatState.active -> stringResource(R.string.together_chat_e2ee_securing)
                                else -> stringResource(R.string.together_chat_offline_badge)
                            },
                        relationBadge = activePeer?.relationBadgeLabel,
                        isRoom = activePeer == null,
                        isEncryptedReady = isLiveEncrypted || canSendOfflineDm,
                        canInvitePeer = isHostingSession && activePeer != null,
                        onBack = { showInbox = true },
                        onInvitePeer = { activePeer?.let { onSendInviteToPeer(it.peerKey) } },
                        onEditRelation = { activePeer?.let { editingPeerPriority = it } },
                        onSecurityClick = { showSecurityDialog = true },
                        onSettingsClick = { showSettingsDialog = true },
                    )

                    // Horizontal Quick-Switcher Strip
                    TogetherChatThreadStrip(
                        chatState = chatState,
                        selectedThreadId = effectiveThreadId,
                        onOpenInbox = { showInbox = true },
                        onSelectThread = onSelectThread,
                    )

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                    )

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
                                        bubbleStyle = chatState.settings.bubbleStyle,
                                        showSenderHeader = !item.isFromMe && !sameAsPrev && activePeer == null,
                                        showAvatar = !item.isFromMe && !sameAsNext,
                                        showTimestamp = !sameAsNext,
                                        isFirstInGroup = !sameAsPrev,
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
                                        .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.92f))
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

                    // Bottom Composer (sits cleanly above MiniPlayer song pill & IME)
                    TogetherChatComposer(
                        value = inputText,
                        onValueChange = { inputText = it },
                        enabled = canCompose,
                        canShareSong = chatState.active && isLiveEncrypted,
                        placeholderText =
                            when {
                                !canCompose && effectiveThreadId == TogetherChatState.RoomThreadId ->
                                    stringResource(R.string.together_chat_room_offline_placeholder)
                                canSendOfflineDm && !isLiveEncrypted ->
                                    stringResource(R.string.together_chat_offline_dm_placeholder)
                                else ->
                                    stringResource(R.string.together_chat_message_placeholder)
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

    // Long-press Reaction + Reply + Copy Dialog
    val menuMsg = actionMenuMessage
    if (menuMsg != null) {
        AlertDialog(
            onDismissRequest = { actionMenuMessage = null },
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
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TogetherChatInboxView(
    chatState: TogetherChatState,
    isHostingSession: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenThread: (String) -> Unit,
    onInvitePeer: (String) -> Unit,
    onEditPeerPriority: (TogetherChatPeer) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // Inbox TopBar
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
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.together_chat_history_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text =
                        if (isHostingSession) {
                            "Together Play ON • Tap Invite to pull friends in"
                        } else if (chatState.active) {
                            stringResource(R.string.together_chat_e2ee_badge)
                        } else {
                            stringResource(R.string.together_chat_offline_badge)
                        },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isHostingSession) Color(0xFF4ADE80) else MaterialTheme.colorScheme.onSurfaceVariant,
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

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Everyone Group Room Row
            item(key = TogetherChatState.RoomThreadId) {
                val roomTime =
                    remember(chatState.roomLastMessageAtMs) {
                        chatState.roomLastMessageAtMs?.let {
                            DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it))
                        }
                    }
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.9f),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onOpenThread(TogetherChatState.RoomThreadId) },
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(contentAlignment = Alignment.BottomEnd) {
                            Box(
                                modifier =
                                    Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(
                                                listOf(
                                                    MaterialTheme.colorScheme.primary,
                                                    MaterialTheme.colorScheme.secondary,
                                                ),
                                            ),
                                        ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.multi_user),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            if (chatState.active && chatState.roomEncryptedReady) {
                                Box(
                                    modifier =
                                        Modifier
                                            .size(13.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF4ADE80))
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
                                    fontWeight = FontWeight.Bold,
                                )
                                if (roomTime != null) {
                                    Text(
                                        text = roomTime,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Text(
                                text =
                                    chatState.roomLastMessagePreview
                                        ?: stringResource(R.string.together_chat_room_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (chatState.roomUnreadCount > 0) {
                            UnreadBadge(count = chatState.roomUnreadCount)
                        }
                    }
                }
            }

            if (chatState.peers.isEmpty()) {
                item(key = "empty_history") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.85f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Forum,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(34.dp),
                            )
                            Text(
                                text = stringResource(R.string.together_chat_no_history_yet),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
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
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.9f),
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .combinedClickable(
                                    onClick = { onOpenThread(dmThreadId) },
                                    onLongClick = { onEditPeerPriority(peer) },
                                ),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(contentAlignment = Alignment.BottomEnd) {
                                val accentColor = Color(peer.relation.accentHex)
                                Box(
                                    modifier =
                                        Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (peer.relation != TogetherChatRelation.NONE) {
                                                    accentColor.copy(alpha = 0.22f)
                                                } else {
                                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                                },
                                            ).border(
                                                width = if (peer.isPinned) 2.dp else 1.dp,
                                                color = if (peer.isPinned) accentColor else MaterialTheme.colorScheme.outlineVariant,
                                                shape = CircleShape,
                                            ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = peer.effectiveName.take(1).uppercase(),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp,
                                        color =
                                            if (peer.relation != TogetherChatRelation.NONE) {
                                                accentColor
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                    )
                                }
                                if (peer.isOnlineInSession) {
                                    Box(
                                        modifier =
                                            Modifier
                                                .size(13.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFF4ADE80))
                                                .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                                    )
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Row(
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
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    val badge = peer.relationBadgeLabel
                                    if (badge != null) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = Color(peer.relation.accentHex).copy(alpha = 0.18f),
                                        ) {
                                            Text(
                                                text = badge,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color(peer.relation.accentHex),
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.weight(1f))
                                    if (timeLabel != null) {
                                        Text(
                                            text = timeLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }

                                Spacer(Modifier.height(2.dp))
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
                                    fontWeight = if (peer.unreadCount > 0) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            if (peer.unreadCount > 0) {
                                UnreadBadge(count = peer.unreadCount)
                            }

                            if (isHostingSession && peer.canSendOffline) {
                                FilledTonalButton(
                                    onClick = { onInvitePeer(peer.peerKey) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.height(32.dp),
                                    shapes = ButtonDefaults.shapes(),
                                ) {
                                    Text(
                                        text = stringResource(R.string.together_chat_invite),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            } else {
                                IconButton(
                                    onClick = { onEditPeerPriority(peer) },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.star),
                                        contentDescription = stringResource(R.string.together_chat_priority_relation),
                                        tint =
                                            if (peer.relation != TogetherChatRelation.NONE || peer.isPinned) {
                                                Color(peer.relation.accentHex)
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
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
    onEditRelation: () -> Unit,
    onSecurityClick: () -> Unit,
    onSettingsClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.72f))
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
                        Brush.linearGradient(
                            colors =
                                if (isRoom) {
                                    listOf(
                                        MaterialTheme.colorScheme.primary,
                                        MaterialTheme.colorScheme.secondary,
                                    )
                                } else {
                                    listOf(
                                        MaterialTheme.colorScheme.primary,
                                        MaterialTheme.colorScheme.tertiary,
                                    )
                                },
                        ),
                    ),
            contentAlignment = Alignment.Center,
        ) {
            if (isRoom) {
                Icon(
                    painter = painterResource(R.drawable.multi_user),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(20.dp),
                )
            } else {
                Text(
                    text = title.take(1).uppercase(),
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Bold,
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
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (!relationBadge.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = relationBadge,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    painter = painterResource(if (isEncryptedReady) R.drawable.lock else R.drawable.lock_open),
                    contentDescription = null,
                    tint = if (isEncryptedReady) Color(0xFF4ADE80) else MaterialTheme.colorScheme.onSurfaceVariant,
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
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(
                    text = stringResource(R.string.together_chat_invite),
                    fontSize = 11.sp,
                )
            }
        }
        if (!isRoom) {
            IconButton(onClick = onEditRelation, modifier = Modifier.size(36.dp)) {
                Icon(
                    painter = painterResource(R.drawable.star),
                    contentDescription = stringResource(R.string.together_chat_priority_relation),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(19.dp),
                )
            }
        } else {
            IconButton(onClick = onSecurityClick, modifier = Modifier.size(36.dp)) {
                Icon(
                    painter = painterResource(R.drawable.lock),
                    contentDescription = stringResource(R.string.together_chat_e2ee_info_title),
                    tint = if (isEncryptedReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
        IconButton(onClick = onSettingsClick, modifier = Modifier.size(36.dp)) {
            Icon(
                painter = painterResource(R.drawable.settings),
                contentDescription = stringResource(R.string.together_chat_settings),
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

@Composable
private fun TogetherChatThreadStrip(
    chatState: TogetherChatState,
    selectedThreadId: String,
    onOpenInbox: () -> Unit,
    onSelectThread: (String) -> Unit,
) {
    LazyRow(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "inbox_btn") {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier =
                    Modifier
                        .width(54.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onOpenInbox)
                        .padding(vertical = 2.dp),
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChatBubbleOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Inbox",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        item(key = TogetherChatState.RoomThreadId) {
            ThreadAvatarItem(
                label = stringResource(R.string.together_chat_room_name),
                initial = null,
                relationEmoji = null,
                isRoom = true,
                selected = selectedThreadId == TogetherChatState.RoomThreadId,
                unreadCount = chatState.roomUnreadCount,
                online = chatState.active && chatState.roomEncryptedReady,
                onClick = { onSelectThread(TogetherChatState.RoomThreadId) },
            )
        }
        items(
            items = chatState.peers,
            key = { it.peerKey },
        ) { peer ->
            val dmId = TogetherChatState.dmThreadId(peer.peerKey)
            ThreadAvatarItem(
                label = peer.effectiveName,
                initial = peer.effectiveName.take(1).uppercase(),
                relationEmoji = peer.relation.emoji.takeIf { it.isNotBlank() },
                isRoom = false,
                selected = selectedThreadId == dmId,
                unreadCount = peer.unreadCount,
                online = peer.isOnlineInSession,
                onClick = { onSelectThread(dmId) },
            )
        }
    }
}

@Composable
private fun ThreadAvatarItem(
    label: String,
    initial: String?,
    relationEmoji: String?,
    isRoom: Boolean,
    selected: Boolean,
    unreadCount: Int,
    online: Boolean,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            Modifier
                .width(56.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onClick)
                .padding(vertical = 2.dp),
    ) {
        Box(contentAlignment = Alignment.BottomEnd) {
            Box(
                modifier =
                    Modifier
                        .size(46.dp)
                        .then(
                            if (selected) {
                                Modifier.border(2.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
                            } else {
                                Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                            },
                        ).padding(3.dp)
                        .clip(CircleShape)
                        .background(
                            if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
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
                        text = initial.orEmpty(),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            if (unreadCount > 0) {
                Box(
                    modifier =
                        Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .border(1.5.dp, MaterialTheme.colorScheme.background, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (unreadCount > 9) "9+" else unreadCount.toString(),
                        color = MaterialTheme.colorScheme.onPrimary,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            } else if (online) {
                Box(
                    modifier =
                        Modifier
                            .size(13.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF4ADE80))
                            .border(2.dp, MaterialTheme.colorScheme.background, CircleShape),
                )
            } else if (!relationEmoji.isNullOrBlank()) {
                Text(
                    text = relationEmoji,
                    fontSize = 11.sp,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TogetherChatBubbleRow(
    message: TogetherChatMessageItem,
    bubbleStyle: TogetherChatBubbleStyle,
    showSenderHeader: Boolean,
    showAvatar: Boolean,
    showTimestamp: Boolean,
    isFirstInGroup: Boolean,
    isLastInGroup: Boolean,
    onDoubleTap: () -> Unit,
    onLongPress: () -> Unit,
    onReactionClick: (String) -> Unit,
    onPlaySharedTrack: (TogetherTrack) -> Unit,
    onJoinInvite: (TogetherChatInvitePayload) -> Unit,
) {
    val isMe = message.isFromMe
    val radius = if (bubbleStyle == TogetherChatBubbleStyle.MINIMAL) 14.dp else 20.dp
    val tailRadius = if (bubbleStyle == TogetherChatBubbleStyle.TELEGRAM) 4.dp else 6.dp

    val bubbleShape =
        if (isMe) {
            RoundedCornerShape(
                topStart = radius,
                bottomStart = radius,
                topEnd = if (isFirstInGroup) radius else tailRadius,
                bottomEnd = if (isLastInGroup) radius else tailRadius,
            )
        } else {
            RoundedCornerShape(
                topEnd = radius,
                bottomEnd = radius,
                topStart = if (isFirstInGroup) radius else tailRadius,
                bottomStart = if (isLastInGroup) radius else tailRadius,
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
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = message.senderName.take(1).uppercase(),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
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
                    when {
                        isMe && bubbleStyle == TogetherChatBubbleStyle.TELEGRAM ->
                            Modifier.background(Color(0xFF2AABEE))
                        isMe && bubbleStyle == TogetherChatBubbleStyle.MINIMAL ->
                            Modifier.background(MaterialTheme.colorScheme.primaryContainer)
                        isMe ->
                            Modifier.background(
                                Brush.linearGradient(
                                    colors =
                                        listOf(
                                            MaterialTheme.colorScheme.primary,
                                            MaterialTheme.colorScheme.tertiary,
                                        ),
                                ),
                            )
                        bubbleStyle == TogetherChatBubbleStyle.MINIMAL ->
                            Modifier
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f))
                                .border(1.dp, Color.White.copy(alpha = 0.14f), bubbleShape)
                        else ->
                            Modifier
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f))
                                .border(1.dp, Color.White.copy(alpha = 0.08f), bubbleShape)
                    }

                val contentColor =
                    when {
                        isMe && bubbleStyle == TogetherChatBubbleStyle.TELEGRAM -> Color.White
                        isMe && bubbleStyle == TogetherChatBubbleStyle.MINIMAL -> MaterialTheme.colorScheme.onPrimaryContainer
                        isMe -> MaterialTheme.colorScheme.onPrimary
                        else -> MaterialTheme.colorScheme.onSurface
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
                                        .background(contentColor.copy(alpha = 0.12f))
                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier =
                                        Modifier
                                            .width(2.5.dp)
                                            .height(22.dp)
                                            .background(contentColor.copy(alpha = 0.7f)),
                                )
                                Spacer(Modifier.width(6.dp))
                                Column {
                                    if (!message.replyToSenderName.isNullOrBlank()) {
                                        Text(
                                            text = message.replyToSenderName,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = contentColor,
                                        )
                                    }
                                    Text(
                                        text = message.replyToPreview,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = contentColor.copy(alpha = 0.85f),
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
                                tonalElevation = 2.dp,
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
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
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
                .background(contentColor.copy(alpha = 0.14f))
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
                fontWeight = FontWeight.Bold,
                color = contentColor,
            )
        }

        Text(
            text = stringResource(R.string.together_chat_invite_card_host, invite.hostName.ifBlank { "Friend" }),
            style = MaterialTheme.typography.bodySmall,
            color = contentColor.copy(alpha = 0.9f),
        )

        if (!invite.trackTitle.isNullOrBlank()) {
            Text(
                text = "🎵 ${invite.trackTitle}" + (invite.trackArtists?.let { " • $it" }.orEmpty()),
                style = MaterialTheme.typography.labelSmall,
                color = contentColor.copy(alpha = 0.85f),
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
                        containerColor = Color(0xFF4ADE80),
                        contentColor = Color(0xFF052E16),
                    ),
                shapes = ButtonDefaults.shapes(),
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
                    fontWeight = FontWeight.Bold,
                )
            }
        } else {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = contentColor.copy(alpha = 0.16f),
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
                .background(contentColor.copy(alpha = 0.14f))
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
                    .background(contentColor.copy(alpha = 0.15f)),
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
                    color = contentColor.copy(alpha = 0.8f),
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
                    .background(contentColor.copy(alpha = 0.22f)),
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
                    .size(8.dp)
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
                    .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.lock),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(26.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.together_chat_e2ee_badge),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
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
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier =
                            Modifier
                                .clip(RoundedCornerShape(20.dp))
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
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .clickable(onClick = onShareSong),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.music_note),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.together_chat_share_song),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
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
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(26.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f))
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(26.dp),
                    ).padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onShareSong,
                enabled = canShareSong,
                modifier = Modifier.size(38.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.music_note),
                    contentDescription = stringResource(R.string.together_chat_share_song),
                    tint =
                        if (canShareSong) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                        },
                    modifier = Modifier.size(20.dp),
                )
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
            val canSend = enabled && value.isNotBlank()
            Box(
                modifier =
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(
                            if (canSend) {
                                Brush.linearGradient(
                                    colors =
                                        listOf(
                                            MaterialTheme.colorScheme.primary,
                                            MaterialTheme.colorScheme.tertiary,
                                        ),
                                )
                            } else {
                                Brush.linearGradient(
                                    colors =
                                        listOf(
                                            MaterialTheme.colorScheme.surfaceContainerHighest,
                                            MaterialTheme.colorScheme.surfaceContainerHighest,
                                        ),
                                )
                            },
                        ).clickable(enabled = canSend, onClick = onSend),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.arrow_upward),
                    contentDescription = stringResource(R.string.together_chat_send),
                    tint = if (canSend) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
