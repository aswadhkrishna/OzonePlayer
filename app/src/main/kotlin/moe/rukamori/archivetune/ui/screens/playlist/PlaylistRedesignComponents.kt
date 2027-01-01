/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package moe.rukamori.archivetune.ui.screens.playlist

import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import coil3.request.transformations
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.LocalMarqueeEnabled
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.ui.component.AnimatedEqualizer
import moe.rukamori.archivetune.ui.utils.HeaderDownloadState
import moe.rukamori.archivetune.ui.utils.resize
import moe.rukamori.archivetune.utils.makeTimeString
import kotlin.math.roundToInt

/**
 * Shared spring spec for tactile press compression on playlist hero buttons.
 */
private val TactilePressSpring =
    spring<Float>(
        dampingRatio = 0.55f,
        stiffness = 500f,
    )

private val SwipeResetSpring =
    spring<Float>(
        dampingRatio = 0.68f,
        stiffness = 420f,
    )

private val HeartPopSpring =
    spring<Float>(
        dampingRatio = 0.42f,
        stiffness = 620f,
    )

/**
 * Overflow menu item descriptor for [PlaylistFloatingTopBar].
 */
data class PlaylistOverflowMenuItem(
    val label: String,
    @DrawableRes val iconRes: Int,
    val isDestructive: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Tactile spring scale compression + light haptic feedback for pressable pills and icon buttons.
 */
@Composable
fun Modifier.playlistTactilePress(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.94f,
): Modifier {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = TactilePressSpring,
        label = "playlist_tactile_scale",
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Subtle staggered fade/slide entrance executed once per screen visit.
 */
fun Modifier.playlistStaggeredEntrance(
    visible: Boolean,
    index: Int,
): Modifier =
    composed {
        val delayMs = remember(index) { PlaylistUiHelpers.computeStaggerDelayMillis(index) }
        val progress = remember { Animatable(if (visible) 1f else 0f) }
        LaunchedEffect(visible) {
            if (visible && progress.value < 1f) {
                delay(delayMs.toLong())
                progress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                )
            }
        }
        val density = LocalDensity.current
        this.graphicsLayer {
            alpha = progress.value
            translationY = (1f - progress.value) * with(density) { 14.dp.toPx() }
        }
    }

/**
 * Softly blurred ambient artwork backdrop (Android 12+) with graceful tonal radial/vertical
 * scrim fallback (Android 11 and below), melting seamlessly into [surfaceColor] with zero seam.
 */
@Composable
fun PlaylistAmbientBackdrop(
    coverUrl: String?,
    gradientColors: List<Color>,
    parallaxProvider: () -> PlaylistUiHelpers.HeaderParallaxState,
    disableBlur: Boolean,
    modifier: Modifier = Modifier,
    surfaceColor: Color = MaterialTheme.colorScheme.surface,
    primaryContainerTint: Color = MaterialTheme.colorScheme.primaryContainer,
    height: Dp = 440.dp,
) {
    val canBlurArtwork =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !disableBlur &&
            !coverUrl.isNullOrBlank()

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(height)
                .zIndex(-1f)
                .graphicsLayer {
                    val state = parallaxProvider()
                    alpha = (1f - (state.collapseFraction * 0.72f)).coerceIn(0f, 1f)
                    translationY = -state.artworkTranslationY * 0.45f
                },
    ) {
        if (canBlurArtwork && moe.rukamori.archivetune.LocalVisualPerformanceMode.current == moe.rukamori.archivetune.VisualPerformanceMode.FULL) {
            AsyncImage(
                model = coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .blur(radius = 28.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                        .graphicsLayer { alpha = 0.56f },
            )
            // Soft warm tonal wash so text always maintains high contrast against artwork
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(surfaceColor.copy(alpha = 0.24f)),
            )
        } else if (!disableBlur && !coverUrl.isNullOrBlank()) {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val preBlurRequest = remember(coverUrl) {
                coil3.request.ImageRequest.Builder(ctx)
                    .data(coverUrl)
                    .size(200)
                    .transformations(moe.rukamori.archivetune.utils.FastBlurTransformation(radius = 16, sampling = 4f))
                    .build()
            }
            AsyncImage(
                model = preBlurRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = 0.52f },
            )
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(surfaceColor.copy(alpha = 0.28f)),
            )
        }

        // Artwork-derived tonal radial glow (acts as primary backdrop on API <= 30 and enriches blur on API 31+)
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val width = size.width
                        val h = size.height
                        val primaryGlow =
                            gradientColors.getOrNull(0)
                                ?: primaryContainerTint
                        val secondaryGlow =
                            gradientColors.getOrNull(1)
                                ?: gradientColors.getOrNull(0)
                                ?: primaryContainerTint
                        val baseAlpha = if (canBlurArtwork) 0.28f else 0.58f

                        if (!disableBlur) {
                            drawRect(
                                brush =
                                    Brush.radialGradient(
                                        colors =
                                            listOf(
                                                primaryGlow.copy(alpha = baseAlpha),
                                                primaryGlow.copy(alpha = baseAlpha * 0.42f),
                                                Color.Transparent,
                                            ),
                                        center = Offset(width * 0.5f, h * 0.22f),
                                        radius = width * 0.88f,
                                    ),
                            )
                            drawRect(
                                brush =
                                    Brush.radialGradient(
                                        colors =
                                            listOf(
                                                secondaryGlow.copy(alpha = baseAlpha * 0.65f),
                                                Color.Transparent,
                                            ),
                                        center = Offset(width * 0.14f, h * 0.42f),
                                        radius = width * 0.65f,
                                    ),
                            )
                        }

                        // Seamless melt into MaterialTheme.colorScheme.surface
                        drawRect(
                            brush =
                                Brush.verticalGradient(
                                    colorStops =
                                        arrayOf(
                                            0.0f to surfaceColor.copy(alpha = 0.10f),
                                            0.38f to surfaceColor.copy(alpha = 0.26f),
                                            0.68f to surfaceColor.copy(alpha = 0.72f),
                                            0.88f to surfaceColor.copy(alpha = 0.94f),
                                            1.0f to surfaceColor,
                                        ),
                                ),
                        )
                    },
        )
    }
}

/**
 * Liquid Glass `40.dp` circular top-bar navigation button with frosted fill,
 * inner top-down luminous sheen, directional `1.dp` specular rim, and spring press feedback.
 */
@Composable
fun PlaylistCircleIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    size: Dp = 40.dp,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.58f),
    borderColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    contentDescription: String? = null,
    content: @Composable BoxScope.(Color) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) moe.rukamori.archivetune.ui.component.LiquidGlassDefaults.PRESSED_SCALE else 1f,
        animationSpec = moe.rukamori.archivetune.ui.component.LiquidGlassDefaults.PressSpring,
        label = "playlist_glass_icon_scale",
    )
    val rimBrush =
        if (borderColor == Color.Transparent) {
            SolidColor(Color.Transparent)
        } else {
            moe.rukamori.archivetune.ui.component.LiquidGlassDefaults.specularRimBrush(boosted = isPressed)
        }
    val shape = CircleShape

    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .size(size)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(shape)
                .background(color = containerColor, shape = shape)
                .background(
                    brush = moe.rukamori.archivetune.ui.component.LiquidGlassDefaults.innerSheenBrush(boosted = isPressed),
                    shape = shape,
                )
                .border(width = 1.dp, brush = rimBrush, shape = shape)
                .let { base ->
                    if (onLongClick != null) {
                        base.combinedClickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onClick()
                            },
                            onLongClick = onLongClick,
                        )
                    } else {
                        base.clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onClick()
                            },
                        )
                    }
                }
                .semantics {
                    role = Role.Button
                    if (contentDescription != null) {
                        this.contentDescription = contentDescription
                    }
                },
    ) {
        content(contentColor)
    }
}

/**
 * Floating translucent top navigation bar that morphs seamlessly into a pinned titled bar
 * with a compact quick-play button as the user scrolls past the header.
 */
@Composable
fun PlaylistFloatingTopBar(
    title: String,
    scrimAlpha: Float,
    showCollapsedTitle: Boolean,
    isPlaying: Boolean,
    isSearching: Boolean,
    selection: Boolean,
    selectedCountLabel: String,
    isAllSelected: Boolean,
    onBackClick: () -> Unit,
    onBackLongClick: () -> Unit,
    onSearchToggle: () -> Unit,
    onQuickPlayClick: () -> Unit,
    onToggleSelectAll: () -> Unit,
    onSelectionMenuClick: () -> Unit,
    overflowMenuItems: List<PlaylistOverflowMenuItem>,
    accentTint: Color = MaterialTheme.colorScheme.primary,
    showQuickPlay: Boolean = true,
    onCustomOverflowClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val surfaceColor = MaterialTheme.colorScheme.surface
    val hairlineColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f * scrimAlpha)
    var overflowExpanded by remember { mutableStateOf(false) }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(surfaceColor.copy(alpha = (0.90f * scrimAlpha).coerceIn(0f, 0.94f)))
                .background(accentTint.copy(alpha = (0.06f * scrimAlpha).coerceIn(0f, 0.08f)))
                .drawBehind {
                    if (scrimAlpha > 0.05f) {
                        drawLine(
                            color = hairlineColor,
                            start = Offset(0f, size.height),
                            end = Offset(size.width, size.height),
                            strokeWidth = 0.75.dp.toPx(),
                        )
                    }
                }
                .statusBarsPadding(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .padding(horizontal = 14.dp),
        ) {
            PlaylistCircleIconButton(
                onClick = onBackClick,
                onLongClick = onBackLongClick,
                contentDescription = stringResource(R.string.dismiss),
            ) { tint ->
                Icon(
                    painter = painterResource(if (selection || isSearching) R.drawable.close else R.drawable.arrow_back),
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(20.dp),
                )
            }

            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (selection) {
                    Text(
                        text = selectedCountLabel,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showCollapsedTitle && !isSearching,
                        enter = fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 2 },
                        exit = fadeOut(tween(160)) + slideOutVertically(tween(160)) { it / 2 },
                    ) {
                        Text(
                            text = title,
                            style =
                                MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.2).sp,
                                ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (selection) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    PlaylistCircleIconButton(
                        onClick = onToggleSelectAll,
                    ) { tint ->
                        Icon(
                            painter = painterResource(if (isAllSelected) R.drawable.deselect else R.drawable.select_all),
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    PlaylistCircleIconButton(
                        onClick = onSelectionMenuClick,
                        contentDescription = stringResource(R.string.more_options),
                    ) { tint ->
                        Icon(
                            painter = painterResource(R.drawable.more_vert),
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showQuickPlay && showCollapsedTitle && !isSearching,
                        enter = fadeIn(tween(200)) + scaleIn(tween(200), initialScale = 0.72f),
                        exit = fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.72f),
                    ) {
                        PlaylistCircleIconButton(
                            onClick = onQuickPlayClick,
                            size = 36.dp,
                            containerColor = MaterialTheme.colorScheme.onSurface,
                            borderColor = Color.Transparent,
                            contentColor = MaterialTheme.colorScheme.surface,
                            contentDescription = stringResource(if (isPlaying) R.string.widget_pause else R.string.play),
                        ) { tint ->
                            Icon(
                                painter = painterResource(if (isPlaying) R.drawable.pause else R.drawable.play),
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    PlaylistCircleIconButton(
                        onClick = onSearchToggle,
                        containerColor =
                            if (isSearching) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
                            },
                        contentColor =
                            if (isSearching) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        contentDescription = stringResource(R.string.search_in_playlist),
                    ) { tint ->
                        Icon(
                            painter = painterResource(if (isSearching) R.drawable.close else R.drawable.ic_search),
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(19.dp),
                        )
                    }

                    if (onCustomOverflowClick != null || overflowMenuItems.isNotEmpty()) {
                        Box {
                            PlaylistCircleIconButton(
                                onClick = {
                                    if (onCustomOverflowClick != null) {
                                        onCustomOverflowClick()
                                    } else {
                                        overflowExpanded = true
                                    }
                                },
                                contentDescription = stringResource(R.string.more_options),
                            ) { tint ->
                                Icon(
                                    painter = painterResource(R.drawable.more_vert),
                                    contentDescription = null,
                                    tint = tint,
                                    modifier = Modifier.size(20.dp),
                                )
                            }

                            if (overflowMenuItems.isNotEmpty() && onCustomOverflowClick == null) {
                                DropdownMenu(
                                    expanded = overflowExpanded,
                                    onDismissRequest = { overflowExpanded = false },
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shape = RoundedCornerShape(18.dp),
                                ) {
                                    overflowMenuItems.forEach { item ->
                                        val itemTint =
                                            if (item.isDestructive) {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            }
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = item.label,
                                                    color = itemTint,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = if (item.isDestructive) FontWeight.SemiBold else FontWeight.Normal,
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    painter = painterResource(item.iconRes),
                                                    contentDescription = null,
                                                    tint = itemTint,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            },
                                            onClick = {
                                                overflowExpanded = false
                                                item.onClick()
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Inline animated tonal search pill shown cleanly below the floating top bar.
 */
@Composable
fun PlaylistInlineSearchBar(
    visible: Boolean,
    query: TextFieldValue,
    onQueryChange: (TextFieldValue) -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    onClear: () -> Unit = { onQueryChange(TextFieldValue()) },
    onSearchAction: () -> Unit = {},
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(200)) + expandVertically(tween(240), expandFrom = Alignment.Top),
        exit = fadeOut(tween(150)) + shrinkVertically(tween(200), shrinkTowards = Alignment.Top),
        modifier = modifier,
    ) {
        val pillShape = RoundedCornerShape(50)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .height(46.dp)
                    .clip(pillShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, pillShape)
                    .border(
                        width = 0.75.dp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
                        shape = pillShape,
                    )
                    .padding(horizontal = 16.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_search),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (query.text.isEmpty()) {
                    Text(
                        text = stringResource(R.string.search_in_playlist),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle =
                        MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearchAction() }),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester),
                )
            }
            if (query.text.isNotEmpty()) {
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    painter = painterResource(R.drawable.close),
                    contentDescription = stringResource(R.string.dismiss),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier =
                        Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onClear),
                )
            }
        }
    }
}

/**
 * Centered concentric square artwork card (210.dp) with 2x2 rounded collage tiles when
 * 4 distinct thumbnails exist, gentle ambient shadow, and scroll-linked parallax + scale.
 */
@Composable
fun PlaylistArtworkCollageCard(
    thumbnails: List<String>,
    parallaxProvider: () -> PlaylistUiHelpers.HeaderParallaxState,
    modifier: Modifier = Modifier,
    size: Dp = 210.dp,
    shadowTint: Color = MaterialTheme.colorScheme.primary,
    onEditCoverClick: (() -> Unit)? = null,
) {
    val outerShape = RoundedCornerShape(24.dp)
    val tileShape = RoundedCornerShape(14.dp)
    val rimColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)

    Box(
        modifier =
            modifier
                .size(size)
                .graphicsLayer {
                    val state = parallaxProvider()
                    translationY = state.artworkTranslationY
                    scaleX = state.artworkScale
                    scaleY = state.artworkScale
                    alpha = state.artworkAlpha
                },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = outerShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(0.75.dp, rimColor),
            modifier =
                Modifier
                    .fillMaxSize()
                    .shadow(
                        elevation = 22.dp,
                        shape = outerShape,
                        ambientColor = shadowTint.copy(alpha = 0.30f),
                        spotColor = shadowTint.copy(alpha = 0.42f),
                    ),
        ) {
            if (thumbnails.size >= 4) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(3.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        modifier =
                            Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        CollageTile(url = thumbnails[0], shape = tileShape, modifier = Modifier.weight(1f).fillMaxHeight())
                        CollageTile(url = thumbnails[1], shape = tileShape, modifier = Modifier.weight(1f).fillMaxHeight())
                    }
                    Row(
                        modifier =
                            Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        CollageTile(url = thumbnails[2], shape = tileShape, modifier = Modifier.weight(1f).fillMaxHeight())
                        CollageTile(url = thumbnails[3], shape = tileShape, modifier = Modifier.weight(1f).fillMaxHeight())
                    }
                }
            } else if (thumbnails.isNotEmpty()) {
                AsyncImage(
                    model = thumbnails[0],
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.queue_music),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        modifier = Modifier.size(64.dp),
                    )
                }
            }
        }

        if (onEditCoverClick != null) {
            PlaylistCircleIconButton(
                onClick = onEditCoverClick,
                size = 36.dp,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                contentDescription = stringResource(R.string.change_playlist_cover),
                modifier =
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp),
            ) { tint ->
                Icon(
                    painter = painterResource(R.drawable.edit),
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun CollageTile(
    url: String,
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier,
) {
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.clip(shape),
    )
}

/**
 * Centered playlist title + single clean tabular metadata row.
 */
@Composable
fun PlaylistHeroMetadata(
    title: String,
    metadataText: String,
    modifier: Modifier = Modifier,
    subtitleContent: (@Composable () -> Unit)? = null,
    descriptionText: String? = null,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = title,
            style =
                MaterialTheme.typography.headlineSmall.copy(
                    fontSize = 26.sp,
                    lineHeight = 31.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(horizontal = 28.dp),
        )

        if (subtitleContent != null) {
            Spacer(modifier = Modifier.height(6.dp))
            subtitleContent()
        }

        if (metadataText.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = metadataText,
                style =
                    MaterialTheme.typography.bodySmall.copy(
                        fontSize = 13.sp,
                        fontFeatureSettings = "tnum",
                        letterSpacing = 0.1.sp,
                    ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.padding(horizontal = 28.dp),
            )
        }

        if (!descriptionText.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = descriptionText,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.88f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.padding(horizontal = 32.dp),
            )
        }
    }
}

/**
 * Balanced hero action row: Primary Play pill + Secondary Shuffle pill + Circular Download button
 * with animated circular border progress arc and check morph state.
 */
@Composable
fun PlaylistHeroActionRow(
    isPlaylistPlaying: Boolean,
    downloadState: HeaderDownloadState,
    onPlayClick: () -> Unit,
    onShuffleClick: () -> Unit,
    onDownloadClick: () -> Unit,
    modifier: Modifier = Modifier,
    onDownloadLongClick: (() -> Unit)? = null,
    showPlay: Boolean = true,
    showShuffle: Boolean = true,
    showDownload: Boolean = true,
) {
    val haptics = LocalHapticFeedback.current
    val pillShape = RoundedCornerShape(50)

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showPlay) {
            val playInteraction = remember { MutableInteractionSource() }
            val playFill = MaterialTheme.colorScheme.onSurface
            val playContent = MaterialTheme.colorScheme.surface
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .weight(1f)
                        .height(48.dp)
                        .playlistTactilePress(interactionSource = playInteraction, pressedScale = 0.94f)
                        .clip(pillShape)
                        .background(playFill, pillShape)
                        .clickable(
                            interactionSource = playInteraction,
                            indication = null,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onPlayClick()
                            },
                        )
                        .semantics(mergeDescendants = true) {
                            role = Role.Button
                        },
            ) {
                AnimatedContent(
                    targetState = isPlaylistPlaying,
                    transitionSpec = {
                        (fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.90f))
                            .togetherWith(fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.90f))
                    },
                    label = "playlist_play_pill_state",
                ) { playingNow ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    ) {
                        if (playingNow) {
                            AnimatedEqualizer(
                                isPlaying = true,
                                color = playContent,
                                height = 14.dp,
                                barWidth = 2.5.dp,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.widget_pause),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = playContent,
                                maxLines = 1,
                            )
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.play),
                                contentDescription = null,
                                tint = playContent,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.play),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = playContent,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        if (showShuffle) {
            val shuffleInteraction = remember { MutableInteractionSource() }
            val shuffleFill = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.82f)
            val shuffleBorder = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .weight(1f)
                        .height(48.dp)
                        .playlistTactilePress(interactionSource = shuffleInteraction, pressedScale = 0.94f)
                        .clip(pillShape)
                        .background(shuffleFill, pillShape)
                        .border(0.75.dp, shuffleBorder, pillShape)
                        .clickable(
                            interactionSource = shuffleInteraction,
                            indication = null,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onShuffleClick()
                            },
                        )
                        .semantics(mergeDescendants = true) {
                            role = Role.Button
                        },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 12.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.shuffle),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(19.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.shuffle),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
            }
        }

        if (showDownload) {
            PlaylistDownloadCircleButton(
                downloadState = downloadState,
                onClick = onDownloadClick,
                onLongClick = onDownloadLongClick,
            )
        }
    }
}

/**
 * Circular `48.dp` download button with animated circular border progress arc and completed check morph.
 */
@Composable
fun PlaylistDownloadCircleButton(
    downloadState: HeaderDownloadState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isCompleted = downloadState == HeaderDownloadState.Completed
    val targetBg by animateColorAsState(
        targetValue =
            if (isCompleted) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.82f)
            },
        animationSpec = tween(220),
        label = "playlist_download_bg",
    )
    val borderColor =
        if (isCompleted) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
        }
    val progressTarget = (downloadState as? HeaderDownloadState.Partial)?.progress?.coerceIn(0f, 1f) ?: 0f
    val animatedProgress by animateFloatAsState(
        targetValue = progressTarget,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "playlist_download_arc",
    )
    val progressTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    val progressArcColor = MaterialTheme.colorScheme.primary
    val downloadLabel = stringResource(R.string.download)

    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .size(48.dp)
                .playlistTactilePress(interactionSource = interactionSource, pressedScale = 0.94f)
                .clip(CircleShape)
                .background(targetBg, CircleShape)
                .let { base ->
                    if (downloadState is HeaderDownloadState.Partial) {
                        base
                    } else {
                        base.border(0.75.dp, borderColor, CircleShape)
                    }
                }
                .let { base ->
                    if (onLongClick != null) {
                        base.combinedClickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onClick()
                            },
                            onLongClick = onLongClick,
                        )
                    } else {
                        base.clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onClick()
                            },
                        )
                    }
                }
                .semantics(mergeDescendants = true) {
                    contentDescription = downloadLabel
                    role = Role.Button
                },
    ) {
        if (downloadState is HeaderDownloadState.Partial) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeWidth = 2.5.dp.toPx()
                val inset = strokeWidth / 2f
                val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                drawArc(
                    color = progressTrackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokeWidth),
                )
                drawArc(
                    color = progressArcColor,
                    startAngle = -90f,
                    sweepAngle = (animatedProgress * 360f).coerceAtLeast(10f),
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                )
            }
        }

        AnimatedContent(
            targetState =
                when (downloadState) {
                    HeaderDownloadState.Completed -> 2
                    is HeaderDownloadState.Partial -> 1
                    HeaderDownloadState.None -> 0
                },
            transitionSpec = {
                (fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.75f))
                    .togetherWith(fadeOut(tween(130)) + scaleOut(tween(130), targetScale = 0.75f))
            },
            label = "playlist_download_icon",
        ) { stateIndex ->
            when (stateIndex) {
                2 -> {
                    Icon(
                        painter = painterResource(R.drawable.check),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(21.dp),
                    )
                }

                1 -> {
                    Icon(
                        painter = painterResource(R.drawable.download),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp),
                    )
                }

                else -> {
                    Icon(
                        painter = painterResource(R.drawable.download),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

/**
 * Sleek utility strip below the hero action row: compact Sort dropdown trigger on the left
 * and optional `Edit Order` / `Done` pill toggle on the right.
 */
@Composable
fun <T : Enum<T>> PlaylistUtilityStrip(
    sortType: T,
    sortOptions: List<T>,
    sortTypeLabel: (T) -> Int,
    onSortTypeChange: (T) -> Unit,
    modifier: Modifier = Modifier,
    showDescendingToggle: Boolean = false,
    sortDescending: Boolean = false,
    onSortDescendingChange: ((Boolean) -> Unit)? = null,
    showEditOrderToggle: Boolean = false,
    isEditOrderActive: Boolean = false,
    onToggleEditOrder: (() -> Unit)? = null,
) {
    val haptics = LocalHapticFeedback.current
    var sortMenuExpanded by remember { mutableStateOf(false) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                sortMenuExpanded = true
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = stringResource(sortTypeLabel(sortType)),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Icon(
                        painter = painterResource(R.drawable.expand_more),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }

                DropdownMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(16.dp),
                ) {
                    sortOptions.forEach { option ->
                        val selected = option == sortType
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(sortTypeLabel(option)),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                )
                            },
                            trailingIcon = {
                                if (selected) {
                                    Icon(
                                        painter = painterResource(R.drawable.check),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            },
                            onClick = {
                                onSortTypeChange(option)
                                sortMenuExpanded = false
                            },
                        )
                    }
                }
            }

            if (showDescendingToggle && onSortDescendingChange != null) {
                val rotation by animateFloatAsState(
                    targetValue = if (sortDescending) 0f else 180f,
                    animationSpec = tween(180),
                    label = "playlist_sort_direction",
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSortDescendingChange(!sortDescending)
                            },
                ) {
                    Icon(
                        painter = painterResource(moe.rukamori.archivetune.designsystem.R.drawable.arrow_downward),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier =
                            Modifier
                                .size(16.dp)
                                .graphicsLayer { rotationZ = rotation },
                    )
                }
            }
        }

        if (showEditOrderToggle && onToggleEditOrder != null) {
            val interaction = remember { MutableInteractionSource() }
            val bgColor by animateColorAsState(
                targetValue =
                    if (isEditOrderActive) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
                    },
                animationSpec = tween(200),
                label = "edit_order_bg",
            )
            val contentColor by animateColorAsState(
                targetValue =
                    if (isEditOrderActive) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                animationSpec = tween(200),
                label = "edit_order_fg",
            )
            val borderColor =
                if (isEditOrderActive) {
                    Color.Transparent
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
                }
            val pillShape = RoundedCornerShape(50)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .playlistTactilePress(interactionSource = interaction, pressedScale = 0.94f)
                        .clip(pillShape)
                        .background(bgColor, pillShape)
                        .border(0.75.dp, borderColor, pillShape)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleEditOrder()
                            },
                        )
                        .padding(horizontal = 13.dp, vertical = 7.dp),
            ) {
                Icon(
                    painter = painterResource(if (isEditOrderActive) R.drawable.check else R.drawable.drag_handle),
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = stringResource(if (isEditOrderActive) R.string.done_reordering else R.string.edit_order),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = contentColor,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Interactive rightward swipe gesture container revealing a warm tonal "Play Next" pill.
 * Automatically disabled when [enabled] is false (e.g. while Edit Order drag mode or selection is active).
 */
@Composable
fun SwipeToPlayNextContainer(
    enabled: Boolean,
    onPlayNext: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        Box(modifier = modifier.fillMaxWidth()) {
            content()
        }
        return
    }

    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val maxDragPx = remember(density) { with(density) { PlaylistUiHelpers.SWIPE_MAX_DRAG_DP.dp.toPx() } }
    val thresholdPx = remember(density) { with(density) { PlaylistUiHelpers.SWIPE_COMMIT_THRESHOLD_DP.dp.toPx() } }
    val offsetX = remember { Animatable(0f) }
    var rawDragPx by remember { mutableFloatStateOf(0f) }
    var crossedThreshold by remember { mutableStateOf(false) }
    val currentOnPlayNext by rememberUpdatedState(onPlayNext)

    val draggableState =
        rememberDraggableState { delta ->
            val nextRaw = (rawDragPx + delta).coerceAtLeast(0f)
            rawDragPx = nextRaw
            val damped = PlaylistUiHelpers.computeDampedSwipeOffset(nextRaw, maxDragPx)
            val nowCrossed = PlaylistUiHelpers.shouldCommitPlayNextSwipe(damped, thresholdPx)
            if (nowCrossed && !crossedThreshold) {
                crossedThreshold = true
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            } else if (!nowCrossed && crossedThreshold) {
                crossedThreshold = false
            }
            scope.launch {
                offsetX.snapTo(damped)
            }
        }

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = draggableState,
                    onDragStarted = {
                        rawDragPx = 0f
                        crossedThreshold = false
                    },
                    onDragStopped = {
                        val commit = PlaylistUiHelpers.shouldCommitPlayNextSwipe(offsetX.value, thresholdPx)
                        rawDragPx = 0f
                        crossedThreshold = false
                        if (commit) {
                            currentOnPlayNext()
                        }
                        scope.launch {
                            offsetX.animateTo(0f, animationSpec = SwipeResetSpring)
                        }
                    },
                ),
    ) {
        if (offsetX.value > 0.5f) {
            val revealScale = PlaylistUiHelpers.computeSwipeRevealScale(offsetX.value, thresholdPx)
            val revealAlpha = (offsetX.value / (thresholdPx * 0.65f)).coerceIn(0f, 1f)
            val committed = PlaylistUiHelpers.shouldCommitPlayNextSwipe(offsetX.value, thresholdPx)
            val pillColor =
                if (committed) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                }
            val pillTint =
                if (committed) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onPrimaryContainer
                }

            Box(
                contentAlignment = Alignment.CenterStart,
                modifier =
                    Modifier
                        .matchParentSize()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier =
                        Modifier
                            .graphicsLayer {
                                alpha = revealAlpha
                                scaleX = revealScale
                                scaleY = revealScale
                            }
                            .clip(RoundedCornerShape(16.dp))
                            .background(pillColor)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.skip_next),
                        contentDescription = null,
                        tint = pillTint,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.play_next),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = pillTint,
                        maxLines = 1,
                    )
                }
            }
        }

        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(offsetX.value.roundToInt(), 0) },
        ) {
            content()
        }
    }
}

/**
 * Interactive heart button with snappy spring pop animation (`1.0f -> 1.28f -> 1.0f`) and haptic tick.
 */
@Composable
fun PlaylistHeartButton(
    isLiked: Boolean,
    onToggleLike: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val tint by animateColorAsState(
        targetValue =
            if (isLiked) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
            },
        animationSpec = tween(160),
        label = "playlist_heart_tint",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleLike()
                    scope.launch {
                        scale.snapTo(1f)
                        scale.animateTo(1.28f, animationSpec = tween(durationMillis = 100))
                        scale.animateTo(1f, animationSpec = HeartPopSpring)
                    }
                }
                .semantics {
                    role = Role.Button
                },
    ) {
        Icon(
            painter = painterResource(if (isLiked) R.drawable.favorite else R.drawable.favorite_border),
            contentDescription = null,
            tint = tint,
            modifier =
                Modifier
                    .size(19.dp)
                    .graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                    },
        )
    }
}

/**
 * High-craft playlist song row with:
 * - Zero marquee scrolling (`LocalMarqueeEnabled provides false`)
 * - `50.dp` rounded artwork (`RoundedCornerShape(10.dp)`) with miniature live 3-bar equalizer when active
 * - Crisp ellipsis title + artist subtitle + tabular duration (`fontFeatureSettings = "tnum"`)
 * - Spring-pop Heart icon + compact `⋮` menu icon
 * - Animated drag-reorder handle slot revealed strictly when [showDragHandle] is true
 * - Elevated tonal highlight when [isActive]
 */
@Composable
fun PlaylistSongRow(
    title: String,
    artist: String,
    thumbnailUrl: String?,
    durationSeconds: Int?,
    isActive: Boolean,
    isPlaying: Boolean,
    isSelected: Boolean,
    isLiked: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMenuClick: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleLike: (() -> Unit)? = null,
    showDragHandle: Boolean = false,
    dragHandleContent: (@Composable RowScope.() -> Unit)? = null,
    indexNumber: Int? = null,
    isExplicit: Boolean = false,
    isDownloaded: Boolean = false,
) {
    val containerColor by animateColorAsState(
        targetValue =
            when {
                isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.52f)
                isActive -> MaterialTheme.colorScheme.surfaceContainerHigh
                else -> Color.Transparent
            },
        animationSpec = tween(220),
        label = "playlist_row_bg",
    )
    val titleColor by animateColorAsState(
        targetValue =
            if (isActive) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        animationSpec = tween(200),
        label = "playlist_row_title_color",
    )
    val durationText =
        remember(durationSeconds) {
            durationSeconds?.takeIf { it > 0 }?.let { makeTimeString(it * 1000L) }.orEmpty()
        }
    val rowShape = RoundedCornerShape(16.dp)
    val thumbShape = RoundedCornerShape(10.dp)

    CompositionLocalProvider(LocalMarqueeEnabled provides false) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 1.dp)
                    .clip(rowShape)
                    .background(containerColor, rowShape)
                    .combinedClickable(
                        onClick = onClick,
                        onLongClick = onLongClick,
                    )
                    .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        ) {
            if (indexNumber != null) {
                Text(
                    text = indexNumber.toString(),
                    style =
                        MaterialTheme.typography.labelMedium.copy(
                            fontFeatureSettings = "tnum",
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                        ),
                    color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.width(24.dp),
                )
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(50.dp)
                        .clip(thumbShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, thumbShape),
            ) {
                val resolvedThumb = remember(thumbnailUrl) { thumbnailUrl?.resize(256, 256) }
                if (!resolvedThumb.isNullOrBlank()) {
                    AsyncImage(
                        model = resolvedThumb,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        painter = painterResource(R.drawable.music_note),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }

                if (isSelected) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.check),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                } else if (isActive) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)),
                    ) {
                        if (isPlaying) {
                            AnimatedEqualizer(
                                isPlaying = true,
                                color = Color.White,
                                height = 16.dp,
                                barWidth = 3.dp,
                            )
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.play),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = title,
                    style =
                        MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 15.sp,
                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (isExplicit) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier =
                                Modifier
                                    .size(14.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.22f)),
                        ) {
                            Text(
                                text = "E",
                                style =
                                    MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                    if (isDownloaded) {
                        Icon(
                            painter = painterResource(R.drawable.offline),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                    Text(
                        text = artist,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (durationText.isNotEmpty()) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = durationText,
                    style =
                        MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.5.sp,
                            fontFeatureSettings = "tnum",
                        ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }

            if (onToggleLike != null) {
                PlaylistHeartButton(
                    isLiked = isLiked,
                    onToggleLike = onToggleLike,
                )
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onMenuClick)
                        .semantics {
                            role = Role.Button
                        },
            ) {
                Icon(
                    painter = painterResource(R.drawable.more_vert),
                    contentDescription = stringResource(R.string.more_options),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp),
                )
            }

            AnimatedVisibility(
                visible = showDragHandle && dragHandleContent != null,
                enter = fadeIn(tween(180)) + expandHorizontally(tween(200)),
                exit = fadeOut(tween(140)) + shrinkHorizontally(tween(180)),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    dragHandleContent?.invoke(this)
                }
            }
        }
    }
}
