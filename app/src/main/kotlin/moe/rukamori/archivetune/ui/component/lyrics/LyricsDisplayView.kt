/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.component.lyrics

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import com.mocharealm.accompanist.lyrics.core.model.SyncedLyrics
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.KaraokeLyricsView
import android.os.SystemClock
import kotlin.math.exp
import kotlinx.coroutines.delay
import moe.rukamori.archivetune.LocalAnimationsDisabled
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.BeatGlitchLyricsKey
import moe.rukamori.archivetune.constants.InstrumentalVisualMode
import moe.rukamori.archivetune.constants.InstrumentalVisualModeKey
import moe.rukamori.archivetune.constants.KineticLyricsScriptMode
import moe.rukamori.archivetune.constants.KineticLyricsScriptModeKey
import moe.rukamori.archivetune.constants.LyricsAnimationStyle
import moe.rukamori.archivetune.constants.PolarityCutSoftModeKey
import moe.rukamori.archivetune.db.entities.LyricsEntity.Companion.LYRICS_NOT_FOUND
import moe.rukamori.archivetune.lyrics.LyricsRomanizationPreferences
import moe.rukamori.archivetune.playback.OzoneAudioEnergyBus
import moe.rukamori.archivetune.utils.rememberEnumPreference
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
    artworkUrl: String? = null,
    onRetry: (() -> Unit)? = null,
    cardCornerRadius: Dp = 0.dp,
    isPlaying: Boolean = true,
    accentColorOverride: Color? = null,
    isInlineOverlay: Boolean = false,
    isLoadingLyrics: Boolean = false,
) {
    Box(
        contentAlignment = Alignment.TopCenter,
        modifier =
            modifier
                .fillMaxSize()
                .then(
                    if ((lyricsStyle == LyricsAnimationStyle.TYPE_GARDEN ||
                            lyricsStyle == LyricsAnimationStyle.SAKURA_GARDEN ||
                            lyricsStyle == LyricsAnimationStyle.SONIC_GLITCH ||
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
            isLoadingLyrics -> {
                SignatureLyricsCard(
                    title = songTitle,
                    artist = songArtist,
                    isLoading = true,
                    textColor = textColor,
                )
            }

            lyrics == null ||
                lyrics == LYRICS_NOT_FOUND ||
                (isSynced && syncedLyrics.lines.isEmpty()) ||
                (!isSynced && plainLyrics.items.isEmpty()) -> {
                val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                val primaryAccent = accentColorOverride
                val (selectedMode, setSelectedMode) =
                    rememberEnumPreference(InstrumentalVisualModeKey, InstrumentalVisualMode.AUTO)
                var isChromeVisible by remember { mutableStateOf(true) }
                var interactionNonce by remember { mutableIntStateOf(0) }
                val view = LocalView.current

                // Dark status bar icons while full-bleed Non-Lyrics Sanctuary is active.
                DisposableEffect(view) {
                    val window = (view.context as? Activity)?.window
                    val controller = if (window != null) WindowCompat.getInsetsController(window, view) else null
                    val prevLightStatus = controller?.isAppearanceLightStatusBars
                    if (controller != null) {
                        controller.isAppearanceLightStatusBars = false
                    }
                    onDispose {
                        if (controller != null && prevLightStatus != null) {
                            controller.isAppearanceLightStatusBars = prevLightStatus
                        }
                    }
                }

                // 2.5-second auto-hide while playing in both inline and full-screen modes.
                LaunchedEffect(isPlaying, isChromeVisible, interactionNonce) {
                    if (isPlaying && isChromeVisible) {
                        delay(2500L)
                        isChromeVisible = false
                    }
                }
                LaunchedEffect(isPlaying) {
                    if (!isPlaying) isChromeVisible = true
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    InstrumentalSanctuaryView(
                        isPlaying = isPlaying,
                        selectedMode = selectedMode,
                        songTitle = songTitle,
                        artworkUrl = artworkUrl,
                        primaryAccent = primaryAccent,
                        cardCornerRadius = cardCornerRadius,
                        safeTopPadding = 104.dp + statusTop,
                        safeBottomPadding = 158.dp + navBottom,
                        onToggleUiChrome = {
                            isChromeVisible = !isChromeVisible
                            interactionNonce++
                        },
                        modifier = Modifier.fillMaxSize(),
                    )

                    AnimatedVisibility(
                        visible = isChromeVisible,
                        enter = fadeIn(tween(durationMillis = 220, easing = FastOutSlowInEasing)),
                        exit = fadeOut(tween(durationMillis = 700, easing = FastOutSlowInEasing)),
                        modifier =
                            Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = if (isInlineOverlay) 14.dp else 172.dp + navBottom),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (onRetry != null) {
                                Text(
                                    text = stringResource(R.string.instrumental_search_lyrics),
                                    color = Color.White.copy(alpha = 0.90f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier =
                                        Modifier
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.56f))
                                            .border(1.dp, Color.White.copy(alpha = 0.20f), CircleShape)
                                            .clickable {
                                                interactionNonce++
                                                onRetry()
                                            }
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                            val modeLabel =
                                when (selectedMode) {
                                    InstrumentalVisualMode.AUTO -> stringResource(R.string.instrumental_mode_auto)
                                    InstrumentalVisualMode.EVENT_HORIZON -> stringResource(R.string.instrumental_mode_space)
                                    InstrumentalVisualMode.SONIC_IMPACT -> stringResource(R.string.instrumental_mode_impact)
                                }
                            Text(
                                text = modeLabel,
                                color = Color.White.copy(alpha = 0.90f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier =
                                    Modifier
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.56f))
                                        .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                                        .clickable {
                                            interactionNonce++
                                            val next =
                                                when (selectedMode) {
                                                    InstrumentalVisualMode.AUTO -> InstrumentalVisualMode.EVENT_HORIZON
                                                    InstrumentalVisualMode.EVENT_HORIZON -> InstrumentalVisualMode.SONIC_IMPACT
                                                    InstrumentalVisualMode.SONIC_IMPACT -> InstrumentalVisualMode.AUTO
                                                }
                                            setSelectedMode(next)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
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
                } else if (lyricsStyle == LyricsAnimationStyle.SAKURA_GARDEN) {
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
                                .background(SakuraDefaultBgBottom),
                    ) {
                        PlainLyricsView(
                            lines = plainLyrics,
                            listState = listState,
                            selectedLineKeys = selectedLineKeySet,
                            textColor = SakuraDefaultTextInk,
                            textStyle =
                                TextStyle(
                                    fontFamily = FontFamily.Serif,
                                    fontSize = 25.sp,
                                    lineHeight = 36.sp,
                                    color = SakuraDefaultTextInk,
                                ),
                            onLineClicked = onPlainLineClicked,
                            onLinePressed = onPlainLinePressed,
                            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                        )
                    }
                } else if (lyricsStyle == LyricsAnimationStyle.SONIC_GLITCH) {
                    val animationsDisabled = LocalAnimationsDisabled.current
                    val isBluetoothOutput = rememberIsBluetoothAudioOutput()
                    var plainGlitchPower by remember { mutableFloatStateOf(0f) }
                    var plainBeatImpact by remember { mutableFloatStateOf(0f) }
                    var plainGlitchTick by remember { mutableIntStateOf(0) }
                    var plainRecoilSign by remember { mutableFloatStateOf(1f) }
                    val tapActive = isPlaying && !animationsDisabled
                    DisposableEffect(tapActive) {
                        if (tapActive) OzoneAudioEnergyBus.acquireVisualizerTap()
                        onDispose { if (tapActive) OzoneAudioEnergyBus.releaseVisualizerTap() }
                    }
                    LaunchedEffect(tapActive, isBluetoothOutput) {
                        if (!tapActive) {
                            plainGlitchPower = 0f
                            plainBeatImpact = 0f
                            return@LaunchedEffect
                        }
                        var lastKick = 0L
                        var kickPunch = 0f
                        var lastStepMs = 0L
                        var lastNanos = 0L
                        while (true) {
                            withFrameNanos { frameNanos ->
                                val dt =
                                    if (lastNanos == 0L) 0.016f
                                    else ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                                lastNanos = frameNanos
                                val nowMs = SystemClock.elapsedRealtime()
                                val snap = OzoneAudioEnergyBus.readSnapshot(nowMs, isBluetoothOutput)
                                if (snap.isLive) {
                                    if (snap.kickCounter > lastKick) {
                                        lastKick = snap.kickCounter
                                        kickPunch = maxOf(kickPunch, snap.kickStrength)
                                        plainRecoilSign = -plainRecoilSign
                                    } else if (snap.kickCounter < lastKick) {
                                        lastKick = snap.kickCounter
                                    }
                                    val impact =
                                        maxOf(kickPunch, snap.bassDrive * 0.85f + snap.bassTransient * 0.45f)
                                            .coerceIn(0f, 1f)
                                    plainBeatImpact = impact
                                    plainGlitchPower = computeBeatGlitchPower(impact, snap.highTransient)
                                    if (plainGlitchPower > 0.06f && (nowMs - lastStepMs) >= 34L) {
                                        lastStepMs = nowMs
                                        plainGlitchTick++
                                    }
                                } else {
                                    plainBeatImpact *= exp(-dt * 9f)
                                    plainGlitchPower *= exp(-dt * 11f)
                                }
                                kickPunch *= exp(-dt * 11f)
                            }
                        }
                    }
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
                                .background(Color.Black),
                    ) {
                        PlainLyricsView(
                            lines = plainLyrics,
                            listState = listState,
                            selectedLineKeys = selectedLineKeySet,
                            textColor = Color(0xFFF4F5F7),
                            textStyle =
                                TextStyle(
                                    fontFamily = FontFamily.SansSerif,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 24.sp,
                                    lineHeight = 34.sp,
                                    color = Color(0xFFF4F5F7),
                                ),
                            onLineClicked = onPlainLineClicked,
                            onLinePressed = onPlainLinePressed,
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 4.dp)
                                    .beatGlitchEffect(
                                        glitchPower = plainGlitchPower,
                                        beatImpact = plainBeatImpact,
                                        recoilSign = plainRecoilSign,
                                        glitchTick = plainGlitchTick,
                                    ),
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
                    val isKineticMode =
                        lyricsStyle == LyricsAnimationStyle.BOOK_HIGHLIGHT ||
                            lyricsStyle == LyricsAnimationStyle.POLARITY_CUT ||
                            lyricsStyle == LyricsAnimationStyle.KINETIC_3D ||
                            lyricsStyle == LyricsAnimationStyle.CONSTELLATION ||
                            lyricsStyle == LyricsAnimationStyle.TYPE_GARDEN ||
                            lyricsStyle == LyricsAnimationStyle.SAKURA_GARDEN ||
                            lyricsStyle == LyricsAnimationStyle.SONIC_GLITCH
                    val (preferredScriptMode, setPreferredScriptMode) =
                        rememberEnumPreference(KineticLyricsScriptModeKey, KineticLyricsScriptMode.ORIGINAL)
                    val availableScriptModes =
                        remember(syncedLyrics.lines, syncedLyricsRenderVersion) {
                            if (isKineticMode) detectAvailableKineticScriptModes(syncedLyrics.lines)
                            else listOf(KineticLyricsScriptMode.ORIGINAL)
                        }
                    val effectiveScriptMode =
                        remember(preferredScriptMode, availableScriptModes) {
                            resolveEffectiveKineticScriptMode(preferredScriptMode, availableScriptModes)
                        }
                    val resolvedKineticLines =
                        remember(syncedLyrics.lines, syncedLyricsRenderVersion, effectiveScriptMode, isKineticMode) {
                            if (isKineticMode) resolveKineticLines(syncedLyrics.lines, effectiveScriptMode)
                            else syncedLyrics.lines
                        }
                    val showScriptSwitcher = isKineticMode && availableScriptModes.size > 1

                    key(lyricsSessionKey, syncedLyricsRenderVersion, lyricsTextSize, lyricsLineSpacing, lyricsStyle, effectiveScriptMode) {
                        if (lyricsStyle == LyricsAnimationStyle.BOOK_HIGHLIGHT) {
                            BookHighlightLyricsView(
                                lines = resolvedKineticLines,
                                playbackPosition = timingState.playbackSyncPosition,
                                onLineClicked = onKaraokeLineClicked,
                                onLinePressed = onKaraokeLinePressed,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else if (lyricsStyle == LyricsAnimationStyle.Z_AXIS_TUNNEL) {
                            ZAxisTunnelLyricsView(
                                lines = resolvedKineticLines,
                                playbackPosition = timingState.playbackSyncPosition,
                                onLineClicked = onKaraokeLineClicked,
                                onLinePressed = onKaraokeLinePressed,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else if (lyricsStyle == LyricsAnimationStyle.OLED_AMBIENT_AURA) {
                            OledAmbientAuraLyricsView(
                                lines = resolvedKineticLines,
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
                                lines = resolvedKineticLines,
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
                                lines = resolvedKineticLines,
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
                                lines = resolvedKineticLines,
                                playbackPosition = timingState.playbackSyncPosition,
                                isPlaying = isPlaying,
                                onLineClicked = onKaraokeLineClicked,
                                onLinePressed = onKaraokeLinePressed,
                                cardCornerRadius = cardCornerRadius,
                                safeTopPadding = 104.dp + statusTop,
                                safeBottomPadding = 196.dp + navBottom,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else if (lyricsStyle == LyricsAnimationStyle.SONIC_GLITCH) {
                            val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                            val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                            SonicGlitchLyricsView(
                                lines = resolvedKineticLines,
                                playbackPosition = timingState.playbackSyncPosition,
                                isPlaying = isPlaying,
                                artworkUrl = artworkUrl,
                                accentColor = accentColorOverride,
                                onLineClicked = onKaraokeLineClicked,
                                onLinePressed = onKaraokeLinePressed,
                                cardCornerRadius = cardCornerRadius,
                                safeTopPadding = if (isInlineOverlay) 0.dp else 104.dp + statusTop,
                                safeBottomPadding = if (isInlineOverlay) 0.dp else 168.dp + navBottom,
                                isInline = isInlineOverlay,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else if (lyricsStyle == LyricsAnimationStyle.SAKURA_GARDEN) {
                            val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                            val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                            SakuraGardenLyricsView(
                                lines = resolvedKineticLines,
                                playbackPosition = timingState.playbackSyncPosition,
                                isPlaying = isPlaying,
                                accentColor = accentColorOverride,
                                onLineClicked = onKaraokeLineClicked,
                                onLinePressed = onKaraokeLinePressed,
                                cardCornerRadius = cardCornerRadius,
                                safeTopPadding = if (isInlineOverlay) 0.dp else 104.dp + statusTop,
                                safeBottomPadding = if (isInlineOverlay) 0.dp else 168.dp + navBottom,
                                isInline = isInlineOverlay,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else if (lyricsStyle == LyricsAnimationStyle.TYPE_GARDEN) {
                            TypeGardenLyricsView(
                                lines = resolvedKineticLines,
                                playbackPosition = timingState.playbackSyncPosition,
                                isPlaying = isPlaying,
                                onLineClicked = onKaraokeLineClicked,
                                onLinePressed = onKaraokeLinePressed,
                                cardCornerRadius = cardCornerRadius,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            // Automatic smart-gated Beat-Reactive Glitch for Standard Lyrics on beat-heavy tracks.
                            val beatGlitchEnabled by rememberPreference(BeatGlitchLyricsKey, defaultValue = true)
                            val animationsDisabled = LocalAnimationsDisabled.current
                            val isBluetoothOutput = rememberIsBluetoothAudioOutput()
                            var stdGlitchPower by remember { mutableFloatStateOf(0f) }
                            var stdBeatImpact by remember { mutableFloatStateOf(0f) }
                            var stdGlitchTick by remember { mutableIntStateOf(0) }
                            var stdRecoilSign by remember { mutableFloatStateOf(1f) }
                            val tapActive = beatGlitchEnabled && isPlaying && !animationsDisabled
                            DisposableEffect(tapActive) {
                                if (tapActive) {
                                    OzoneAudioEnergyBus.acquireVisualizerTap()
                                }
                                onDispose {
                                    if (tapActive) {
                                        OzoneAudioEnergyBus.releaseVisualizerTap()
                                    }
                                }
                            }
                            LaunchedEffect(tapActive, isBluetoothOutput) {
                                if (!tapActive) {
                                    stdGlitchPower = 0f
                                    stdBeatImpact = 0f
                                    return@LaunchedEffect
                                }
                                var lastKick = 0L
                                var kickPunch = 0f
                                var lastStepMs = 0L
                                var lastNanos = 0L
                                while (true) {
                                    withFrameNanos { frameNanos ->
                                        val dt = if (lastNanos == 0L) 0.016f else ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                                        lastNanos = frameNanos
                                        val nowMs = SystemClock.elapsedRealtime()
                                        val snap = OzoneAudioEnergyBus.readSnapshot(nowMs, isBluetoothOutput)
                                        // Calm-song protection gate: stays 0f on calm tracks, opens smoothly on beat-driven tracks.
                                        val gate = ((snap.punchRatio - 0.24f) / 0.20f).coerceIn(0f, 1f)
                                        if (snap.isLive && gate > 0.01f) {
                                            if (snap.kickCounter > lastKick) {
                                                lastKick = snap.kickCounter
                                                kickPunch = maxOf(kickPunch, snap.kickStrength)
                                                stdRecoilSign = -stdRecoilSign
                                            } else if (snap.kickCounter < lastKick) {
                                                lastKick = snap.kickCounter
                                            }
                                            val impact = maxOf(kickPunch, snap.bassDrive * 0.85f + snap.bassTransient * 0.45f) * gate
                                            stdBeatImpact = impact.coerceIn(0f, 1f)
                                            stdGlitchPower = computeBeatGlitchPower(impact, snap.highTransient * gate)
                                            if (stdGlitchPower > 0.06f && (nowMs - lastStepMs) >= 34L) {
                                                lastStepMs = nowMs
                                                stdGlitchTick++
                                            }
                                        } else {
                                            stdBeatImpact *= exp(-dt * 9f)
                                            stdGlitchPower *= exp(-dt * 11f)
                                        }
                                        kickPunch *= exp(-dt * 11f)
                                    }
                                }
                            }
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
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 4.dp)
                                        .beatGlitchEffect(
                                            glitchPower = stdGlitchPower * 0.85f,
                                            beatImpact = stdBeatImpact * 0.72f,
                                            recoilSign = stdRecoilSign,
                                            glitchTick = stdGlitchTick,
                                        ),
                            )
                        }
                    }

                    // Publish switcher availability to PlayerMetadata (beside Like) for inline
                    // mode, or LyricsHeader (beside More) for full-screen mode — zero overlay
                    // pill inside the kinetic lyrics canvas itself.
                    val switcherSnapshot =
                        if (showScriptSwitcher) {
                            KineticScriptSwitcherSnapshot(
                                activeMode = effectiveScriptMode,
                                accentColor = accentColorOverride,
                                onCycle = {
                                    val idx = availableScriptModes.indexOf(effectiveScriptMode).coerceAtLeast(0)
                                    val next = availableScriptModes[(idx + 1) % availableScriptModes.size]
                                    setPreferredScriptMode(next)
                                },
                            )
                        } else {
                            null
                        }
                    SideEffect {
                        if (isInlineOverlay) {
                            KineticScriptSwitcherBridge.inlineSnapshot = switcherSnapshot
                        } else {
                            KineticScriptSwitcherBridge.fullscreenSnapshot = switcherSnapshot
                        }
                    }
                    DisposableEffect(isInlineOverlay) {
                        onDispose {
                            if (isInlineOverlay) {
                                KineticScriptSwitcherBridge.inlineSnapshot = null
                            } else {
                                KineticScriptSwitcherBridge.fullscreenSnapshot = null
                            }
                        }
                    }
                }
            }
        }
    }
}
