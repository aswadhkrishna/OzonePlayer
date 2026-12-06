/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.player.player_0

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.LocalAnimationsDisabled
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.audiodsp.AutomixPlan
import moe.rukamori.archivetune.audiodsp.TrackAnalysisResult
import moe.rukamori.archivetune.audiodsp.TransitionPlanner
import moe.rukamori.archivetune.audiodsp.TransitionTier
import moe.rukamori.archivetune.constants.AutomixEnabledKey
import moe.rukamori.archivetune.constants.AutomixTransitionDuration
import moe.rukamori.archivetune.constants.AutomixTransitionDurationKey
import moe.rukamori.archivetune.constants.CrossfadeDurationKey
import moe.rukamori.archivetune.constants.CrossfadeEnabledKey
import moe.rukamori.archivetune.db.entities.LyricsEntity.Companion.LYRICS_NOT_FOUND
import moe.rukamori.archivetune.extensions.metadata
import moe.rukamori.archivetune.lyrics.LrcParser
import moe.rukamori.archivetune.playback.smart.TrackAnalyzer
import moe.rukamori.archivetune.ui.component.LocalThumbnail
import moe.rukamori.archivetune.ui.settings.SettingsDimensions
import moe.rukamori.archivetune.ui.state.QueueUiState
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily
import moe.rukamori.archivetune.ui.theme.ozoneGlassCard
import moe.rukamori.archivetune.utils.makeTimeString
import moe.rukamori.archivetune.utils.rememberEnumPreference
import moe.rukamori.archivetune.utils.rememberPreference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

internal data class AutoMixStudioSnapshot(
    val outgoingTitle: String,
    val outgoingArtist: String,
    val outgoingCoverUrl: String?,
    val outgoingDurationMs: Long,
    val outgoingBpm: Double?,
    val incomingTitle: String?,
    val incomingArtist: String?,
    val incomingCoverUrl: String?,
    val incomingDurationMs: Long,
    val incomingBpm: Double?,
    val plan: AutomixPlan?,
    val lyricOutroCueMs: Long?,
)

internal fun findLyricAwareOutroCueMs(
    rawLyrics: String?,
    durationMs: Long,
): Long? {
    if (rawLyrics.isNullOrBlank() || rawLyrics == LYRICS_NOT_FOUND || durationMs <= 0L) return null
    val entries =
        when {
            LrcParser.isTtml(rawLyrics) -> LrcParser.parseTtml(rawLyrics, (durationMs / 1000L).toInt())
            LrcParser.isLineSyncedLrc(rawLyrics) -> LrcParser.parseLyrics(rawLyrics, durationMs)
            else -> emptyList()
        }.filter { it.time >= 0L && it.text.isNotBlank() }
    val lastLine = entries.lastOrNull() ?: return null
    val wordTailMs =
        lastLine.words
            ?.maxOfOrNull { (it.endTime * 1000.0).toLong() }
            ?.takeIf { it > lastLine.time }
    val lineTailMs = lastLine.durationMs.takeIf { it > 0L }?.let { lastLine.time + it }
    val estimatedEndMs = wordTailMs ?: lineTailMs ?: (lastLine.time + 3_000L)
    return estimatedEndMs.coerceAtMost(durationMs)
}

internal fun buildAutoMixStudioSnapshot(
    outgoingTitle: String,
    outgoingArtist: String,
    outgoingCoverUrl: String?,
    outgoingDurationMs: Long,
    outgoingAnalysis: TrackAnalysisResult?,
    incomingTitle: String?,
    incomingArtist: String?,
    incomingCoverUrl: String?,
    incomingDurationMs: Long,
    incomingAnalysis: TrackAnalysisResult?,
    preferredDurationMs: Long?,
    rawLyrics: String?,
): AutoMixStudioSnapshot {
    val plan =
        if (outgoingDurationMs > 0L) {
            if (outgoingAnalysis != null) {
                TransitionPlanner.planSmartTransition(
                    outgoingAnalysis = outgoingAnalysis,
                    incomingAnalysis = incomingAnalysis,
                    currentDurationMs = outgoingDurationMs,
                    preferredDurationMs = preferredDurationMs,
                )
            } else {
                TransitionPlanner.planTransition(
                    currentDurationMs = outgoingDurationMs,
                    preferredDurationMs = preferredDurationMs,
                )
            }
        } else {
            null
        }
    return AutoMixStudioSnapshot(
        outgoingTitle = outgoingTitle,
        outgoingArtist = outgoingArtist,
        outgoingCoverUrl = outgoingCoverUrl,
        outgoingDurationMs = outgoingDurationMs,
        outgoingBpm = outgoingAnalysis?.bpm?.takeIf { it > 0.0 },
        incomingTitle = incomingTitle,
        incomingArtist = incomingArtist,
        incomingCoverUrl = incomingCoverUrl,
        incomingDurationMs = incomingDurationMs,
        incomingBpm = incomingAnalysis?.bpm?.takeIf { it > 0.0 },
        plan = plan,
        lyricOutroCueMs = findLyricAwareOutroCueMs(rawLyrics, outgoingDurationMs),
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AutoMixStudioSheet(
    onDismiss: () -> Unit,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    queueStateOverride: QueueUiState? = null,
) {
    val playerConnection = LocalPlayerConnection.current
    val mediaMetadata by (playerConnection?.mediaMetadata?.collectAsState() ?: remember { androidx.compose.runtime.mutableStateOf(null) })
    val isPlaying by (playerConnection?.isPlaying?.collectAsState() ?: remember { androidx.compose.runtime.mutableStateOf(false) })
    val currentLyrics by (playerConnection?.currentLyrics?.collectAsState(initial = null) ?: remember { androidx.compose.runtime.mutableStateOf(null) })
    val serviceQueueWindows by (playerConnection?.queueWindows?.collectAsState() ?: remember { androidx.compose.runtime.mutableStateOf(emptyList()) })
    val serviceWindowIndex by (playerConnection?.currentWindowIndex?.collectAsState() ?: remember { androidx.compose.runtime.mutableStateOf(-1) })
    val queueWindows = queueStateOverride?.queueWindows ?: serviceQueueWindows
    val currentIndex = queueStateOverride?.currentWindowIndex ?: serviceWindowIndex

    val (crossfadeEnabled, setCrossfadeEnabled) = rememberPreference(CrossfadeEnabledKey, defaultValue = false)
    val (crossfadeSeconds) = rememberPreference(CrossfadeDurationKey, defaultValue = 5f)
    val (automixEnabled, setAutomixEnabled) = rememberPreference(AutomixEnabledKey, defaultValue = false)
    val (transitionDuration, setTransitionDuration) =
        rememberEnumPreference(
            AutomixTransitionDurationKey,
            defaultValue = AutomixTransitionDuration.AUTO,
        )

    val nextMeta =
        remember(queueWindows, currentIndex) {
            if (currentIndex >= 0) {
                queueWindows.getOrNull(currentIndex + 1)?.mediaItem?.metadata
            } else {
                null
            }
        }
    val currentId = mediaMetadata?.id.orEmpty()
    val nextId = nextMeta?.id.orEmpty()
    val outgoingDurationMs = ((mediaMetadata?.duration ?: 0).toLong() * 1000L).coerceAtLeast(0L)
    val incomingDurationMs = ((nextMeta?.duration ?: 0).toLong() * 1000L).coerceAtLeast(0L)
    val preferredDurationMs =
        TransitionPlanner.resolvePreferredDurationMs(
            preset = transitionDuration.value,
            fallbackMs = (crossfadeSeconds * 1000f).toLong().coerceAtLeast(2_000L),
        )

    val snapshot =
        remember(
            mediaMetadata,
            nextMeta,
            currentLyrics,
            preferredDurationMs,
        ) {
            val outgoingAnalysis = currentId.takeIf { it.isNotBlank() }?.let(TrackAnalyzer::getCached)
            val incomingAnalysis = nextId.takeIf { it.isNotBlank() }?.let(TrackAnalyzer::getCached)
            val lyricsText = currentLyrics?.takeIf { it.id == currentId }?.lyrics
            buildAutoMixStudioSnapshot(
                outgoingTitle = mediaMetadata?.title ?: "",
                outgoingArtist = mediaMetadata?.artists?.joinToString(", ") { it.name }.orEmpty(),
                outgoingCoverUrl = mediaMetadata?.thumbnailUrl,
                outgoingDurationMs = outgoingDurationMs,
                outgoingAnalysis = outgoingAnalysis,
                incomingTitle = nextMeta?.title,
                incomingArtist = nextMeta?.artists?.joinToString(", ") { it.name },
                incomingCoverUrl = nextMeta?.thumbnailUrl,
                incomingDurationMs = incomingDurationMs,
                incomingAnalysis = incomingAnalysis,
                preferredDurationMs = preferredDurationMs,
                rawLyrics = lyricsText,
            )
        }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val fontFamily = LocalArchiveTuneFontFamily.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.auto_awesome),
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(22.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.automix_studio_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        fontFamily = fontFamily,
                    )
                    Text(
                        text = stringResource(R.string.automix_studio_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = crossfadeEnabled && automixEnabled,
                    onCheckedChange = { enabled ->
                        if (enabled && !crossfadeEnabled) setCrossfadeEnabled(true)
                        setAutomixEnabled(enabled)
                    },
                )
            }

            DualDeckWaveformStage(
                snapshot = snapshot,
                isPlaying = isPlaying,
                accentColor = accentColor,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StudioDeckCard(
                    label = stringResource(R.string.automix_deck_outgoing),
                    title = snapshot.outgoingTitle.ifBlank { stringResource(R.string.automix_no_track) },
                    artist = snapshot.outgoingArtist,
                    coverUrl = snapshot.outgoingCoverUrl,
                    bpm = snapshot.outgoingBpm,
                    modifier = Modifier.weight(1f),
                )
                StudioDeckCard(
                    label = stringResource(R.string.automix_deck_incoming),
                    title = snapshot.incomingTitle ?: stringResource(R.string.automix_no_next_track),
                    artist = snapshot.incomingArtist.orEmpty(),
                    coverUrl = snapshot.incomingCoverUrl,
                    bpm = snapshot.incomingBpm,
                    modifier = Modifier.weight(1f),
                )
            }

            StudioTelemetryCard(
                snapshot = snapshot,
                accentColor = accentColor,
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.automix_transition_length),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AutomixTransitionDuration.entries.forEach { preset ->
                        val labelRes =
                            when (preset) {
                                AutomixTransitionDuration.AUTO -> R.string.automix_duration_auto
                                AutomixTransitionDuration.S4 -> R.string.automix_duration_4s
                                AutomixTransitionDuration.S8 -> R.string.automix_duration_8s
                                AutomixTransitionDuration.S12 -> R.string.automix_duration_12s
                                AutomixTransitionDuration.S16 -> R.string.automix_duration_16s
                                AutomixTransitionDuration.S20 -> R.string.automix_duration_20s
                            }
                        FilterChip(
                            selected = transitionDuration == preset,
                            onClick = { setTransitionDuration(preset) },
                            label = { Text(stringResource(labelRes)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DualDeckWaveformStage(
    snapshot: AutoMixStudioSnapshot,
    isPlaying: Boolean,
    accentColor: Color,
) {
    val animationsDisabled = LocalAnimationsDisabled.current
    val infiniteTransition = rememberInfiniteTransition(label = "AutoMixWaveform")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec =
            infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
        label = "AutoMixPhase",
    )
    val effectivePhase = if (isPlaying && !animationsDisabled) phase else 0f
    val secondaryColor = MaterialTheme.colorScheme.tertiary
    val cardShape = RoundedCornerShape(SettingsDimensions.GroupCardCornerRadius)

    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .ozoneGlassCard(shape = cardShape)
                .padding(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.automix_waveform_bridge),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val tierLabel =
                    when (snapshot.plan?.tier) {
                        TransitionTier.SMART_BEATMATCH -> stringResource(R.string.automix_tier_beatmatch)
                        TransitionTier.GAPLESS -> stringResource(R.string.automix_tier_gapless)
                        TransitionTier.HARD_CUT -> stringResource(R.string.automix_tier_cut)
                        else -> stringResource(R.string.automix_tier_crossfade)
                    }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = accentColor.copy(alpha = 0.16f),
                ) {
                    Text(
                        text = tierLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            Canvas(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(68.dp),
            ) {
                val bars = 36
                val step = size.width / bars
                val barW = (step * 0.56f).coerceAtLeast(2.dp.toPx())
                val centerY = size.height / 2f
                for (i in 0 until bars) {
                    val xNorm = i.toFloat() / (bars - 1)
                    val outFade = (1f - ((xNorm - 0.35f) / 0.55f).coerceIn(0f, 1f))
                    val inFade = ((xNorm - 0.15f) / 0.55f).coerceIn(0f, 1f)
                    val outWave = 0.28f + 0.65f * abs(sin(effectivePhase + i * 0.45f)) * outFade
                    val inWave = 0.22f + 0.65f * abs(sin(effectivePhase * 1.15f + i * 0.55f + 1.2f)) * inFade

                    val outH = (centerY * 0.85f * outWave).coerceAtLeast(3.dp.toPx())
                    val inH = (centerY * 0.85f * inWave).coerceAtLeast(3.dp.toPx())
                    val x = i * step + (step - barW) / 2f

                    drawRoundRect(
                        color = accentColor.copy(alpha = 0.35f + 0.55f * outFade),
                        topLeft = Offset(x, centerY - outH),
                        size = Size(barW, outH),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                    )
                    drawRoundRect(
                        color = secondaryColor.copy(alpha = 0.30f + 0.55f * inFade),
                        topLeft = Offset(x, centerY + 1.5.dp.toPx()),
                        size = Size(barW, inH),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                    )
                }
            }
        }
    }
}

@Composable
private fun StudioDeckCard(
    label: String,
    title: String,
    artist: String,
    coverUrl: String?,
    bpm: Double?,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(SettingsDimensions.GroupCardCornerRadius)
    Box(
        modifier =
            modifier
                .clip(shape)
                .ozoneGlassCard(shape = shape)
                .padding(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = bpm?.let { "${it.roundToInt()} BPM" } ?: "-- BPM",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LocalThumbnail(
                    thumbnailUrl = coverUrl,
                    isActive = false,
                    isPlaying = false,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.size(40.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (artist.isNotBlank()) {
                        Text(
                            text = artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioTelemetryCard(
    snapshot: AutoMixStudioSnapshot,
    accentColor: Color,
) {
    val shape = RoundedCornerShape(SettingsDimensions.GroupCardCornerRadius)
    val plan = snapshot.plan
    val bassSwapText =
        if (plan?.enableBassSwap == true) {
            stringResource(R.string.automix_bass_exchange_on)
        } else {
            stringResource(R.string.automix_bass_exchange_off)
        }
    val cueText =
        snapshot.lyricOutroCueMs?.let { cueMs ->
            val mixOutMs =
                plan?.triggerAtMs
                    ?: (snapshot.outgoingDurationMs - (plan?.triggerOffsetMs ?: 0L)).coerceAtLeast(0L)
            val status =
                if (mixOutMs >= cueMs) {
                    stringResource(R.string.automix_lyric_cue_clear)
                } else {
                    stringResource(R.string.automix_lyric_cue_overlap)
                }
            "${makeTimeString(cueMs)} · $status"
        } ?: stringResource(R.string.automix_lyric_cue_unavailable)

    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .ozoneGlassCard(shape = shape)
                .padding(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TelemetryLine(
                label = stringResource(R.string.automix_planned_fade),
                value = plan?.let { "${(it.durationMs / 1000.0).let { s -> String.format("%.1fs", s) }} · $bassSwapText" } ?: "--",
                valueColor = accentColor,
            )
            TelemetryLine(
                label = stringResource(R.string.automix_lyric_cue_label),
                value = cueText,
            )
            if (plan != null && abs(plan.incomingTempoRatio - 1.0f) > 0.005f) {
                TelemetryLine(
                    label = stringResource(R.string.automix_tempo_align),
                    value = String.format("%.2fx", plan.incomingTempoRatio),
                )
            }
        }
    }
}

@Composable
private fun TelemetryLine(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.size(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
