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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.BuildConfig
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.remoteconfig.RemoteConfigManager
import java.util.UUID

@Composable
fun ChatsInboxScreen(
    navController: NavHostController,
    repository: ChatRepository = CloudflareSocialChatRepository,
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    LaunchedEffect(repository) {
        if (repository === CloudflareSocialChatRepository) {
            CloudflareSocialChatRepository.ensureInitialized(context)
            while (true) {
                CloudflareSocialChatRepository.refreshInbox()
                delay(12_000L)
            }
        }
    }
    val syncError by remember(repository) {
        if (repository === CloudflareSocialChatRepository) {
            CloudflareSocialChatRepository.lastError
        } else {
            kotlinx.coroutines.flow.flowOf(null)
        }
    }.collectAsStateWithLifecycle(initialValue = null)
    LaunchedEffect(syncError) {
        val message = syncError
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            CloudflareSocialChatRepository.clearError()
        }
    }
    val playerConnection = LocalPlayerConnection.current
    val mediaMetadata by remember(playerConnection) {
        playerConnection?.mediaMetadata ?: kotlinx.coroutines.flow.flowOf(null)
    }.collectAsStateWithLifecycle(initialValue = null)
    val liveTrackId = mediaMetadata?.id ?: "current_track"
    val liveTrackTitle = mediaMetadata?.title
    val liveTrackArtist = mediaMetadata?.artists?.joinToString(", ") { it.name }.orEmpty()
    val liveTrackArtUrl = mediaMetadata?.thumbnailUrl

    val profile by repository.observeProfile().collectAsStateWithLifecycle(
        initialValue = OzoneProfile(uid = "", username = "", displayName = "You"),
    )
    val threads by repository.observeThreads().collectAsStateWithLifecycle(initialValue = emptyList())
    val notes by repository.observeNotes().collectAsStateWithLifecycle(initialValue = emptyList())
    val directory by repository.observeDirectory().collectAsStateWithLifecycle(initialValue = emptyMap())

    val remoteConfigState by RemoteConfigManager.state.collectAsStateWithLifecycle()
    val qaOverride = if (BuildConfig.QA_PANEL_ENABLED) {
        moe.rukamori.archivetune.qa.QaOverrides.remoteConfigOverride.collectAsStateWithLifecycle().value
    } else {
        null
    }
    val qaToggles = if (BuildConfig.QA_PANEL_ENABLED) {
        moe.rukamori.archivetune.qa.QaOverrides.toggleOverrides.collectAsStateWithLifecycle().value
    } else {
        emptyMap()
    }
    val qaEmptyInbox = qaToggles["qa.social.empty_inbox"] == true
    val qaRequestsOne = qaToggles["qa.social.requests_count_one"] == true
    val musicNotesEnabled = (qaOverride ?: remoteConfigState.config).killSwitches.musicNotesEnabled

    var searchQuery by remember { mutableStateOf("") }
    var showRequestsOnly by remember { mutableStateOf(false) }
    var showProfileSheet by remember { mutableStateOf(false) }
    var showNewChatSheet by remember { mutableStateOf(false) }
    var showNoteDialog by remember { mutableStateOf(false) }

    val requestCount = remember(threads, qaRequestsOne) {
        val count = threads.count { it.isRequest }
        if (qaRequestsOne) count.coerceAtLeast(1) else count
    }
    val filteredThreads = remember(threads, searchQuery, showRequestsOnly, directory, profile.uid, qaEmptyInbox) {
        if (qaEmptyInbox) return@remember emptyList()
        val needle = searchQuery.trim().removePrefix("@").lowercase()
        threads.filter { thread ->
            val matchesBucket = if (showRequestsOnly) thread.isRequest else !thread.isRequest
            if (!matchesBucket) return@filter false
            if (needle.isEmpty()) return@filter true
            val peerUsername = thread.memberIds
                .firstOrNull { it != profile.uid }
                ?.let { directory[it]?.username.orEmpty() }
                .orEmpty()
            thread.title.lowercase().contains(needle) ||
                peerUsername.lowercase().contains(needle) ||
                thread.lastMessagePreview.lowercase().contains(needle)
        }
    }

    val myNote = remember(notes, profile.uid) { notes.firstOrNull { it.uid == profile.uid } }
    val friendNotes = remember(notes, profile.uid) { notes.filterNot { it.uid == profile.uid } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SocialDesignTokens.BackgroundOled),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(bottom = 160.dp),
        ) {
            item(key = "header") {
                ChatsHeader(
                    profile = profile,
                    onComposeClick = { showNewChatSheet = true },
                    onProfileClick = { showProfileSheet = true },
                )
            }

            item(key = "search") {
                SearchPill(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    modifier = Modifier
                        .padding(horizontal = SocialDesignTokens.Space3)
                        .padding(top = SocialDesignTokens.Space2, bottom = SocialDesignTokens.Space3),
                )
            }

            if (musicNotesEnabled) {
                item(key = "notes_strip") {
                    ListeningNotesStrip(
                        myProfile = profile,
                        myNote = myNote,
                        friendNotes = friendNotes,
                        onYourNoteClick = { showNoteDialog = true },
                        onFriendNoteClick = { note ->
                            coroutineScope.launch {
                                val thread = repository.resolveOrCreateThread(listOf(note.uid))
                                navController.navigate("chat_room/${thread.id}")
                            }
                        },
                    )
                }
            }

            item(key = "messages_section_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = SocialDesignTokens.Space3,
                            end = SocialDesignTokens.Space3,
                            top = SocialDesignTokens.Space3,
                            bottom = SocialDesignTokens.Space2,
                        ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (showRequestsOnly) "Requests" else "Messages",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = SocialDesignTokens.TextPrimary,
                    )
                    Text(
                        text = if (showRequestsOnly) "Messages" else "Requests ($requestCount)",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (showRequestsOnly || requestCount > 0) {
                            SocialDesignTokens.Accent
                        } else {
                            SocialDesignTokens.TextSecondary.copy(alpha = 0.72f)
                        },
                        modifier = Modifier
                            .clip(SocialDesignTokens.PillShape)
                            .clickable { showRequestsOnly = !showRequestsOnly }
                            .padding(horizontal = SocialDesignTokens.Space2, vertical = SocialDesignTokens.Space1),
                    )
                }
            }

            if (filteredThreads.isEmpty()) {
                item(key = "empty_state") {
                    ChatsEmptyState(
                        isFiltered = searchQuery.isNotBlank() || showRequestsOnly,
                        onStartChatClick = { showNewChatSheet = true },
                    )
                }
            } else {
                items(
                    items = filteredThreads,
                    key = { it.id },
                ) { thread ->
                    val otherProfiles = remember(thread.memberIds, directory, profile.uid) {
                        thread.memberIds
                            .filterNot { it == profile.uid }
                            .mapNotNull { directory[it] }
                    }
                    ConversationRow(
                        thread = thread,
                        otherProfiles = otherProfiles,
                        onRowClick = { navController.navigate("chat_room/${thread.id}") },
                        onActionClick = {
                            if (thread.type == ThreadType.GROUP && thread.activeSessionId != null) {
                                navController.navigate("chat_room/${thread.id}")
                            } else {
                                coroutineScope.launch {
                                    repository.sendSessionInvite(
                                        threadId = thread.id,
                                        sessionId = "sess_${UUID.randomUUID().toString().take(8)}",
                                        trackId = liveTrackId,
                                        title = liveTrackTitle ?: thread.activeTrackTitle ?: "Live Session",
                                        artist = liveTrackArtist.ifBlank { "OzonePlayer" },
                                        artUrl = liveTrackArtUrl,
                                        status = SessionInviteStatus.LIVE,
                                    )
                                    navController.navigate("chat_room/${thread.id}")
                                }
                            }
                        },
                    )
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 148.dp, start = SocialDesignTokens.Space3, end = SocialDesignTokens.Space3),
        )
    }

    if (showProfileSheet) {
        OzoneProfileSheet(
            initialProfile = profile,
            onDismiss = { showProfileSheet = false },
            onSave = { updated ->
                val result = repository.updateProfile(updated)
                if (result.isSuccess) {
                    showProfileSheet = false
                }
                result
            },
        )
    }

    if (showNewChatSheet) {
        NewChatSheet(
            repository = repository,
            onDismiss = { showNewChatSheet = false },
            onOpenThread = { thread ->
                showNewChatSheet = false
                navController.navigate("chat_room/${thread.id}")
            },
            onOpenNearbyLan = {
                showNewChatSheet = false
                navController.navigate("settings/music_together")
            },
        )
    }

    if (showNoteDialog) {
        EditListeningNoteDialog(
            currentNote = myNote?.trackTitle?.takeIf { it.isNotBlank() } ?: liveTrackTitle.orEmpty(),
            onDismiss = { showNoteDialog = false },
            onSave = { text ->
                coroutineScope.launch {
                    repository.updateMyNote(trackTitle = text, isLive = true)
                    showNoteDialog = false
                }
            },
        )
    }
}

@Composable
private fun ChatsHeader(
    profile: OzoneProfile,
    onComposeClick: () -> Unit,
    onProfileClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = SocialDesignTokens.Space3,
                end = SocialDesignTokens.Space2,
                top = SocialDesignTokens.Space2,
                bottom = SocialDesignTokens.Space1,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Chats",
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = SocialDesignTokens.TextPrimary,
            )
            val handleText = if (profile.username.isNotBlank()) {
                "@${profile.username}"
            } else {
                "Set up @username"
            }
            Text(
                text = handleText,
                style = MaterialTheme.typography.bodySmall,
                color = if (profile.username.isNotBlank()) {
                    SocialDesignTokens.TextSecondary
                } else {
                    SocialDesignTokens.Accent
                },
                modifier = Modifier
                    .clip(SocialDesignTokens.InnerShape)
                    .clickable(onClick = onProfileClick)
                    .padding(vertical = 2.dp),
            )
        }
        IconButton(onClick = onComposeClick) {
            Icon(
                imageVector = Icons.Rounded.EditNote,
                contentDescription = "New chat",
                tint = SocialDesignTokens.TextPrimary,
                modifier = Modifier.size(26.dp),
            )
        }
        Box(
            modifier = Modifier
                .padding(end = SocialDesignTokens.Space2)
                .clickable(onClick = onProfileClick),
        ) {
            SocialAvatar(
                name = profile.displayName,
                avatarUri = profile.avatarUri,
                size = 36.dp,
            )
        }
    }
}

@Composable
private fun SearchPill(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pillShape = RoundedCornerShape(22.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(pillShape)
            .background(SocialDesignTokens.GlassSurface)
            .border(SocialDesignTokens.HairlineWidth, SocialDesignTokens.Hairline, pillShape)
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
                    text = "Search @username or groups...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SocialDesignTokens.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = SocialDesignTokens.TextPrimary,
                    fontSize = 15.sp,
                ),
                cursorBrush = SolidColor(SocialDesignTokens.Accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ListeningNotesStrip(
    myProfile: OzoneProfile,
    myNote: ListeningNote?,
    friendNotes: List<ListeningNote>,
    onYourNoteClick: () -> Unit,
    onFriendNoteClick: (ListeningNote) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "Listening Now",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            color = SocialDesignTokens.TextSecondary,
            modifier = Modifier.padding(
                start = SocialDesignTokens.Space3,
                bottom = SocialDesignTokens.Space2,
            ),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = SocialDesignTokens.Space3),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "your_note") {
                NoteItem(
                    label = "Your Note",
                    pillText = myNote?.trackTitle ?: "Add vibe",
                    displayName = myProfile.displayName,
                    avatarUri = myProfile.avatarUri,
                    isLive = myNote?.isLive == true,
                    showAddBadge = true,
                    onClick = onYourNoteClick,
                )
            }
            items(items = friendNotes, key = { it.uid }) { note ->
                NoteItem(
                    label = note.displayName,
                    pillText = "♪ ${note.trackTitle}",
                    displayName = note.displayName,
                    avatarUri = note.avatarUri,
                    isLive = note.isLive,
                    showAddBadge = false,
                    onClick = { onFriendNoteClick(note) },
                )
            }
        }
    }
}

@Composable
private fun NoteItem(
    label: String,
    pillText: String,
    displayName: String,
    avatarUri: String?,
    isLive: Boolean,
    showAddBadge: Boolean,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .widthIn(min = 72.dp, max = 104.dp)
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .widthIn(min = 72.dp, max = 104.dp)
                .height(80.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            SocialAvatar(
                name = displayName,
                avatarUri = avatarUri,
                size = 60.dp,
            )
            // Floating song pill perched above avatar
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .clip(SocialDesignTokens.PillShape)
                    .background(SocialDesignTokens.ElevatedSurface)
                    .border(SocialDesignTokens.HairlineWidth, SocialDesignTokens.Hairline, SocialDesignTokens.PillShape)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    text = pillText,
                    fontSize = 10.sp,
                    color = SocialDesignTokens.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (showAddBadge) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = (-6).dp, y = 0.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(SocialDesignTokens.Accent)
                        .border(2.dp, SocialDesignTokens.BackgroundOled, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Add vibe",
                        tint = SocialDesignTokens.TextPrimary,
                        modifier = Modifier.size(13.dp),
                    )
                }
            } else if (isLive) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = (-8).dp, y = (-2).dp)
                        .size(13.dp)
                        .clip(CircleShape)
                        .background(SocialDesignTokens.Live)
                        .border(2.dp, SocialDesignTokens.BackgroundOled, CircleShape),
                )
            }
        }
        Spacer(Modifier.height(SocialDesignTokens.Space1))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = SocialDesignTokens.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ConversationRow(
    thread: ChatThread,
    otherProfiles: List<OzoneProfile>,
    onRowClick: () -> Unit,
    onActionClick: () -> Unit,
) {
    val isJoinableGroup = thread.type == ThreadType.GROUP && thread.activeSessionId != null
    val peerHandle = if (thread.type == ThreadType.DM) {
        otherProfiles.firstOrNull()?.username?.takeIf { it.isNotBlank() }?.let { "@$it" }
    } else {
        null
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
            .clickable(onClick = onRowClick)
            .padding(horizontal = SocialDesignTokens.Space3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(52.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (thread.type == ThreadType.GROUP && otherProfiles.size >= 2) {
                OverlappingAvatarCluster(profiles = otherProfiles)
            } else {
                val peer = otherProfiles.firstOrNull()
                SocialAvatar(
                    name = peer?.displayName ?: thread.title,
                    avatarUri = peer?.avatarUri,
                    size = 52.dp,
                )
            }
        }
        Spacer(Modifier.width(SocialDesignTokens.Space2 + 4.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = thread.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (thread.unreadCount > 0) FontWeight.SemiBold else FontWeight.Medium,
                    color = SocialDesignTokens.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (peerHandle != null) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = peerHandle,
                        style = MaterialTheme.typography.bodySmall,
                        color = SocialDesignTokens.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (isJoinableGroup) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(SocialDesignTokens.Live),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "LIVE",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = SocialDesignTokens.Live,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = thread.activeTrackTitle ?: thread.lastMessagePreview.ifBlank { "Listening together" },
                        style = MaterialTheme.typography.bodySmall,
                        color = SocialDesignTokens.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Text(
                    text = thread.lastMessagePreview.ifBlank { "No messages yet" },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (thread.unreadCount > 0) {
                        SocialDesignTokens.TextPrimary
                    } else {
                        SocialDesignTokens.TextSecondary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(SocialDesignTokens.Space2))
        if (isJoinableGroup) {
            Row(
                modifier = Modifier
                    .clip(SocialDesignTokens.PillShape)
                    .background(SocialDesignTokens.Accent)
                    .clickable(onClick = onActionClick)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Join",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = SocialDesignTokens.TextPrimary,
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .clip(SocialDesignTokens.PillShape)
                    .background(SocialDesignTokens.GlassSurface)
                    .border(SocialDesignTokens.HairlineWidth, SocialDesignTokens.Hairline, SocialDesignTokens.PillShape)
                    .clickable(onClick = onActionClick)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = SocialDesignTokens.TextPrimary,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "Invite",
                    style = MaterialTheme.typography.labelMedium,
                    color = SocialDesignTokens.TextPrimary,
                )
            }
        }
    }
}

@Composable
internal fun OverlappingAvatarCluster(
    profiles: List<OzoneProfile>,
    containerSize: Dp = 52.dp,
) {
    val avatarSize = containerSize * 0.65f
    Box(modifier = Modifier.size(containerSize)) {
        val first = profiles.getOrNull(0)
        val second = profiles.getOrNull(1)
        if (first != null) {
            SocialAvatar(
                name = first.displayName,
                avatarUri = first.avatarUri,
                size = avatarSize,
                modifier = Modifier.align(Alignment.TopStart),
            )
        }
        if (second != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .border(2.dp, SocialDesignTokens.BackgroundOled, CircleShape),
            ) {
                SocialAvatar(
                    name = second.displayName,
                    avatarUri = second.avatarUri,
                    size = avatarSize,
                )
            }
        }
    }
}

@Composable
internal fun SocialAvatar(
    name: String,
    avatarUri: String?,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(SocialDesignTokens.ElevatedSurface)
            .border(SocialDesignTokens.HairlineWidth, SocialDesignTokens.Hairline, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (!avatarUri.isNullOrBlank()) {
            AsyncImage(
                model = avatarUri,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = initial,
                fontSize = (size.value * 0.38f).sp,
                fontWeight = FontWeight.SemiBold,
                color = SocialDesignTokens.TextPrimary,
            )
        }
    }
}

@Composable
private fun ChatsEmptyState(
    isFiltered: Boolean,
    onStartChatClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SocialDesignTokens.Space4, vertical = SocialDesignTokens.Space7),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Rounded.ChatBubbleOutline,
            contentDescription = null,
            tint = SocialDesignTokens.TextSecondary,
            modifier = Modifier.size(36.dp),
        )
        Spacer(Modifier.height(SocialDesignTokens.Space2))
        Text(
            text = if (isFiltered) "No matching conversations." else "No chats yet — invite a friend to listen.",
            style = MaterialTheme.typography.bodyMedium,
            color = SocialDesignTokens.TextSecondary,
        )
        Spacer(Modifier.height(SocialDesignTokens.Space3))
        Box(
            modifier = Modifier
                .clip(SocialDesignTokens.PillShape)
                .background(SocialDesignTokens.Accent)
                .clickable(onClick = onStartChatClick)
                .padding(horizontal = SocialDesignTokens.Space3, vertical = 10.dp),
        ) {
            Text(
                text = "Start a chat",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = SocialDesignTokens.TextPrimary,
            )
        }
    }
}

@Composable
private fun EditListeningNoteDialog(
    currentNote: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var noteText by remember { mutableStateOf(currentNote) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SocialDesignTokens.SheetSurface,
        title = {
            Text(text = "Your Listening Note", color = SocialDesignTokens.TextPrimary)
        },
        text = {
            OutlinedTextField(
                value = noteText,
                onValueChange = { if (it.length <= 40) noteText = it },
                singleLine = true,
                placeholder = { Text("What's playing?", color = SocialDesignTokens.TextSecondary) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SocialDesignTokens.Accent,
                    unfocusedBorderColor = SocialDesignTokens.Hairline,
                    focusedTextColor = SocialDesignTokens.TextPrimary,
                    unfocusedTextColor = SocialDesignTokens.TextPrimary,
                ),
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(noteText) }) {
                Text("Save", color = SocialDesignTokens.Accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = SocialDesignTokens.TextSecondary)
            }
        },
    )
}
