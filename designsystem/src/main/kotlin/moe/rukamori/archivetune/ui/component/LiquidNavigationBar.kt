/*
 * Ozone Player (2026) | Real Liquid Glass Engine (Kyant & Fletchmckee Liquid Port)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.component

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import dev.chrisbanes.haze.HazeState
import io.github.fletchmckee.liquid.LiquidState
import io.github.fletchmckee.liquid.liquefiable
import io.github.fletchmckee.liquid.liquid
import io.github.fletchmckee.liquid.rememberLiquidState
import kotlinx.coroutines.flow.collectLatest
import moe.rukamori.archivetune.ui.haptics.LocalOzoneHaptics
import moe.rukamori.archivetune.ui.theme.LocalDisableAnimations
import kotlin.math.abs
import kotlin.math.roundToInt

data class LiquidNavigationItem(
    val label: String,
    val iconRes: Int = 0,
    val iconActiveRes: Int = 0,
    val icon: ImageVector? = null,
)

enum class LiquidNavigationStyle { Tabs, Material3 }
private val LensShape = CircleShape

@Composable
fun LiquidNavigationBar(
    liquidState: LiquidState,
    items: List<LiquidNavigationItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onScrubSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    isDark: Boolean = isSystemInDarkTheme(),
    style: LiquidNavigationStyle = LiquidNavigationStyle.Tabs,
    applyWindowInsets: Boolean = false,
    hazeState: HazeState? = null,
    glassBackdrop: Backdrop? = null,
    pureBlack: Boolean = false,
) {
    key(style) {
        LiquidNavigationBarContent(
            pageState = liquidState,
            items = items,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            onScrubSelect = onScrubSelect,
            modifier = modifier,
            isDark = isDark,
            style = style,
            applyWindowInsets = applyWindowInsets,
            hazeState = hazeState,
            glassBackdrop = glassBackdrop,
            pureBlack = pureBlack,
        )
    }
}

@Composable
private fun LiquidNavigationBarContent(
    pageState: LiquidState,
    items: List<LiquidNavigationItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onScrubSelect: (Int) -> Unit,
    modifier: Modifier,
    isDark: Boolean,
    style: LiquidNavigationStyle,
    applyWindowInsets: Boolean,
    hazeState: HazeState? = null,
    glassBackdrop: Backdrop? = null,
    pureBlack: Boolean = false,
) {
    if (items.isEmpty()) return
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    val haptics = LocalOzoneHaptics.current
    val disableAnimations = LocalDisableAnimations.current
    val count = items.size
    val selected by rememberUpdatedState(selectedIndex)
    val select by rememberUpdatedState(onSelect)
    val scrub by rememberUpdatedState(onScrubSelect)
    val start = liquidNavigationVisualIndex(selectedIndex, count, isRtl)
    val settledPosition = remember(count, isRtl) { Animatable(start) }
    val trailingPosition = remember(count, isRtl) { Animatable(start) }
    var pressed by remember { mutableStateOf(false) }
    var touchPosition by remember { mutableFloatStateOf(Float.NaN) }
    var touchY by remember { mutableFloatStateOf(0f) }
    var captionAtPress by remember { mutableIntStateOf(selectedIndex) }
    var releaseGeneration by remember { mutableIntStateOf(0) }
    var lastHapticIndex by remember { mutableIntStateOf(selectedIndex) }

    val lift by animateFloatAsState(
        if (pressed) 1f else 0f,
        spring(dampingRatio = 0.90f, stiffness = 520f),
        label = "liquidDropLift",
    )
    val currentPosition = {
        if (touchPosition.isFinite()) touchPosition else settledPosition.value
    }
    LaunchedEffect(selectedIndex, pressed, releaseGeneration) {
        if (!pressed) {
            if (touchPosition.isFinite()) {
                settledPosition.snapTo(touchPosition)
                touchPosition = Float.NaN
            }
            settledPosition.animateTo(
                liquidNavigationVisualIndex(selectedIndex, count, isRtl),
                spring(dampingRatio = 0.8f, stiffness = 400f),
            )
        }
    }
    LaunchedEffect(count, isRtl) {
        snapshotFlow { currentPosition() }.collectLatest {
            trailingPosition.animateTo(it, spring(dampingRatio = 0.85f, stiffness = 450f))
        }
    }

    val ink = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface
    val neutralInk = ink.copy(alpha = 0.92f)
    val pageColor = MaterialTheme.colorScheme.background
    val surfaceColor = MaterialTheme.colorScheme.surface
    val railTint = railTint(isDark)
    val railState = rememberLiquidState()
    val railHeight = 58.dp
    val pressedScale = railHeight.value / (railHeight.value - 8f)
    val captionIndex = if (pressed) captionAtPress else selectedIndex
    val railMaxWidth = 340.dp

    // Smooth spring expansion of the selected tab & lens
    val activeIndex = captionIndex.coerceIn(0, count - 1)
    val animFractions = List(count) { i ->
        val target = if (activeIndex == i) 1f else 0f
        if (disableAnimations) {
            target
        } else {
            animateFloatAsState(
                targetValue = target,
                animationSpec = spring(dampingRatio = 0.8f, stiffness = 400f),
                label = "tab_expand_$i",
            ).value
        }
    }
    val weights = animFractions.map { lerp(1.0f, 1.85f, it) }
    val totalWeight = weights.sum().coerceAtLeast(1f)

    BoxWithConstraints(
        modifier
            .widthIn(max = railMaxWidth)
            .fillMaxWidth()
            .height(railHeight)
            .testTag("liquid_navigation_bar")
            .railShadow(),
    ) {
        val innerWidth = maxWidth - 8.dp
        val innerWidthPx = with(density) { innerWidth.toPx() }
        val tabWidthsPx = weights.map { innerWidthPx * (it / totalWeight) }
        val tabStartsPx = weights.indices.map { i ->
            var sum = 0f
            for (j in 0 until i) {
                sum += tabWidthsPx[j]
            }
            sum
        }

        // Lens position follows the interpolated position
        val visualPos = currentPosition().coerceIn(0f, (count - 1).toFloat())
        val baseIndex = visualPos.toInt().coerceIn(0, count - 1)
        val nextIndex = (baseIndex + 1).coerceAtMost(count - 1)
        val frac = visualPos - baseIndex

        val lensXPx = lerp(
            tabStartsPx.getOrElse(baseIndex) { 0f },
            tabStartsPx.getOrElse(nextIndex) { 0f },
            frac,
        )
        val lensWidthPx = lerp(
            tabWidthsPx.getOrElse(baseIndex) { innerWidthPx / count },
            tabWidthsPx.getOrElse(nextIndex) { innerWidthPx / count },
            frac,
        )
        val lensWidth = with(density) { lensWidthPx.toDp() }

        val isAgslLiquidSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

        if (isAgslLiquidSupported) {
            // A -> B -> C is acyclic: page A, clear navigation plane B,
            // sibling lens C. The visible opaque rail covers B's original draw.
            // B has its own lower frost, so C is clearer than the outer rail.
            Box(
                Modifier.matchParentSize().clearAndSetSemantics { }
                    .clip(CircleShape)
                    .captureHeadroom(20.dp)
                    .liquefiable(railState)
                    .background(pageColor)
                    .liquid(pageState) {
                        shape = RoundedCornerShape(0.dp)
                        frost = 0.dp
                        refraction = 0f
                        curve = 0f
                        edge = 0f
                    }
                    .padding(20.dp),
            ) {
                Box(Modifier.matchParentSize().background(surfaceColor, CircleShape)
                    .navigationRail(pageState, railTint, blurRadius = 1.5.dp))
                NavigationGlyphs(
                    items = items,
                    selectedIndex = selectedIndex,
                    captionIndex = activeIndex,
                    weights = weights,
                    neutral = ink,
                    active = ink,
                    captured = true,
                    onSelect = {},
                    modifier = Modifier.fillMaxSize().padding(4.dp),
                )
            }
            // A has an opaque theme background. This covers the clearer source copy
            // completely, including the antialiased edges of text and icons.
            Box(Modifier.matchParentSize().background(surfaceColor, CircleShape).navigationRail(pageState, railTint))
        } else {
            // Android 8-12 (API 26-32) Liquid Glass Rail: uses Kyant Backdrop on API 31-32
            // or clearLiquidGlassPill + meniscus rim highlight on API 26-30.
            Box(
                Modifier
                    .matchParentSize()
                    .then(
                        if (glassBackdrop != null) {
                            Modifier.backdropLiquidGlass(
                                backdrop = glassBackdrop,
                                shape = CircleShape,
                                isDark = isDark,
                                interactive = false,
                                scrimAlpha = if (isDark) 0.24f else 0.16f,
                            )
                        } else {
                            Modifier
                                .clearLiquidGlassPill(
                                    shape = CircleShape,
                                    hazeState = hazeState,
                                    pureBlack = pureBlack,
                                    showBorder = false,
                                    cornerRadiusDp = 29.dp,
                                )
                                .background(railTint, CircleShape)
                        }
                    )
                    .liquidBubbleHighlight(isDark) { 0.45f },
            )
        }
        Box(
            Modifier.fillMaxSize().padding(4.dp).selectableGroup()
                .pointerInput(count, isRtl) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val width = size.width
                        val height = size.height
                        val fingerStart = liquidNavigationRawPosition(down.position.x, width.toFloat(), count)
                        val visualStart = currentPosition()
                        val onExistingLens = abs(fingerStart - visualStart) <= 0.5f
                        val grabOffset = if (onExistingLens) visualStart - fingerStart else 0f
                        captionAtPress = selected
                        touchPosition = liquidNavigationRubberBand(fingerStart + grabOffset, count)
                        lastHapticIndex = liquidNavigationIndex(touchPosition, count, isRtl)
                        touchY = 0f
                        pressed = true
                        var dragged = false
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                val dx = change.position.x - down.position.x
                                val dy = change.position.y - down.position.y
                                if (event.changes.count { it.pressed } > 1 ||
                                    size.width != width || size.height != height || change.isConsumed ||
                                    change.position.y < -24.dp.toPx() || change.position.y > height + 24.dp.toPx()
                                ) {
                                    event.changes.forEach { it.consume() }
                                    break
                                }
                                if (!dragged && abs(dy) > viewConfiguration.touchSlop && abs(dy) >= abs(dx)) {
                                    change.consume()
                                    break
                                }
                                touchPosition = liquidNavigationRubberBand(
                                    liquidNavigationRawPosition(change.position.x, width.toFloat(), count) + grabOffset,
                                    count,
                                )
                                val currentHapticIndex = liquidNavigationIndex(touchPosition, count, isRtl)
                                if (currentHapticIndex != lastHapticIndex) {
                                    lastHapticIndex = currentHapticIndex
                                    captionAtPress = currentHapticIndex
                                    haptics.segmentTick()
                                }
                                touchY = (dy / height.coerceAtLeast(1)).coerceIn(-0.2f, 0.2f)
                                if (!change.pressed) {
                                    if (dragged) {
                                        change.consume()
                                        val destination = liquidNavigationIndex(touchPosition, count, isRtl)
                                        if (destination != selected) scrub(destination)
                                        haptics.confirm()
                                    }
                                    break
                                }
                                if (abs(dx) > viewConfiguration.touchSlop && abs(dx) > abs(dy)) dragged = true
                                if (dragged) change.consume()
                            }
                        } finally {
                            pressed = false
                            touchY = 0f
                            releaseGeneration++
                        }
                    }
                },
        ) {
            NavigationGlyphs(
                items = items,
                selectedIndex = selectedIndex,
                captionIndex = activeIndex,
                weights = weights,
                neutral = neutralInk,
                active = if (pressed) neutralInk else ink,
                captured = false,
                onSelect = {
                    haptics.click()
                    select(it)
                },
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier.align(AbsoluteAlignment.TopLeft).absoluteOffset {
                    IntOffset(lensXPx.roundToInt(), 0)
                }.width(lensWidth).fillMaxHeight().graphicsLayer {
                    val amount = lift.coerceIn(0f, 1f)
                    val flow = ((currentPosition() - trailingPosition.value) * 2f).coerceIn(-1f, 1f)
                    // Keep the clearer selection window visible at rest.
                    scaleX = 1f + amount * (pressedScale - 1f + 0.012f * abs(flow))
                    scaleY = scaleX
                    translationY = (-1.dp.toPx() + touchY * 4.dp.toPx()) * amount
                    shape = LensShape
                    clip = false
                    shadowElevation = (1.5.dp.toPx() + 3.5.dp.toPx() * amount)
                    ambientShadowColor = Color.Black.copy(alpha = 0.08f)
                    spotShadowColor = Color.Black.copy(alpha = 0.16f)
                }.testTag("liquid_navigation_lens")
                    .liquidBubbleHighlight(isDark) { 0.25f + 0.75f * lift.coerceIn(0f, 1f) }
                    .then(
                        if (isAgslLiquidSupported) {
                            Modifier.liquid(railState) {
                                val amount = lift.coerceIn(0f, 1f)
                                shape = LensShape
                                frost = 0.dp
                                refraction = 0.08f + 0.37f * amount
                                curve = 0.04f + 0.16f * amount
                                edge = 0.012f + 0.023f * amount
                                dispersion = 0.14f * amount
                                saturation = 1.10f
                                tint = Color.White.copy(alpha = if (isDark) 0.012f else 0.018f)
                            }
                        } else {
                            Modifier
                                .clip(LensShape)
                                .background(
                                    Brush.verticalGradient(
                                        0f to Color.White.copy(alpha = if (isDark) 0.16f else 0.55f),
                                        0.5f to Color.White.copy(alpha = if (isDark) 0.07f else 0.25f),
                                        1f to Color.White.copy(alpha = if (isDark) 0.11f else 0.35f),
                                    ),
                                )
                                .drawBehind {
                                    val amount = lift.coerceIn(0f, 1f)
                                    if (amount > 0.02f) {
                                        // Subtle chromatic edge dispersion only while actively dragged
                                        drawRoundRect(
                                            brush = Brush.sweepGradient(
                                                listOf(
                                                    Color(0xFF60A5FA),
                                                    Color(0xFFA78BFA),
                                                    Color(0xFFF472B6),
                                                    Color(0xFF34D399),
                                                    Color(0xFF60A5FA),
                                                ),
                                            ),
                                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.minDimension * 0.5f),
                                            alpha = 0.28f * amount,
                                            style = Stroke(width = 1.6.dp.toPx()),
                                        )
                                    }
                                }
                        }
                    ),
            ) {
                if (!isAgslLiquidSupported) {
                    val mag = 1.0f + 0.055f * lift.coerceIn(0f, 1f)
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clearAndSetSemantics { }
                            .graphicsLayer {
                                scaleX = mag
                                scaleY = mag
                            }
                            .layout { measurable, constraints ->
                                val fullW = innerWidthPx.roundToInt().coerceAtLeast(1)
                                val placeable = measurable.measure(
                                    Constraints.fixed(fullW, constraints.maxHeight),
                                )
                                layout(constraints.maxWidth, constraints.maxHeight) {
                                    placeable.place(-lensXPx.roundToInt(), 0)
                                }
                            },
                    ) {
                        NavigationGlyphs(
                            items = items,
                            selectedIndex = selectedIndex,
                            captionIndex = activeIndex,
                            weights = weights,
                            neutral = ink,
                            active = ink,
                            captured = true,
                            onSelect = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
}

/** The collapsed bar: the same glass rail as a circle holding only the active tab's icon. */
@Composable
fun LiquidNavigationPill(
    liquidState: LiquidState,
    item: LiquidNavigationItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isDark: Boolean = isSystemInDarkTheme(),
) {
    Box(
        modifier.railShadow()
            .then(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Modifier
                        .background(MaterialTheme.colorScheme.surface, CircleShape)
                        .navigationRail(liquidState, railTint(isDark))
                } else {
                    Modifier
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.72f), CircleShape)
                        .background(railTint(isDark), CircleShape)
                        .liquidBubbleHighlight(isDark) { 0.5f }
                }
            )
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        item.DrawIcon(
            isSelected = true,
            tint = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface,
            size = 24.dp,
        )
    }
}

private fun railTint(isDark: Boolean): Color =
    if (isDark) Color(0xFF111319).copy(alpha = 0.32f) else Color.White.copy(alpha = 0.30f)

private fun Modifier.railShadow(): Modifier = shadow(
    8.dp, CircleShape, clip = false,
    ambientColor = Color.Black.copy(alpha = 0.10f),
    spotColor = Color.Black.copy(alpha = 0.14f),
)

/** Sample headroom without changing hit areas or painting over adjacent overlays. */
private fun Modifier.captureHeadroom(padding: Dp): Modifier = layout { measurable, constraints ->
    val inset = padding.roundToPx()
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val placeable = measurable.measure(Constraints.fixed(width + inset * 2, height + inset * 2))
    layout(width, height) { placeable.place(-inset, -inset) }
}

// 12dp matches the mini player's base glass blur so the docked row reads as one frost.
private fun Modifier.navigationRail(state: LiquidState, color: Color, blurRadius: Dp = 12.dp): Modifier = liquid(state) {
    shape = CircleShape
    frost = blurRadius
    refraction = 0.07f
    curve = 0.12f
    edge = 0.012f
    saturation = 1.1f
    dispersion = 0f
    tint = color
}
