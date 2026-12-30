/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.onboarding.components

import androidx.annotation.DrawableRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.ui.settings.SettingsDimensions
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily
import java.util.Locale

internal val OnboardingContentMaxWidth = 540.dp
internal val OnboardingPagePadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp)

internal object OnboardingPalette {
    val CanvasObsidian = Color(0xFF0A0807)
    val ElevatedFrostedGlass = Color(0xFF171412).copy(alpha = 0.72f)
    val WarmIvory = Color(0xFFF5F1EB)
    val WarmStone = Color(0xFF9E968E)
    val DefaultAccent = Color(0xFFD98A6C)
    val OzoneLimeInk = Color(0xFFC8FF3D)
    val OzoneLimeTint = Color(0xFFB8F228).copy(alpha = 0.14f)
    val OzoneLimeRim = Color(0xFFC8FF3D).copy(alpha = 0.42f)

    val SpecularGlassRim: Brush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.24f),
            Color.White.copy(alpha = 0.05f),
            Color.White.copy(alpha = 0.14f),
        ),
    )

    val AmbientAccents: List<Color> = listOf(
        Color(0xFFD98A6C), // Warm Terracotta
        Color(0xFFB84A39), // Deep Crimson
        Color(0xFFC98A3E), // Burnished Amber
        Color(0xFF4E7A66), // Forest Sage
        Color(0xFFB56576), // Dusty Rose
        Color(0xFF4C6482), // Midnight Slate
        Color(0xFFB88B4A), // Ochre Sand
        Color(0xFF7A5470), // Smoked Plum
        Color(0xFFA8543B), // Copper Rust
    )
}

/**
 * Unified Awwwards-style Liquid Glass hero emblem used across Onboarding steps 02–08.
 * Pure architectural smoked glass squircle with directional specular rim and subtle radial halo —
 * zero scalloped M3 blobs, zero concentric ripple rings, zero looping motion.
 */
@Composable
internal fun OnboardingGlassHeroBadge(
    @DrawableRes iconRes: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    isCompleted: Boolean = false,
) {
    OnboardingGlassHeroBadgeHost(
        isCompleted = isCompleted,
        modifier = modifier,
    ) { iconTint ->
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(28.dp),
        )
    }
}

@Composable
internal fun OnboardingGlassHeroBadge(
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    isCompleted: Boolean = false,
) {
    OnboardingGlassHeroBadgeHost(
        isCompleted = isCompleted,
        modifier = modifier,
    ) { iconTint ->
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(28.dp),
        )
    }
}

@Composable
private fun OnboardingGlassHeroBadgeHost(
    isCompleted: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable (iconTint: Color) -> Unit,
) {
    val entranceScale = remember { Animatable(0.88f) }
    val entranceAlpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch {
            entranceScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.68f, stiffness = 360f),
            )
        }
        launch {
            entranceAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
            )
        }
    }

    val haloColor by animateColorAsState(
        targetValue = if (isCompleted) {
            OnboardingPalette.OzoneLimeInk.copy(alpha = 0.14f)
        } else {
            OnboardingPalette.WarmIvory.copy(alpha = 0.09f)
        },
        animationSpec = tween(durationMillis = 320),
        label = "heroBadgeHalo",
    )
    val baseFill by animateColorAsState(
        targetValue = if (isCompleted) {
            OnboardingPalette.OzoneLimeTint
        } else {
            Color(0xFF1A1715).copy(alpha = 0.74f)
        },
        animationSpec = tween(durationMillis = 320),
        label = "heroBadgeFill",
    )
    val iconTint by animateColorAsState(
        targetValue = if (isCompleted) {
            OnboardingPalette.OzoneLimeInk
        } else {
            OnboardingPalette.WarmIvory
        },
        animationSpec = tween(durationMillis = 320),
        label = "heroBadgeIconTint",
    )

    val rimBrush = remember(isCompleted) {
        if (isCompleted) {
            Brush.linearGradient(
                colors = listOf(
                    OnboardingPalette.OzoneLimeRim,
                    OnboardingPalette.OzoneLimeInk.copy(alpha = 0.12f),
                    OnboardingPalette.OzoneLimeRim,
                ),
            )
        } else {
            Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.36f),
                    Color.White.copy(alpha = 0.06f),
                    Color.White.copy(alpha = 0.16f),
                ),
            )
        }
    }
    val innerSheen = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.18f),
                Color.White.copy(alpha = 0.03f),
                Color.Transparent,
            ),
        )
    }
    val squircleShape = RoundedCornerShape(20.dp)

    Box(
        modifier = modifier
            .size(66.dp)
            .graphicsLayer {
                scaleX = entranceScale.value
                scaleY = entranceScale.value
                alpha = entranceAlpha.value
            }
            .drawBehind {
                val haloRadius = 44.dp.toPx()
                val center = Offset(size.width * 0.5f, size.height * 0.5f)
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to haloColor,
                        1.0f to Color.Transparent,
                        center = center,
                        radius = haloRadius,
                    ),
                    radius = haloRadius,
                    center = center,
                )
            }
            .shadow(
                elevation = 10.dp,
                shape = squircleShape,
                ambientColor = OnboardingPalette.CanvasObsidian,
                spotColor = OnboardingPalette.CanvasObsidian,
            )
            .clip(squircleShape)
            .background(baseFill)
            .background(innerSheen)
            .border(width = 1.dp, brush = rimBrush, shape = squircleShape),
        contentAlignment = Alignment.Center,
    ) {
        content(iconTint)
    }
}

/**
 * Safely renders the active OzonePlayer launcher icon (AdaptiveIconDrawable-safe)
 * as an [ImageBitmap] instead of passing `R.mipmap.ic_launcher` directly to `painterResource`.
 */
@Composable
internal fun rememberAppLauncherIconBitmap(targetSizeDp: Dp): ImageBitmap? {
    val context = LocalContext.current
    val density = LocalDensity.current
    val targetPx = with(density) { targetSizeDp.roundToPx().coerceAtLeast(48) }
    return remember(context, targetPx) {
        runCatching {
            val drawable = runCatching {
                context.packageManager.getApplicationIcon(context.packageName)
            }.getOrNull() ?: AppCompatResources.getDrawable(context, R.mipmap.ic_launcher)
            drawable?.toBitmap(width = targetPx, height = targetPx)?.asImageBitmap()
        }.getOrNull()
    }
}

@Composable
internal fun OnboardingMinimalTopBar(
    currentStep: Int,
    totalSteps: Int,
    modifier: Modifier = Modifier,
) {
    val safeTotal = totalSteps.coerceAtLeast(1)
    val safeStep = currentStep.coerceIn(1, safeTotal)
    val targetFraction = safeStep.toFloat() / safeTotal.toFloat()
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "onboardingProgress",
    )
    val stepText = remember(safeStep, safeTotal) {
        String.format(Locale.US, "%02d / %02d", safeStep, safeTotal)
    }
    val miniIconBitmap = rememberAppLauncherIconBitmap(targetSizeDp = 24.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 20.dp)
            .height(52.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (miniIconBitmap != null) {
                Image(
                    bitmap = miniIconBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(18.dp)
                        .clip(RoundedCornerShape(5.dp)),
                )
            }
            Text(
                text = "OZONE",
                style = TextStyle(
                    fontFamily = LocalArchiveTuneFontFamily.current,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    letterSpacing = 2.4.sp,
                    color = OnboardingPalette.WarmIvory,
                ),
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .height(2.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedFraction.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(OnboardingPalette.WarmIvory),
                )
            }
            Text(
                text = stepText,
                style = TextStyle(
                    fontFamily = LocalArchiveTuneFontFamily.current,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    letterSpacing = 0.6.sp,
                    fontFeatureSettings = "tnum",
                    color = OnboardingPalette.WarmStone,
                ),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun rememberExpressiveShapes(): List<Shape> {
    val s0 = MaterialShapes.Cookie4Sided.toShape()
    val s1 = MaterialShapes.Clover4Leaf.toShape()
    val s2 = MaterialShapes.Ghostish.toShape()
    val s3 = MaterialShapes.Sunny.toShape()
    return remember(s0, s1, s2, s3) { listOf(s0, s1, s2, s3) }
}

internal fun segmentedOnboardingItemShape(
    index: Int,
    count: Int,
): Shape {
    val large = SettingsDimensions.SegmentedCornerLarge
    val small = SettingsDimensions.SegmentedCornerSmall
    return when {
        count <= 1 -> {
            RoundedCornerShape(large)
        }

        index == 0 -> {
            RoundedCornerShape(
                topStart = large,
                topEnd = large,
                bottomEnd = small,
                bottomStart = small,
            )
        }

        index == count - 1 -> {
            RoundedCornerShape(
                topStart = small,
                topEnd = small,
                bottomEnd = large,
                bottomStart = large,
            )
        }

        else -> {
            RoundedCornerShape(small)
        }
    }
}
