/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.component.lyrics

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import com.mocharealm.accompanist.lyrics.core.model.SyncedLyrics
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.KaraokeLyricsView
import moe.rukamori.archivetune.constants.LyricsAnimationStyle
import moe.rukamori.archivetune.constants.PolarityCutSoftModeKey
import moe.rukamori.archivetune.db.entities.LyricsEntity.Companion.LYRICS_NOT_FOUND
import moe.rukamori.archivetune.lyrics.LyricsRomanizationPreferences
import moe.rukamori.archivetune.utils.rememberPreference

@Composable
internal fun LyricsDisplayView(
    lyrics: String?,
    isSynced: Boolean,
    syncedLyrics: SyncedLyrics,
    plainLyrics: PlainLyrics,
    listState: LazyListState,
    selectedLineKeySet: Set<String>,
    textColor: Color,
    normalTextStyle: TextStyle,
    accompanimentTextStyle: TextStyle,
    phoneticTextStyle: TextStyle,
    lyricsLineBlur: Boolean,
    isReadyToParse: Boolean,
    showTranslations: Boolean,
    romanizationPreferences: LyricsRomanizationPreferences,
    lyricsSessionKey: Pair<String, String?>,
    syncedLyricsRenderVersion: Int,
    lyricsTextSize: Float,
    lyricsLineSpacing: Float,
    lyricsStyle: LyricsAnimationStyle,
    timingState: LyricsTimingState,
    onPlainLineClicked: (String) -> Unit,
    onPlainLinePressed: (String) -> Unit,
    onKaraokeLineClicked: (ISyncedLine) -> Unit,
    onKaraokeLinePressed: (ISyncedLine) -> Unit,
    modifier: Modifier = Modifier,
    songTitle: String = "",
    songArtist: String = "",
    onRetry: (() -> Unit)? = null,
    cardCornerRadius: Dp = 0.dp,
    isPlaying: Boolean = true,
    accentColorOverride: Color? = null,
) {
    Box(
        contentAlignment = Alignment.TopCenter,
        modifier =
            modifier
                .fillMaxSize()
                .then(
                    if ((lyricsStyle == LyricsAnimationStyle.TYPE_GARDEN ||
                            lyricsStyle == LyricsAnimationStyle.CONSTELLATION ||
                            lyricsStyle == LyricsAnimationStyle.KINETIC_3D ||
                            lyricsStyle == LyricsAnimationStyle.POLARITY_CUT) && isSynced
                    ) {
                        Modifier
                    } else {
                        Modifier.padding(bottom = 12.dp)
                    },
                ),
    ) {
        when {
            lyrics == LYRICS_NOT_FOUND -> {
                SignatureLyricsCard(
                    title = songTitle,
                    artist = songArtist,
                    isLoading = false,
                    textColor = textColor,
                    onRetry = onRetry,
                )
            }

            lyrics == null -> {
                SignatureLyricsCard(
                    title = songTitle,
                    artist = songArtist,
                    isLoading = true,
                    textColor = textColor,
                )
            }

            isSynced && syncedLyrics.lines.isEmpty() -> {
                SignatureLyricsCard(
                    title = songTitle,
                    artist = songArtist,
                    isLoading = false,
                    textColor = textColor,
                    onRetry = onRetry,
                )
            }

            !isSynced && plainLyrics.items.isEmpty() -> {
                SignatureLyricsCard(
                    title = songTitle,
                    artist = songArtist,
                    isLoading = false,
                    textColor = textColor,
                    onRetry = onRetry,
                )
            }

            !isSynced -> {
                if (lyricsStyle == LyricsAnimationStyle.BOOK_HIGHLIGHT) {
                    Box(modifier = Modifier.fillMaxSize().background(Color(0xFFECEFF3))) {
                        PlainLyricsView(
                            lines = plainLyrics,
                            listState = listState,
                            selectedLineKeys = selectedLineKeySet,
                            textColor = Color(0xFF14181F),
                            textStyle =
                                TextStyle(
                                    fontFamily = FontFamily.Serif,
                                    fontSize = 27.sp,
                                    lineHeight = 38.sp,
                                    color = Color(0xFF232730),
                                ),
                            onLineClicked = onPlainLineClicked,
                            onLinePressed = onPlainLinePressed,
                            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                        )
                    }
                } else if (lyricsStyle == LyricsAnimationStyle.POLARITY_CUT) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .then(
                                    if (cardCornerRadius > 0.dp) {
                                        Modifier.clip(RoundedCornerShape(cardCornerRadius))
                                    } else {
                                        Modifier
                                    },
                                )
                                .background(PolarityBlackBg),
                    ) {
                        PlainLyricsView(
                            lines = plainLyrics,
                            listState = listState,
                            selectedLineKeys = selectedLineKeySet,
                            textColor = PolarityBlackInk,
                            textStyle =
                                TextStyle(
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 24.sp,
                                    lineHeight = 34.sp,
                                    color = PolarityBlackInk,
                                ),
                            onLineClicked = onPlainLineClicked,
                            onLinePressed = onPlainLinePressed,
                            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                        )
                    }
                } else if (lyricsStyle == LyricsAnimationStyle.KINETIC_3D) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .then(
                                    if (cardCornerRadius > 0.dp) {
                                        Modifier.clip(RoundedCornerShape(cardCornerRadius))
                                    } else {
                                        Modifier
                                    },
                                )
                                .background(Kinetic3DBgBlack),
                    ) {
                        PlainLyricsView(
                            lines = plainLyrics,
                            listState = listState,
                            selectedLineKeys = selectedLineKeySet,
                            textColor = Kinetic3DTextWhite,
                            textStyle =
                                TextStyle(
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 24.sp,
                                    lineHeight = 34.sp,
                                    color = Kinetic3DTextWhite,
                                ),
                            onLineClicked = onPlainLineClicked,
                            onLinePressed = onPlainLinePressed,
                            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                        )
                    }
                } else if (lyricsStyle == LyricsAnimationStyle.CONSTELLATION) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .then(
                                    if (cardCornerRadius > 0.dp) {
                                        Modifier.clip(RoundedCornerShape(cardCornerRadius))
                                    } else {
                                        Modifier
                                    },
                                )
                                .background(ConstellationBgBottom),
                    ) {
                        PlainLyricsView(
                            lines = plainLyrics,
                            listState = listState,
                            selectedLineKeys = selectedLineKeySet,
                            textColor = ConstellationTextWhite,
                            textStyle =
                                TextStyle(
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 24.sp,
                                    lineHeight = 34.sp,
                                    color = ConstellationTextWhite,
                                ),
                            onLineClicked = onPlainLineClicked,
                            onLinePressed = onPlainLinePressed,
                            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                        )
                    }
                } else if (lyricsStyle == LyricsAnimationStyle.TYPE_GARDEN) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .then(
                                    if (cardCornerRadius > 0.dp) {
                                        Modifier.clip(RoundedCornerShape(cardCornerRadius))
                                    } else {
                                        Modifier
                                    },
                                )
                                .background(Color(0xFF140A1F)),
                    ) {
                        PlainLyricsView(
                            lines = plainLyrics,
                            listState = listState,
                            selectedLineKeys = selectedLineKeySet,
                            textColor = Color.White,
                            textStyle =
                                TextStyle(
                                    fontFamily = FontFamily.Serif,
                                    fontSize = 27.sp,
                                    lineHeight = 38.sp,
                                    color = Color.White,
                                ),
                            onLineClicked = onPlainLineClicked,
                            onLinePressed = onPlainLinePressed,
                            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                        )
                    }
                } else {
                    PlainLyricsView(
                        lines = plainLyrics,
                        listState = listState,
                        selectedLineKeys = selectedLineKeySet,
                        textColor = textColor,
                        textStyle = normalTextStyle,
                        onLineClicked = onPlainLineClicked,
                        onLinePressed = onPlainLinePressed,
                        modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                    )
                }
            }

            else -> {
                BoxWithConstraints(
                    modifier = Modifier.fillMaxSize().nestedScroll(timingState.nestedScrollConnection),
                ) {
                    val lyricsViewportOffset = remember(maxHeight) { maxHeight * 0.32f }

                    key(lyricsSessionKey, syncedLyricsRenderVersion, lyricsTextSize, lyricsLineSpacing, lyricsStyle) {
                        if (lyricsStyle == LyricsAnimationStyle.BOOK_HIGHLIGHT) {
                            BookHighlightLyricsView(
                                lines = syncedLyrics.lines,
                                playbackPosition = timingState.playbackSyncPosition,
                                onLineClicked = onKaraokeLineClicked,
                                onLinePressed = onKaraokeLinePressed,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else if (lyricsStyle == LyricsAnimationStyle.Z_AXIS_TUNNEL) {
                            ZAxisTunnelLyricsView(
                                lines = syncedLyrics.lines,
                                playbackPosition = timingState.playbackSyncPosition,
                                onLineClicked = onKaraokeLineClicked,
                                onLinePressed = onKaraokeLinePressed,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else if (lyricsStyle == LyricsAnimationStyle.OLED_AMBIENT_AURA) {
                            OledAmbientAuraLyricsView(
                                lines = syncedLyrics.lines,
                                playbackPosition = timingState.playbackSyncPosition,
                                onLineClicked = onKaraokeLineClicked,
                                onLinePressed = onKaraokeLinePressed,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else if (lyricsStyle == LyricsAnimationStyle.ACID_POP_DUOTONE) {
                            AcidPopDuotoneLyricsView(
                                lines = syncedLyrics.lines,
                                playbackPosition = timingState.playbackSyncPosition,
                                onLineClicked = onKaraokeLineClicked,
                                onLinePressed = onKaraokeLinePressed,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else if (lyricsStyle == LyricsAnimationStyle.EDITORIAL_SWISS) {
                            EditorialSwissLyricsView(
                                lines = syncedLyrics.lines,
                                playbackPosition = timingState.playbackSyncPosition,
                                onLineClicked = onKaraokeLineClicked,
                                onLinePressed = onKaraokeLinePressed,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else if (lyricsStyle == LyricsAnimationStyle.POLARITY_CUT) {
                            val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                            val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                            val softPolarity by rememberPreference(PolarityCutSoftModeKey, defaultValue = false)
                            val albumAccent = accentColorOverride
                            var isLightSurface by remember { mutableStateOf(false) }
                            val view = LocalView.current
                            DisposableEffect(view, isLightSurface) {
                                val window = (view.context as? Activity)?.window
                                val controller = if (window != null) WindowCompat.getInsetsController(window, view) else null
                                val prevLightStatus = controller?.isAppearanceLightStatusBars
                                if (controller != null) {
                                    controller.isAppearanceLightStatusBars = isLightSurface
                                }
                                onDispose {
                                    if (controller != null && prevLightStatus != null) {
                                        controller.isAppearanceLightStatusBars = prevLightStatus
                                    }
                                }
                            }
                            PolarityCutLyricsView(
                                lines = syncedLyrics.lines,
                                playbackPosition = timingState.playbackSyncPosition,
                                isPlaying = isPlaying,
                                accentColor = albumAccent,
                                songTitle = songTitle,
                                softPolarityEnabled = softPolarity,
                                onLineClicked = onKaraokeLineClicked,
                                onLinePressed = onKaraokeLinePressed,
                                cardCornerRadius = cardCornerRadius,
                                safeTopPadding = 104.dp + statusTop,
                                safeBottomPadding = 196.dp + navBottom,
                                onSurfaceLightChanged = { isLightSurface = it },
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else if (lyricsStyle == LyricsAnimationStyle.KINETIC_3D) {
                            val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                            val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                            Kinetic3DLyricsView(
                                lines = syncedLyrics.lines,
                                playbackPosition = timingState.playbackSyncPosition,
                                isPlaying = isPlaying,
                                onLineClicked = onKaraokeLineClicked,
                                onLinePressed = onKaraokeLinePressed,
                                cardCornerRadius = cardCornerRadius,
                                safeTopPadding = 104.dp + statusTop,
                                safeBottomPadding = 196.dp + navBottom,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else if (lyricsStyle == LyricsAnimationStyle.CONSTELLATION) {
                            val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                            val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                            ConstellationLyricsView(
                                lines = syncedLyrics.lines,
                                playbackPosition = timingState.playbackSyncPosition,
                                isPlaying = isPlaying,
                                onLineClicked = onKaraokeLineClicked,
                                onLinePressed = onKaraokeLinePressed,
                                cardCornerRadius = cardCornerRadius,
                                safeTopPadding = 104.dp + statusTop,
                                safeBottomPadding = 196.dp + navBottom,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else if (lyricsStyle == LyricsAnimationStyle.TYPE_GARDEN) {
                            TypeGardenLyricsView(
                                lines = syncedLyrics.lines,
                                playbackPosition = timingState.playbackSyncPosition,
                                isPlaying = isPlaying,
                                onLineClicked = onKaraokeLineClicked,
                                onLinePressed = onKaraokeLinePressed,
                                cardCornerRadius = cardCornerRadius,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            KaraokeLyricsView(
                                listState = listState,
                                lyrics = syncedLyrics,
                                currentPosition = timingState.playbackSyncPosition,
                                onLineClicked = onKaraokeLineClicked,
                                onLinePressed = onKaraokeLinePressed,
                                textColor = textColor,
                                normalLineTextStyle = normalTextStyle,
                                accompanimentLineTextStyle = accompanimentTextStyle,
                                phoneticTextStyle = phoneticTextStyle,
                                blendMode = BlendMode.SrcOver,
                                useBlurEffect = lyricsLineBlur && isReadyToParse,
                                showTranslation = showTranslations,
                                showPhonetic = romanizationPreferences.isEnabled,
                                offset = lyricsViewportOffset,
                                keepAliveZone = 72.dp,
                                modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
