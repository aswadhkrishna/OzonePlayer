/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import com.ozone.player.dsp.OzoneRustAudioProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.BuildConfig
import moe.rukamori.archivetune.LocalAnimationsDisabled
import moe.rukamori.archivetune.LocalMarqueeEnabled
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.share.AppShareHelper
import moe.rukamori.archivetune.share.SharePromptRepository
import moe.rukamori.archivetune.ui.component.IconButton
import moe.rukamori.archivetune.ui.state.UpdateState
import moe.rukamori.archivetune.ui.theme.TestThemeWrapper
import moe.rukamori.archivetune.ui.theme.ThemePreviews
import moe.rukamori.archivetune.ui.utils.backToMain
import moe.rukamori.archivetune.utils.Updater
import moe.rukamori.archivetune.utils.dataStore

private val SettingsCardShape = RoundedCornerShape(22.dp)
private val TopBarHeight = 56.dp
private const val RowDividerStartDp = 66

@OptIn(UnstableApi::class)
@Composable
fun SettingsScreen(
    navController: NavController,
    updateState: UpdateState,
    onClearUpdateBadge: () -> Unit = {},
) {
    val hasUpdate = updateState is UpdateState.SoftUpdate || updateState is UpdateState.CriticalUpdate
    val latestVersionName =
        when (updateState) {
            is UpdateState.SoftUpdate -> updateState.versionName
            is UpdateState.CriticalUpdate -> updateState.versionName
            else -> BuildConfig.VERSION_NAME
        }

    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val isInspection = LocalInspectionMode.current
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val density = LocalDensity.current
    val animationsDisabled = LocalAnimationsDisabled.current
    val coroutineScope = rememberCoroutineScope()
    val isAndroid12OrLater = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val scrollState = rememberScrollState()

    val storagePermission =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    val notificationPermission =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.POST_NOTIFICATIONS
        } else {
            null
        }

    var isStorageGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, storagePermission) == PackageManager.PERMISSION_GRANTED,
        )
    }

    var isNotificationGranted by remember {
        mutableStateOf(
            notificationPermission == null ||
                ContextCompat.checkSelfPermission(context, notificationPermission) == PackageManager.PERMISSION_GRANTED,
        )
    }

    val permissionLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions(),
        ) { result ->
            isStorageGranted = result[storagePermission] == true || isStorageGranted
            if (notificationPermission != null) {
                isNotificationGranted = result[notificationPermission] == true || isNotificationGranted
            }
        }

    val shouldShowPermissionHint = !isStorageGranted || !isNotificationGranted
    var isUpdateDismissed by remember { mutableStateOf(false) }
    var showReportIssueSheet by remember { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var hasCascadeStarted by rememberSaveable { mutableStateOf(animationsDisabled) }

    LaunchedEffect(Unit) {
        if (!hasCascadeStarted) {
            hasCascadeStarted = true
        }
    }

    val rustDspDiagnostics by OzoneRustAudioProcessor.instance.diagnostics.collectAsStateWithLifecycle()
    val statusPill =
        remember(
            rustDspDiagnostics.status,
            rustDspDiagnostics.processedBuffers,
            rustDspDiagnostics.sampleRateHz,
        ) {
            formatEngineStatusPill(
                statusName = rustDspDiagnostics.status.name,
                processedBuffers = rustDspDiagnostics.processedBuffers,
                sampleRateHz = rustDspDiagnostics.sampleRateHz,
            )
        }

    val settingsGroups =
        buildSettingsGroups(
            navController = navController,
            isAndroid12OrLater = isAndroid12OrLater,
            hasUpdate = hasUpdate,
            context = context,
            onOpenReportIssue = { showReportIssueSheet = true },
            onShareWithFriends = {
                val shared = AppShareHelper.shareApp(context)
                if (shared && !isInspection) {
                    coroutineScope.launch(Dispatchers.IO) {
                        SharePromptRepository.writeSuccessfulShare(
                            dataStore = context.dataStore,
                            fromPopup = false,
                        )
                    }
                }
            },
        )

    val filteredGroups =
        remember(settingsGroups, searchQuery) {
            filterSettingsEntries(
                groups = settingsGroups,
                query = searchQuery,
                groupItems = { it.items },
                withItems = { group, items -> group.copy(items = items) },
                entryOf = { group, item ->
                    SearchableSettingsEntry(
                        key = item.key,
                        groupTitle = group.title,
                        title = item.title,
                        subtitle = item.subtitle.orEmpty(),
                        keywords = item.keywords,
                    )
                },
            )
        }

    val collapseRangePx = with(density) { 44.dp.toPx() }
    val titleFadeStartPx = with(density) { 36.dp.toPx() }

    CompositionLocalProvider(LocalMarqueeEnabled provides false) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(OzoneSettingsPalette.CanvasBg)
                    .drawWithCache {
                        val topGlow =
                            Brush.radialGradient(
                                colors =
                                    listOf(
                                        OzoneIconPodCategory.PLAYER.tint.copy(alpha = 0.065f),
                                        OzoneSettingsPalette.IvoryAccent.copy(alpha = 0.025f),
                                        Color.Transparent,
                                    ),
                                center = Offset(size.width * 0.22f, size.height * 0.06f),
                                radius = size.width * 0.95f,
                            )
                        onDrawBehind {
                            drawRect(brush = topGlow)
                        }
                    },
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(
                            LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal),
                        )
                        .verticalScroll(scrollState)
                        .statusBarsPadding()
                        .padding(top = TopBarHeight)
                        .playerAwareBottomPadding()
                        .padding(bottom = 28.dp)
                        .animateContentSize(
                            animationSpec =
                                if (animationsDisabled) {
                                    snap()
                                } else {
                                    spring(dampingRatio = 0.85f, stiffness = 420f)
                                },
                        ),
            ) {
                // Large display title collapsing smoothly as the list scrolls
                Text(
                    text = stringResource(R.string.settings),
                    fontSize = 30.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.6).sp,
                    color = OzoneSettingsPalette.TextPrimary,
                    modifier =
                        Modifier
                            .padding(horizontal = 20.dp)
                            .padding(top = 4.dp, bottom = 16.dp)
                            .graphicsLayer {
                                val progress = (scrollState.value / collapseRangePx).coerceIn(0f, 1f)
                                alpha = 1f - progress
                                val s = 1f - 0.06f * progress
                                scaleX = s
                                scaleY = s
                                translationY = -10.dp.toPx() * progress
                            },
                )

                // Hero identity card with live animated waveform + relocated DSP status pill
                SettingsCascadeItem(
                    index = 0,
                    visible = hasCascadeStarted,
                    animationsDisabled = animationsDisabled,
                ) {
                    OzoneHeroIdentityCard(
                        versionName = BuildConfig.VERSION_NAME,
                        statusPill = statusPill,
                        onStatusClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            navController.navigate("settings/player")
                        },
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Inline live Settings search pill
                SettingsCascadeItem(
                    index = 1,
                    visible = hasCascadeStarted,
                    animationsDisabled = animationsDisabled,
                ) {
                    SettingsSearchPill(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        onClear = { searchQuery = "" },
                        onSearchAction = { focusManager.clearFocus() },
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }

                if (hasUpdate && !isUpdateDismissed) {
                    Spacer(modifier = Modifier.height(16.dp))
                    SettingsUpdateBanner(
                        latestVersion = latestVersionName,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (BuildConfig.DISTRIBUTION == "gms") {
                                navController.navigate("settings/update")
                            } else {
                                val releaseUrl =
                                    Updater.getLatestDownloadUrl().ifBlank {
                                        "https://github.com/aswadhkrishna/OzonePlayer/releases/latest"
                                    }
                                try {
                                    uriHandler.openUri(releaseUrl)
                                } catch (_: Exception) {
                                    navController.navigate("settings/update")
                                }
                            }
                        },
                        onDismiss = { isUpdateDismissed = true },
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }

                if (shouldShowPermissionHint) {
                    Spacer(modifier = Modifier.height(16.dp))
                    SettingsPermissionBanner(
                        onRequestPermission = {
                            val toRequest =
                                buildList {
                                    if (!isStorageGranted) add(storagePermission)
                                    if (!isNotificationGranted && notificationPermission != null) {
                                        add(notificationPermission)
                                    }
                                }
                            if (toRequest.isNotEmpty()) {
                                permissionLauncher.launch(toRequest.toTypedArray())
                            }
                        },
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                if (filteredGroups.isEmpty()) {
                    SettingsSearchEmptyState(
                        query = searchQuery,
                        onClearSearch = { searchQuery = "" },
                        modifier =
                            Modifier
                                .padding(horizontal = 16.dp)
                                .padding(top = 12.dp),
                    )
                } else {
                    filteredGroups.forEachIndexed { groupIndex, group ->
                        SettingsCascadeItem(
                            index = groupIndex + 2,
                            visible = hasCascadeStarted,
                            animationsDisabled = animationsDisabled,
                        ) {
                            SettingsGroupedSection(
                                group = group,
                                onItemTap = { item ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    item.onClick()
                                },
                                modifier =
                                    Modifier
                                        .padding(horizontal = 16.dp)
                                        .padding(
                                            bottom = if (groupIndex < filteredGroups.lastIndex) 20.dp else 0.dp,
                                        ),
                            )
                        }
                    }
                }
            }

            // Pinned slim collapsing top bar with frosted OLED backdrop
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .drawWithCache {
                            val bg = OzoneSettingsPalette.CanvasBg
                            val hairline = Color.White
                            onDrawBehind {
                                val bgAlpha = (scrollState.value / collapseRangePx).coerceIn(0f, 0.88f)
                                if (bgAlpha > 0.005f) {
                                    drawRect(color = bg.copy(alpha = bgAlpha))
                                    val borderAlpha = 0.08f * (bgAlpha / 0.88f)
                                    drawLine(
                                        color = hairline.copy(alpha = borderAlpha),
                                        start = Offset(0f, size.height),
                                        end = Offset(size.width, size.height),
                                        strokeWidth = 0.5.dp.toPx(),
                                    )
                                }
                            }
                        }
                        .statusBarsPadding()
                        .height(TopBarHeight)
                        .windowInsetsPadding(
                            LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal),
                        ),
            ) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = navController::navigateUp,
                        onLongClick = navController::backToMain,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.arrow_back),
                            contentDescription = stringResource(R.string.back_button_desc),
                            tint = OzoneSettingsPalette.TextPrimary,
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Text(
                        text = stringResource(R.string.settings),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.3).sp,
                        color = OzoneSettingsPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier =
                            Modifier.graphicsLayer {
                                val fade = ((scrollState.value - titleFadeStartPx) / (28.dp.toPx())).coerceIn(0f, 1f)
                                alpha = fade
                                translationY = (1f - fade) * 6.dp.toPx()
                            },
                    )
                }
            }

            if (showReportIssueSheet) {
                ReportIssueSheet(onDismissRequest = { showReportIssueSheet = false })
            }
        }
    }
}

@Composable
private fun SettingsCascadeItem(
    index: Int,
    visible: Boolean,
    animationsDisabled: Boolean,
    content: @Composable () -> Unit,
) {
    var revealed by rememberSaveable(index) { mutableStateOf(animationsDisabled || visible) }

    LaunchedEffect(visible, animationsDisabled) {
        if (animationsDisabled) {
            revealed = true
        } else if (visible && !revealed) {
            delay(index * 32L)
            revealed = true
        }
    }

    val alpha by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = if (animationsDisabled) snap() else tween(durationMillis = 260),
        label = "settingsCascadeAlpha",
    )

    val offsetY by animateDpAsState(
        targetValue = if (revealed) 0.dp else 16.dp,
        animationSpec =
            if (animationsDisabled) {
                snap()
            } else {
                spring(dampingRatio = 0.80f, stiffness = 420f)
            },
        label = "settingsCascadeOffset",
    )

    Box(
        modifier =
            Modifier.graphicsLayer {
                this.alpha = alpha
                translationY = offsetY.toPx()
            },
    ) {
        content()
    }
}

@Composable
private fun OzoneHeroIdentityCard(
    versionName: String,
    statusPill: EngineStatusPillInfo,
    onStatusClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pillColor =
        when {
            statusPill.isActive -> OzoneSettingsPalette.StatusActive
            statusPill.isBypassed -> OzoneSettingsPalette.StatusBypassed
            statusPill.isFallback -> OzoneSettingsPalette.StatusFallback
            else -> OzoneSettingsPalette.StatusIdle
        }

    val animationsDisabled = LocalAnimationsDisabled.current
    val pulseAlpha =
        if (statusPill.isActive && !animationsDisabled) {
            val transition = rememberInfiniteTransition(label = "dspDotPulse")
            transition.animateFloat(
                initialValue = 0.55f,
                targetValue = 1.0f,
                animationSpec =
                    infiniteRepeatable(
                        animation = tween(durationMillis = 900),
                        repeatMode = RepeatMode.Reverse,
                    ),
                label = "dspDotAlpha",
            ).value
        } else {
            if (statusPill.isActive) 1f else 0.72f
        }

    val formattedVersion =
        if (versionName.startsWith("v", ignoreCase = true)) versionName else "v$versionName"

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 76.dp)
                .clip(SettingsCardShape)
                .background(OzoneSettingsPalette.CardSurface)
                .drawWithCache {
                    val ambient =
                        Brush.radialGradient(
                            colors =
                                listOf(
                                    OzoneIconPodCategory.PLAYER.tint.copy(alpha = 0.12f),
                                    OzoneSettingsPalette.IvoryAccent.copy(alpha = 0.04f),
                                    Color.Transparent,
                                ),
                            center = Offset(size.width * 0.10f, size.height * 0.12f),
                            radius = size.width * 0.62f,
                        )
                    onDrawBehind {
                        drawRect(brush = ambient)
                    }
                }
                .border(
                    width = 1.dp,
                    brush =
                        Brush.linearGradient(
                            colors =
                                listOf(
                                    Color.White.copy(alpha = 0.14f),
                                    Color.White.copy(alpha = 0.06f),
                                    Color.White.copy(alpha = 0.04f),
                                ),
                        ),
                    shape = SettingsCardShape,
                ),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OzoneWaveformEmblem(isEngineActive = statusPill.isActive)

            Spacer(modifier = Modifier.width(14.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "OzonePlayer",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.3).sp,
                    color = OzoneSettingsPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = formattedVersion,
                    style =
                        TextStyle(
                            fontSize = 11.5.sp,
                            color = OzoneSettingsPalette.TextSecondary,
                            fontFeatureSettings = "tnum",
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            val pillInteraction = remember { MutableInteractionSource() }
            val pillPressed by pillInteraction.collectIsPressedAsState()
            val pillScale by animateFloatAsState(
                targetValue = if (pillPressed) 0.94f else 1f,
                animationSpec =
                    if (animationsDisabled) snap() else spring(dampingRatio = 0.55f, stiffness = 460f),
                label = "enginePillScale",
            )

            Row(
                modifier =
                    Modifier
                        .graphicsLayer {
                            scaleX = pillScale
                            scaleY = pillScale
                        }
                        .clip(CircleShape)
                        .background(pillColor.copy(alpha = if (statusPill.isActive) 0.14f else 0.08f))
                        .border(
                            width = 1.dp,
                            color = pillColor.copy(alpha = if (statusPill.isActive) 0.30f else 0.16f),
                            shape = CircleShape,
                        )
                        .clickable(
                            interactionSource = pillInteraction,
                            indication = null,
                            onClick = onStatusClick,
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(6.dp)
                            .graphicsLayer { alpha = pulseAlpha }
                            .clip(CircleShape)
                            .background(pillColor),
                )
                Text(
                    text = statusPill.label,
                    style =
                        TextStyle(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.4.sp,
                            color = pillColor,
                            fontFeatureSettings = "tnum",
                        ),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SettingsSearchPill(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    onSearchAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val animationsDisabled = LocalAnimationsDisabled.current

    val surfaceColor by animateColorAsState(
        targetValue = if (isFocused) OzoneSettingsPalette.CardSurfaceFocused else OzoneSettingsPalette.CardSurface,
        animationSpec = if (animationsDisabled) snap() else tween(durationMillis = 160),
        label = "searchBg",
    )

    val rimColor by animateColorAsState(
        targetValue = if (isFocused) OzoneSettingsPalette.CardRimFocused else OzoneSettingsPalette.CardRim,
        animationSpec = if (animationsDisabled) snap() else tween(durationMillis = 160),
        label = "searchRim",
    )

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(CircleShape)
                .background(surfaceColor)
                .border(1.dp, rimColor, CircleShape)
                .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_search),
            contentDescription = null,
            tint = if (isFocused) OzoneSettingsPalette.IvoryAccent else OzoneSettingsPalette.TextSecondary,
            modifier = Modifier.size(18.dp),
        )

        Spacer(modifier = Modifier.width(10.dp))

        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (query.isEmpty()) {
                Text(
                    text = "Find a setting...",
                    fontSize = 14.sp,
                    color = OzoneSettingsPalette.TextSecondary.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                interactionSource = interactionSource,
                cursorBrush = SolidColor(OzoneSettingsPalette.IvoryAccent),
                textStyle =
                    TextStyle(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Normal,
                        color = OzoneSettingsPalette.TextPrimary,
                    ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearchAction() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        AnimatedVisibility(
            visible = query.isNotEmpty(),
            enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.8f),
            exit = fadeOut(tween(100)) + scaleOut(targetScale = 0.8f),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .clickable(onClick = onClear),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.close),
                    contentDescription = "Clear search",
                    tint = OzoneSettingsPalette.TextPrimary.copy(alpha = 0.85f),
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}

@Composable
private fun SettingsGroupedSection(
    group: SettingsGroup,
    onItemTap: (SettingsItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = group.title.uppercase(),
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp,
            color = OzoneSettingsPalette.EyebrowText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
        )

        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(SettingsCardShape)
                    .background(OzoneSettingsPalette.CardSurface)
                    .border(1.dp, OzoneSettingsPalette.CardRim, SettingsCardShape),
        ) {
            group.items.forEachIndexed { index, item ->
                SettingsInsetRow(
                    item = item,
                    category = group.category,
                    onClick = { onItemTap(item) },
                )
                if (index < group.items.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = RowDividerStartDp.dp),
                        thickness = 0.5.dp,
                        color = OzoneSettingsPalette.RowDivider,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsInsetRow(
    item: SettingsItem,
    category: OzoneIconPodCategory,
    onClick: () -> Unit,
) {
    val animationsDisabled = LocalAnimationsDisabled.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val rowScale by animateFloatAsState(
        targetValue = if (isPressed) 0.985f else 1f,
        animationSpec =
            if (animationsDisabled) snap() else spring(dampingRatio = 0.58f, stiffness = 480f),
        label = "insetRowScale",
    )

    val highlightAlpha by animateFloatAsState(
        targetValue = if (isPressed) 0.05f else 0f,
        animationSpec = if (animationsDisabled) snap() else tween(durationMillis = 120),
        label = "insetRowHighlight",
    )

    val chevronShift by animateDpAsState(
        targetValue = if (isPressed) 3.dp else 0.dp,
        animationSpec =
            if (animationsDisabled) snap() else spring(dampingRatio = 0.55f, stiffness = 460f),
        label = "insetRowChevronShift",
    )

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(Color.White.copy(alpha = highlightAlpha))
                .graphicsLayer {
                    scaleX = rowScale
                    scaleY = rowScale
                }
                .focusable()
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick,
                )
                .heightIn(min = 64.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OzoneIconPod(
            icon = item.icon,
            category = category,
            isPressed = isPressed,
            gesture = item.gesture,
            showUpdateIndicator = item.showUpdateIndicator,
        )

        Spacer(modifier = Modifier.width(14.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = item.title,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Medium,
                color = OzoneSettingsPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            item.subtitle?.let { subtitle ->
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color =
                        if (item.showUpdateIndicator) {
                            category.tint
                        } else {
                            OzoneSettingsPalette.TextSecondary
                        },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        item.badge?.let { badge ->
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier =
                    Modifier
                        .clip(CircleShape)
                        .background(OzoneSettingsPalette.BadgeFill)
                        .border(1.dp, OzoneSettingsPalette.BadgeRim, CircleShape)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    text = badge,
                    style =
                        TextStyle(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = OzoneSettingsPalette.IvoryAccent,
                            fontFeatureSettings = "tnum",
                        ),
                    maxLines = 1,
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Icon(
            painter = painterResource(R.drawable.ic_arrow_right),
            contentDescription = null,
            tint = OzoneSettingsPalette.TextSecondary.copy(alpha = 0.55f),
            modifier =
                Modifier
                    .size(16.dp)
                    .graphicsLayer {
                        translationX = chevronShift.toPx()
                    },
        )
    }
}

@Composable
private fun SettingsSearchEmptyState(
    query: String,
    onClearSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(SettingsCardShape)
                .background(OzoneSettingsPalette.CardSurface)
                .border(1.dp, OzoneSettingsPalette.CardRim, SettingsCardShape)
                .padding(horizontal = 24.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_search),
            contentDescription = null,
            tint = OzoneSettingsPalette.TextSecondary.copy(alpha = 0.55f),
            modifier = Modifier.size(28.dp),
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "No matching settings",
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = OzoneSettingsPalette.TextPrimary,
            textAlign = TextAlign.Center,
        )
        Text(
            text = "Nothing matched \"${query.trim()}\"",
            fontSize = 12.5.sp,
            color = OzoneSettingsPalette.TextSecondary,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier =
                Modifier
                    .clip(CircleShape)
                    .background(OzoneSettingsPalette.BadgeFill)
                    .border(1.dp, OzoneSettingsPalette.BadgeRim, CircleShape)
                    .clickable(onClick = onClearSearch)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                text = "Clear search",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = OzoneSettingsPalette.IvoryAccent,
            )
        }
    }
}

@ThemePreviews
@Composable
private fun SettingsScreenPreview() {
    TestThemeWrapper {
        SettingsScreen(
            navController = androidx.navigation.compose.rememberNavController(),
            updateState = UpdateState.NoUpdate,
            onClearUpdateBadge = {},
        )
    }
}
