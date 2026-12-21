/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.social

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SentimentSatisfied
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.BuildConfig
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.playback.joinTogetherOnline
import moe.rukamori.archivetune.playback.startTogetherOnlineHost
import moe.rukamori.archivetune.together.TogetherRoomSettings
import moe.rukamori.archivetune.together.TogetherSessionState
import java.util.UUID

@Composable
fun ChatRoomScreen(
    navController: NavHostController,
    threadId: String,
    repository: ChatRepository = CloudflareSocialChatRepository,
    onJumpToLyric: (trackId: String, timestampMs: Long) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    LaunchedEffect(repository, threadId) {
        if (repository === CloudflareSocialChatRepository) {
            CloudflareSocialChatRepository.ensureInitialized(context)
            while (true) {
                CloudflareSocialChatRepository.refreshMessages(threadId)
                delay(4_000L)
            }
        }
    }
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val playerConnection = LocalPlayerConnection.current
    val mediaMetadata by remember(playerConnection) {
        playerConnection?.mediaMetadata ?: kotlinx.coroutines.flow.flowOf(null)
    }.collectAsStateWithLifecycle(initialValue = null)
    val playerIsPlaying by remember(playerConnection) {
        playerConnection?.isPlaying ?: kotlinx.coroutines.flow.flowOf(false)
    }.collectAsStateWithLifecycle(initialValue = false)

    val liveTrackId = mediaMetadata?.id ?: "current_track"
    val liveTrackTitle = mediaMetadata?.title
    val liveTrackArtist = mediaMetadata?.artists?.joinToString(", ") { it.name }.orEmpty()
    val liveTrackArtUrl = mediaMetadata?.thumbnailUrl

    val profile by repository.observeProfile().collectAsStateWithLifecycle(
        initialValue = OzoneProfile(uid = "", username = "", displayName = "You"),
    )
    val thread by repository.observeThread(threadId).collectAsStateWithLifecycle(initialValue = null)
    val messages by repository.observeMessages(threadId).collectAsStateWithLifecycle(initialValue = emptyList())
    val directory by repository.observeDirectory().collectAsStateWithLifecycle(initialValue = emptyMap())
    val joinedSessionId by repository.joinedSessionId.collectAsStateWithLifecycle()

    val togetherState by remember(playerConnection) {
        playerConnection?.service?.togetherSessionState ?: kotlinx.coroutines.flow.flowOf(TogetherSessionState.Idle)
    }.collectAsStateWithLifecycle(initialValue = TogetherSessionState.Idle)

    var pendingHostInvite by remember { mutableStateOf(false) }
    var joiningSessionId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(togetherState, threadId) {
        val repo = repository as? CloudflareSocialChatRepository
        when (val state = togetherState) {
            is TogetherSessionState.HostingOnline -> {
                repo?.setLocalJoinedSessionId(state.sessionId)
                if (pendingHostInvite) {
                    pendingHostInvite = false
                    repository.sendSessionInvite(
                        threadId = threadId,
                        sessionId = state.sessionId,
                        trackId = liveTrackId,
                        title = liveTrackTitle ?: "Live Session",
                        artist = liveTrackArtist.ifBlank { "OzonePlayer" },
                        artUrl = liveTrackArtUrl,
                        status = SessionInviteStatus.LIVE,
                        hostUid = profile.uid,
                        joinCode = state.code,
                    )
                }
            }
            is TogetherSessionState.Joined -> {
                repo?.setLocalJoinedSessionId(state.sessionId)
                if (joiningSessionId != null) {
                    val sid = state.sessionId
                    joiningSessionId = null
                    repository.joinSession(threadId, sid, thread?.activeSessionJoinCode)
                }
            }
            is TogetherSessionState.Idle,
            is TogetherSessionState.Error, -> {
                if (joiningSessionId != null) joiningSessionId = null
                if (pendingHostInvite && state is TogetherSessionState.Error) pendingHostInvite = false
                repo?.setLocalJoinedSessionId(null)
            }
            else -> Unit
        }
    }

    val qaInviteOverride = if (BuildConfig.QA_PANEL_ENABLED) {
        moe.rukamori.archivetune.qa.QaOverrides.choiceOverrides.collectAsStateWithLifecycle()
            .value["qa.social.invite_state"]
    } else {
        null
    }

    var composerText by remember { mutableStateOf("") }
    var showRoomControls by remember { mutableStateOf(false) }
    var showUpgradePicker by remember { mutableStateOf(false) }

    val otherProfiles = remember(thread?.memberIds, directory, profile.uid) {
        thread?.memberIds.orEmpty()
            .filterNot { it == profile.uid }
            .mapNotNull { directory[it] }
    }
    val participantProfiles = remember(thread?.memberIds, directory) {
        thread?.memberIds.orEmpty().mapNotNull { directory[it] }
    }
    val activeSessionId = thread?.activeSessionId
    val hasActiveThreadSession = activeSessionId != null
    val isJoinedThisSession = hasActiveThreadSession && joinedSessionId == activeSessionId
    val isHost = isJoinedThisSession && thread?.activeSessionHostUid == profile.uid
    val joinedRoomState = (togetherState as? TogetherSessionState.Joined)
        ?.takeIf { it.sessionId == activeSessionId }
        ?.roomState
    val canControlPlayback = isHost || (joinedRoomState?.settings?.allowGuestsToControlPlayback == true)
    val syncedTrack = joinedRoomState?.queue?.getOrNull(joinedRoomState.currentIndex)
    val peerHandle = otherProfiles.firstOrNull()?.username?.takeIf { it.isNotBlank() }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SocialDesignTokens.BackgroundOled)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        ChatRoomHeader(
            title = thread?.title ?: "Chat",
            subtitle = when {
                isJoinedThisSession -> {
                    val count = joinedRoomState?.participants?.count { it.isConnected }
                        ?: participantProfiles.size.coerceAtLeast(1)
                    "$count listening in sync"
                }
                hasActiveThreadSession -> "Live session · Tap Join"
                thread?.type == ThreadType.GROUP -> "${participantProfiles.size.coerceAtLeast(2)} members"
                peerHandle != null -> "@$peerHandle · Online"
                else -> "Online"
            },
            isGroup = thread?.type == ThreadType.GROUP,
            otherProfiles = otherProfiles,
            isLive = hasActiveThreadSession,
            showSettingsGear = isJoinedThisSession,
            onBackClick = { navController.popBackStack() },
            onAddPersonClick = { showUpgradePicker = true },
            onRightActionClick = {
                if (isJoinedThisSession) {
                    showRoomControls = true
                } else {
                    val service = playerConnection?.service
                    if (service != null) {
                        pendingHostInvite = true
                        service.startTogetherOnlineHost(
                            displayName = profile.displayName.ifBlank { profile.username.ifBlank { "Host" } },
                            settings = TogetherRoomSettings(
                                allowGuestsToAddTracks = true,
                                allowGuestsToControlPlayback = false,
                                requireHostApprovalToJoin = false,
                            ),
                        )
                    } else {
                        coroutineScope.launch {
                            repository.sendSessionInvite(
                                threadId = threadId,
                                sessionId = "sess_${UUID.randomUUID().toString().take(8)}",
                                trackId = liveTrackId,
                                title = liveTrackTitle ?: "Live Session",
                                artist = liveTrackArtist.ifBlank { "OzonePlayer" },
                                artUrl = liveTrackArtUrl,
                                status = SessionInviteStatus.LIVE,
                                hostUid = profile.uid,
                            )
                        }
                    }
                }
            },
        )

        if (isJoinedThisSession) {
            PinnedLiveSyncBar(
                trackTitle = if (isHost) {
                    liveTrackTitle ?: thread?.activeTrackTitle ?: "Live Session"
                } else {
                    syncedTrack?.title ?: thread?.activeTrackTitle ?: "Live Session"
                },
                artist = if (isHost) {
                    liveTrackArtist.ifBlank { "Hosting together" }
                } else {
                    syncedTrack?.artists?.joinToString(", ")?.ifBlank { "Synced with host" } ?: "Synced with host"
                },
                artworkUri = if (isHost) liveTrackArtUrl else (syncedTrack?.thumbnailUrl ?: liveTrackArtUrl),
                isPlaying = if (isHost) playerIsPlaying else (joinedRoomState?.isPlaying ?: playerIsPlaying),
                controlsEnabled = canControlPlayback,
                onTogglePlay = {
                    if (!canControlPlayback) return@PinnedLiveSyncBar
                    val p = playerConnection?.player ?: return@PinnedLiveSyncBar
                    val shouldPlay = !playerIsPlaying
                    if (shouldPlay) p.prepare()
                    p.playWhenReady = shouldPlay
                },
                onNext = {
                    if (!canControlPlayback) return@PinnedLiveSyncBar
                    playerConnection?.seekToNext()
                },
                onClick = { showRoomControls = true },
                modifier = Modifier
                    .padding(horizontal = SocialDesignTokens.Space3)
                    .padding(bottom = SocialDesignTokens.Space2),
            )
        }

        HorizontalDivider(
            thickness = SocialDesignTokens.HairlineWidth,
            color = SocialDesignTokens.Hairline.copy(alpha = 0.6f),
        )

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(
                horizontal = SocialDesignTokens.Space3,
                vertical = SocialDesignTokens.Space2,
            ),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item(key = "e2ee_notice") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = SocialDesignTokens.Space2),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        modifier = Modifier
                            .clip(SocialDesignTokens.PillShape)
                            .background(SocialDesignTokens.GlassSurface)
                            .border(
                                SocialDesignTokens.HairlineWidth,
                                SocialDesignTokens.Hairline,
                                SocialDesignTokens.PillShape,
                            )
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = SocialDesignTokens.TextSecondary,
                            modifier = Modifier.size(12.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "End-to-End Encrypted",
                            fontSize = 11.sp,
                            color = SocialDesignTokens.TextSecondary,
                        )
                    }
                }
            }

            itemsIndexed(
                items = messages,
                key = { _, msg -> msg.id },
            ) { index, message ->
                val isMine = message.senderUid == profile.uid
                val prevSameSender = index > 0 && messages[index - 1].senderUid == message.senderUid
                val nextSameSender = index < messages.lastIndex && messages[index + 1].senderUid == message.senderUid

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = if (prevSameSender) 2.dp else 8.dp),
                    contentAlignment = if (isMine) Alignment.CenterEnd else Alignment.CenterStart,
                ) {
                    when (message) {
                        is ChatMessage.Text -> {
                            TextMessageBubble(
                                text = message.body,
                                isMine = isMine,
                                groupedTop = prevSameSender,
                                groupedBottom = nextSameSender,
                            )
                        }
                        is ChatMessage.SessionInvite -> {
                            val effectiveStatus = when (qaInviteOverride) {
                                "LIVE" -> SessionInviteStatus.LIVE
                                "ENDED" -> SessionInviteStatus.ENDED
                                else -> message.status
                            }
                            SessionInviteCard(
                                message = message,
                                status = effectiveStatus,
                                isJoinedThisSession = isJoinedThisSession && message.sessionId == activeSessionId,
                                isHost = isHost && message.sessionId == activeSessionId,
                                isJoining = joiningSessionId == message.sessionId,
                                onJoinLive = {
                                    val code = message.joinCode ?: thread?.activeSessionJoinCode
                                    val service = playerConnection?.service
                                    if (!isJoinedThisSession) {
                                        if (service != null && !code.isNullOrBlank()) {
                                            joiningSessionId = message.sessionId
                                            service.joinTogetherOnline(
                                                code = code,
                                                displayName = profile.displayName.ifBlank { profile.username.ifBlank { "Guest" } },
                                            )
                                        } else {
                                            coroutineScope.launch {
                                                repository.joinSession(threadId, message.sessionId, code)
                                            }
                                        }
                                    } else {
                                        showRoomControls = true
                                    }
                                },
                                onPlayTrack = {
                                    // TODO(backend): Start local playback for message.trackId.
                                },
                            )
                        }
                        is ChatMessage.LyricSnippet -> {
                            LyricSnippetCard(
                                message = message,
                                onClick = {
                                    if (mediaMetadata?.id == message.trackId) {
                                        playerConnection?.player?.seekTo(message.timestampMs.coerceAtLeast(0L))
                                    } else {
                                        onJumpToLyric(message.trackId, message.timestampMs)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        ChatComposerBar(
            value = composerText,
            placeholder = if (peerHandle != null) "Message @$peerHandle..." else "Message...",
            onValueChange = { composerText = it },
            onAddTrackClick = {
                val trackTitle = liveTrackTitle ?: thread?.activeTrackTitle ?: return@ChatComposerBar
                val posMs = (playerConnection?.player?.currentPosition ?: 0L).coerceAtLeast(0L)
                coroutineScope.launch {
                    repository.shareLyricSnippet(
                        threadId = threadId,
                        trackId = liveTrackId,
                        title = trackTitle,
                        artist = liveTrackArtist.ifBlank { "OzonePlayer" },
                        lyricLine = "$trackTitle · ${formatTimestampMs(posMs)}",
                    )
                }
            },
            onSendClick = {
                val trimmed = composerText.trim()
                if (trimmed.isNotEmpty()) {
                    composerText = ""
                    coroutineScope.launch {
                        repository.sendText(threadId = threadId, body = trimmed)
                    }
                }
            },
            modifier = Modifier
                .padding(horizontal = SocialDesignTokens.Space3, vertical = SocialDesignTokens.Space2),
        )
    }

    if (showRoomControls && thread != null) {
        RoomControlsSheet(
            thread = thread!!,
            participants = participantProfiles,
            isHost = isHost,
            isLanMode = false,
            onDismiss = { showRoomControls = false },
            onEndOrLeaveSession = {
                coroutineScope.launch {
                    playerConnection?.service?.stopTogether()
                    if (isHost) {
                        repository.endSession(threadId)
                    } else {
                        repository.leaveSession()
                    }
                    showRoomControls = false
                }
            },
        )
    }

    if (showUpgradePicker) {
        AddPeopleToSessionSheet(
            repository = repository,
            existingMemberIds = thread?.memberIds.orEmpty(),
            onDismiss = { showUpgradePicker = false },
            onConfirm = { pickedIds ->
                coroutineScope.launch {
                    val target = repository.upgradeSessionToGroup(
                        sourceThreadId = threadId,
                        additionalMemberIds = pickedIds,
                    )
                    showUpgradePicker = false
                    if (target.id != threadId) {
                        navController.navigate("chat_room/${target.id}") {
                            popUpTo("chat_room/$threadId") { inclusive = true }
                        }
                    }
                }
            },
        )
    }
}

@Composable
private fun ChatRoomHeader(
    title: String,
    subtitle: String,
    isGroup: Boolean,
    otherProfiles: List<OzoneProfile>,
    isLive: Boolean,
    showSettingsGear: Boolean,
    onBackClick: () -> Unit,
    onAddPersonClick: () -> Unit,
    onRightActionClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBackClick) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                tint = SocialDesignTokens.TextPrimary,
            )
        }
        if (isGroup && otherProfiles.size >= 2) {
            OverlappingAvatarCluster(
                profiles = otherProfiles,
                containerSize = 40.dp,
            )
        } else {
            SocialAvatar(
                name = if (isGroup) title else (otherProfiles.firstOrNull()?.displayName ?: title),
                avatarUri = otherProfiles.firstOrNull()?.avatarUri,
                size = 38.dp,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = SocialDesignTokens.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = if (isLive) SocialDesignTokens.Live else SocialDesignTokens.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onAddPersonClick) {
            Icon(
                imageVector = Icons.Rounded.PersonAdd,
                contentDescription = "Add people",
                tint = SocialDesignTokens.TextPrimary,
                modifier = Modifier.size(22.dp),
            )
        }
        IconButton(onClick = onRightActionClick) {
            Icon(
                imageVector = if (showSettingsGear) Icons.Rounded.Settings else Icons.Rounded.GraphicEq,
                contentDescription = if (showSettingsGear) "Room Controls" else "Invite to Live Session",
                tint = SocialDesignTokens.TextPrimary,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun PinnedLiveSyncBar(
    trackTitle: String,
    artist: String,
    artworkUri: String?,
    isPlaying: Boolean,
    controlsEnabled: Boolean,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val barShape = RoundedCornerShape(18.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(barShape)
            .background(SocialDesignTokens.ElevatedSurface)
            .border(SocialDesignTokens.HairlineWidth, SocialDesignTokens.Hairline, barShape)
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(SocialDesignTokens.Accent.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center,
        ) {
            if (!artworkUri.isNullOrBlank()) {
                AsyncImage(
                    model = artworkUri,
                    contentDescription = trackTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = SocialDesignTokens.Accent,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = trackTitle,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = SocialDesignTokens.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = artist,
                style = MaterialTheme.typography.labelSmall,
                color = SocialDesignTokens.Live,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onTogglePlay, enabled = controlsEnabled, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (isPlaying) "Pause" else "Play",
                tint = if (controlsEnabled) SocialDesignTokens.TextPrimary else SocialDesignTokens.TextSecondary.copy(alpha = 0.45f),
            )
        }
        IconButton(onClick = onNext, enabled = controlsEnabled, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Icons.Rounded.SkipNext,
                contentDescription = "Next",
                tint = if (controlsEnabled) SocialDesignTokens.TextPrimary else SocialDesignTokens.TextSecondary.copy(alpha = 0.45f),
            )
        }
    }
}

@Composable
private fun TextMessageBubble(
    text: String,
    isMine: Boolean,
    groupedTop: Boolean,
    groupedBottom: Boolean,
) {
    val outer = 20.dp
    val inner = 6.dp
    val shape = if (isMine) {
        RoundedCornerShape(
            topStart = outer,
            bottomStart = outer,
            topEnd = if (groupedTop) inner else outer,
            bottomEnd = if (groupedBottom) inner else outer,
        )
    } else {
        RoundedCornerShape(
            topStart = if (groupedTop) inner else outer,
            bottomStart = if (groupedBottom) inner else outer,
            topEnd = outer,
            bottomEnd = outer,
        )
    }
    Box(
        modifier = Modifier
            .widthIn(max = 280.dp)
            .clip(shape)
            .background(if (isMine) SocialDesignTokens.Accent else SocialDesignTokens.GlassSurface)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = SocialDesignTokens.TextPrimary,
        )
    }
}

@Composable
private fun SessionInviteCard(
    message: ChatMessage.SessionInvite,
    status: SessionInviteStatus,
    isJoinedThisSession: Boolean,
    isHost: Boolean,
    isJoining: Boolean,
    onJoinLive: () -> Unit,
    onPlayTrack: () -> Unit,
) {
    val isLive = status == SessionInviteStatus.LIVE
    val cardShape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth(0.78f)
            .widthIn(max = 300.dp)
            .clip(cardShape)
            .background(SocialDesignTokens.ElevatedSurface)
            .border(SocialDesignTokens.HairlineWidth, SocialDesignTokens.Hairline, cardShape)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isLive) {
                Row(
                    modifier = Modifier
                        .clip(SocialDesignTokens.PillShape)
                        .background(SocialDesignTokens.Live.copy(alpha = 0.18f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(SocialDesignTokens.Live),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "LIVE",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = SocialDesignTokens.Live,
                    )
                }
            } else {
                Text(
                    text = "Session ended",
                    fontSize = 11.sp,
                    color = SocialDesignTokens.TextSecondary,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(SocialDesignTokens.Accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                if (!message.artUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = message.artUrl,
                        contentDescription = message.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = SocialDesignTokens.Accent,
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = message.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = SocialDesignTokens.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = message.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = SocialDesignTokens.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        if (isLive && isJoinedThisSession) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .clip(SocialDesignTokens.PillShape)
                    .background(SocialDesignTokens.GlassSurface)
                    .border(SocialDesignTokens.HairlineWidth, SocialDesignTokens.Hairline, SocialDesignTokens.PillShape)
                    .clickable(onClick = onJoinLive),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (isHost) "Hosting" else "In Session",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = SocialDesignTokens.TextSecondary,
                )
            }
        } else if (isLive) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .clip(SocialDesignTokens.PillShape)
                    .background(SocialDesignTokens.Accent)
                    .clickable(enabled = !isJoining, onClick = onJoinLive),
                contentAlignment = Alignment.Center,
            ) {
                if (isJoining) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = SocialDesignTokens.TextPrimary,
                    )
                } else {
                    Text(
                        text = "Join Live",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = SocialDesignTokens.TextPrimary,
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .clip(SocialDesignTokens.PillShape)
                    .background(SocialDesignTokens.GlassSurface)
                    .border(SocialDesignTokens.HairlineWidth, SocialDesignTokens.Hairline, SocialDesignTokens.PillShape)
                    .clickable(onClick = onPlayTrack),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Session ended · Play ${message.title}",
                    style = MaterialTheme.typography.labelMedium,
                    color = SocialDesignTokens.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun LyricSnippetCard(
    message: ChatMessage.LyricSnippet,
    onClick: () -> Unit,
) {
    val cardShape = RoundedCornerShape(SocialDesignTokens.RadiusInner)
    Row(
        modifier = Modifier
            .widthIn(max = 280.dp)
            .height(IntrinsicSize.Min)
            .clip(cardShape)
            .background(SocialDesignTokens.ElevatedSurface)
            .clickable(onClick = onClick)
            .padding(12.dp),
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .clip(SocialDesignTokens.PillShape)
                .background(SocialDesignTokens.Accent),
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Text(
                text = "“${message.lyricLine}”",
                style = MaterialTheme.typography.bodyMedium,
                fontStyle = FontStyle.Italic,
                color = SocialDesignTokens.TextPrimary,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "${message.title} · ${formatTimestampMs(message.timestampMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = SocialDesignTokens.TextSecondary,
            )
        }
    }
}

@Composable
private fun ChatComposerBar(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    onAddTrackClick: () -> Unit,
    onSendClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pillShape = RoundedCornerShape(24.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(pillShape)
            .background(SocialDesignTokens.GlassSurface)
            .border(SocialDesignTokens.HairlineWidth, SocialDesignTokens.Hairline, pillShape)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(SocialDesignTokens.Accent)
                .clickable(onClick = onAddTrackClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "Share track or lyric",
                tint = SocialDesignTokens.TextPrimary,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SocialDesignTokens.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                textStyle = TextStyle(color = SocialDesignTokens.TextPrimary, fontSize = 15.sp),
                cursorBrush = SolidColor(SocialDesignTokens.Accent),
                maxLines = 4,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        IconButton(onClick = { /* Emoji picker hook */ }, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Icons.Rounded.SentimentSatisfied,
                contentDescription = "Emoji",
                tint = SocialDesignTokens.TextSecondary,
                modifier = Modifier.size(20.dp),
            )
        }
        IconButton(
            onClick = onSendClick,
            modifier = Modifier.size(36.dp),
        ) {
            Crossfade(
                targetState = value.isNotBlank(),
                label = "composer_action_swap",
            ) { hasText ->
                Icon(
                    imageVector = if (hasText) Icons.AutoMirrored.Rounded.Send else Icons.Rounded.Mic,
                    contentDescription = if (hasText) "Send" else "Voice",
                    tint = if (hasText) SocialDesignTokens.Accent else SocialDesignTokens.TextSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddPeopleToSessionSheet(
    repository: ChatRepository,
    existingMemberIds: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var candidates by remember { mutableStateOf<List<OzoneProfile>>(emptyList()) }
    val picked = remember { mutableStateListOf<String>() }

    LaunchedEffect(Unit) {
        candidates = repository.searchProfiles("")
            .filterNot { it.uid in existingMemberIds }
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
                text = "Add Friends",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = SocialDesignTokens.TextPrimary,
            )
            Text(
                text = "Upgrades this chat into a deduped group without stopping playback.",
                style = MaterialTheme.typography.bodySmall,
                color = SocialDesignTokens.TextSecondary,
            )
            Spacer(Modifier.height(SocialDesignTokens.Space2))

            if (candidates.isEmpty()) {
                Text(
                    text = "Everyone in your directory is already here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SocialDesignTokens.TextSecondary,
                    modifier = Modifier.padding(vertical = SocialDesignTokens.Space3),
                )
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 240.dp)) {
                    items(items = candidates, key = { it.uid }) { user ->
                        val selected = user.uid in picked
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(60.dp)
                                .clickable {
                                    if (selected) picked.remove(user.uid) else picked.add(user.uid)
                                },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SocialAvatar(
                                name = user.displayName,
                                avatarUri = user.avatarUri,
                                size = 40.dp,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(user.displayName, color = SocialDesignTokens.TextPrimary)
                                Text(
                                    "@${user.username}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SocialDesignTokens.TextSecondary,
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = SocialDesignTokens.Accent,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(SocialDesignTokens.Space2))
            Button(
                onClick = { onConfirm(picked.toList()) },
                enabled = picked.isNotEmpty(),
                shape = SocialDesignTokens.PillShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = SocialDesignTokens.Accent,
                    contentColor = SocialDesignTokens.TextPrimary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Text("Add & Keep Listening", fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(SocialDesignTokens.Space2))
        }
    }
}

private fun formatTimestampMs(timestampMs: Long): String {
    // Guard against Unix epoch timestamps being mistakenly formatted as mm:ss.
    if (timestampMs <= 0L || timestampMs >= 24 * 60 * 60 * 1000L) return "0:00"
    val totalSeconds = timestampMs / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%d:%02d".format(minutes, seconds)
}
