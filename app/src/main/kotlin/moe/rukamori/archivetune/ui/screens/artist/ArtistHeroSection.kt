/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package moe.rukamori.archivetune.ui.screens.artist

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.LocalDatabase
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.db.MusicDatabase
import moe.rukamori.archivetune.db.entities.Album
import moe.rukamori.archivetune.db.entities.Artist
import moe.rukamori.archivetune.db.entities.ArtistEntity
import moe.rukamori.archivetune.db.entities.Song
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.innertube.pages.ArtistPage
import moe.rukamori.archivetune.playback.PlayerConnection
import moe.rukamori.archivetune.playback.queues.ListQueue
import moe.rukamori.archivetune.playback.queues.YouTubeQueue
import moe.rukamori.archivetune.ui.component.AnimatedEqualizer
import moe.rukamori.archivetune.ui.component.HeaderType
import moe.rukamori.archivetune.ui.component.LiquidGlassDefaults
import moe.rukamori.archivetune.ui.component.LiquidGlassIconButton
import moe.rukamori.archivetune.ui.component.LiquidGlassPillButton
import moe.rukamori.archivetune.ui.component.OzoneMorphingHeader
import moe.rukamori.archivetune.ui.settings.SettingsDimensions

@Composable
fun ArtistMorphingHeader(
    imageUrl: String?,
    collapseFraction: Float,
    modifier: Modifier = Modifier,
) {
    if (imageUrl != null) {
        OzoneMorphingHeader(
            imageUrl = imageUrl,
            collapseFraction = collapseFraction,
            type = HeaderType.ARTIST,
            modifier = modifier,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ArtistHeroContent(
    artistPage: ArtistPage?,
    libraryArtist: Artist?,
    librarySongs: List<Song>,
    libraryAlbums: List<Album>,
    showLocal: Boolean,
    expandedHeight: Dp,
    topPadding: Dp,
    playerConnection: PlayerConnection,
    modifier: Modifier = Modifier,
    database: MusicDatabase = LocalDatabase.current,
    dominantColor: Color = MaterialTheme.colorScheme.primary,
    isPlaying: Boolean = false,
    activeMediaId: String? = null,
    activeArtistName: String? = null,
) {
    val artistName = artistPage?.artist?.title ?: libraryArtist?.artist?.name

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(top = topPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(modifier = Modifier.height(expandedHeight * 0.6f))

        // Artist Name
        Text(
            text = artistName ?: stringResource(R.string.unknown_artist),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 24.dp),
        )

        // Artist Description (expandable)
        val description = artistPage?.description
        if (!description.isNullOrBlank()) {
            var isExpanded by rememberSaveable { mutableStateOf(false) }
            val maxLines = if (isExpanded) Int.MAX_VALUE else 4

            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 8.dp)
                        .combinedClickable(
                            onClick = { isExpanded = !isExpanded },
                            onLongClick = {},
                        ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = maxLines,
                    overflow = TextOverflow.Ellipsis,
                )

                if (!isExpanded) {
                    Text(
                        text = stringResource(R.string.more),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }

        val songsLabel = stringResource(R.string.songs)
        val albumsLabel = stringResource(R.string.albums)
        val monthlyListenersLabel = stringResource(R.string.monthly_listeners)
        val subscribersLabel = stringResource(R.string.subscribers)
        val artistStats =
            remember(
                showLocal,
                artistPage,
                librarySongs.size,
                libraryAlbums.size,
                songsLabel,
                albumsLabel,
                monthlyListenersLabel,
                subscribersLabel,
            ) {
                buildArtistStats(
                    showLocal = showLocal,
                    artistPage = artistPage,
                    librarySongCount = librarySongs.size,
                    libraryAlbumCount = libraryAlbums.size,
                    songsLabel = songsLabel,
                    albumsLabel = albumsLabel,
                    monthlyListenersLabel = monthlyListenersLabel,
                    subscribersLabel = subscribersLabel,
                )
            }

        if (artistStats.isNotEmpty()) {
            ArtistStatsButtonGroup(stats = artistStats)
        }

        // Action Buttons
        val shuffleEnabled = if (showLocal) librarySongs.isNotEmpty() else artistPage?.artist?.shuffleEndpoint != null
        val shuffleLabel = stringResource(R.string.shuffle)

        val playEndpoint = if (!showLocal) artistPage?.artist?.playEndpoint ?: artistPage?.artist?.shuffleEndpoint else null
        val playEnabled = if (showLocal) librarySongs.isNotEmpty() else playEndpoint != null

        val isSubscribed = libraryArtist?.artist?.bookmarkedAt != null
        val subscribeContentDescription =
            stringResource(
                if (isSubscribed) R.string.subscribed else R.string.subscribe,
            )
        val subscribeBg by animateColorAsState(
            targetValue =
                if (isSubscribed) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.58f)
                },
            animationSpec = tween(220),
            label = "artist_subscribe_bg",
        )
        val subscribeFg by animateColorAsState(
            targetValue =
                if (isSubscribed) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            animationSpec = tween(220),
            label = "artist_subscribe_fg",
        )

        val radioEndpoint = artistPage?.artist?.radioEndpoint
        val radioLabel = stringResource(R.string.radio)
        val defaultArtistName = stringResource(R.string.unknown_artist)
        val queueTitle = libraryArtist?.artist?.name ?: artistName ?: defaultArtistName
        val isArtistCurrentlyPlaying =
            isPlaying &&
                activeMediaId != null &&
                (
                    (librarySongs.any { it.id == activeMediaId }) ||
                        (!artistName.isNullOrBlank() && activeArtistName.equals(artistName, ignoreCase = true))
                )

        // Luminous warm-ivory / adaptive-tint Play hero pill
        val warmIvory = Color(0xFFF6F3EC)
        val heroPlayFill = lerp(warmIvory, dominantColor, 0.12f)
        val heroPlayInk = Color(0xFF1A1816)

        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SettingsDimensions.ScreenHorizontalPadding, vertical = 8.dp)
                    .animateContentSize(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LiquidGlassIconButton(
                onClick = {
                    if (!showLocal) {
                        artistPage?.artist?.shuffleEndpoint?.let { shuffleEndpoint ->
                            playerConnection.playQueue(YouTubeQueue(shuffleEndpoint))
                        }
                    } else if (librarySongs.isNotEmpty()) {
                        val shuffledSongs = librarySongs.shuffled()
                        playerConnection.playQueue(
                            ListQueue(
                                title = queueTitle,
                                items = shuffledSongs.map { it.toMediaItem() },
                            ),
                        )
                    }
                },
                enabled = shuffleEnabled,
                size = 50.dp,
                contentDescription = shuffleLabel,
            ) { tint ->
                Icon(
                    painter = painterResource(R.drawable.shuffle),
                    contentDescription = null,
                    tint = if (shuffleEnabled) tint else tint.copy(alpha = 0.38f),
                    modifier = Modifier.size(22.dp),
                )
            }

            LiquidGlassPillButton(
                onClick = {
                    if (!showLocal) {
                        playEndpoint?.let {
                            playerConnection.playQueue(YouTubeQueue(it))
                        }
                    } else if (librarySongs.isNotEmpty()) {
                        playerConnection.playQueue(
                            ListQueue(
                                title = queueTitle,
                                items = librarySongs.map { it.toMediaItem() },
                            ),
                        )
                    }
                },
                enabled = playEnabled,
                height = 50.dp,
                containerColor = if (playEnabled) heroPlayFill else heroPlayFill.copy(alpha = 0.42f),
                contentColor = if (playEnabled) heroPlayInk else heroPlayInk.copy(alpha = 0.42f),
                ambientGlowColor = if (playEnabled) dominantColor else null,
                modifier = Modifier.weight(1f),
            ) { fg ->
                AnimatedContent(
                    targetState = isArtistCurrentlyPlaying,
                    transitionSpec = {
                        (fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.88f))
                            .togetherWith(fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.88f))
                    },
                    label = "artist_play_pill_state",
                ) { playingNow ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        if (playingNow) {
                            AnimatedEqualizer(
                                isPlaying = true,
                                color = fg,
                                height = 14.dp,
                                barWidth = 2.5.dp,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.together_playback_playing),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = fg,
                                maxLines = 1,
                            )
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.play),
                                contentDescription = null,
                                tint = fg,
                                modifier = Modifier.size(21.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.play),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = fg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = !showLocal,
                enter = fadeIn(tween(150)) + expandHorizontally(tween(150)),
                exit = fadeOut(tween(150)) + shrinkHorizontally(tween(150)),
            ) {
                LiquidGlassIconButton(
                    onClick = {
                        database.transaction {
                            val artist = libraryArtist?.artist
                            if (artist != null) {
                                update(artist.toggleLike())
                            } else {
                                artistPage?.artist?.let {
                                    insert(
                                        ArtistEntity(
                                            id = it.id,
                                            name = it.title,
                                            channelId = it.channelId,
                                            thumbnailUrl = it.thumbnail,
                                        ).toggleLike(),
                                    )
                                }
                            }
                        }
                    },
                    size = 50.dp,
                    containerColor = subscribeBg,
                    contentColor = subscribeFg,
                    borderBrush = LiquidGlassDefaults.specularRimBrush(boosted = isSubscribed),
                    modifier =
                        Modifier.semantics {
                            contentDescription = subscribeContentDescription
                            role = Role.Checkbox
                            toggleableState = ToggleableState(isSubscribed)
                        },
                ) { tint ->
                    AnimatedContent(
                        targetState = isSubscribed,
                        transitionSpec = {
                            (fadeIn(tween(160)) + scaleIn(tween(160), initialScale = 0.72f))
                                .togetherWith(fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.72f))
                        },
                        label = "artist_subscribe_icon",
                    ) { subscribed ->
                        Icon(
                            painter = painterResource(if (subscribed) R.drawable.done else R.drawable.add),
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = radioEndpoint != null,
                enter = fadeIn(tween(150)) + expandHorizontally(tween(150)),
                exit = fadeOut(tween(150)) + shrinkHorizontally(tween(150)),
            ) {
                LiquidGlassIconButton(
                    onClick = {
                        radioEndpoint?.let {
                            playerConnection.playQueue(YouTubeQueue(it))
                        }
                    },
                    size = 50.dp,
                    contentDescription = radioLabel,
                ) { tint ->
                    Icon(
                        painter = painterResource(R.drawable.radio),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = tint,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}
