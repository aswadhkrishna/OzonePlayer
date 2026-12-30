/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.onboarding.pages

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.onboarding.OnboardingPermissionAction
import moe.rukamori.archivetune.onboarding.OnboardingPermissionId
import moe.rukamori.archivetune.onboarding.OnboardingPermissionStatus
import moe.rukamori.archivetune.onboarding.OnboardingPermissionUiModel
import moe.rukamori.archivetune.onboarding.OnboardingUiState
import moe.rukamori.archivetune.ui.screens.onboarding.components.OnboardingContentMaxWidth
import moe.rukamori.archivetune.ui.screens.onboarding.components.OnboardingGlassHeroBadge
import moe.rukamori.archivetune.ui.screens.onboarding.components.OnboardingPalette
import moe.rukamori.archivetune.ui.screens.onboarding.components.PermissionReadinessInput
import moe.rukamori.archivetune.ui.screens.onboarding.components.computePermissionsReadiness
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily

private val RowEntranceEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

private data class EditorialPermissionItem(
    val id: OnboardingPermissionId,
    val title: String,
    val subtitle: String,
    val iconResId: Int,
    val isOptional: Boolean,
    val isGranted: Boolean,
    val action: OnboardingPermissionAction?,
)

@Composable
internal fun PermissionsPage(
    uiState: OnboardingUiState,
    @Suppress("UNUSED_PARAMETER") pageIndex: Int,
    onPermissionAction: (OnboardingPermissionAction) -> Unit,
    onRequestAllPermissions: (List<String>) -> Unit = {},
) {
    val permissionMap = remember(uiState.permissions) {
        uiState.permissions.associateBy { it.id }
    }
    val items = remember(permissionMap) {
        buildEditorialPermissionsList(permissionMap)
    }
    val readiness = remember(items) {
        computePermissionsReadiness(
            items.map { item ->
                val runtimePerm = (item.action as? OnboardingPermissionAction.RequestRuntimePermission)?.permission
                PermissionReadinessInput(
                    id = item.id.name,
                    isGranted = item.isGranted,
                    runtimePermission = runtimePerm,
                )
            },
        )
    }
    val haptics = LocalHapticFeedback.current
    val readinessColor by animateColorAsState(
        targetValue = if (readiness.allGranted) {
            OnboardingPalette.OzoneLimeInk
        } else {
            OnboardingPalette.WarmStone
        },
        animationSpec = tween(durationMillis = 320),
        label = "readinessTextColor",
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item(key = "permissions_header", contentType = "header") {
            Column(
                modifier = Modifier
                    .widthIn(max = OnboardingContentMaxWidth)
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 22.dp),
            ) {
                OnboardingGlassHeroBadge(
                    iconRes = R.drawable.security,
                    contentDescription = null,
                    isCompleted = readiness.allGranted,
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Quick access.",
                    style = TextStyle(
                        fontFamily = LocalArchiveTuneFontFamily.current,
                        fontWeight = FontWeight.Bold,
                        fontSize = 30.sp,
                        lineHeight = 34.sp,
                        letterSpacing = (-0.6).sp,
                        color = OnboardingPalette.WarmIvory,
                    ),
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Grant only what you need — you can change these anytime.",
                    style = TextStyle(
                        fontFamily = LocalArchiveTuneFontFamily.current,
                        fontWeight = FontWeight.Normal,
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                        color = OnboardingPalette.WarmStone,
                    ),
                )
            }
        }

        item(key = "permissions_readiness_strip", contentType = "strip") {
            Row(
                modifier = Modifier
                    .widthIn(max = OnboardingContentMaxWidth)
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "${readiness.grantedCount} / ${readiness.totalCount} ready",
                    style = TextStyle(
                        fontFamily = LocalArchiveTuneFontFamily.current,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        letterSpacing = 0.4.sp,
                        fontFeatureSettings = "tnum",
                        color = readinessColor,
                    ),
                )

                AnimatedVisibility(
                    visible = readiness.remainingRuntimePermissions.isNotEmpty(),
                    enter = fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.92f),
                    exit = fadeOut(tween(180)) + scaleOut(tween(180), targetScale = 0.92f),
                ) {
                    val allowAllShape = RoundedCornerShape(50)
                    Box(
                        modifier = Modifier
                            .height(28.dp)
                            .clip(allowAllShape)
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(
                                width = 0.75.dp,
                                color = Color.White.copy(alpha = 0.18f),
                                shape = allowAllShape,
                            )
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onRequestAllPermissions(readiness.remainingRuntimePermissions)
                            }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Allow all",
                            style = TextStyle(
                                fontFamily = LocalArchiveTuneFontFamily.current,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp,
                                color = OnboardingPalette.WarmIvory,
                            ),
                        )
                    }
                }
            }
        }

        item(key = "permissions_glass_card", contentType = "permissions_group") {
            val cardShape = RoundedCornerShape(24.dp)
            Column(
                modifier = Modifier
                    .widthIn(max = OnboardingContentMaxWidth)
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(OnboardingPalette.ElevatedFrostedGlass)
                    .border(
                        width = 0.75.dp,
                        brush = OnboardingPalette.SpecularGlassRim,
                        shape = cardShape,
                    ),
            ) {
                items.forEachIndexed { index, item ->
                    EditorialPermissionRow(
                        item = item,
                        staggerIndex = index,
                        onActionClick = {
                            val action = item.action ?: return@EditorialPermissionRow
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPermissionAction(action)
                        },
                    )
                    if (index < items.lastIndex) {
                        HorizontalDivider(
                            thickness = 0.75.dp,
                            color = Color.White.copy(alpha = 0.08f),
                            modifier = Modifier.padding(horizontal = 18.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun buildEditorialPermissionsList(
    permissionMap: Map<OnboardingPermissionId, OnboardingPermissionUiModel>,
): List<EditorialPermissionItem> =
    listOf(
        createItem(
            id = OnboardingPermissionId.NOTIFICATIONS,
            model = permissionMap[OnboardingPermissionId.NOTIFICATIONS],
            title = "Notifications",
            subtitle = "Playback controls on lock screen",
            defaultIconResId = R.drawable.music_note,
            isOptional = false,
        ),
        createItem(
            id = OnboardingPermissionId.LOCAL_AUDIO,
            model = permissionMap[OnboardingPermissionId.LOCAL_AUDIO],
            title = "Local audio",
            subtitle = "Play downloaded & offline tracks",
            defaultIconResId = R.drawable.storage,
            isOptional = false,
        ),
        createItem(
            id = OnboardingPermissionId.BLUETOOTH_CONNECT,
            model = permissionMap[OnboardingPermissionId.BLUETOOTH_CONNECT],
            title = "Bluetooth",
            subtitle = "Auto-connect IEMs & wireless audio",
            defaultIconResId = R.drawable.bluetooth,
            isOptional = false,
        ),
        createItem(
            id = OnboardingPermissionId.MICROPHONE,
            model = permissionMap[OnboardingPermissionId.MICROPHONE],
            title = "Microphone",
            subtitle = "Identify songs playing nearby",
            defaultIconResId = R.drawable.mic,
            isOptional = true,
        ),
    )

private fun createItem(
    id: OnboardingPermissionId,
    model: OnboardingPermissionUiModel?,
    title: String,
    subtitle: String,
    defaultIconResId: Int,
    isOptional: Boolean,
): EditorialPermissionItem {
    val isGranted = model == null ||
        model.status == OnboardingPermissionStatus.ALLOWED ||
        model.status == OnboardingPermissionStatus.ALLOWED_BY_INSTALL
    val action = if (isGranted) null else model?.action
    return EditorialPermissionItem(
        id = id,
        title = title,
        subtitle = subtitle,
        iconResId = model?.iconResId ?: defaultIconResId,
        isOptional = isOptional,
        isGranted = isGranted,
        action = action,
    )
}

@Composable
private fun EditorialPermissionRow(
    item: EditorialPermissionItem,
    staggerIndex: Int,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val entranceProgress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(staggerIndex * 65L)
        entranceProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 280, easing = RowEntranceEasing),
        )
    }
    val density = LocalDensity.current
    val slidePx = with(density) { 10.dp.toPx() }

    val iconBg by animateColorAsState(
        targetValue = if (item.isGranted) {
            OnboardingPalette.OzoneLimeTint
        } else {
            Color.White.copy(alpha = 0.07f)
        },
        animationSpec = tween(durationMillis = 280),
        label = "permIconBg",
    )
    val iconBorder by animateColorAsState(
        targetValue = if (item.isGranted) {
            OnboardingPalette.OzoneLimeRim
        } else {
            Color.White.copy(alpha = 0.12f)
        },
        animationSpec = tween(durationMillis = 280),
        label = "permIconBorder",
    )
    val iconTint by animateColorAsState(
        targetValue = if (item.isGranted) {
            OnboardingPalette.OzoneLimeInk
        } else {
            OnboardingPalette.WarmIvory
        },
        animationSpec = tween(durationMillis = 280),
        label = "permIconTint",
    )

    val rowClickable = item.action != null
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pillScale by animateFloatAsState(
        targetValue = if (isPressed && rowClickable) 0.93f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "permPillScale",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = entranceProgress.value
                translationY = (1f - entranceProgress.value) * slidePx
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = rowClickable,
                onClick = onActionClick,
            )
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val iconShape = RoundedCornerShape(12.dp)
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(iconShape)
                .background(iconBg)
                .border(width = 0.75.dp, color = iconBorder, shape = iconShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(item.iconResId),
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp),
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = item.title,
                    style = TextStyle(
                        fontFamily = LocalArchiveTuneFontFamily.current,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        letterSpacing = (-0.2).sp,
                        color = OnboardingPalette.WarmIvory,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.isOptional) {
                    Text(
                        text = "Optional",
                        style = TextStyle(
                            fontFamily = LocalArchiveTuneFontFamily.current,
                            fontWeight = FontWeight.Medium,
                            fontSize = 10.sp,
                            letterSpacing = 0.4.sp,
                            color = OnboardingPalette.WarmStone.copy(alpha = 0.78f),
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.06f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = item.subtitle,
                style = TextStyle(
                    fontFamily = LocalArchiveTuneFontFamily.current,
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.5.sp,
                    color = OnboardingPalette.WarmStone,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        AnimatedContent(
            targetState = item.isGranted,
            transitionSpec = {
                (fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.88f)) togetherWith
                    (fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.88f))
            },
            label = "permissionPillMorph",
        ) { granted ->
            val pillShape = RoundedCornerShape(50)
            if (granted) {
                Row(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(pillShape)
                        .background(OnboardingPalette.OzoneLimeTint)
                        .border(
                            width = 0.75.dp,
                            color = OnboardingPalette.OzoneLimeRim,
                            shape = pillShape,
                        )
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = OnboardingPalette.OzoneLimeInk,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "Ready",
                        style = TextStyle(
                            fontFamily = LocalArchiveTuneFontFamily.current,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = OnboardingPalette.OzoneLimeInk,
                        ),
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .height(34.dp)
                        .graphicsLayer {
                            scaleX = pillScale
                            scaleY = pillScale
                        }
                        .clip(pillShape)
                        .background(Color.White.copy(alpha = 0.10f))
                        .border(
                            width = 0.75.dp,
                            color = Color.White.copy(alpha = 0.22f),
                            shape = pillShape,
                        )
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Allow",
                        style = TextStyle(
                            fontFamily = LocalArchiveTuneFontFamily.current,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.5.sp,
                            color = OnboardingPalette.WarmIvory,
                        ),
                    )
                }
            }
        }
    }
}
