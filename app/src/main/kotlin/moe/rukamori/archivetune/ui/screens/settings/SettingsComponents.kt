/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package moe.rukamori.archivetune.ui.screens.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import moe.rukamori.archivetune.ui.component.GlassScaffold
import moe.rukamori.archivetune.LocalMarqueeEnabled
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.rukamori.archivetune.LocalAnimationsDisabled
import moe.rukamori.archivetune.ui.component.rememberPreferenceIconShape
import com.ozone.player.dsp.RustDspDiagnostics
import com.ozone.player.dsp.RustDspStatus
import java.text.NumberFormat
import java.util.Locale
import moe.rukamori.archivetune.ui.settings.SettingsAnimations
import moe.rukamori.archivetune.ui.settings.SettingsDimensions


@Composable
fun SettingsPermissionBanner(
    onRequestPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val animationsDisabled = LocalAnimationsDisabled.current
    val colorSpec =
        if (animationsDisabled) snap<Color>() else tween<Color>(durationMillis = SettingsTonalTransitionMs)
    val containerColor by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.surfaceContainer,
        animationSpec = colorSpec,
        label = "permissionBannerBg",
    )
    val titleColor by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.onSurface,
        animationSpec = colorSpec,
        label = "permissionBannerTitle",
    )
    val subtitleColor by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = colorSpec,
        label = "permissionBannerSubtitle",
    )
    val buttonContainer by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.primaryContainer,
        animationSpec = colorSpec,
        label = "permissionBannerBtnBg",
    )
    val buttonContent by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.onPrimaryContainer,
        animationSpec = colorSpec,
        label = "permissionBannerBtnContent",
    )
    val shape = RoundedCornerShape(24.dp)

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(containerColor),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OzoneTonalSquircleBadge(
                icon = painterResource(R.drawable.security),
                role = OzoneTonalRole.SECONDARY,
                isPressed = false,
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.permissions_title),
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.permissions_subtitle),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Button(
                onClick = onRequestPermission,
                shape = CircleShape,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = buttonContainer,
                        contentColor = buttonContent,
                    ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(
                    text = stringResource(R.string.allow),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
fun SettingsUpdateBanner(
    latestVersion: String,
    onClick: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val animationsDisabled = LocalAnimationsDisabled.current
    val colorSpec =
        if (animationsDisabled) snap<Color>() else tween<Color>(durationMillis = SettingsTonalTransitionMs)
    val containerColor by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.52f),
        animationSpec = colorSpec,
        label = "updateBannerBg",
    )
    val titleColor by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.onSurface,
        animationSpec = colorSpec,
        label = "updateBannerTitle",
    )
    val accentColor by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.tertiary,
        animationSpec = colorSpec,
        label = "updateBannerAccent",
    )
    val dismissTint by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = colorSpec,
        label = "updateBannerDismiss",
    )
    val shape = RoundedCornerShape(24.dp)

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(containerColor)
                .clickable(onClick = onClick),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OzoneTonalSquircleBadge(
                icon = painterResource(R.drawable.update),
                role = OzoneTonalRole.TERTIARY,
                isPressed = false,
                gesture = OzoneIconGesture.NUDGE_UP_UPDATE,
                showUpdateIndicator = true,
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.new_version_available),
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (latestVersion.startsWith("v", ignoreCase = true)) latestVersion else "v$latestVersion",
                    style =
                        MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.sp,
                            fontFeatureSettings = "tnum",
                        ),
                    color = accentColor,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            androidx.compose.material3.IconButton(onClick = onDismiss) {
                Icon(
                    painter = painterResource(R.drawable.close),
                    contentDescription = null,
                    tint = dismissTint,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}


@Composable
fun SettingsRow(
    item: SettingsItem,
    showDivider: Boolean,
    modifier: Modifier = Modifier,
) {
    val effectiveAccent =
        if (item.accentColor.isSpecified) {
            item.accentColor
        } else {
            MaterialTheme.colorScheme.primary
        }

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) SettingsAnimations.PressScale else 1f,
        animationSpec = SettingsAnimations.pressSpring(),
        label = "rowScale",
    )

    Column(modifier = modifier) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }.focusable()
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = item.onClick,
                    ).padding(
                        horizontal = SettingsDimensions.RowHorizontalPadding,
                        vertical = SettingsDimensions.RowVerticalPadding,
                    ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val iconShape = rememberPreferenceIconShape(item.title)
            Box(
                modifier = Modifier
                    .size(SettingsDimensions.RowIconSize)
                    .clip(iconShape)
                    .background(
                        color = effectiveAccent.copy(alpha = SettingsDimensions.RowIconBgAlpha),
                        shape = iconShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (item.showUpdateIndicator) {
                    BadgedBox(
                        badge = {
                            Badge(
                                containerColor = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(SettingsDimensions.BadgeSize),
                            )
                        },
                    ) {
                        Icon(
                            painter = item.icon,
                            contentDescription = null,
                            tint = effectiveAccent,
                            modifier = Modifier.size(SettingsDimensions.RowIconInnerSize),
                        )
                    }
                } else {
                    Icon(
                        painter = item.icon,
                        contentDescription = null,
                        tint = effectiveAccent,
                        modifier = Modifier.size(SettingsDimensions.RowIconInnerSize),
                    )
                }
            }

            Spacer(modifier = Modifier.width(SettingsDimensions.RowIconSpacing))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    fontSize = 15.5.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                item.subtitle?.let { subtitle ->
                    Spacer(modifier = Modifier.height(2.5.dp))
                    Text(
                        text = subtitle,
                        fontSize = 12.5.sp,
                        lineHeight = 16.5.sp,
                        color =
                            if (item.showUpdateIndicator) {
                                effectiveAccent
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        maxLines = 2,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            item.badge?.let { badge ->
                Spacer(modifier = Modifier.width(SettingsDimensions.BadgeSpacing))
                Surface(
                    shape = RoundedCornerShape(SettingsDimensions.BadgeCornerRadius),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(
                            horizontal = SettingsDimensions.BadgePaddingH,
                            vertical = SettingsDimensions.BadgePaddingV,
                        ),
                    )
                }
            }

            Spacer(modifier = Modifier.width(SettingsDimensions.RowChevronSpacing))

            Icon(
                painter = painterResource(R.drawable.ic_arrow_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = SettingsDimensions.RowChevronAlpha),
                modifier = Modifier.size(SettingsDimensions.ChevronSize),
            )
        }

        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = SettingsDimensions.DividerStartIndent),
                thickness = SettingsDimensions.DividerThickness,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = SettingsDimensions.DividerAlpha),
            )
        }
    }
}

@Composable
fun SettingsSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        letterSpacing = MaterialTheme.typography.labelSmall.letterSpacing * 1.2f,
        modifier =
            modifier.padding(
                horizontal = SettingsDimensions.SectionHeaderHorizontalPadding,
                vertical = SettingsDimensions.SectionHeaderBottomPadding,
            ),
    )
}

@Composable
fun SettingsSegmentedItem(
    item: SettingsItem,
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
) {
    val effectiveAccent =
        if (item.accentColor.isSpecified) {
            item.accentColor
        } else {
            MaterialTheme.colorScheme.primary
        }
    val tonalContainerColor =
        when (index % 3) {
            0 -> MaterialTheme.colorScheme.primaryContainer
            1 -> MaterialTheme.colorScheme.secondaryContainer
            else -> MaterialTheme.colorScheme.tertiaryContainer
        }
    val iconContentColor =
        when (index % 3) {
            0 -> MaterialTheme.colorScheme.onPrimaryContainer
            1 -> MaterialTheme.colorScheme.onSecondaryContainer
            else -> MaterialTheme.colorScheme.onTertiaryContainer
        }
    val shape = remember(index, count) { segmentedSettingsItemShape(index, count) }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val animationsDisabled = LocalAnimationsDisabled.current
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.985f else 1f,
        animationSpec = if (animationsDisabled) snap() else spring(dampingRatio = 0.58f, stiffness = 480f),
        label = "settingsSegmentScale",
    )
    val rowBackground by animateColorAsState(
        targetValue = if (isPressed) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer,
        animationSpec = if (animationsDisabled) snap() else tween(durationMillis = 120),
        label = "settingsSegmentBg",
    )

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(shape)
                .background(rowBackground)
                .focusable()
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = item.onClick,
                ),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .padding(
                        horizontal = 16.dp,
                        vertical = 14.dp,
                    ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val iconShape = rememberPreferenceIconShape(item.title)
            Box(
                modifier =
                    Modifier
                        .size(44.dp)
                        .clip(iconShape)
                        .background(tonalContainerColor),
                contentAlignment = Alignment.Center,
            ) {
                if (item.showUpdateIndicator) {
                    BadgedBox(
                        badge = {
                            Badge(
                                containerColor = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(SettingsDimensions.SegmentedBadgeSize),
                            )
                        },
                    ) {
                        Icon(
                            painter = item.icon,
                            contentDescription = null,
                            tint = iconContentColor,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                } else {
                    Icon(
                        painter = item.icon,
                        contentDescription = null,
                        tint = if (item.accentColor.isSpecified) effectiveAccent else iconContentColor,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = item.title,
                    fontSize = 15.5.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                item.subtitle?.let { subtitle ->
                    Spacer(modifier = Modifier.height(2.5.dp))
                    Text(
                        text = subtitle,
                        fontSize = 12.5.sp,
                        lineHeight = 16.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            item.badge?.let { badge ->
                Spacer(modifier = Modifier.width(SettingsDimensions.SegmentedBadgeSpacing))
                Surface(
                    shape = RoundedCornerShape(SettingsDimensions.SegmentedBadgeCornerPercent),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier =
                            Modifier.padding(
                                horizontal = SettingsDimensions.SegmentedBadgePaddingH,
                                vertical = SettingsDimensions.SegmentedBadgePaddingV,
                            ),
                    )
                }
            }

            Spacer(modifier = Modifier.width(SettingsDimensions.RowChevronSpacing))
            Icon(
                painter = painterResource(R.drawable.ic_arrow_right),
                contentDescription = null,
                modifier = Modifier.size(SettingsDimensions.ChevronSize),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = SettingsDimensions.RowChevronAlpha)
            )
        }
    }
}

internal fun segmentedSettingsItemShape(
    index: Int,
    count: Int,
): Shape {
    val large = 24.dp
    val small = 6.dp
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

/**
 * 40.dp circular tonal Back button matching main SettingsScreen.
 * Automatically uses MaterialTheme.colorScheme.surfaceContainerHigh and tactile spring feedback.
 */
@Composable
fun SettingsTonalBackButton(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
) {
    val animationsDisabled = LocalAnimationsDisabled.current
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec =
            if (animationsDisabled) snap() else spring(dampingRatio = 0.56f, stiffness = 500f),
        label = "subSettingsBackScale",
    )

    Box(
        modifier =
            modifier
                .padding(start = 12.dp, end = 4.dp)
                .size(40.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClick()
                    },
                    onLongClick =
                        onLongClick?.let { longClick ->
                            {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                longClick()
                            }
                        },
                ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.arrow_back),
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
fun SettingsTopBarTitle(
    content: @Composable () -> Unit,
) {
    ProvideTextStyle(
        MaterialTheme.typography.titleLarge.copy(
            fontSize = 19.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.3).sp,
            color = MaterialTheme.colorScheme.onSurface,
        ),
        content = content,
    )
}

@Composable
fun settingsSubTopAppBarColors(): TopAppBarColors =
    TopAppBarDefaults.topAppBarColors(
        containerColor = MaterialTheme.colorScheme.surface,
        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

@Composable
fun SettingsScreenBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val animationsDisabled = LocalAnimationsDisabled.current
    val colorSpec =
        if (animationsDisabled) snap<Color>() else tween<Color>(durationMillis = SettingsTonalTransitionMs)
    val surfaceColor by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.surface,
        animationSpec = colorSpec,
        label = "subSettingsSurface",
    )
    val primaryContainer by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.primaryContainer,
        animationSpec = colorSpec,
        label = "subSettingsPrimaryWash",
    )
    val tertiaryContainer by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.tertiaryContainer,
        animationSpec = colorSpec,
        label = "subSettingsTertiaryWash",
    )

    CompositionLocalProvider(LocalMarqueeEnabled provides false) {
        Box(
            modifier =
                modifier
                    .fillMaxSize()
                    .background(surfaceColor)
                    .drawWithCache {
                        val softWash =
                            Brush.radialGradient(
                                colors =
                                    listOf(
                                        primaryContainer.copy(alpha = 0.14f),
                                        tertiaryContainer.copy(alpha = 0.07f),
                                        Color.Transparent,
                                    ),
                                center = Offset(size.width * 0.18f, size.height * 0.04f),
                                radius = size.width * 0.92f,
                            )
                        onDrawBehind {
                            drawRect(brush = softWash)
                        }
                    },
        ) {
            content()
        }
    }
}

/** Bottom player-aware inset; apply inside the scroll container so content can pass behind the mini player. */
@Composable
fun Modifier.playerAwareBottomPadding(): Modifier =
    windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom))

/** Bottom player-aware inset for a lazy list's content padding. */
@Composable
fun playerAwareBottomInset(): Dp =
    LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()

@Composable
fun OzoneSettingsScaffold(
    title: @Composable () -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    onBackLongClick: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    scrollable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    SettingsScreenBackground(modifier = modifier) {
        GlassScaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = snackbarHost,
            topBar = {
                TopAppBar(
                    title = { SettingsTopBarTitle(content = title) },
                    navigationIcon = {
                        SettingsTonalBackButton(
                            onClick = onBackClick,
                            onLongClick = onBackLongClick,
                        )
                    },
                    actions = actions,
                    colors = settingsSubTopAppBarColors(),
                )
            },
        ) { innerPadding ->
            val baseModifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal),
                )
                .padding(top = innerPadding.calculateTopPadding())

            if (scrollable) {
                Column(
                    modifier = baseModifier
                        .verticalScroll(rememberScrollState())
                        .playerAwareBottomPadding()
                        .padding(bottom = 36.dp),
                    content = content,
                )
            } else {
                // Non-scrollable content (e.g. a LazyColumn) applies the bottom inset itself.
                Column(
                    modifier = baseModifier,
                    content = content,
                )
            }
        }
    }
}

@Composable
fun RustDspStatusRow(
    diagnostics: RustDspDiagnostics,
    modifier: Modifier = Modifier,
) {
    val statusColor = when (diagnostics.status) {
        RustDspStatus.ACTIVE -> Color(0xFF4ADE80)
        RustDspStatus.BYPASSED -> Color(0xFFFBBF24)
        RustDspStatus.FALLBACK -> Color(0xFFF87171)
        RustDspStatus.IDLE -> Color(0xFF9CA3AF)
    }
    val statusLabel = diagnostics.status.name
    val formattedBuffers = remember(diagnostics.processedBuffers) {
        NumberFormat.getIntegerInstance(Locale.US).format(diagnostics.processedBuffers)
    }
    val metadataLine = remember(
        diagnostics.encodingLabel,
        diagnostics.sampleRateHz,
        diagnostics.volumeBoostPercent,
        diagnostics.status,
        formattedBuffers,
    ) {
        val boostSegment =
            if (diagnostics.status == RustDspStatus.ACTIVE && diagnostics.volumeBoostPercent > 100.5f) {
                " • Boost ${diagnostics.volumeBoostPercent.toInt()}%"
            } else {
                ""
            }
        if (diagnostics.sampleRateHz > 0) {
            val khz = if (diagnostics.sampleRateHz % 1000 == 0) {
                "${diagnostics.sampleRateHz / 1000} kHz"
            } else {
                "${String.format(Locale.US, "%.1f", diagnostics.sampleRateHz / 1000f)} kHz"
            }
            "${diagnostics.encodingLabel} • $khz$boostSegment • $formattedBuffers buffers"
        } else {
            "${diagnostics.encodingLabel}$boostSegment • $formattedBuffers buffers"
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(statusColor),
            )
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = statusColor,
            )
            Text(
                text = metadataLine,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (diagnostics.status == RustDspStatus.FALLBACK && !diagnostics.fallbackReason.isNullOrBlank()) {
            Text(
                text = diagnostics.fallbackReason,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
