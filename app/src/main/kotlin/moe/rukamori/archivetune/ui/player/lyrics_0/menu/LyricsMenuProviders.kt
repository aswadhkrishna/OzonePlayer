/*
 * Ozone Player (2026)
 * Multi-Provider Lyrics Selection Menu
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.player.lyrics_0.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.PreferredLyricsProvider
import moe.rukamori.archivetune.constants.PreferredLyricsProviderKey
import moe.rukamori.archivetune.lyrics.CandidateState
import moe.rukamori.archivetune.lyrics.LyricsActiveProviderStore
import moe.rukamori.archivetune.lyrics.LyricsCandidatesManager
import moe.rukamori.archivetune.lyrics.LyricsSyncKind
import moe.rukamori.archivetune.ui.player.player_0.buttons.PlayerAction
import moe.rukamori.archivetune.ui.player.player_0.sett.SettingsMenuRow
import moe.rukamori.archivetune.ui.screens.settings.displayName
import moe.rukamori.archivetune.ui.settings.SettingsDimensions
import moe.rukamori.archivetune.ui.state.PlayerUiState
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily
import moe.rukamori.archivetune.utils.rememberPreference

@Composable
internal fun LyricsMenuProviders(
    state: PlayerUiState,
    onAction: (PlayerAction) -> Unit,
    onBack: () -> Unit,
) {
    val font = LocalArchiveTuneFontFamily.current
    val playerConnection = LocalPlayerConnection.current
    val currentMetadata = playerConnection?.mediaMetadata?.collectAsState()?.value
    val scope = rememberCoroutineScope()

    val (currentProviderStr, setProviderStr) = rememberPreference(
        PreferredLyricsProviderKey,
        PreferredLyricsProvider.BETTER_LYRICS.name,
    )

    val availableProviders = PreferredLyricsProvider.entries

    val songId = currentMetadata?.id ?: state.trackUrl
    val title = currentMetadata?.title ?: state.title
    val artist = currentMetadata?.artists?.joinToString { it.name } ?: state.artist
    val album = currentMetadata?.album?.title ?: state.album
    val duration =
        (playerConnection?.player?.duration?.takeIf { it > 0L && it != C.TIME_UNSET }?.div(1000L))
            ?.toInt()
            ?.takeIf { it > 0 }
            ?: (state.durationMs / 1000L).toInt().takeIf { it > 0 }
            ?: currentMetadata?.duration?.takeIf { it > 0 }
            ?: -1

    val activeProviderVersion by LyricsActiveProviderStore.version.collectAsState()
    val activeProviderName = remember(songId, activeProviderVersion) {
        LyricsActiveProviderStore.get(songId)
    }

    val cachedStates = LyricsCandidatesManager.getCached(songId)

    var providerStates by remember(songId) {
        mutableStateOf(
            cachedStates ?: availableProviders.associateWith { CandidateState(isChecking = true) },
        )
    }

    LaunchedEffect(songId, duration) {
        if (songId.isBlank() || title.isBlank()) {
            providerStates = availableProviders.associateWith { CandidateState(isChecking = false) }
            return@LaunchedEffect
        }

        val hasCompletedCache = cachedStates?.values?.none { it.isChecking } == true
        if (hasCompletedCache) {
            return@LaunchedEffect
        }

        availableProviders.forEach { provider ->
            launch(Dispatchers.IO) {
                val newState = LyricsCandidatesManager.checkCandidate(
                    provider = provider,
                    songId = songId,
                    title = title,
                    artist = artist,
                    album = album,
                    duration = duration,
                )

                LyricsCandidatesManager.updateCache(songId, provider, newState)

                withContext(Dispatchers.Main) {
                    providerStates = providerStates + (provider to newState)
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.lyrics_provider),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = font,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 4.dp),
            )

            TextButton(onClick = onBack) {
                Text(
                    text = stringResource(R.string.action_cancel),
                    color = MaterialTheme.colorScheme.primary,
                    fontFamily = font,
                )
            }
        }

        availableProviders.forEachIndexed { index, provider ->
            val providerImplName = remember(provider) {
                LyricsCandidatesManager.resolveProvider(provider).name
            }
            val isActive =
                activeProviderName != null &&
                    (activeProviderName.equals(providerImplName, ignoreCase = true) ||
                        activeProviderName.equals(provider.displayName(), ignoreCase = true))
            val isSelectedPref = currentProviderStr == provider.name
            val providerState = providerStates[provider] ?: CandidateState(isChecking = false)

            val subtitle = when {
                isActive -> stringResource(R.string.lyrics_provider_active)
                providerState.isChecking -> stringResource(R.string.lyrics_provider_checking)
                providerState.lyrics != null -> stringResource(R.string.lyrics_provider_found)
                else -> stringResource(R.string.lyrics_provider_not_found)
            }

            SettingsMenuRow(
                title = provider.displayName(),
                subtitle = subtitle,
                iconResId = if (isActive || (activeProviderName == null && isSelectedPref)) R.drawable.check else R.drawable.queue_music,
                onClick = {
                    setProviderStr(provider.name)
                    val lyrics = providerState.lyrics
                    if (lyrics != null && songId.isNotBlank()) {
                        LyricsActiveProviderStore.set(songId, providerImplName)
                        onAction(PlayerAction.ApplyLyrics(songId, lyrics))
                        onBack()
                    } else if (!providerState.isChecking && songId.isNotBlank() && title.isNotBlank()) {
                        providerStates = providerStates + (provider to providerState.copy(isChecking = true))
                        scope.launch(Dispatchers.IO) {
                            val refreshed = LyricsCandidatesManager.checkCandidate(
                                provider = provider,
                                songId = songId,
                                title = title,
                                artist = artist,
                                album = album,
                                duration = duration,
                            )
                            LyricsCandidatesManager.updateCache(songId, provider, refreshed)
                            withContext(Dispatchers.Main) {
                                providerStates = providerStates + (provider to refreshed)
                                val fetched = refreshed.lyrics
                                if (fetched != null) {
                                    LyricsActiveProviderStore.set(songId, providerImplName)
                                    onAction(PlayerAction.ApplyLyrics(songId, fetched))
                                    onBack()
                                }
                            }
                        }
                    }
                },
                index = index,
                count = availableProviders.size,
                trailingContent = {
                    if (providerState.isChecking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else if (providerState.syncKind != LyricsSyncKind.NONE) {
                        val badgeLabel = when (providerState.syncKind) {
                            LyricsSyncKind.WORD -> "Word Sync"
                            LyricsSyncKind.LINE -> "Line Sync"
                            else -> "Plain"
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(
                                    when (providerState.syncKind) {
                                        LyricsSyncKind.WORD -> MaterialTheme.colorScheme.primaryContainer
                                        LyricsSyncKind.LINE -> MaterialTheme.colorScheme.secondaryContainer
                                        else -> MaterialTheme.colorScheme.surfaceVariant
                                    },
                                )
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = badgeLabel,
                                color = when (providerState.syncKind) {
                                    LyricsSyncKind.WORD -> MaterialTheme.colorScheme.onPrimaryContainer
                                    LyricsSyncKind.LINE -> MaterialTheme.colorScheme.onSecondaryContainer
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = font,
                            )
                        }
                    }
                },
            )

            if (index < availableProviders.size - 1) {
                Spacer(modifier = Modifier.height(SettingsDimensions.SegmentedItemGap))
            }
        }
    }
}
