/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.component.lyrics

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily
import kotlin.math.PI
import kotlin.math.sin

private val SignatureTitleExtrasRegex =
    Regex("""\s*[(\[][^)\]]*[)\]]|\s+-\s.*$|\s+(?:feat\.?|ft\.)\s.*$""", RegexOption.IGNORE_CASE)

internal fun cleanSignatureTrackTitle(rawTitle: String): String {
    val trimmed = rawTitle.trim()
    if (trimmed.isEmpty()) return ""
    return trimmed.replace(SignatureTitleExtrasRegex, "").trim().ifBlank { trimmed }
}

@Composable
internal fun SignatureLyricsCard(
    title: String,
    artist: String,
    isLoading: Boolean,
    textColor: Color,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
) {
    val fontFamily = LocalArchiveTuneFontFamily.current
    val cleanTitle = cleanSignatureTrackTitle(title).ifBlank { stringResource(R.string.app_name) }
    val cleanArtist = artist.trim()

    val infiniteTransition = rememberInfiniteTransition(label = "SignatureLyricsPulse")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec =
            infiniteRepeatable(
                animation = tween(durationMillis = 1400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
        label = "SignaturePhase",
    )

    Box(
        modifier = modifier.fillMaxSize().padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = textColor.copy(alpha = 0.08f),
            modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (isLoading) {
                    Canvas(modifier = Modifier.width(64.dp).height(24.dp)) {
                        val barCount = 5
                        val spacing = size.width / (barCount * 2f)
                        val barWidth = spacing
                        for (i in 0 until barCount) {
                            val wave = (sin(phase + i * 0.85f) + 1f) * 0.5f
                            val barHeight = size.height * (0.28f + wave * 0.72f)
                            val x = i * (barWidth + spacing) + spacing * 0.5f
                            val y = (size.height - barHeight) * 0.5f
                            drawRoundRect(
                                color = textColor.copy(alpha = 0.45f + wave * 0.45f),
                                topLeft = Offset(x, y),
                                size = Size(barWidth, barHeight),
                                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                            )
                        }
                    }
                }

                Text(
                    text = cleanTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    fontFamily = fontFamily,
                    color = textColor.copy(alpha = 0.92f),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                if (cleanArtist.isNotEmpty()) {
                    Text(
                        text = cleanArtist,
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = fontFamily,
                        color = textColor.copy(alpha = 0.65f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Text(
                    text =
                        stringResource(
                            if (isLoading) R.string.lyrics_signature_loading else R.string.lyrics_not_found,
                        ),
                    style = MaterialTheme.typography.labelLarge,
                    color = textColor.copy(alpha = 0.6f),
                    textAlign = TextAlign.Center,
                )

                if (!isLoading && onRetry != null) {
                    Spacer(Modifier.height(2.dp))
                    FilledTonalButton(onClick = onRetry) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(text = stringResource(R.string.retry))
                        }
                    }
                }
            }
        }
    }
}
