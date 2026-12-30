/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package moe.rukamori.archivetune.ui.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SheetState
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.LocalAnimationsDisabled
import moe.rukamori.archivetune.LocalMarqueeEnabled
import moe.rukamori.archivetune.designsystem.R
import moe.rukamori.archivetune.constants.CROSSFADE_SLIDER_DEFAULT_SECONDS
import moe.rukamori.archivetune.constants.CROSSFADE_SLIDER_RANGE
import moe.rukamori.archivetune.constants.CROSSFADE_SLIDER_STEPS
import moe.rukamori.archivetune.constants.CROSSFADE_SLIDER_STEP_SECONDS
import moe.rukamori.archivetune.constants.HISTORY_DURATION_DEFAULT
import moe.rukamori.archivetune.constants.HISTORY_DURATION_RANGE
import moe.rukamori.archivetune.ui.settings.SettingsDimensions
import moe.rukamori.archivetune.ui.theme.OzoneSegmentPosition
import moe.rukamori.archivetune.ui.theme.ozoneClickable
import moe.rukamori.archivetune.ui.theme.ozoneSegmentPosition
import kotlin.math.roundToInt

val LocalPreferenceInGroup = compositionLocalOf { false }

enum class PreferenceGroupPosition { Single, First, Middle, Last }

val LocalPreferenceGroupPosition = compositionLocalOf<PreferenceGroupPosition?> { null }
val LocalPreferenceItemIndex = compositionLocalOf { 0 }
val LocalPreferenceFrostedStyle = compositionLocalOf { false }

internal val PrefOuterCorner = 24.dp
internal val PrefInnerCorner = 6.dp
internal val PrefSegmentGap = 2.5.dp
internal val PrefRowPaddingH = 16.dp
internal val PrefRowPaddingV = 14.dp
internal val PrefIconBoxSize = 44.dp
internal val PrefIconSize = 21.dp
internal val PrefIconGap = 14.dp
internal const val PrefTonalTransitionMs = 450

private val PreferenceGroupHorizontalPadding = SettingsDimensions.ScreenHorizontalPadding

/**
 * Clean Material You Expressive squircle badge shape matching main SettingsScreen.
 */
@Composable
fun rememberPreferenceIconShape(key: Any? = LocalPreferenceItemIndex.current): Shape =
    remember { RoundedCornerShape(14.dp) }

/**
 * Shared 44.dp Material You Expressive tonal squircle icon badge used by both
 * PreferenceEntry and Material3SettingsGroup. Cycles tastefully through
 * primaryContainer / secondaryContainer / tertiaryContainer and animates corner morph
 * (14.dp -> 18.dp) plus spring pop scale (1.0 -> 0.92 -> 1.06 -> 1.0) on press.
 */
@Composable
internal fun PreferenceTonalIconBadge(
    index: Int,
    isPressed: Boolean,
    showBadge: Boolean = false,
    isHighlighted: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val animationsDisabled = LocalAnimationsDisabled.current
    val visualMode = moe.rukamori.archivetune.LocalVisualPerformanceMode.current
    val isReducedMotion = visualMode == moe.rukamori.archivetune.VisualPerformanceMode.REDUCED_MOTION
    val isCinemaLite = visualMode == moe.rukamori.archivetune.VisualPerformanceMode.CINEMA_LITE || (animationsDisabled && !isReducedMotion)
    val scheme = MaterialTheme.colorScheme
    val isFrosted = LocalPreferenceFrostedStyle.current
    val isDark = scheme.surface.luminance() < 0.5f
    val toneIndex = if (isHighlighted) 0 else kotlin.math.abs(index) % 3
    val rawContainer =
        when (toneIndex) {
            0 -> scheme.primaryContainer
            1 -> scheme.secondaryContainer
            else -> scheme.tertiaryContainer
        }
    val targetContainer =
        if (isFrosted) {
            rawContainer.copy(alpha = if (isDark) 0.64f else 0.78f)
        } else {
            rawContainer
        }
    val targetContent =
        when (toneIndex) {
            0 -> scheme.onPrimaryContainer
            1 -> scheme.onSecondaryContainer
            else -> scheme.onTertiaryContainer
        }
    val colorSpec =
        when {
            isReducedMotion -> snap<Color>()
            isCinemaLite -> tween<Color>(durationMillis = 140, easing = androidx.compose.animation.core.FastOutSlowInEasing)
            else -> tween<Color>(durationMillis = PrefTonalTransitionMs)
        }
    val containerColor by animateColorAsState(
        targetValue = targetContainer,
        animationSpec = colorSpec,
        label = "prefBadgeContainer",
    )
    val contentColor by animateColorAsState(
        targetValue = targetContent,
        animationSpec = colorSpec,
        label = "prefBadgeContent",
    )
    val dotRingColor by animateColorAsState(
        targetValue = scheme.surfaceContainer,
        animationSpec = colorSpec,
        label = "prefBadgeDotRing",
    )

    val cornerRadius by animateDpAsState(
        targetValue = if (isPressed) 18.dp else 14.dp,
        animationSpec =
            when {
                isReducedMotion -> snap()
                isCinemaLite -> tween(durationMillis = 140, easing = androidx.compose.animation.core.FastOutSlowInEasing)
                else -> spring(dampingRatio = 0.50f, stiffness = 460f)
            },
        label = "prefSquircleCorner",
    )

    val popScale = remember { Animatable(1f) }
    LaunchedEffect(isPressed, visualMode, animationsDisabled) {
        if (isReducedMotion) {
            popScale.snapTo(1f)
            return@LaunchedEffect
        }
        if (isCinemaLite) {
            popScale.animateTo(
                targetValue = if (isPressed) 0.96f else 1f,
                animationSpec = tween(durationMillis = 140, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            )
            return@LaunchedEffect
        }
        if (isPressed) {
            popScale.animateTo(
                targetValue = 0.92f,
                animationSpec = spring(dampingRatio = 0.65f, stiffness = 620f),
            )
        } else if (popScale.value < 0.99f) {
            popScale.animateTo(
                targetValue = 1.06f,
                animationSpec = spring(dampingRatio = 0.50f, stiffness = 460f),
            )
            popScale.animateTo(
                targetValue = 1.0f,
                animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f),
            )
        }
    }

    val badgeShape = RoundedCornerShape(cornerRadius)
    val badgeBorderColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)

    Box(
        modifier =
            modifier
                .size(PrefIconBoxSize)
                .graphicsLayer {
                    scaleX = popScale.value
                    scaleY = popScale.value
                }
                .clip(badgeShape)
                .background(containerColor)
                .then(
                    if (isFrosted) {
                        Modifier.border(0.5.dp, badgeBorderColor, badgeShape)
                    } else {
                        Modifier
                    },
                ),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            Box(
                modifier = Modifier.size(PrefIconSize),
                contentAlignment = Alignment.Center,
            ) {
                content()
            }
        }

        if (showBadge) {
            Box(
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = (-3).dp, y = 3.dp)
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(dotRingColor),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(scheme.tertiary),
                )
            }
        }
    }
}

internal fun segmentedPreferenceItemShape(
    index: Int,
    count: Int,
): Shape {
    val large = PrefOuterCorner
    val small = PrefInnerCorner
    return when {
        count <= 1 -> RoundedCornerShape(large)
        index == 0 ->
            RoundedCornerShape(
                topStart = large,
                topEnd = large,
                bottomEnd = small,
                bottomStart = small,
            )
        index == count - 1 ->
            RoundedCornerShape(
                topStart = small,
                topEnd = small,
                bottomEnd = large,
                bottomStart = large,
            )
        else -> RoundedCornerShape(small)
    }
}

private fun preferenceItemShapeForPosition(position: PreferenceGroupPosition?): Shape =
    when (position) {
        null,
        PreferenceGroupPosition.Single,
        -> segmentedPreferenceItemShape(index = 0, count = 1)
        PreferenceGroupPosition.First -> segmentedPreferenceItemShape(index = 0, count = 2)
        PreferenceGroupPosition.Middle -> segmentedPreferenceItemShape(index = 1, count = 3)
        PreferenceGroupPosition.Last -> segmentedPreferenceItemShape(index = 1, count = 2)
    }

@Composable
fun PreferenceEntry(
    modifier: Modifier = Modifier,
    title: @Composable () -> Unit,
    description: String? = null,
    content: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    isEnabled: Boolean = true,
    showChevron: Boolean = false,
    shape: Shape? = null,
    trailingBadge: String? = null,
) {
    val animationsDisabled = LocalAnimationsDisabled.current
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val interactive = isEnabled && onClick != null

    val scale by animateFloatAsState(
        targetValue = if (isPressed && interactive) 0.985f else 1f,
        animationSpec =
            if (animationsDisabled) snap() else spring(dampingRatio = 0.58f, stiffness = 480f),
        label = "prefScale",
    )

    val chevronShift by animateDpAsState(
        targetValue = if (isPressed && interactive) 3.dp else 0.dp,
        animationSpec =
            if (animationsDisabled) snap() else spring(dampingRatio = 0.55f, stiffness = 460f),
        label = "prefChevronShift",
    )

    val scheme = MaterialTheme.colorScheme
    val isFrosted = LocalPreferenceFrostedStyle.current
    val isDark = scheme.surface.luminance() < 0.5f
    val colorSpec = if (animationsDisabled) snap<Color>() else tween<Color>(durationMillis = 120)
    val baseRowBg =
        if (isFrosted) {
            scheme.surfaceContainer.copy(alpha = if (isDark) 0.72f else 0.78f)
        } else {
            scheme.surfaceContainer
        }
    val pressedRowBg =
        if (isFrosted) {
            scheme.surfaceContainerHigh.copy(alpha = if (isDark) 0.84f else 0.88f)
        } else {
            scheme.surfaceContainerHigh
        }
    val rowBackground by animateColorAsState(
        targetValue = if (isPressed && interactive) pressedRowBg else baseRowBg,
        animationSpec = colorSpec,
        label = "prefRowBg",
    )

    val isInGroup = LocalPreferenceInGroup.current
    val groupPosition = LocalPreferenceGroupPosition.current
    val resolvedShape = shape ?: preferenceItemShapeForPosition(if (isInGroup) groupPosition else PreferenceGroupPosition.Single)
    val hairlineBorderColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)

    val boxModifier =
        modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(resolvedShape)
            .background(rowBackground)
            .then(
                if (isFrosted) {
                    Modifier.border(0.5.dp, hairlineBorderColor, resolvedShape)
                } else {
                    Modifier
                },
            )
            .then(
                if (interactive) {
                    Modifier
                        .focusable()
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onClick?.invoke()
                            },
                        )
                } else {
                    Modifier
                },
            )
            .alpha(if (isEnabled) 1f else 0.5f)

    Box(modifier = boxModifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .padding(
                        horizontal = PrefRowPaddingH,
                        vertical = PrefRowPaddingV,
                    ),
        ) {
            if (icon != null) {
                PreferenceTonalIconBadge(
                    index = LocalPreferenceItemIndex.current,
                    isPressed = isPressed && interactive,
                    content = icon,
                )
                Spacer(Modifier.width(PrefIconGap))
            }

            Column(
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.weight(1f),
            ) {
                ProvideTextStyle(
                    MaterialTheme.typography.titleMedium.copy(
                        fontSize = 15.5.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Medium,
                        color = scheme.onSurface,
                    ),
                ) {
                    title()
                }
                if (description != null) {
                    Spacer(Modifier.height(2.5.dp))
                    Text(
                        text = description,
                        fontSize = 12.5.sp,
                        lineHeight = 16.5.sp,
                        color = scheme.onSurfaceVariant,
                        maxLines = 2,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                content?.invoke()
            }

            if (trailingContent != null) {
                Spacer(Modifier.width(10.dp))
                Box(modifier = Modifier.align(Alignment.CenterVertically)) {
                    trailingContent()
                }
            } else if (trailingBadge != null || showChevron) {
                Spacer(Modifier.width(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (trailingBadge != null) {
                        Box(
                            modifier =
                                Modifier
                                    .widthIn(max = 128.dp)
                                    .clip(CircleShape)
                                    .background(scheme.surfaceContainerHigh)
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = trailingBadge,
                                style =
                                    TextStyle(
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = scheme.onSurfaceVariant,
                                        fontFeatureSettings = "tnum",
                                    ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (showChevron) {
                        if (trailingBadge != null) {
                            Spacer(Modifier.width(6.dp))
                        }
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_right),
                            contentDescription = null,
                            modifier =
                                Modifier
                                    .size(17.dp)
                                    .graphicsLayer {
                                        translationX = chevronShift.toPx()
                                    },
                            tint = scheme.onSurfaceVariant.copy(alpha = 0.62f),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> SegmentedPreference(
    modifier: Modifier = Modifier,
    title: @Composable () -> Unit,
    description: String? = null,
    icon: (@Composable () -> Unit)? = null,
    selectedValue: T,
    values: List<T>,
    valueText: @Composable (T) -> String,
    onValueSelected: (T) -> Unit,
    isEnabled: Boolean = true,
) {
    PreferenceEntry(
        modifier = modifier,
        title = title,
        description = description,
        icon = icon,
        isEnabled = isEnabled,
        content = {
            Spacer(Modifier.height(12.dp))
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier.fillMaxWidth(),
            ) {
                values.forEachIndexed { index, value ->
                    SegmentedButton(
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = values.size),
                        onClick = { onValueSelected(value) },
                        selected = value == selectedValue,
                        enabled = isEnabled,
                        colors =
                            SegmentedButtonDefaults.colors(
                                activeContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                activeContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                inactiveContainerColor = MaterialTheme.colorScheme.surface,
                                inactiveContentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                    ) {
                        Text(
                            text = valueText(value),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        },
    )
}

@Composable
inline fun <reified T : Enum<T>> EnumSegmentedPreference(
    modifier: Modifier = Modifier,
    noinline title: @Composable () -> Unit,
    description: String? = null,
    noinline icon: (@Composable () -> Unit)? = null,
    selectedValue: T,
    noinline valueText: @Composable (T) -> String,
    noinline onValueSelected: (T) -> Unit,
    isEnabled: Boolean = true,
) {
    val values = remember { enumValues<T>().toList() }

    SegmentedPreference(
        modifier = modifier,
        title = title,
        description = description,
        icon = icon,
        selectedValue = selectedValue,
        values = values,
        valueText = valueText,
        onValueSelected = onValueSelected,
        isEnabled = isEnabled,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> ListPreference(
    modifier: Modifier = Modifier,
    title: @Composable () -> Unit,
    description: String? = null,
    icon: (@Composable () -> Unit)? = null,
    selectedValue: T,
    values: List<T>,
    valueText: @Composable (T) -> String,
    valueDescription: (@Composable (T) -> String)? = null,
    onValueSelected: (T) -> Unit,
    isEnabled: Boolean = true,
) {
    var showBottomSheet by remember {
        mutableStateOf(false)
    }
    @Suppress("DEPRECATION")
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val coroutineScope = rememberCoroutineScope()

    if (showBottomSheet) {
        PreferenceSelectionBottomSheet(
            title = title,
            values = values,
            selectedValue = selectedValue,
            valueText = valueText,
            valueDescription = valueDescription,
            sheetState = sheetState,
            onDismiss = { showBottomSheet = false },
            onValueSelected = { value ->
                onValueSelected(value)
                coroutineScope
                    .launch {
                        sheetState.hide()
                    }.invokeOnCompletion {
                        showBottomSheet = false
                    }
            },
        )
    }

    PreferenceEntry(
        modifier = modifier,
        title = title,
        description = description,
        icon = icon,
        trailingBadge = valueText(selectedValue),
        showChevron = true,
        onClick = { showBottomSheet = true },
        isEnabled = isEnabled,
    )
}

@Composable
inline fun <reified T : Enum<T>> EnumListPreference(
    modifier: Modifier = Modifier,
    noinline title: @Composable () -> Unit,
    description: String? = null,
    noinline icon: (@Composable () -> Unit)?,
    selectedValue: T,
    noinline valueText: @Composable (T) -> String,
    noinline onValueSelected: (T) -> Unit,
    isEnabled: Boolean = true,
) {
    val values = remember { enumValues<T>().toList() }

    ListPreference(
        modifier = modifier,
        title = title,
        description = description,
        icon = icon,
        selectedValue = selectedValue,
        values = values,
        valueText = valueText,
        onValueSelected = onValueSelected,
        isEnabled = isEnabled,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> PreferenceSelectionBottomSheet(
    title: @Composable () -> Unit,
    values: List<T>,
    selectedValue: T,
    valueText: @Composable (T) -> String,
    valueDescription: (@Composable (T) -> String)? = null,
    sheetState: SheetState,
    onDismiss: () -> Unit,
    onValueSelected: (T) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        dragHandle = null,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SettingsDimensions.BottomSheetHorizontalPadding)
                .padding(bottom = SettingsDimensions.BottomSheetBottomPadding)
                .navigationBarsPadding(),
            shape = RoundedCornerShape(SettingsDimensions.BottomSheetCornerRadius),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(
                width = SettingsDimensions.GlassBorderThickness,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
            ),
            tonalElevation = 6.dp,
            shadowElevation = 10.dp,
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = SettingsDimensions.BottomSheetContentPaddingH)
                        .padding(top = SettingsDimensions.BottomSheetContentPaddingTop, bottom = SettingsDimensions.BottomSheetContentPaddingBottom),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(bottom = SettingsDimensions.BottomSheetDragHandleBottomPadding)
                        .size(width = SettingsDimensions.BottomSheetDragHandleWidth, height = SettingsDimensions.BottomSheetDragHandleHeight)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)),
                )

                ProvideTextStyle(
                    MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(bottom = SettingsDimensions.BottomSheetTitleBottomPadding),
                    ) {
                        title()
                    }
                }

                LazyColumn(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = SettingsDimensions.BottomSheetListMaxHeight),
                ) {
                    itemsIndexed(
                        items = values,
                        key = { index, value -> preferenceOptionKey(index, value) },
                        contentType = { _, _ -> "preference_option" },
                    ) { index, value ->
                        val shape = segmentedPreferenceItemShape(index, values.size)
                        val position = ozoneSegmentPosition(index, values.size)
                        val isLast = index == values.lastIndex
                        PreferenceSelectionOption(
                            text = valueText(value),
                            description = valueDescription?.invoke(value),
                            selected = value == selectedValue,
                            shape = shape,
                            position = position,
                            modifier = Modifier.padding(bottom = if (isLast) 0.dp else SettingsDimensions.SegmentedItemGap),
                            onClick = { onValueSelected(value) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PreferenceSelectionOption(
    text: String,
    description: String? = null,
    selected: Boolean,
    shape: Shape,
    position: OzoneSegmentPosition = OzoneSegmentPosition.Single,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme
    val contentColor =
        if (selected) scheme.onPrimaryContainer else scheme.onSurface
    val descriptionColor =
        if (selected) scheme.onPrimaryContainer.copy(alpha = 0.80f) else scheme.onSurfaceVariant

    val backgroundColor =
        if (selected) scheme.primaryContainer else scheme.surfaceContainer

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .ozoneClickable(
                    pressedScale = 0.985f,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClick()
                    },
                )
                .clip(shape)
                .background(backgroundColor)
                .padding(
                    horizontal = 18.dp,
                    vertical = 14.dp,
                ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = contentColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (description != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = description,
                        fontSize = 12.5.sp,
                        lineHeight = 16.5.sp,
                        color = descriptionColor,
                        maxLines = 3,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (selected) {
                Spacer(Modifier.width(SettingsDimensions.BottomSheetOptionIconSpacing))
                Icon(
                    painter = painterResource(R.drawable.check),
                    contentDescription = null,
                    tint = scheme.onPrimaryContainer,
                    modifier = Modifier.size(SettingsDimensions.BottomSheetOptionIconSize),
                )
            }
        }
    }
}

private fun preferenceOptionKey(
    index: Int,
    value: Any?,
): String {
    val valueKey =
        when (value) {
            is Enum<*> -> value.name
            null -> "null"
            else -> value.hashCode().toString()
        }
    return "${value?.javaClass?.name.orEmpty()}:$valueKey:$index"
}

@Composable
fun SwitchPreference(
    modifier: Modifier = Modifier,
    title: @Composable () -> Unit,
    description: String? = null,
    icon: (@Composable () -> Unit)? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    isEnabled: Boolean = true,
) {
    val haptic = LocalHapticFeedback.current
    val toggleWithHaptic: (Boolean) -> Unit = { next ->
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onCheckedChange(next)
    }

    PreferenceEntry(
        modifier = modifier,
        title = title,
        description = description,
        icon = icon,
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = toggleWithHaptic,
                enabled = isEnabled,
                thumbContent = {
                    AnimatedContent(
                        targetState = checked,
                        transitionSpec = {
                            fadeIn(tween(100)) togetherWith fadeOut(tween(100))
                        },
                        label = "switchThumbIcon",
                    ) { isChecked ->
                        Icon(
                            painter =
                                painterResource(
                                    id = if (isChecked) R.drawable.check else R.drawable.close,
                                ),
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize),
                        )
                    }
                },
                colors =
                    SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary,
                        checkedIconColor = MaterialTheme.colorScheme.primary,
                        uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        uncheckedIconColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        uncheckedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
            )
        },
        onClick = { onCheckedChange(!checked) },
        isEnabled = isEnabled,
    )
}

@Composable
fun EditTextPreference(
    modifier: Modifier = Modifier,
    title: @Composable () -> Unit,
    icon: (@Composable () -> Unit)? = null,
    value: String,
    onValueChange: (String) -> Unit,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
    isInputValid: (String) -> Boolean = { true },
    isEnabled: Boolean = true,
    isMasked: Boolean = false,
) {
    var showDialog by remember {
        mutableStateOf(false)
    }

    if (showDialog) {
        TextFieldDialog(
            title = title,
            initialTextFieldValue =
                TextFieldValue(
                    text = value,
                    selection = TextRange(value.length),
                ),
            singleLine = singleLine,
            keyboardOptions = keyboardOptions,
            isInputValid = isInputValid,
            isMasked = isMasked,
            onDone = onValueChange,
            onDismiss = { showDialog = false },
        )
    }

    var isRevealed by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(isRevealed) {
        if (isRevealed) {
            delay(5000)
            isRevealed = false
        }
    }

    PreferenceEntry(
        modifier = modifier,
        title = title,
        description = if (isMasked) null else value,
        content = if (isMasked && value.isNotBlank()) {
            {
                Spacer(Modifier.height(SettingsDimensions.SegmentedRowSpacing))
                SpoilerVeil(
                    revealed = isRevealed,
                    onRevealChange = { isRevealed = true },
                    modifier = Modifier.wrapContentWidth(),
                ) {
                    Text(
                        text = value,
                        fontSize = 12.5.sp,
                        lineHeight = 16.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else null,
        icon = icon,
        onClick = { showDialog = true },
        isEnabled = isEnabled,
    )
}

@Composable
fun NumberEditTextPreference(
    modifier: Modifier = Modifier,
    title: @Composable () -> Unit,
    icon: (@Composable () -> Unit)? = null,
    value: Int,
    onValueChange: (Int) -> Unit,
    isInputValid: (String) -> Boolean = { it.toIntOrNull() != null },
    isEnabled: Boolean = true,
) {
    var showDialog by remember {
        mutableStateOf(false)
    }

    if (showDialog) {
        TextFieldDialog(
            title = title,
            initialTextFieldValue =
                TextFieldValue(
                    text = value.toString(),
                    selection = TextRange(value.toString().length),
                ),
            singleLine = true,
            keyboardOptions =
                KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done,
                ),
            isInputValid = isInputValid,
            onDone = { it.toIntOrNull()?.let(onValueChange) },
            onDismiss = { showDialog = false },
        )
    }

    PreferenceEntry(
        modifier = modifier,
        title = title,
        description = value.toString(),
        icon = icon,
        onClick = { showDialog = true },
        isEnabled = isEnabled,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SliderPreference(
    modifier: Modifier = Modifier,
    title: @Composable () -> Unit,
    icon: (@Composable () -> Unit)? = null,
    value: Int,
    onValueChange: (Int) -> Unit,
    isEnabled: Boolean = true,
) {
    var showDialog by remember {
        mutableStateOf(false)
    }

    var sliderValue by remember(value) {
        mutableFloatStateOf(value.toFloat())
    }

    if (showDialog) {
        ActionPromptDialog(
            titleBar = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = stringResource(R.string.history_duration),
                        overflow = TextOverflow.Ellipsis,
                        maxLines = 1,
                        style = MaterialTheme.typography.headlineSmall,
                    )
                }
            },
            onDismiss = { showDialog = false },
            onConfirm = {
                showDialog = false
                onValueChange.invoke(sliderValue.roundToInt())
            },
            onCancel = {
                sliderValue = value.toFloat()
                showDialog = false
            },
            onReset = {
                sliderValue = HISTORY_DURATION_DEFAULT.toFloat()
            },
            content = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text =
                            pluralStringResource(
                                R.plurals.seconds,
                                sliderValue.roundToInt(),
                                sliderValue.roundToInt(),
                            ),
                        style = MaterialTheme.typography.bodyLarge,
                    )

                    Spacer(Modifier.height(12.dp))

                    Text(
                        text = stringResource(R.string.history_duration_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )

                    Spacer(Modifier.height(16.dp))

                    val sliderHaptic = LocalHapticFeedback.current
                    var lastHapticStep by remember { mutableIntStateOf(sliderValue.roundToInt()) }
                    val sliderState =
                        rememberSliderState(
                            value = sliderValue,
                            steps = 10,
                            valueRange = HISTORY_DURATION_RANGE,
                            onValueChangeFinished = {},
                        )
                    sliderState.onValueChange = { next ->
                        sliderValue = next
                        val step = next.roundToInt()
                        if (step != lastHapticStep) {
                            lastHapticStep = step
                            sliderHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                    sliderState.value = sliderValue

                    Slider(
                        state = sliderState,
                        modifier = Modifier.fillMaxWidth(),
                        colors =
                            SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            ),
                        track = {
                            SliderDefaults.Track(
                                sliderState = sliderState,
                                trackCornerSize = 12.dp,
                            )
                        },
                    )
                }
            },
        )
    }

    PreferenceEntry(
        modifier = modifier,
        title = title,
        icon = icon,
        trailingBadge = "${value} s",
        showChevron = true,
        onClick = { showDialog = true },
        isEnabled = isEnabled,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CrossfadeSliderPreference(
    modifier: Modifier = Modifier,
    valueSeconds: Float,
    onValueChange: (Float) -> Unit,
    isEnabled: Boolean = true,
) {
    var showDialog by remember {
        mutableStateOf(false)
    }

    fun snapToStep(value: Float): Float =
        ((value / CROSSFADE_SLIDER_STEP_SECONDS).roundToInt() * CROSSFADE_SLIDER_STEP_SECONDS)
            .coerceIn(CROSSFADE_SLIDER_RANGE)

    var sliderValue by remember {
        mutableFloatStateOf(valueSeconds.coerceIn(CROSSFADE_SLIDER_RANGE))
    }

    if (showDialog) {
        ActionPromptDialog(
            titleBar = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = stringResource(R.string.audio_crossfade_dialog_title),
                        overflow = TextOverflow.Ellipsis,
                        maxLines = 1,
                        style = MaterialTheme.typography.headlineSmall,
                    )
                }
            },
            onDismiss = { showDialog = false },
            onConfirm = {
                val rounded = snapToStep(sliderValue)
                sliderValue = rounded
                showDialog = false
                onValueChange.invoke(rounded)
            },
            onCancel = {
                sliderValue = valueSeconds.coerceIn(CROSSFADE_SLIDER_RANGE)
                showDialog = false
            },
            onReset = {
                sliderValue = CROSSFADE_SLIDER_DEFAULT_SECONDS
            },
            content = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val rounded = snapToStep(sliderValue)
                    val isWhole =
                        (rounded - rounded.roundToInt().toFloat()).let { delta ->
                            kotlin.math.abs(delta) < 0.001f
                        }
                    val displayValue =
                        if (isWhole) rounded.roundToInt().toString() else String.format(java.util.Locale.getDefault(), "%.1f", rounded)
                    Text(
                        text =
                            if (rounded <= 0f) {
                                stringResource(R.string.dark_theme_off)
                            } else {
                                stringResource(R.string.audio_crossfade_seconds, displayValue)
                            },
                        style = MaterialTheme.typography.bodyLarge,
                    )

                    Spacer(Modifier.height(12.dp))

                    Text(
                        text = stringResource(R.string.audio_crossfade_description),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )

                    Spacer(Modifier.height(16.dp))

                    val crossfadeHaptic = LocalHapticFeedback.current
                    var lastCrossfadeStep by remember { mutableIntStateOf((snapToStep(sliderValue) / CROSSFADE_SLIDER_STEP_SECONDS).roundToInt()) }
                    val crossfadeSliderState =
                        rememberSliderState(
                            value = sliderValue,
                            steps = CROSSFADE_SLIDER_STEPS,
                            valueRange = CROSSFADE_SLIDER_RANGE,
                            onValueChangeFinished = {},
                        )
                    crossfadeSliderState.onValueChange = { next ->
                        val clamped = next.coerceIn(CROSSFADE_SLIDER_RANGE)
                        sliderValue = clamped
                        val step = (snapToStep(clamped) / CROSSFADE_SLIDER_STEP_SECONDS).roundToInt()
                        if (step != lastCrossfadeStep) {
                            lastCrossfadeStep = step
                            crossfadeHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                    crossfadeSliderState.value = sliderValue

                    Slider(
                        state = crossfadeSliderState,
                        modifier = Modifier.fillMaxWidth(),
                        colors =
                            SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            ),
                        track = {
                            SliderDefaults.Track(
                                sliderState = crossfadeSliderState,
                                trackCornerSize = 12.dp,
                            )
                        },
                    )
                }
            },
        )
    }

    val rounded = snapToStep(valueSeconds)
    val isWhole =
        (rounded - rounded.roundToInt().toFloat()).let { delta ->
            kotlin.math.abs(delta) < 0.001f
        }
    val displayValue =
        if (isWhole) rounded.roundToInt().toString() else String.format(java.util.Locale.getDefault(), "%.1f", rounded)
    val badgeText =
        if (rounded <= 0f) {
            stringResource(R.string.dark_theme_off)
        } else {
            "${displayValue} s"
        }

    PreferenceEntry(
        modifier = modifier,
        title = { Text(stringResource(R.string.audio_crossfade_title)) },
        description = stringResource(R.string.audio_crossfade_description),
        icon = { Icon(painterResource(R.drawable.graphic_eq), null) },
        trailingBadge = badgeText,
        showChevron = true,
        onClick = { if (isEnabled) showDialog = true },
        isEnabled = isEnabled,
    )
}

@Composable
fun NumberPickerPreference(
    modifier: Modifier = Modifier,
    title: @Composable () -> Unit,
    icon: (@Composable () -> Unit)? = null,
    value: Int,
    onValueChange: (Int) -> Unit,
    minValue: Int = 0,
    maxValue: Int = 10,
    valueText: (Int) -> String = { it.toString() },
    isEnabled: Boolean = true,
) {
    var showDialog by remember {
        mutableStateOf(false)
    }

    var sliderValue by remember {
        mutableFloatStateOf(value.toFloat())
    }

    if (showDialog) {
        ActionPromptDialog(
            titleBar = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    title()
                }
            },
            onDismiss = { showDialog = false },
            onConfirm = {
                val rounded = sliderValue.roundToInt().coerceIn(minValue, maxValue)
                sliderValue = rounded.toFloat()
                showDialog = false
                onValueChange.invoke(rounded)
            },
            onCancel = {
                sliderValue = value.toFloat()
                showDialog = false
            },
            onReset = {
                sliderValue = minValue.toFloat()
            },
            content = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val rounded = sliderValue.roundToInt().coerceIn(minValue, maxValue)
                    Text(
                        text = valueText(rounded),
                        style = MaterialTheme.typography.bodyLarge,
                    )

                    Spacer(Modifier.height(16.dp))

                    val pickerHaptic = LocalHapticFeedback.current
                    var lastPickerStep by remember { mutableIntStateOf(sliderValue.roundToInt()) }
                    val pickerSliderState =
                        rememberSliderState(
                            value = sliderValue,
                            steps = (maxValue - minValue - 1).coerceAtLeast(0),
                            valueRange = minValue.toFloat()..maxValue.toFloat(),
                            onValueChangeFinished = {},
                        )
                    pickerSliderState.onValueChange = { next ->
                        val clamped = next.coerceIn(minValue.toFloat(), maxValue.toFloat())
                        sliderValue = clamped
                        val step = clamped.roundToInt()
                        if (step != lastPickerStep) {
                            lastPickerStep = step
                            pickerHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                    pickerSliderState.value = sliderValue

                    Slider(
                        state = pickerSliderState,
                        modifier = Modifier.fillMaxWidth(),
                        colors =
                            SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            ),
                        track = {
                            SliderDefaults.Track(
                                sliderState = pickerSliderState,
                                trackCornerSize = 12.dp,
                            )
                        },
                    )
                }
            },
        )
    }

    PreferenceEntry(
        modifier = modifier,
        title = title,
        icon = icon,
        trailingBadge = valueText(value),
        showChevron = true,
        onClick = { if (isEnabled) showDialog = true },
        isEnabled = isEnabled,
    )
}

class PreferenceGroupScope internal constructor() {
    internal val items = mutableListOf<@Composable () -> Unit>()

    fun item(
        visible: Boolean = true,
        content: @Composable () -> Unit,
    ) {
        if (visible) {
            items.add(content)
        }
    }
}

@Composable
fun PreferenceGroup(
    modifier: Modifier = Modifier,
    title: String? = null,
    content: PreferenceGroupScope.() -> Unit,
) {
    val scope = PreferenceGroupScope().apply(content)
    val itemCount = scope.items.size

    if (itemCount == 0) return

    CompositionLocalProvider(LocalMarqueeEnabled provides false) {
        Column(modifier = modifier) {
            if (title != null) {
                PreferenceGroupTitle(
                    title = title,
                )
            }

            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = PreferenceGroupHorizontalPadding),
                verticalArrangement = Arrangement.spacedBy(PrefSegmentGap),
            ) {
                scope.items.forEachIndexed { index, itemContent ->
                    val position =
                        when {
                            itemCount == 1 -> PreferenceGroupPosition.Single
                            index == 0 -> PreferenceGroupPosition.First
                            index == itemCount - 1 -> PreferenceGroupPosition.Last
                            else -> PreferenceGroupPosition.Middle
                        }
                    CompositionLocalProvider(
                        LocalPreferenceInGroup provides true,
                        LocalPreferenceGroupPosition provides position,
                        LocalPreferenceItemIndex provides index,
                    ) {
                        itemContent()
                    }
                }
            }
        }
    }
}

@Composable
fun PreferenceGroupDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier.padding(start = SettingsDimensions.DividerStartIndent),
        thickness = SettingsDimensions.DividerThickness,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = SettingsDimensions.DividerAlpha),
    )
}

@Composable
fun PreferenceGroupTitle(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title.uppercase(),
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.9.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.80f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier =
            modifier.padding(
                start = 24.dp,
                end = 16.dp,
                top = 18.dp,
                bottom = 8.dp,
            ),
    )
}
