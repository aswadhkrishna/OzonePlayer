/*
 * Ozone Player (2026)
 * Audio Signal Path Telemetry Dialog
 * GNU General Public License v3.0
 */

package moe.rukamori.archivetune.ui.menu

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.designsystem.R as DesignR
import moe.rukamori.archivetune.playback.dsp.BitPerfectUsbController
import moe.rukamori.archivetune.playback.dsp.PipelineTelemetry
import moe.rukamori.archivetune.ui.component.liquidBubbleHighlight
import moe.rukamori.archivetune.ui.settings.SettingsDimensions
import java.util.Locale

private val EmeraldVerified = Color(0xFF00E676)
private val AmberStudio = Color(0xFFF59E0B)
private val NeutralSlate = Color(0xFF94A3B8)

private val PoppinsFamily = FontFamily(Font(DesignR.font.poppins))

@Composable
fun SignalPathDialog(
    onDismiss: () -> Unit,
) {
    val snapshot by PipelineTelemetry.snapshot.collectAsState()
    val bitPerfectStatus by BitPerfectUsbController.status.collectAsState()
    val isDark = isSystemInDarkTheme()

    val outerContainerColor = if (isDark) Color(0xFF0C0E12) else MaterialTheme.colorScheme.surfaceContainerHigh
    val nodeSurfaceColor = if (isDark) Color(0xFF14161B) else MaterialTheme.colorScheme.surfaceContainerLow
    val hairlineBorderColor = if (isDark) Color.White.copy(alpha = 0.08f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val railColor = if (isDark) Color.White.copy(alpha = 0.14f) else MaterialTheme.colorScheme.outlineVariant

    val isUnitySoftwareGain = snapshot.dsp.softwareGainDb >= -0.05f
    val isHardwareVerifiedBitExact = snapshot.sink.isBitPerfect &&
        bitPerfectStatus is BitPerfectUsbController.Status.Active &&
        snapshot.dsp.isBitExactBypass &&
        isUnitySoftwareGain

    val (pillLabel, pillIndicatorColor) = when {
        isHardwareVerifiedBitExact -> "BIT-EXACT HARDWARE DIRECT" to EmeraldVerified
        bitPerfectStatus is BitPerfectUsbController.Status.Active && !isUnitySoftwareGain ->
            String.format(Locale.US, "USB DIRECT • %.1f dB SOFTWARE GAIN", snapshot.dsp.softwareGainDb) to AmberStudio
        snapshot.dsp.dualPlayEnabled -> "DUAL PLAY • ISOLATED DECKS" to NeutralSlate
        snapshot.dsp.isFloatStageActive -> "32-BIT FLOAT PIPELINE" to AmberStudio
        else -> "STANDARD MIXER PATH" to NeutralSlate
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 24.dp)
                .navigationBarsPadding(),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight),
                shape = RoundedCornerShape(SettingsDimensions.BottomSheetCornerRadius),
                color = outerContainerColor,
                border = BorderStroke(1.dp, hairlineBorderColor),
                tonalElevation = 0.dp,
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.waves),
                                contentDescription = null,
                                tint = if (isHardwareVerifiedBitExact) EmeraldVerified else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "Signal Path",
                                fontFamily = PoppinsFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 18.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Selective Liquid Glass applied strictly to the hero hardware status pill
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(50.dp))
                            .background(
                                if (isDark) Color.White.copy(alpha = 0.06f)
                                else MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f),
                            )
                            .liquidBubbleHighlight(
                                cornerRadiusDp = 50.dp,
                                isDark = isDark,
                                hasTopSheen = true,
                                sheenAlpha = 0.08f,
                            )
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(pillIndicatorColor),
                            )
                            Text(
                                text = pillLabel,
                                fontFamily = PoppinsFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                letterSpacing = 0.8.sp,
                                color = if (isHardwareVerifiedBitExact) EmeraldVerified else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        val sourceMetric = buildString {
                            append(formatSampleRateKhz(snapshot.source.sampleRate))
                            append(" • ")
                            append(snapshot.source.bitDepth)
                            if (snapshot.source.bitrateKbps > 0) {
                                append(" • ")
                                append("${snapshot.source.bitrateKbps} kbps")
                            }
                            snapshot.source.providerLabel?.takeIf { it.isNotBlank() }?.let { provider ->
                                append(" • ")
                                append(provider)
                            }
                        }

                        SignalNodeRow(
                            stageName = "SOURCE STREAM",
                            title = snapshot.source.codec,
                            metric = sourceMetric,
                            iconRes = R.drawable.music_note,
                            indicatorColor = if (
                                snapshot.source.codec.contains("FLAC", true) ||
                                snapshot.source.codec.contains("ALAC", true) ||
                                snapshot.source.providerLabel == "JioSaavn"
                            ) {
                                EmeraldVerified
                            } else {
                                NeutralSlate
                            },
                            surfaceColor = nodeSurfaceColor,
                            borderColor = hairlineBorderColor,
                        )

                        RailConnector(railColor = railColor)

                        SignalNodeRow(
                            stageName = "DECODER",
                            title = "Media3 ExoPlayer Core",
                            metric = "${snapshot.source.channelCount}ch • ${snapshot.source.bitDepth}",
                            iconRes = R.drawable.settings,
                            indicatorColor = NeutralSlate,
                            surfaceColor = nodeSurfaceColor,
                            borderColor = hairlineBorderColor,
                        )

                        RailConnector(railColor = railColor)

                        val dspDetails = buildList {
                            if (snapshot.dsp.autoEqEnabled) {
                                add("AutoEq ${snapshot.dsp.autoEqModel ?: "Active"} (${snapshot.dsp.autoEqFilterCount})")
                            }
                            if (snapshot.dsp.graphicEqEnabled && snapshot.dsp.graphicEqSummary != null) {
                                add(snapshot.dsp.graphicEqSummary)
                            } else if (snapshot.dsp.graphicEqSummary == "System Effects Passthrough") {
                                add("System Effects Passthrough")
                            }
                            if (snapshot.dsp.enhanceActive) {
                                add("Enhance")
                            } else if (snapshot.dsp.enhanceEnabled) {
                                add("Enhance Standby")
                            }
                            if (snapshot.dsp.spatialEnabled && !snapshot.dsp.dualPlayEnabled) {
                                add(snapshot.dsp.acousticSpaceMode.title)
                            }
                            if (snapshot.dsp.dualPlayEnabled) {
                                add("Dual Play ${snapshot.dsp.dualPlayEar ?: "Active"}")
                            }
                            if (snapshot.dsp.softwareGainDb < -0.05f && !snapshot.dsp.dualPlayEnabled) {
                                add(String.format(Locale.US, "USB Gain %.1f dB", snapshot.dsp.softwareGainDb))
                            }
                            if (isEmpty()) {
                                add(if (snapshot.dsp.isBitExactBypass) "Zero-touch passthrough" else "Neutral unity")
                            }
                        }.joinToString(" • ")

                        SignalNodeRow(
                            stageName = "PRECISION SINK & DSP",
                            title = snapshot.dsp.precisionStageLabel,
                            metric = dspDetails,
                            iconRes = R.drawable.equalizer,
                            indicatorColor = when {
                                isHardwareVerifiedBitExact && snapshot.dsp.isBitExactBypass -> EmeraldVerified
                                snapshot.dsp.isFloatStageActive -> AmberStudio
                                else -> NeutralSlate
                            },
                            surfaceColor = nodeSurfaceColor,
                            borderColor = hairlineBorderColor,
                        )

                        RailConnector(railColor = railColor)

                        SignalNodeRow(
                            stageName = "HARDWARE MIXER",
                            title = snapshot.sink.mixerModeLabel,
                            metric = "${formatSampleRateKhz(snapshot.sink.sampleRate)} • ${snapshot.sink.bitDepth} • ${snapshot.sink.channelCount}ch",
                            iconRes = R.drawable.volume_up,
                            indicatorColor = if (isHardwareVerifiedBitExact) EmeraldVerified else NeutralSlate,
                            surfaceColor = nodeSurfaceColor,
                            borderColor = hairlineBorderColor,
                        )

                        RailConnector(railColor = railColor)

                        val outputSubtitle = buildString {
                            append(snapshot.sink.deviceType)
                            when (val st = bitPerfectStatus) {
                                is BitPerfectUsbController.Status.Active -> {
                                    if (isHardwareVerifiedBitExact) {
                                        append(" • Verified Bit-Exact")
                                    } else if (!isUnitySoftwareGain) {
                                        append(String.format(Locale.US, " • %.1f dB Software Gain", snapshot.dsp.softwareGainDb))
                                    } else {
                                        append(" • DSP Active")
                                    }
                                }
                                is BitPerfectUsbController.Status.NoMatch -> append(" • No ${st.sampleRate} Hz DAC match")
                                is BitPerfectUsbController.Status.SuspendedForDualPlay -> append(" • Paused for Dual Play")
                                is BitPerfectUsbController.Status.SuspendedForCast -> append(" • Paused for Cast")
                                is BitPerfectUsbController.Status.Unsupported -> append(" • Requires Android 14+")
                                else -> Unit
                            }
                        }

                        SignalNodeRow(
                            stageName = "OUTPUT DEVICE",
                            title = snapshot.sink.deviceName,
                            metric = outputSubtitle,
                            iconRes = if (snapshot.sink.isBluetooth) R.drawable.bluetooth else R.drawable.headphones,
                            indicatorColor = if (isHardwareVerifiedBitExact) EmeraldVerified else NeutralSlate,
                            surfaceColor = nodeSurfaceColor,
                            borderColor = hairlineBorderColor,
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = onDismiss) {
                            Text(
                                text = stringResource(android.R.string.ok),
                                fontFamily = PoppinsFamily,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SignalNodeRow(
    stageName: String,
    title: String,
    metric: String,
    iconRes: Int,
    indicatorColor: Color,
    surfaceColor: Color,
    borderColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = surfaceColor,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(indicatorColor.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = indicatorColor,
                    modifier = Modifier.size(17.dp),
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stageName,
                    fontFamily = PoppinsFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = indicatorColor,
                    letterSpacing = 0.9.sp,
                )
                Text(
                    text = title,
                    fontFamily = PoppinsFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = metric,
                    style = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                )
            }
        }
    }
}

@Composable
private fun RailConnector(railColor: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .padding(start = 27.dp)
                .width(1.dp)
                .height(10.dp)
                .background(railColor),
        )
    }
}

private fun formatSampleRateKhz(sampleRateHz: Int): String {
    if (sampleRateHz <= 0) return "-- kHz"
    return if (sampleRateHz % 1000 == 0) {
        "${sampleRateHz / 1000} kHz"
    } else {
        String.format(Locale.US, "%.1f kHz", sampleRateHz / 1000.0)
    }
}
