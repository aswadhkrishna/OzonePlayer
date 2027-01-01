/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3Api::class)

package moe.rukamori.archivetune.ui.player.player_0

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.constants.CoachTipLanguageSwitchSeenKey
import moe.rukamori.archivetune.playback.language.AudioLanguage
import moe.rukamori.archivetune.playback.language.LanguageVersionMatch
import moe.rukamori.archivetune.playback.language.SongLanguageRepository
import moe.rukamori.archivetune.ui.screens.whatsnew.CoachTipId
import moe.rukamori.archivetune.ui.screens.whatsnew.ContextualCoachTip
import moe.rukamori.archivetune.ui.state.PlayerUiState
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily
import moe.rukamori.archivetune.utils.isLocalMediaId
import moe.rukamori.archivetune.utils.rememberPreference
import java.util.Locale

private const val DISCOVERY_DEBOUNCE_MS = 1_200L

@Stable
internal class AudioLanguageSwitcherState(
    val currentLanguage: AudioLanguage?,
    val versions: List<LanguageVersionMatch>,
    val isDualPlayActive: Boolean,
    val isSwitching: Boolean,
    val onSwitch: (LanguageVersionMatch) -> Unit,
)

@Composable
internal fun rememberAudioLanguageSwitcherState(
    state: PlayerUiState,
): AudioLanguageSwitcherState {
    val playerConnection = LocalPlayerConnection.current
    val dualPlayState by (playerConnection?.dualPlayEngine?.state ?: flowOf(null)).collectAsState(null)
    val isDualPlayActive = dualPlayState?.enabled == true
    val songId = state.trackUrl
    val isLocal = remember(songId) { songId.isLocalMediaId() }

    var currentLanguage by remember(songId) {
        mutableStateOf(SongLanguageRepository.getCached(songId)?.currentLanguage)
    }
    var versions by remember(songId) {
        mutableStateOf(SongLanguageRepository.getCached(songId)?.alternates.orEmpty())
    }
    var isSwitching by remember(songId) { mutableStateOf(false) }

    LaunchedEffect(songId, isDualPlayActive, isLocal, state.title, state.album, state.artist, state.durationMs) {
        if (songId.isBlank() || isDualPlayActive || isLocal) {
            versions = emptyList()
            return@LaunchedEffect
        }
        val cached = SongLanguageRepository.getCached(songId)
        if (cached != null) {
            currentLanguage = cached.currentLanguage
            versions = cached.alternates
            return@LaunchedEffect
        }

        // Wait 1.2s so rapid track skipping never triggers wasted network calls.
        delay(DISCOVERY_DEBOUNCE_MS)

        val artistList =
            state.artist
                .split(',', '&', '•')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
        val discovered =
            SongLanguageRepository.discoverVersions(
                songId = songId,
                title = state.title,
                album = state.album,
                artists = artistList,
                durationMs = state.durationMs,
                isLocal = isLocal,
                isDualPlayActive = isDualPlayActive,
            )
        currentLanguage = discovered.currentLanguage
        versions = discovered.alternates
    }

    val scope = rememberCoroutineScope()
    val onSwitch: (LanguageVersionMatch) -> Unit =
        remember(playerConnection, currentLanguage, versions) {
            { target ->
                val connection = playerConnection
                if (connection != null && !isSwitching) {
                    isSwitching = true
                    val switched =
                        connection.switchSongLanguage(
                            targetItem = target,
                            originLanguage = currentLanguage,
                            siblings = versions,
                        )
                    if (!switched) {
                        isSwitching = false
                    } else {
                        scope.launch {
                            delay(800L)
                            isSwitching = false
                        }
                    }
                }
            }
        }

    return remember(currentLanguage, versions, isDualPlayActive, isSwitching, onSwitch) {
        AudioLanguageSwitcherState(
            currentLanguage = currentLanguage,
            versions = versions,
            isDualPlayActive = isDualPlayActive,
            isSwitching = isSwitching,
            onSwitch = onSwitch,
        )
    }
}

@Composable
internal fun AudioLanguageSwitcherSlot(
    state: PlayerUiState,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val switcherState = rememberAudioLanguageSwitcherState(state)
    var showSheet by remember { mutableStateOf(false) }
    val (coachTipSeen, setCoachTipSeen) =
        rememberPreference(CoachTipLanguageSwitchSeenKey, defaultValue = false)
    val shouldShow = switcherState.versions.isNotEmpty() && !switcherState.isDualPlayActive && enabled

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier,
    ) {
        AnimatedVisibility(
            visible = shouldShow,
            enter = fadeIn() + scaleIn(initialScale = 0.88f),
            exit = fadeOut() + scaleOut(targetScale = 0.90f),
        ) {
            LanguageSwitcherChip(
                languageCode = switcherState.currentLanguage?.code ?: "Audio",
                isSwitching = switcherState.isSwitching,
                onClick = {
                    if (!coachTipSeen) setCoachTipSeen(true)
                    showSheet = true
                },
            )
        }

        Box(
            contentAlignment = Alignment.BottomCenter,
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = (-48).dp)
                    .wrapContentSize(unbounded = true),
        ) {
            ContextualCoachTip(
                tipId = CoachTipId.LANGUAGE_SWITCH,
                message = "New · Tap to switch song language mid-beat",
                visible = shouldShow && !coachTipSeen && !showSheet,
                onDismiss = { setCoachTipSeen(true) },
            )
        }
    }

    if (showSheet && switcherState.versions.isNotEmpty() && !switcherState.isDualPlayActive) {
        AudioLanguageSheet(
            state = state,
            currentLanguage = switcherState.currentLanguage,
            versions = switcherState.versions,
            onDismissRequest = { showSheet = false },
            onSelectVersion = { match ->
                showSheet = false
                switcherState.onSwitch(match)
            },
        )
    }
}

@Composable
private fun LanguageSwitcherChip(
    languageCode: String,
    isSwitching: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "LanguageChipPress",
    )
    val rimBrush =
        remember {
            Brush.verticalGradient(
                colors =
                    listOf(
                        Color.White.copy(alpha = 0.36f),
                        Color.White.copy(alpha = 0.12f),
                    ),
            )
        }
    val shape = RoundedCornerShape(50)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier =
            modifier
                .height(30.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(shape)
                .background(Color.White.copy(alpha = 0.12f), shape)
                .border(0.75.dp, rimBrush, shape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = !isSwitching,
                ) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
                .padding(horizontal = 10.dp),
    ) {
        if (isSwitching) {
            CircularProgressIndicator(
                strokeWidth = 1.5.dp,
                color = Color.White.copy(alpha = 0.92f),
                modifier = Modifier.size(12.dp),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Language,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.90f),
                modifier = Modifier.size(13.dp),
            )
        }
        Text(
            text = languageCode,
            style =
                TextStyle(
                    color = Color.White.copy(alpha = 0.94f),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = LocalArchiveTuneFontFamily.current,
                    fontFeatureSettings = "tnum",
                ),
            maxLines = 1,
        )
        Icon(
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.72f),
            modifier = Modifier.size(13.dp),
        )
    }
}

@Composable
private fun AudioLanguageSheet(
    state: PlayerUiState,
    currentLanguage: AudioLanguage?,
    versions: List<LanguageVersionMatch>,
    onDismissRequest: () -> Unit,
    onSelectVersion: (LanguageVersionMatch) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = LocalHapticFeedback.current
    val accent = Color(state.vibrantColor)
    val fontFamily = LocalArchiveTuneFontFamily.current

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = Color(0xFF1A1B1E),
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 20.dp),
        ) {
            Text(
                text = "Switch audio language",
                style =
                    TextStyle(
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = fontFamily,
                    ),
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Continues smoothly from your current timestamp.",
                style =
                    TextStyle(
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = 13.sp,
                        fontFamily = fontFamily,
                    ),
            )
            Spacer(modifier = Modifier.height(16.dp))

            // Active playing language row
            LanguageOptionRow(
                thumbnailUrl = state.coverUrl.takeIf { it.isNotBlank() },
                languageBadge = currentLanguage?.code ?: "NOW",
                languageLabel = currentLanguage?.label ?: "Original",
                title = state.title,
                subtitle = state.artist,
                durationMs = state.durationMs,
                isActive = true,
                accentColor = accent,
                onClick = onDismissRequest,
            )

            HorizontalDivider(
                color = Color.White.copy(alpha = 0.08f),
                modifier = Modifier.padding(vertical = 8.dp),
            )

            versions.forEach { version ->
                LanguageOptionRow(
                    thumbnailUrl = version.thumbnailUrl,
                    languageBadge = version.language.code,
                    languageLabel = version.language.label,
                    title = version.title,
                    subtitle = version.artists.joinToString(", ").ifBlank { version.language.label },
                    durationMs = version.durationMs,
                    isActive = false,
                    accentColor = accent,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectVersion(version)
                    },
                )
            }
        }
    }
}

@Composable
private fun LanguageOptionRow(
    thumbnailUrl: String?,
    languageBadge: String,
    languageLabel: String,
    title: String,
    subtitle: String,
    durationMs: Long,
    isActive: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
) {
    val fontFamily = LocalArchiveTuneFontFamily.current
    val rowShape = RoundedCornerShape(14.dp)
    val rowBg = if (isActive) Color.White.copy(alpha = 0.08f) else Color.Transparent

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(rowShape)
                .background(rowBg, rowShape)
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        AsyncImage(
            model = thumbnailUrl,
            contentDescription = languageLabel,
            contentScale = ContentScale.Crop,
            modifier =
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White.copy(alpha = 0.08f)),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = languageBadge,
                    style =
                        TextStyle(
                            color = if (isActive) accentColor else Color.White.copy(alpha = 0.90f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = fontFamily,
                            fontFeatureSettings = "tnum",
                        ),
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (isActive) accentColor.copy(alpha = 0.18f)
                                else Color.White.copy(alpha = 0.12f),
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                )
                Text(
                    text = title,
                    style =
                        TextStyle(
                            color = Color.White,
                            fontSize = 14.5.sp,
                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                            fontFamily = fontFamily,
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = if (isActive) "Now playing · $subtitle" else subtitle,
                style =
                    TextStyle(
                        color =
                            if (isActive) accentColor.copy(alpha = 0.92f)
                            else Color.White.copy(alpha = 0.58f),
                        fontSize = 12.sp,
                        fontFamily = fontFamily,
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        if (isActive) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Now playing",
                tint = accentColor,
                modifier = Modifier.size(18.dp),
            )
        } else if (durationMs > 0L) {
            Text(
                text = formatTrackDuration(durationMs),
                style =
                    TextStyle(
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = fontFamily,
                        fontFeatureSettings = "tnum",
                    ),
                maxLines = 1,
            )
        }
    }
}

private fun formatTrackDuration(durationMs: Long): String {
    val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
    val minutes = totalSec / 60L
    val seconds = totalSec % 60L
    return String.format(Locale.US, "%d:%02d", minutes, seconds)
}
