/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.settings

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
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
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.together.TogetherChatMessageItem
import moe.rukamori.archivetune.together.TogetherChatPeer
import moe.rukamori.archivetune.together.TogetherChatState
import moe.rukamori.archivetune.together.TogetherTrack
import java.text.DateFormat
import java.util.Date

private val QuickReactionEmojis = listOf("❤️", "😂", "🔥", "😍", "👍", "🎧")
private val StarterMessages = listOf("👋 Hey!", "🔥 Fire track!", "🔊 Turn it up!")

@Composable
fun TogetherChatOverlay(
    chatState: TogetherChatState,
    selectedThreadId: String,
    onSelectThread: (String) -> Unit,
    onClose: () -> Unit,
    onSendMessage: (threadId: String, text: String, replyTo: TogetherChatMessageItem?) -> Boolean,
    onShareCurrentTrack: (threadId: String) -> Unit,
    onToggleReaction: (threadId: String, messageId: String, emoji: String) -> Unit,
    onTypingChanged: (threadId: String, isTyping: Boolean) -> Unit,
    onPlaySharedTrack: (TogetherTrack) -> Unit,
    onCopyText: (Int, String) -> Unit,
) {
    BackHandler(onBack = onClose)

    val context = LocalContext.current
    val activePeer: TogetherChatPeer? =
        remember(selectedThreadId, chatState.peers) {
            if (selectedThreadId.startsWith("dm:")) {
                val peerId = selectedThreadId.removePrefix("dm:")
                chatState.peers.firstOrNull { it.participantId == peerId }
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
    val isEncryptedReady =
        if (effectiveThreadId == TogetherChatState.RoomThreadId) {
            chatState.roomEncryptedReady
        } else {
            activePeer?.e2eeReady == true
        }
    val safetyCode =
        if (effectiveThreadId == TogetherChatState.RoomThreadId) {
            chatState.roomSafetyCode
        } else {
            activePeer?.safetyCode
        }

    var inputText by remember { mutableStateOf("") }
    var replyTarget by remember(effectiveThreadId) { mutableStateOf<TogetherChatMessageItem?>(null) }
    var actionMenuMessage by remember { mutableStateOf<TogetherChatMessageItem?>(null) }
    var showSecurityDialog by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    LaunchedEffect(messages.size, effectiveThreadId) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    LaunchedEffect(inputText, effectiveThreadId) {
        if (inputText.isNotBlank()) {
            onTypingChanged(effectiveThreadId, true)
            delay(2500)
            onTypingChanged(effectiveThreadId, false)
        } else {
            onTypingChanged(effectiveThreadId, false)
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding(),
        ) {
            // IG DM Header
            TogetherChatTopBar(
                title =
                    activePeer?.displayName
                        ?: stringResource(R.string.together_chat_room_name),
                subtitle =
                    if (isEncryptedReady) {
                        stringResource(R.string.together_chat_e2ee_badge)
                    } else {
                        stringResource(R.string.together_chat_e2ee_securing)
                    },
                isRoom = activePeer == null,
                isEncryptedReady = isEncryptedReady,
                onBack = onClose,
                onSecurityClick = { showSecurityDialog = true },
            )

            // Horizontal IG Active Friends / Threads Strip
            TogetherChatThreadStrip(
                chatState = chatState,
                selectedThreadId = effectiveThreadId,
                onSelectThread = onSelectThread,
            )

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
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
                        peerName = activePeer?.displayName,
                        isEncryptedReady = isEncryptedReady,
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
                            )
                        }
                    }
                }
            }

            // Live Typing Indicator
            val typingText =
                remember(activePeer, chatState.roomTypingPeerNames, effectiveThreadId) {
                    if (effectiveThreadId == TogetherChatState.RoomThreadId) {
                        when (chatState.roomTypingPeerNames.size) {
                            0 -> null
                            1 -> context.getString(R.string.together_chat_typing_one, chatState.roomTypingPeerNames.first())
                            else -> context.getString(R.string.together_chat_typing_many, chatState.roomTypingPeerNames.size)
                        }
                    } else if (activePeer?.isTypingInDm == true) {
                        context.getString(R.string.together_chat_typing_one, activePeer.displayName)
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
                                        target.sharedTrack?.title ?: ""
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

            // Bottom IG DM Composer
            TogetherChatComposer(
                value = inputText,
                onValueChange = { inputText = it },
                enabled = isEncryptedReady,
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

    // Long-press IG Reaction + Reply + Copy Dialog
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

    // E2EE Safety Code Info Dialog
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
}

@Composable
private fun TogetherChatTopBar(
    title: String,
    subtitle: String,
    isRoom: Boolean,
    isEncryptedReady: Boolean,
    onBack: () -> Unit,
    onSecurityClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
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
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
        IconButton(onClick = onSecurityClick) {
            Icon(
                painter = painterResource(R.drawable.lock),
                contentDescription = stringResource(R.string.together_chat_e2ee_info_title),
                tint = if (isEncryptedReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TogetherChatThreadStrip(
    chatState: TogetherChatState,
    selectedThreadId: String,
    onSelectThread: (String) -> Unit,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = TogetherChatState.RoomThreadId) {
            ThreadAvatarItem(
                label = stringResource(R.string.together_chat_room_name),
                initial = null,
                isRoom = true,
                selected = selectedThreadId == TogetherChatState.RoomThreadId,
                unreadCount = chatState.roomUnreadCount,
                online = chatState.roomEncryptedReady,
                onClick = { onSelectThread(TogetherChatState.RoomThreadId) },
            )
        }
        items(
            items = chatState.peers,
            key = { it.participantId },
        ) { peer ->
            val dmId = TogetherChatState.dmThreadId(peer.participantId)
            ThreadAvatarItem(
                label = peer.displayName,
                initial = peer.displayName.take(1).uppercase(),
                isRoom = false,
                selected = selectedThreadId == dmId,
                unreadCount = peer.unreadCount,
                online = peer.e2eeReady,
                onClick = { onSelectThread(dmId) },
            )
        }
    }
}

@Composable
private fun ThreadAvatarItem(
    label: String,
    initial: String?,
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
                .width(58.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onClick)
                .padding(vertical = 2.dp),
    ) {
        Box(contentAlignment = Alignment.BottomEnd) {
            Box(
                modifier =
                    Modifier
                        .size(48.dp)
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
    showSenderHeader: Boolean,
    showAvatar: Boolean,
    showTimestamp: Boolean,
    isFirstInGroup: Boolean,
    isLastInGroup: Boolean,
    onDoubleTap: () -> Unit,
    onLongPress: () -> Unit,
    onReactionClick: (String) -> Unit,
    onPlaySharedTrack: (TogetherTrack) -> Unit,
) {
    val isMe = message.isFromMe
    val bubbleShape =
        if (isMe) {
            RoundedCornerShape(
                topStart = 20.dp,
                bottomStart = 20.dp,
                topEnd = if (isFirstInGroup) 20.dp else 6.dp,
                bottomEnd = if (isLastInGroup) 20.dp else 6.dp,
            )
        } else {
            RoundedCornerShape(
                topEnd = 20.dp,
                bottomEnd = 20.dp,
                topStart = if (isFirstInGroup) 20.dp else 6.dp,
                bottomStart = if (isLastInGroup) 20.dp else 6.dp,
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
                modifier = Modifier.widthIn(max = 285.dp),
            ) {
                Box(
                    modifier =
                        Modifier
                            .clip(bubbleShape)
                            .then(
                                if (isMe) {
                                    Modifier.background(
                                        Brush.linearGradient(
                                            colors =
                                                listOf(
                                                    MaterialTheme.colorScheme.primary,
                                                    MaterialTheme.colorScheme.tertiary,
                                                ),
                                        ),
                                    )
                                } else {
                                    Modifier
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .border(
                                            width = 1.dp,
                                            color = Color.White.copy(alpha = 0.08f),
                                            shape = bubbleShape,
                                        )
                                },
                            ).combinedClickable(
                                onClick = {},
                                onDoubleClick = onDoubleTap,
                                onLongClick = onLongPress,
                            ).padding(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    val contentColor =
                        if (isMe) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface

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
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.padding(top = 2.dp, start = 4.dp, end = 4.dp),
                    )
                }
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
    isEncryptedReady: Boolean,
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
        if (isEncryptedReady) {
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

@Composable
private fun TogetherChatComposer(
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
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
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(26.dp),
                    ).padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onShareSong,
                enabled = enabled,
                modifier = Modifier.size(38.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.music_note),
                    contentDescription = stringResource(R.string.together_chat_share_song),
                    tint = MaterialTheme.colorScheme.primary,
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
                        text = stringResource(R.string.together_chat_message_placeholder),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
