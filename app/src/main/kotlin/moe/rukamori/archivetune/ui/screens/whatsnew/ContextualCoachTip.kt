/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.whatsnew

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import moe.rukamori.archivetune.LocalVisualPerformanceMode
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.VisualPerformanceMode
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily

internal val ReleaseSurfaceObsidian = Color(0xFF0A0A0D)
internal val ReleaseCardSurface = Color(0xFF121216)
internal val ReleaseHairlineBorder = Color.White.copy(alpha = 0.08f)
internal val ReleaseOzoneLime = Color(0xFFC8FF3D)
internal val ReleaseIceCyan = Color(0xFF4DD0E1)
internal val ReleaseWarmIvory = Color(0xFFF5F5F7)
internal val ReleaseMutedInk = Color(0xFF9E9EA8)

enum class CoachTipId {
    LANGUAGE_SWITCH,
    KINETIC_LYRICS,
    DUAL_PLAY,
}

/**
 * Process-wide coordinator ensuring:
 * 1. What's New & Feature Quick Guide open as a single root sheet instance (even from Settings).
 * 2. Never more than one contextual coach-tip renders at a time.
 * 3. No contextual coach-tip overlaps What's New or Feature Quick Guide.
 */
object ReleaseGuideOverlayState {
    private val _isAnySheetOpen = MutableStateFlow(false)
    val isAnySheetOpen: StateFlow<Boolean> = _isAnySheetOpen.asStateFlow()

    private val _activeCoachTip = MutableStateFlow<CoachTipId?>(null)
    val activeCoachTip: StateFlow<CoachTipId?> = _activeCoachTip.asStateFlow()

    private val _openWhatsNewRequest = MutableStateFlow(0)
    val openWhatsNewRequest: StateFlow<Int> = _openWhatsNewRequest.asStateFlow()

    private val _openFeatureGuideRequest = MutableStateFlow(0)
    val openFeatureGuideRequest: StateFlow<Int> = _openFeatureGuideRequest.asStateFlow()

    fun setSheetOpen(open: Boolean) {
        _isAnySheetOpen.value = open
        if (open) {
            _activeCoachTip.value = null
        }
    }

    fun tryClaimCoachTip(id: CoachTipId): Boolean {
        if (_isAnySheetOpen.value) return false
        val current = _activeCoachTip.value
        if (current == id) return true
        if (current != null) return false
        _activeCoachTip.value = id
        return true
    }

    fun releaseCoachTip(id: CoachTipId) {
        if (_activeCoachTip.value == id) {
            _activeCoachTip.value = null
        }
    }

    fun requestOpenWhatsNew() {
        _openWhatsNewRequest.value += 1
    }

    fun requestOpenFeatureGuide() {
        _openFeatureGuideRequest.value += 1
    }
}

/**
 * Lightweight frosted obsidian micro-tooltip shown once per feature.
 * Zero AGSL / RuntimeShader / RenderEffect; respects LocalVisualPerformanceMode.
 */
@Composable
fun ContextualCoachTip(
    tipId: CoachTipId,
    message: String,
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    autoDismissMs: Long = 7_000L,
) {
    val visualMode = LocalVisualPerformanceMode.current
    val isAnySheetOpen by ReleaseGuideOverlayState.isAnySheetOpen.collectAsState()
    val activeTip by ReleaseGuideOverlayState.activeCoachTip.collectAsState()

    val canClaim = visible && !isAnySheetOpen

    LaunchedEffect(canClaim, tipId, isAnySheetOpen) {
        if (canClaim) {
            ReleaseGuideOverlayState.tryClaimCoachTip(tipId)
        } else {
            ReleaseGuideOverlayState.releaseCoachTip(tipId)
        }
    }

    DisposableEffect(tipId) {
        onDispose {
            ReleaseGuideOverlayState.releaseCoachTip(tipId)
        }
    }

    val isShown = canClaim && activeTip == tipId

    LaunchedEffect(isShown, autoDismissMs) {
        if (isShown && autoDismissMs > 0L) {
            delay(autoDismissMs)
            ReleaseGuideOverlayState.releaseCoachTip(tipId)
            onDismiss()
        }
    }

    val enterAnim =
        if (visualMode == VisualPerformanceMode.REDUCED_MOTION) {
            fadeIn(snap())
        } else {
            fadeIn(tween(durationMillis = 150, easing = FastOutSlowInEasing)) +
                scaleIn(
                    initialScale = 0.94f,
                    animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
                )
        }
    val exitAnim =
        if (visualMode == VisualPerformanceMode.REDUCED_MOTION) {
            fadeOut(snap())
        } else {
            fadeOut(tween(durationMillis = 150, easing = FastOutSlowInEasing)) +
                scaleOut(
                    targetScale = 0.95f,
                    animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
                )
        }

    val pillShape = RoundedCornerShape(16.dp)
    val fontFamily = LocalArchiveTuneFontFamily.current

    AnimatedVisibility(
        visible = isShown,
        enter = enterAnim,
        exit = exitAnim,
        modifier = modifier,
    ) {
        val maxTipWidth = (LocalConfiguration.current.screenWidthDp.dp - 32.dp).coerceAtLeast(0.dp).coerceAtMost(310.dp)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier =
                Modifier
                    .widthIn(max = maxTipWidth)
                    .clip(pillShape)
                    .background(Color(0xEB121216), pillShape)
                    .border(1.dp, ReleaseOzoneLime.copy(alpha = 0.52f), pillShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        ReleaseGuideOverlayState.releaseCoachTip(tipId)
                        onDismiss()
                    }
                    .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(ReleaseOzoneLime),
            )
            Text(
                text = message,
                color = ReleaseWarmIvory,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = fontFamily,
                modifier = Modifier.weight(1f, fill = false),
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f)),
            ) {
                Icon(
                    painter = painterResource(R.drawable.close),
                    contentDescription = "Dismiss tip",
                    tint = ReleaseWarmIvory.copy(alpha = 0.78f),
                    modifier = Modifier.size(12.dp),
                )
            }
        }
    }
}
