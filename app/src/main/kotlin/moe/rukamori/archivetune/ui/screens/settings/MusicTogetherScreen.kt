/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package moe.rukamori.archivetune.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.extensions.togglePlayPause
import moe.rukamori.archivetune.models.MediaMetadata
import moe.rukamori.archivetune.together.DiscoveredLanRoom
import moe.rukamori.archivetune.together.JoinInputKind
import moe.rukamori.archivetune.together.TogetherChatState
import moe.rukamori.archivetune.together.TogetherHubHelpers
import moe.rukamori.archivetune.ui.component.TextFieldDialog
import moe.rukamori.archivetune.ui.settings.SettingsDimensions
import moe.rukamori.archivetune.ui.utils.backToMain
import moe.rukamori.archivetune.viewmodels.MusicTogetherActivityLogItemUiModel
import moe.rukamori.archivetune.viewmodels.MusicTogetherActivityLogUiModels
import moe.rukamori.archivetune.viewmodels.MusicTogetherDialogUiState
import moe.rukamori.archivetune.viewmodels.MusicTogetherEffect
import moe.rukamori.archivetune.viewmodels.MusicTogetherHostUiModel
import moe.rukamori.archivetune.viewmodels.MusicTogetherParticipantUiModel
import moe.rukamori.archivetune.viewmodels.MusicTogetherParticipantUiModels
import moe.rukamori.archivetune.viewmodels.MusicTogetherScreenState
import moe.rukamori.archivetune.viewmodels.MusicTogetherSessionShareUiModel
import moe.rukamori.archivetune.viewmodels.MusicTogetherUiModel
import moe.rukamori.archivetune.viewmodels.MusicTogetherViewModel
import moe.rukamori.archivetune.ui.component.IconButton as AtIconButton

private data class LiveTrackSnapshot(
    val title: String?,
    val artists: String?,
    val thumbnailUrl: String?,
    val isPlaying: Boolean,
    val queueSize: Int,
    val repeatMode: Int,
    val repeatLabel: String,
)

@Composable
fun MusicTogetherScreen(
    navController: NavController,
    viewModel: MusicTogetherViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current
    val screenState by viewModel.state.collectAsStateWithLifecycle()
    val chatState by viewModel.chatState.collectAsStateWithLifecycle()
    val isChatOpen by viewModel.isChatOpen.collectAsStateWithLifecycle()
    val currentChatThreadId by viewModel.currentChatThreadId.collectAsStateWithLifecycle()
    val discoveredLanRooms by viewModel.discoveredLanRooms.collectAsStateWithLifecycle()
    val isLanScanning by viewModel.isLanScanning.collectAsStateWithLifecycle()
    val joinDraft by viewModel.joinDraftInput.collectAsStateWithLifecycle()

    // Live playback flows from PlayerConnection (fixes "Nothing playing / 0 in queue / Repeat 0" bug on Hub!)
    val emptyMetaFlow = remember { MutableStateFlow<MediaMetadata?>(null) }
    val emptyBoolFlow = remember { MutableStateFlow(false) }
    val emptyIntFlow = remember { MutableStateFlow(0) }
    val emptyQueueFlow = remember { MutableStateFlow<List<androidx.media3.common.Timeline.Window>>(emptyList()) }

    val liveMetadata by (playerConnection?.mediaMetadata ?: emptyMetaFlow).collectAsStateWithLifecycle()
    val liveIsPlaying by (playerConnection?.isPlaying ?: emptyBoolFlow).collectAsStateWithLifecycle()
    val liveQueueWindows by (playerConnection?.queueWindows ?: emptyQueueFlow).collectAsStateWithLifecycle()
    val liveRepeatMode by (playerConnection?.repeatMode ?: emptyIntFlow).collectAsStateWithLifecycle()

    val liveTrack =
        remember(liveMetadata, liveIsPlaying, liveQueueWindows.size, liveRepeatMode) {
            LiveTrackSnapshot(
                title = liveMetadata?.title?.takeIf { it.isNotBlank() },
                artists = liveMetadata?.artists?.joinToString { it.name }?.takeIf { it.isNotBlank() },
                thumbnailUrl = liveMetadata?.thumbnailUrl,
                isPlaying = liveIsPlaying,
                queueSize = liveQueueWindows.size,
                repeatMode = liveRepeatMode,
                repeatLabel = TogetherHubHelpers.formatRepeatLabel(liveRepeatMode),
            )
        }

    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Start a Room, 1 = Join a Room
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showActivitySheet by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showEmptyRadarHint by remember { mutableStateOf(false) }
    var selectedParticipant by remember { mutableStateOf<MusicTogetherParticipantUiModel?>(null) }

    LaunchedEffect(playerConnection?.service) {
        viewModel.attachService(playerConnection?.service)
    }

    DisposableEffect(Unit) {
        viewModel.setInboxPollingActive(true)
        onDispose {
            viewModel.setInboxPollingActive(false)
            viewModel.stopLanScan()
        }
    }

    // Stop LAN scanning when switching off the Join tab
    LaunchedEffect(selectedTab) {
        if (selectedTab != 1 && isLanScanning) {
            viewModel.stopLanScan()
        }
    }

    // 10s calm hint timer when radar scan finds no rooms
    LaunchedEffect(isLanScanning, discoveredLanRooms.isEmpty()) {
        if (isLanScanning && discoveredLanRooms.isEmpty()) {
            showEmptyRadarHint = false
            delay(10_000L)
            showEmptyRadarHint = true
        } else {
            showEmptyRadarHint = false
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is MusicTogetherEffect.CopyText -> {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard?.setPrimaryClip(
                        ClipData.newPlainText(context.getString(effect.labelResId), effect.value),
                    )
                }

                is MusicTogetherEffect.ShareText -> {
                    val share =
                        Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, effect.value)
                        }
                    context.startActivity(Intent.createChooser(share, null))
                }

                is MusicTogetherEffect.ToastMessage -> {
                    Toast.makeText(context, effect.messageResId, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val model = (screenState as? MusicTogetherScreenState.Success)?.model
    val isLiveRoomVisible = model != null && (model.status.active || model.join.joining || model.join.waitingApproval)

    if (model != null) {
        MusicTogetherDialogs(model = model, viewModel = viewModel)
    }

    if (showSettingsSheet && model != null) {
        TogetherSettingsBottomSheet(
            host = model.host,
            onEditDisplayName = {
                showSettingsSheet = false
                viewModel.openDisplayNameDialog()
            },
            onEditPort = {
                showSettingsSheet = false
                viewModel.openPortDialog()
            },
            onDismiss = { showSettingsSheet = false },
        )
    }

    if (showActivitySheet && model != null) {
        RoomActivityBottomSheet(
            activityLog = model.activityLog,
            onDismiss = { showActivitySheet = false },
        )
    }

    val participantSheetTarget = selectedParticipant
    if (participantSheetTarget != null) {
        ParticipantActionsBottomSheet(
            participant = participantSheetTarget,
            onDm = {
                selectedParticipant = null
                viewModel.openDmWithParticipant(participantSheetTarget.id, participantSheetTarget.host)
            },
            onApprove = {
                selectedParticipant = null
                viewModel.approveParticipant(participantSheetTarget.id)
            },
            onReject = {
                selectedParticipant = null
                viewModel.rejectParticipant(participantSheetTarget.id)
            },
            onTransferHost = {
                selectedParticipant = null
                viewModel.requestTransferHost(participantSheetTarget.id)
            },
            onKick = {
                selectedParticipant = null
                viewModel.requestKickParticipant(participantSheetTarget.id)
            },
            onBan = {
                selectedParticipant = null
                viewModel.requestBanParticipant(participantSheetTarget.id)
            },
            onDismiss = { selectedParticipant = null },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.listen_together_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    AtIconButton(
                        onClick = navController::navigateUp,
                        onLongClick = navController::backToMain,
                        modifier =
                            Modifier
                                .padding(start = 8.dp, end = 4.dp)
                                .size(40.dp),
                        colors =
                            IconButtonDefaults.iconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.arrow_back),
                            contentDescription = null,
                        )
                    }
                },
                actions = {
                    // Chat Inbox icon button with unread badge dot
                    Box(contentAlignment = Alignment.Center) {
                        IconButton(onClick = { viewModel.openChat() }) {
                            Icon(
                                imageVector = Icons.Rounded.ChatBubbleOutline,
                                contentDescription = stringResource(R.string.together_chat_title),
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        if (chatState.totalUnreadCount > 0) {
                            Box(
                                modifier =
                                    Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 10.dp, end = 10.dp)
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary),
                            )
                        }
                    }

                    if (isLiveRoomVisible) {
                        Box {
                            IconButton(onClick = { showOverflowMenu = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.together_room_activity)) },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.History, contentDescription = null)
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        showActivitySheet = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.together_advanced_settings)) },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Settings, contentDescription = null)
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        showSettingsSheet = true
                                    },
                                )
                            }
                        }
                    } else {
                        IconButton(
                            onClick = { showSettingsSheet = true },
                            enabled = model != null,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = stringResource(R.string.together_advanced_settings),
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                },
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
            )
        },
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = Color.Transparent,
        modifier = Modifier.fillMaxSize(),
    ) { innerPadding ->
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .windowInsetsPadding(
                        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal),
                    ),
        ) {
            when (val state = screenState) {
                MusicTogetherScreenState.Loading -> LoadingContent()
                MusicTogetherScreenState.Empty -> LoadingContent()
                is MusicTogetherScreenState.Error -> ErrorContent(messageResId = state.messageResId)
                is MusicTogetherScreenState.Success -> {
                    val activeModel = state.model
                    val showLive = activeModel.status.active || activeModel.join.joining || activeModel.join.waitingApproval
                    AnimatedContent(
                        targetState = showLive,
                        transitionSpec = {
                            (fadeIn(tween(260)) + scaleIn(initialScale = 0.97f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)))
                                .togetherWith(fadeOut(tween(180)) + scaleOut(targetScale = 0.97f))
                        },
                        label = "hub_live_transition",
                    ) { isLive ->
                        if (isLive) {
                            LiveRoomContent(
                                model = activeModel,
                                chatState = chatState,
                                liveTrack = liveTrack,
                                onTogglePlayPause = { playerConnection?.player?.togglePlayPause() },
                                onSkipNext = { playerConnection?.seekToNext() },
                                onCopy = viewModel::copySessionValue,
                                onShare = viewModel::shareSessionValue,
                                onLeave = viewModel::leaveSession,
                                onOpenChat = { viewModel.openChat() },
                                onParticipantClick = { selectedParticipant = it },
                                onApproveParticipant = viewModel::approveParticipant,
                                onRejectParticipant = viewModel::rejectParticipant,
                            )
                        } else {
                            IdleHubContent(
                                model = activeModel,
                                liveTrack = liveTrack,
                                selectedTab = selectedTab,
                                onSelectTab = { selectedTab = it },
                                isLanScanning = isLanScanning,
                                discoveredRooms = discoveredLanRooms,
                                showEmptyRadarHint = showEmptyRadarHint,
                                joinDraft = joinDraft,
                                onJoinDraftChange = viewModel::updateJoinDraft,
                                onToggleLanScan = viewModel::toggleLanScan,
                                onConnectRoom = viewModel::connectToDiscoveredRoom,
                                onPasteJoinText = {
                                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                                    val pasted =
                                        clipboard?.primaryClip
                                            ?.takeIf { it.itemCount > 0 }
                                            ?.getItemAt(0)
                                            ?.coerceToText(context)
                                            ?.toString()
                                            ?.trim()
                                            .orEmpty()
                                    if (pasted.isNotEmpty()) {
                                        viewModel.updateJoinDraft(pasted)
                                    }
                                },
                                viewModel = viewModel,
                            )
                        }
                    }
                }
            }
        }
    }

    AnimatedVisibility(
        visible = isChatOpen,
        enter = fadeIn() + slideInVertically { it / 8 },
        exit = fadeOut() + slideOutVertically { it / 8 },
    ) {
        val isHostingSession = model?.status?.active == true && model.host.visible
        TogetherChatOverlay(
            chatState = chatState,
            selectedThreadId = currentChatThreadId,
            isHostingSession = isHostingSession,
            initialShowInbox = !chatState.active,
            onSelectThread = viewModel::selectChatThread,
            onClose = viewModel::closeChat,
            onSendMessage = viewModel::sendChatMessage,
            onShareCurrentTrack = viewModel::shareCurrentTrackInChat,
            onToggleReaction = viewModel::toggleChatReaction,
            onTypingChanged = viewModel::sendChatTyping,
            onPlaySharedTrack = viewModel::playSharedTrackInChat,
            onSendInviteToPeer = { peerKey -> viewModel.sendTogetherInviteToPeer(peerKey) },
            onJoinFromInvite = viewModel::joinFromInvite,
            onRefreshInbox = viewModel::syncChatInbox,
            onUpdatePeerPriority = viewModel::updateContactPriorityAndRelation,
            onPickWallpaper = viewModel::setCustomWallpaperFromUri,
            onSelectPresetWallpaper = viewModel::updateGlobalWallpaper,
            onResetThreadWallpaper = { tid -> viewModel.setThreadCustomWallpaperPath(tid, null) },
            onUpdateWallpaperSliders = viewModel::updateWallpaperSliders,
            onUpdateChatPreferences = viewModel::updateChatPreference,
            onClearThreadHistory = viewModel::clearThreadHistory,
            onClearAllHistory = viewModel::clearAllChatHistory,
            onCopyText = viewModel::copyRawText,
            onResetContactKey = viewModel::resetChatContactKey,
        )
    }
}

// region Idle Hub

@Composable
private fun IdleHubContent(
    model: MusicTogetherUiModel,
    liveTrack: LiveTrackSnapshot,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    isLanScanning: Boolean,
    discoveredRooms: List<DiscoveredLanRoom>,
    showEmptyRadarHint: Boolean,
    joinDraft: String,
    onJoinDraftChange: (String) -> Unit,
    onToggleLanScan: () -> Unit,
    onConnectRoom: (DiscoveredLanRoom) -> Unit,
    onPasteJoinText: () -> Unit,
    viewModel: MusicTogetherViewModel,
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 600.dp),
            contentPadding =
                PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = SettingsDimensions.ScreenBottomPadding + playerAwareBottomInset(),
                ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Error banner if a previous attempt failed
            if (model.status.error && model.status.errorMessage != null) {
                item(key = "error_banner") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = model.status.errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                }
            }

            // Compact welcome header (no nested boxes)
            item(key = "welcome_header") {
                CompactWelcomeHeader(
                    displayName = model.host.displayName,
                    onEditDisplayName = viewModel::openDisplayNameDialog,
                )
            }

            // Clean 2-tab switcher: [ Start a Room | Join a Room ]
            item(key = "hub_tabs") {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SegmentedButton(
                        selected = selectedTab == 0,
                        onClick = { onSelectTab(0) },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        icon = {},
                        colors =
                            SegmentedButtonDefaults.colors(
                                activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                inactiveContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                    ) {
                        Text(
                            text = stringResource(R.string.together_tab_start),
                            fontWeight = if (selectedTab == 0) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                    SegmentedButton(
                        selected = selectedTab == 1,
                        onClick = { onSelectTab(1) },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        icon = {},
                        colors =
                            SegmentedButtonDefaults.colors(
                                activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                inactiveContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                    ) {
                        Text(
                            text = stringResource(R.string.together_tab_join),
                            fontWeight = if (selectedTab == 1) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }

            item(key = "tab_content") {
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        val direction = if (targetState > initialState) 1 else -1
                        (fadeIn(tween(200)) + slideInHorizontally { direction * it / 12 })
                            .togetherWith(fadeOut(tween(150)) + slideOutHorizontally { -direction * it / 12 })
                    },
                    label = "hub_tab_body",
                ) { tab ->
                    if (tab == 0) {
                        StartRoomTabContent(
                            host = model.host,
                            liveTrack = liveTrack,
                            onSelectOnlineMode = viewModel::setHostModeOnline,
                            onToggleAddTracks = viewModel::setAllowGuestsToAddTracks,
                            onToggleControlPlayback = viewModel::setAllowGuestsToControlPlayback,
                            onToggleRequireApproval = viewModel::setRequireHostApprovalToJoin,
                            onStartRoom = viewModel::startSession,
                        )
                    } else {
                        JoinRoomTabContent(
                            isLanScanning = isLanScanning,
                            discoveredRooms = discoveredRooms,
                            showEmptyRadarHint = showEmptyRadarHint,
                            joinDraft = joinDraft,
                            joinDisabled = model.join.disabled,
                            onToggleScan = onToggleLanScan,
                            onConnectRoom = onConnectRoom,
                            onJoinDraftChange = onJoinDraftChange,
                            onPaste = onPasteJoinText,
                            onJoinSubmit = { viewModel.submitJoinInput(joinDraft) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactWelcomeHeader(
    displayName: String,
    onEditDisplayName: () -> Unit,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "welcome_wave")
    val waveScale by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec =
            infiniteRepeatable(
                animation = tween(1800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
        label = "welcome_wave_scale",
    )

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .size(56.dp)
                    .graphicsLayer {
                        scaleX = waveScale
                        scaleY = waveScale
                    }
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(28.dp),
            )
        }
        Text(
            text = stringResource(R.string.together_welcome_tagline),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.Medium,
        )
        Surface(
            onClick = onEditDisplayName,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(R.string.together_joining_as, displayName),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = stringResource(R.string.together_display_name),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun StartRoomTabContent(
    host: MusicTogetherHostUiModel,
    liveTrack: LiveTrackSnapshot,
    onSelectOnlineMode: (Boolean) -> Unit,
    onToggleAddTracks: (Boolean) -> Unit,
    onToggleControlPlayback: (Boolean) -> Unit,
    onToggleRequireApproval: (Boolean) -> Unit,
    onStartRoom: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val ctaInteraction = remember { MutableInteractionSource() }
    val isPressed by ctaInteraction.collectIsPressedAsState()
    val ctaScale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "start_room_cta_scale",
    )

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Real Synced Track Strip
        LiveTrackPreviewStrip(liveTrack = liveTrack)

        // Room Mode Pill: Online (Link) (default) | Same Wi-Fi (LAN)
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = host.onlineMode,
                onClick = { onSelectOnlineMode(true) },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                icon = {},
            ) {
                Text(
                    text = stringResource(R.string.together_mode_online_pill),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            SegmentedButton(
                selected = !host.onlineMode,
                onClick = { onSelectOnlineMode(false) },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                icon = {},
            ) {
                Text(
                    text = stringResource(R.string.together_mode_lan_pill),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Compact Permissions Group (single elevated tonal card, zero nested cards!)
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                PermissionSwitchRow(
                    title = stringResource(R.string.together_allow_guests_add),
                    checked = host.allowGuestsToAddTracks,
                    onCheckedChange = onToggleAddTracks,
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                )
                PermissionSwitchRow(
                    title = stringResource(R.string.together_allow_guests_control),
                    checked = host.allowGuestsToControlPlayback,
                    onCheckedChange = onToggleControlPlayback,
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                )
                PermissionSwitchRow(
                    title = stringResource(R.string.together_approve_before_joining),
                    checked = host.requireHostApprovalToJoin,
                    onCheckedChange = onToggleRequireApproval,
                )
            }
        }

        Spacer(Modifier.height(2.dp))

        // Primary CTA pill with spring press feedback
        Button(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onStartRoom()
            },
            enabled = host.startEnabled,
            interactionSource = ctaInteraction,
            shape = CircleShape,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .graphicsLayer {
                        scaleX = ctaScale
                        scaleY = ctaScale
                    },
        ) {
            if (host.loading) {
                CircularWavyProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.loading),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            } else {
                Text(
                    text = stringResource(R.string.together_start_listening_room),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun LiveTrackPreviewStrip(liveTrack: LiveTrackSnapshot) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (liveTrack.title != null) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!liveTrack.thumbnailUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = liveTrack.thumbnailUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = liveTrack.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!liveTrack.artists.isNullOrBlank()) {
                        Text(
                            text = liveTrack.artists,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val statusMeta =
                        buildList {
                            add(if (liveTrack.isPlaying) stringResource(R.string.together_playback_playing) else stringResource(R.string.together_playback_paused))
                            if (liveTrack.queueSize > 0) add(stringResource(R.string.together_queue_count, liveTrack.queueSize))
                            if (liveTrack.repeatMode != TogetherHubHelpers.REPEAT_MODE_OFF) add(liveTrack.repeatLabel)
                        }.joinToString(" · ")
                    Text(
                        text = statusMeta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.together_pick_song_prompt),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PermissionSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .toggleable(
                    value = checked,
                    role = Role.Switch,
                    onValueChange = onCheckedChange,
                )
                .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        Switch(
            checked = checked,
            onCheckedChange = null,
        )
    }
}

@Composable
private fun JoinRoomTabContent(
    isLanScanning: Boolean,
    discoveredRooms: List<DiscoveredLanRoom>,
    showEmptyRadarHint: Boolean,
    joinDraft: String,
    joinDisabled: Boolean,
    onToggleScan: () -> Unit,
    onConnectRoom: (DiscoveredLanRoom) -> Unit,
    onJoinDraftChange: (String) -> Unit,
    onPaste: () -> Unit,
    onJoinSubmit: () -> Unit,
) {
    val parsed = remember(joinDraft) { TogetherHubHelpers.parseJoinInput(joinDraft) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Top Section: Nearby Wi-Fi Radar Scan
        NearbyLanRadarSection(
            isScanning = isLanScanning,
            discoveredRooms = discoveredRooms,
            showEmptyTimeoutHint = showEmptyRadarHint,
            joinDisabled = joinDisabled,
            onToggleScan = onToggleScan,
            onConnectRoom = onConnectRoom,
        )

        // Subtle divider: "or join with code / link"
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HorizontalDivider(
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
            )
            Text(
                text = stringResource(R.string.together_or_join_with_code),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider(
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
            )
        }

        // Bottom Section: Direct Inline Code / Link Input (NO Popup Dialog!)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = joinDraft,
                onValueChange = onJoinDraftChange,
                enabled = !joinDisabled,
                singleLine = true,
                placeholder = {
                    Text(
                        text = stringResource(R.string.together_inline_join_placeholder),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                trailingIcon = {
                    if (joinDraft.isBlank()) {
                        TextButton(
                            onClick = onPaste,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentPaste,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.together_paste),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    } else {
                        IconButton(onClick = { onJoinDraftChange("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                            )
                        }
                    }
                },
                supportingText =
                    when (parsed.kind) {
                        JoinInputKind.ONLINE_CODE -> {
                            { Text(stringResource(R.string.together_detected_online_code)) }
                        }

                        JoinInputKind.LAN_LINK -> {
                            { Text(stringResource(R.string.together_detected_lan_link)) }
                        }

                        JoinInputKind.LAN_HOST_PORT -> {
                            { Text(stringResource(R.string.together_lan_use_radar_or_link)) }
                        }

                        JoinInputKind.EMPTY -> null
                    },
                shape = RoundedCornerShape(18.dp),
                colors =
                    OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions =
                    KeyboardActions(
                        onGo = {
                            if (parsed.isReadyToJoin && !joinDisabled) {
                                onJoinSubmit()
                            }
                        },
                    ),
                modifier = Modifier.fillMaxWidth(),
            )

            Button(
                onClick = onJoinSubmit,
                enabled = parsed.isReadyToJoin && !joinDisabled,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Text(
                    text = stringResource(R.string.together_join_room),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

// endregion

// region Live Room

@Composable
private fun LiveRoomContent(
    model: MusicTogetherUiModel,
    chatState: TogetherChatState,
    liveTrack: LiveTrackSnapshot,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onCopy: (Int, String) -> Unit,
    onShare: (String) -> Unit,
    onLeave: () -> Unit,
    onOpenChat: () -> Unit,
    onParticipantClick: (MusicTogetherParticipantUiModel) -> Unit,
    onApproveParticipant: (String) -> Unit,
    onRejectParticipant: (String) -> Unit,
) {
    val activeTitle = model.playback.title ?: liveTrack.title
    val activeArtists = model.playback.artists ?: liveTrack.artists
    val activeThumb = model.playback.thumbnailUrl ?: liveTrack.thumbnailUrl
    val activeIsPlaying = if (model.playback.title != null) model.playback.isPlaying else liveTrack.isPlaying
    val isHost = model.host.visible

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 600.dp),
            contentPadding =
                PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = SettingsDimensions.ScreenBottomPadding + playerAwareBottomInset(),
                ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. Live Status Bar
            item(key = "live_status_bar") {
                LiveStatusBar(
                    listenerCount = model.participants.size.coerceAtLeast(1),
                    isHost = isHost,
                    isJoining = model.join.joining,
                    isWaitingApproval = model.join.waitingApproval,
                    sessionShare = model.sessionShare,
                    onCopy = onCopy,
                    onShare = onShare,
                    onLeave = onLeave,
                )
            }

            // 2. Synced Now Playing Card
            item(key = "live_now_playing") {
                LiveNowPlayingCard(
                    title = activeTitle,
                    artists = activeArtists,
                    thumbnailUrl = activeThumb,
                    isPlaying = activeIsPlaying,
                    repeatLabel = if (model.playback.title != null) model.playback.repeatLabel else liveTrack.repeatLabel,
                    repeatMode = if (model.playback.title != null) model.playback.repeatMode else liveTrack.repeatMode,
                    onTogglePlayPause = onTogglePlayPause,
                    onSkipNext = onSkipNext,
                )
            }

            // 3. Horizontal Listener Avatars Strip
            if (!model.participants.isEmpty) {
                item(key = "live_listeners") {
                    ListenersAvatarStrip(
                        participants = model.participants,
                        onParticipantClick = onParticipantClick,
                        onApprove = onApproveParticipant,
                        onReject = onRejectParticipant,
                    )
                }
            }

            // 4. Quick Room Chat Preview Card
            item(key = "live_chat_preview") {
                QuickRoomChatPreviewCard(
                    chatState = chatState,
                    onOpenChat = onOpenChat,
                )
            }
        }
    }
}

@Composable
private fun LiveStatusBar(
    listenerCount: Int,
    isHost: Boolean,
    isJoining: Boolean,
    isWaitingApproval: Boolean,
    sessionShare: MusicTogetherSessionShareUiModel?,
    onCopy: (Int, String) -> Unit,
    onShare: (String) -> Unit,
    onLeave: () -> Unit,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "live_dot")
    val dotAlpha by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "live_dot_alpha",
    )

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    if (isJoining || isWaitingApproval) {
                        CircularWavyProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else {
                        Box(
                            modifier =
                                Modifier
                                    .size(9.dp)
                                    .graphicsLayer { alpha = dotAlpha }
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                    Text(
                        text =
                            when {
                                isJoining -> stringResource(R.string.connecting)
                                isWaitingApproval -> stringResource(R.string.together_waiting_approval)
                                else -> stringResource(R.string.together_live_listening, listenerCount)
                            },
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Subtle error-tinted Leave / End button
                Surface(
                    onClick = onLeave,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                ) {
                    Text(
                        text = stringResource(if (isHost) R.string.together_end_room else R.string.leave),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            }

            if (sessionShare != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        onClick = { onCopy(sessionShare.labelResId, sessionShare.value) },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.weight(1f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = sessionShare.shortCode.ifBlank { sessionShare.value },
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Icon(
                                painter = painterResource(R.drawable.copy),
                                contentDescription = stringResource(R.string.copy_link),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }

                    FilledTonalButton(
                        onClick = { onShare(sessionShare.value) },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.together_share_invite),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveNowPlayingCard(
    title: String?,
    artists: String?,
    thumbnailUrl: String?,
    isPlaying: Boolean,
    repeatLabel: String,
    repeatMode: Int,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                if (!thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = thumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                ) {
                    Text(
                        text =
                            if (repeatMode != TogetherHubHelpers.REPEAT_MODE_OFF) {
                                "${if (isPlaying) stringResource(R.string.together_playback_playing) else stringResource(R.string.together_playback_paused)} · $repeatLabel"
                            } else {
                                if (isPlaying) stringResource(R.string.together_playback_playing) else stringResource(R.string.together_playback_paused)
                            },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                Text(
                    text = title ?: stringResource(R.string.together_pick_song_prompt),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!artists.isNullOrBlank()) {
                    Text(
                        text = artists,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilledIconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier.size(42.dp),
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                    )
                }
                FilledTonalIconButton(
                    onClick = onSkipNext,
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = null,
                    )
                }
            }
        }
    }
}

@Composable
private fun ListenersAvatarStrip(
    participants: MusicTogetherParticipantUiModels,
    onParticipantClick: (MusicTogetherParticipantUiModel) -> Unit,
    onApprove: (String) -> Unit,
    onReject: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.together_listeners),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = 2.dp),
        ) {
            items(
                count = participants.size,
                key = { index -> participants[index].id },
            ) { index ->
                val p = participants[index]
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier =
                        Modifier
                            .widthIn(min = 60.dp, max = 84.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onParticipantClick(p) }
                            .padding(vertical = 4.dp, horizontal = 4.dp),
                ) {
                    Box(contentAlignment = Alignment.BottomEnd) {
                        Box(
                            modifier =
                                Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (p.host) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHigh
                                        },
                                    ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = p.name.trim().firstOrNull()?.uppercase() ?: "?",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color =
                                    if (p.host) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                            )
                        }
                        if (p.host) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                            ) {
                                Text(
                                    text = "H",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                )
                            }
                        } else if (p.pending) {
                            Box(
                                modifier =
                                    Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.tertiary),
                            )
                        }
                    }
                    Text(
                        text = p.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (p.showApproveActions) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Surface(
                                onClick = { onApprove(p.id) },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = stringResource(R.string.together_approve),
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(4.dp).size(14.dp),
                                )
                            }
                            Surface(
                                onClick = { onReject(p.id) },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.errorContainer,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.together_reject),
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(4.dp).size(14.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickRoomChatPreviewCard(
    chatState: TogetherChatState,
    onOpenChat: () -> Unit,
) {
    val previewMessages =
        remember(chatState.threads) {
            chatState.threads[TogetherChatState.RoomThreadId].orEmpty().takeLast(2)
        }

    Surface(
        onClick = onOpenChat,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChatBubbleOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.together_room_chat),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (chatState.totalUnreadCount > 0) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                    ) {
                        Text(
                            text = chatState.totalUnreadCount.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.together_chat_open),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            if (previewMessages.isNotEmpty()) {
                previewMessages.forEach { msg ->
                    Text(
                        text = "${msg.senderName}: ${msg.text.ifBlank { msg.sharedTrack?.title.orEmpty() }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Text(
                    text = chatState.roomLastMessagePreview ?: stringResource(R.string.together_chat_empty_room),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// endregion

// region Bottom Sheets & Dialogs

@Composable
private fun TogetherSettingsBottomSheet(
    host: MusicTogetherHostUiModel,
    onEditDisplayName: () -> Unit,
    onEditPort: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.together_advanced_settings),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            ListItem(
                headlineContent = {
                    Text(stringResource(R.string.together_display_name), fontWeight = FontWeight.Medium)
                },
                supportingContent = { Text(host.displayName) },
                trailingContent = {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                modifier = Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onEditDisplayName),
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            )
            ListItem(
                headlineContent = {
                    Text(stringResource(R.string.together_port), fontWeight = FontWeight.Medium)
                },
                supportingContent = {
                    Text("${host.port} · ${stringResource(R.string.together_advanced_lan_hint)}")
                },
                trailingContent = {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                modifier = Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onEditPort),
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            )
        }
    }
}

@Composable
private fun RoomActivityBottomSheet(
    activityLog: MusicTogetherActivityLogUiModels,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.together_room_activity),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            if (activityLog.isEmpty) {
                Text(
                    text = stringResource(R.string.together_activity_log_empty_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(
                        count = activityLog.size,
                        key = { index -> activityLog[index].id },
                    ) { index ->
                        val item = activityLog[index]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.size(34.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        painter = painterResource(item.iconResId),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activityMessage(item),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = item.timestamp,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ParticipantActionsBottomSheet(
    participant: MusicTogetherParticipantUiModel,
    onDm: () -> Unit,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onTransferHost: () -> Unit,
    onKick: () -> Unit,
    onBan: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = participant.name,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text =
                    stringResource(
                        when {
                            participant.host -> R.string.together_role_host
                            participant.pending -> R.string.together_pending_approval
                            else -> R.string.together_role_guest
                        },
                    ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            if (participant.showApproveActions) {
                TextButton(onClick = onApprove, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.together_approve))
                }
                TextButton(onClick = onReject, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.together_reject), color = MaterialTheme.colorScheme.error)
                }
            }
            if (participant.showDmAction) {
                TextButton(onClick = onDm, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.together_chat_dm))
                }
            }
            if (participant.showTransferHostAction) {
                TextButton(onClick = onTransferHost, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.together_transfer_host))
                }
            }
            if (participant.showModerationActions) {
                TextButton(onClick = onKick, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.together_kick), color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = onBan, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.together_ban), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun activityMessage(item: MusicTogetherActivityLogItemUiModel): String =
    when (item.args.size) {
        0 -> stringResource(item.messageResId)
        1 -> stringResource(item.messageResId, item.args[0])
        2 -> stringResource(item.messageResId, item.args[0], item.args[1])
        else -> stringResource(item.messageResId)
    }

@Composable
private fun MusicTogetherDialogs(
    model: MusicTogetherUiModel,
    viewModel: MusicTogetherViewModel,
) {
    if (model.showWelcomeDialog) {
        WelcomeDialog(
            dontShowAgain = model.welcomeDontShowAgain,
            onDontShowAgainChange = viewModel::setWelcomeDontShowAgain,
            onGotIt = viewModel::confirmWelcomeDialog,
            onDismiss = viewModel::dismissWelcomeDialog,
        )
    }

    when (val dialog = model.dialog) {
        MusicTogetherDialogUiState.None -> Unit

        is MusicTogetherDialogUiState.DisplayName -> {
            TextFieldDialog(
                title = { Text(text = stringResource(R.string.together_display_name)) },
                initialTextFieldValue = TextFieldValue(dialog.initialValue),
                placeholder = { Text(text = stringResource(R.string.together_display_name_placeholder)) },
                isInputValid = { it.trim().isNotBlank() },
                onDone = viewModel::submitDisplayName,
                onDismiss = viewModel::dismissDialog,
            )
        }

        is MusicTogetherDialogUiState.Port -> {
            TextFieldDialog(
                title = { Text(text = stringResource(R.string.together_port)) },
                initialTextFieldValue = TextFieldValue(dialog.initialValue),
                placeholder = { Text(text = dialog.initialValue) },
                isInputValid = { it.trim().toIntOrNull() in 1..65535 },
                keyboardOptions =
                    KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    ),
                onDone = viewModel::submitPort,
                onDismiss = viewModel::dismissDialog,
            )
        }

        is MusicTogetherDialogUiState.Join -> Unit

        is MusicTogetherDialogUiState.KickParticipant -> {
            ConfirmParticipantDialog(
                titleResId = R.string.together_kick,
                bodyResId = R.string.together_kick_confirm,
                participantName = dialog.participantName,
                confirmResId = R.string.together_kick,
                destructive = true,
                onConfirm = { viewModel.confirmKickParticipant(dialog.participantId) },
                onDismiss = viewModel::dismissDialog,
            )
        }

        is MusicTogetherDialogUiState.BanParticipant -> {
            ConfirmParticipantDialog(
                titleResId = R.string.together_ban,
                bodyResId = R.string.together_ban_confirm,
                participantName = dialog.participantName,
                confirmResId = R.string.together_ban,
                destructive = true,
                onConfirm = { viewModel.confirmBanParticipant(dialog.participantId) },
                onDismiss = viewModel::dismissDialog,
            )
        }

        is MusicTogetherDialogUiState.TransferHost -> {
            ConfirmParticipantDialog(
                titleResId = R.string.together_transfer_host,
                bodyResId = R.string.together_transfer_host_confirm,
                participantName = dialog.participantName,
                confirmResId = R.string.together_transfer_host,
                destructive = false,
                onConfirm = { viewModel.confirmTransferHost(dialog.participantId) },
                onDismiss = viewModel::dismissDialog,
            )
        }
    }
}

@Composable
private fun WelcomeDialog(
    dontShowAgain: Boolean,
    onDontShowAgainChange: (Boolean) -> Unit,
    onGotIt: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text(
                text = stringResource(R.string.listen_together_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.together_welcome_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .toggleable(
                                value = dontShowAgain,
                                role = Role.Checkbox,
                                onValueChange = onDontShowAgainChange,
                            )
                            .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Checkbox(
                        checked = dontShowAgain,
                        onCheckedChange = null,
                    )
                    Text(
                        text = stringResource(R.string.together_dont_show_again),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onGotIt, shape = CircleShape) {
                Text(text = stringResource(R.string.got_it))
            }
        },
    )
}

@Composable
private fun ConfirmParticipantDialog(
    @StringRes titleResId: Int,
    @StringRes bodyResId: Int,
    participantName: String,
    @StringRes confirmResId: Int,
    destructive: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(text = stringResource(titleResId)) },
        text = {
            Text(
                text = stringResource(bodyResId, participantName),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors =
                    if (destructive) {
                        ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                shape = CircleShape,
            ) {
                Text(text = stringResource(confirmResId))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.dismiss))
            }
        },
    )
}

@Composable
private fun LoadingContent() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularWavyProgressIndicator(modifier = Modifier.size(40.dp))
    }
}

@Composable
private fun ErrorContent(
    @StringRes messageResId: Int,
) {
    Box(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.errorContainer,
        ) {
            Text(
                text = stringResource(messageResId),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
            )
        }
    }
}

// endregion
