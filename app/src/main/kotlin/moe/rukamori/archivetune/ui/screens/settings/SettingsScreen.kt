/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalFoundationApi::class)

package moe.rukamori.archivetune.ui.screens.settings

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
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
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.BuildConfig
import moe.rukamori.archivetune.LocalAnimationsDisabled
import moe.rukamori.archivetune.LocalMarqueeEnabled
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.share.AppShareHelper
import moe.rukamori.archivetune.share.SharePromptRepository
import moe.rukamori.archivetune.ui.screens.settings.account.session.rememberAccountSessionBinding
import moe.rukamori.archivetune.ui.state.UpdateState
import moe.rukamori.archivetune.ui.theme.TestThemeWrapper
import moe.rukamori.archivetune.ui.theme.ThemePreviews
import moe.rukamori.archivetune.ui.utils.backToMain
import moe.rukamori.archivetune.utils.Updater
import moe.rukamori.archivetune.utils.dataStore
import moe.rukamori.archivetune.viewmodels.HomeViewModel

private const val SettingsUiPrefsName = "ozone_settings_ui"
private const val SettingsLayoutModeKey = "layout_mode"

private val TopBarHeight = 60.dp
private val HeroCardShape = RoundedCornerShape(28.dp)
private val GridTileShape = RoundedCornerShape(24.dp)
private val EmptyStateShape = RoundedCornerShape(24.dp)
private val SegmentedPillGap = 2.5.dp
private val GridSpacing = 10.dp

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
    val searchFocusRequester = remember { FocusRequester() }

    val colorSpec =
        if (animationsDisabled) snap<Color>() else tween<Color>(durationMillis = SettingsTonalTransitionMs)
    val surfaceColor by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.surface,
        animationSpec = colorSpec,
        label = "settingsSurface",
    )
    val surfaceContainer by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.surfaceContainer,
        animationSpec = colorSpec,
        label = "settingsSurfaceContainer",
    )
    val surfaceContainerHigh by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.surfaceContainerHigh,
        animationSpec = colorSpec,
        label = "settingsSurfaceContainerHigh",
    )
    val primaryContainer by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.primaryContainer,
        animationSpec = colorSpec,
        label = "settingsPrimaryContainer",
    )
    val onPrimaryContainer by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.onPrimaryContainer,
        animationSpec = colorSpec,
        label = "settingsOnPrimaryContainer",
    )
    val tertiaryContainer by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.tertiaryContainer,
        animationSpec = colorSpec,
        label = "settingsTertiaryContainer",
    )
    val onTertiaryContainer by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.onTertiaryContainer,
        animationSpec = colorSpec,
        label = "settingsOnTertiaryContainer",
    )
    val onSurface by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.onSurface,
        animationSpec = colorSpec,
        label = "settingsOnSurface",
    )
    val onSurfaceVariant by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = colorSpec,
        label = "settingsOnSurfaceVariant",
    )
    val tertiary by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.tertiary,
        animationSpec = colorSpec,
        label = "settingsTertiary",
    )

    val layoutPrefs =
        remember(context) {
            context.getSharedPreferences(SettingsUiPrefsName, Context.MODE_PRIVATE)
        }
    var layoutMode by remember {
        mutableStateOf(
            SettingsLayoutMode.fromStorageKey(
                layoutPrefs.getString(SettingsLayoutModeKey, SettingsLayoutMode.LIST.storageKey),
            ),
        )
    }

    val onLayoutModeChange: (SettingsLayoutMode) -> Unit = { next ->
        if (layoutMode != next) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            layoutMode = next
            layoutPrefs.edit().putString(SettingsLayoutModeKey, next.storageKey).apply()
        }
    }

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
    var isSearchExpanded by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var hasCascadeStarted by rememberSaveable { mutableStateOf(animationsDisabled) }

    LaunchedEffect(Unit) {
        if (!hasCascadeStarted) {
            hasCascadeStarted = true
        }
    }

    LaunchedEffect(isSearchExpanded) {
        if (isSearchExpanded) {
            delay(80L)
            runCatching { searchFocusRequester.requestFocus() }
        } else {
            focusManager.clearFocus()
        }
    }

    val profileState = rememberSettingsProfileState(context = context, isInspection = isInspection)
    val currentSongArtworkUrl = rememberCurrentSongArtworkUrl()
    val heroBackdropUrl =
        currentSongArtworkUrl?.takeIf { it.isNotBlank() }
            ?: profileState.accountImageUrl?.takeIf { it.isNotBlank() }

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

    val displayedGroups =
        remember(settingsGroups, searchQuery) {
            filterSettingsForDisplay(
                groups = settingsGroups,
                query = searchQuery,
                hiddenWhenBrowsingKeys = setOf("account"),
                groupItems = { it.items },
                withItems = { group, items -> group.copy(items = items) },
                itemKey = { it.key },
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

    val collapseRangePx = with(density) { 46.dp.toPx() }
    val titleFadeStartPx = with(density) { 38.dp.toPx() }
    val showSearchBar = isSearchExpanded || searchQuery.isNotEmpty()
    val isDark = surfaceColor.luminance() < 0.5f
    val frostedCardContainer = surfaceContainer.copy(alpha = if (isDark) 0.72f else 0.78f)
    val frostedCardPressedContainer = surfaceContainerHigh.copy(alpha = if (isDark) 0.84f else 0.88f)
    val frostedControlContainer = surfaceContainerHigh.copy(alpha = if (isDark) 0.76f else 0.84f)

    SettingsScreenBackground {
        Box(modifier = Modifier.fillMaxSize()) {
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
                        .padding(bottom = 36.dp)
                        .animateContentSize(
                            animationSpec =
                                if (animationsDisabled) {
                                    snap()
                                } else {
                                    spring(dampingRatio = 0.86f, stiffness = 420f)
                                },
                        ),
            ) {
                // Expressive display title collapsing smoothly into the pinned top bar
                Text(
                    text = stringResource(R.string.settings),
                    fontSize = 30.sp,
                    lineHeight = 36.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp,
                    color = onSurface,
                    modifier =
                        Modifier
                            .padding(horizontal = 20.dp)
                            .padding(top = 6.dp, bottom = 14.dp)
                            .graphicsLayer {
                                val progress = (scrollState.value / collapseRangePx).coerceIn(0f, 1f)
                                alpha = 1f - progress
                                val s = 1f - 0.05f * progress
                                scaleX = s
                                scaleY = s
                                translationY = -10.dp.toPx() * progress
                            },
                )

                // Expandable inline search pill directly below title
                AnimatedVisibility(
                    visible = showSearchBar,
                    enter =
                        if (animationsDisabled) {
                            fadeIn(snap())
                        } else {
                            expandVertically(
                                animationSpec = spring(dampingRatio = 0.84f, stiffness = 460f),
                            ) + fadeIn(tween(180))
                        },
                    exit =
                        if (animationsDisabled) {
                            fadeOut(snap())
                        } else {
                            shrinkVertically(
                                animationSpec = spring(dampingRatio = 0.88f, stiffness = 500f),
                            ) + fadeOut(tween(140))
                        },
                ) {
                    SettingsInlineSearchField(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        onClear = { searchQuery = "" },
                        onClose = {
                            searchQuery = ""
                            isSearchExpanded = false
                            focusManager.clearFocus()
                        },
                        onSearchAction = { focusManager.clearFocus() },
                        focusRequester = searchFocusRequester,
                        containerColor = surfaceContainerHigh,
                        contentColor = onSurface,
                        mutedColor = onSurfaceVariant,
                        accentColor = primaryContainer,
                        onAccentColor = onPrimaryContainer,
                        modifier =
                            Modifier
                                .padding(horizontal = 16.dp)
                                .padding(bottom = 14.dp),
                    )
                }

                // Signature blurred atmospheric Account Hero Card (hidden while actively filtering)
                if (searchQuery.isBlank()) {
                    SettingsCascadeItem(
                        index = 0,
                        visible = hasCascadeStarted,
                        animationsDisabled = animationsDisabled,
                    ) {
                        SettingsAccountHeroCard(
                            profile = profileState,
                            backdropImageUrl = heroBackdropUrl,
                            surfaceColor = surfaceColor,
                            cardBaseColor = frostedCardContainer,
                            avatarContainerColor = surfaceContainerHigh,
                            primaryContainer = primaryContainer,
                            tertiaryContainer = tertiaryContainer,
                            onSurface = onSurface,
                            onSurfaceVariant = onSurfaceVariant,
                            isAndroid12OrLater = isAndroid12OrLater,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                navController.navigate("settings/account")
                            },
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }

                if (BuildConfig.UPDATER_AVAILABLE && hasUpdate && !isUpdateDismissed) {
                    Spacer(modifier = Modifier.height(14.dp))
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
                    Spacer(modifier = Modifier.height(14.dp))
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

                Spacer(modifier = Modifier.height(22.dp))

                if (displayedGroups.isEmpty()) {
                    SettingsSearchEmptyState(
                        query = searchQuery,
                        onClearSearch = { searchQuery = "" },
                        containerColor = frostedCardContainer,
                        buttonColor = primaryContainer,
                        buttonTextColor = onPrimaryContainer,
                        onSurface = onSurface,
                        onSurfaceVariant = onSurfaceVariant,
                        modifier =
                            Modifier
                                .padding(horizontal = 16.dp)
                                .padding(top = 8.dp),
                    )
                } else {
                    AnimatedContent(
                        targetState = layoutMode,
                        transitionSpec = {
                            if (animationsDisabled) {
                                fadeIn(snap()) togetherWith fadeOut(snap())
                            } else {
                                (
                                    fadeIn(tween(durationMillis = 260)) +
                                        scaleIn(
                                            initialScale = 0.96f,
                                            animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f),
                                        )
                                ) togetherWith fadeOut(tween(durationMillis = 160))
                            }
                        },
                        label = "settingsLayoutContent",
                    ) { activeMode ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            displayedGroups.forEachIndexed { groupIndex, group ->
                                SettingsCascadeItem(
                                    index = groupIndex + 1,
                                    visible = hasCascadeStarted,
                                    animationsDisabled = animationsDisabled,
                                ) {
                                    SettingsExpressiveSection(
                                        group = group,
                                        layoutMode = activeMode,
                                        cardContainer = frostedCardContainer,
                                        cardPressedContainer = frostedCardPressedContainer,
                                        badgeContainer = surfaceContainerHigh,
                                        badgeContent = onSurfaceVariant,
                                        updateBadgeContainer = tertiaryContainer,
                                        updateBadgeContent = onTertiaryContainer,
                                        onSurface = onSurface,
                                        onSurfaceVariant = onSurfaceVariant,
                                        tertiary = tertiary,
                                        onItemTap = { item ->
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            item.onClick()
                                        },
                                        modifier =
                                            Modifier
                                                .padding(horizontal = 16.dp)
                                                .padding(
                                                    bottom = if (groupIndex < displayedGroups.lastIndex) 22.dp else 0.dp,
                                                ),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Pinned top navigation bar with tonal circular back, search toggle & List/Grid switcher
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .drawWithCache {
                            val bg = if (isDark) Color(0xD2060608) else surfaceColor
                            onDrawBehind {
                                val bgAlpha = (scrollState.value / collapseRangePx).coerceIn(0f, 0.92f)
                                if (bgAlpha > 0.005f) {
                                    drawRect(color = bg.copy(alpha = bgAlpha))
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
                            .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // 40.dp circular tonal Back button
                    SettingsTonalIconButton(
                        icon = painterResource(R.drawable.arrow_back),
                        contentDescription = stringResource(R.string.back_button_desc),
                        containerColor = frostedControlContainer,
                        contentColor = onSurface,
                        onClick = navController::navigateUp,
                        onLongClick = navController::backToMain,
                    )

                    Spacer(modifier = Modifier.width(12.dp))

                    Text(
                        text = stringResource(R.string.settings),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.3).sp,
                        color = onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier =
                            Modifier
                                .weight(1f)
                                .graphicsLayer {
                                    val fade =
                                        ((scrollState.value - titleFadeStartPx) / 28.dp.toPx()).coerceIn(0f, 1f)
                                    alpha = fade
                                    translationY = (1f - fade) * 6.dp.toPx()
                                },
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    // Compact optional Search toggle button
                    SettingsTonalIconButton(
                        icon = painterResource(R.drawable.ic_search),
                        contentDescription = "Search settings",
                        containerColor = if (showSearchBar) primaryContainer.copy(alpha = 0.85f) else frostedControlContainer,
                        contentColor = if (showSearchBar) onPrimaryContainer else onSurface,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (showSearchBar) {
                                searchQuery = ""
                                isSearchExpanded = false
                                focusManager.clearFocus()
                            } else {
                                isSearchExpanded = true
                            }
                        },
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    // Sleek segmented List | Grid layout toggle pill
                    SettingsLayoutModeToggle(
                        selectedMode = layoutMode,
                        onSelectMode = onLayoutModeChange,
                        trackColor = frostedControlContainer,
                        activeCapsuleColor = primaryContainer,
                        activeIconColor = onPrimaryContainer,
                        inactiveIconColor = onSurfaceVariant,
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
private fun rememberSettingsProfileState(
    context: Context,
    isInspection: Boolean,
): SettingsProfileState {
    val defaultAccountTitle = stringResource(R.string.account)
    if (isInspection) {
        return SettingsProfileState(
            isLoading = false,
            isLoggedIn = false,
            accountName = defaultAccountTitle,
            accountEmail = "Sign in to sync your library",
            accountImageUrl = null,
        )
    }

    val session = rememberAccountSessionBinding(context)
    val homeViewModel: HomeViewModel = hiltViewModel()
    val accountNameFromVm by homeViewModel.accountName.collectAsStateWithLifecycle()
    val accountImageUrl by homeViewModel.accountImageUrl.collectAsStateWithLifecycle()

    val resolvedTitle =
        when {
            session.isLoggedIn && accountNameFromVm.isNotBlank() -> accountNameFromVm
            session.isLoggedIn && session.accountNamePref.isNotBlank() -> session.accountNamePref
            else -> defaultAccountTitle
        }

    val resolvedSubtitle =
        when {
            session.isLoggedIn && session.accountEmail.isNotBlank() -> session.accountEmail
            session.isLoggedIn && session.accountChannelHandle.isNotBlank() -> session.accountChannelHandle
            session.isLoggedIn -> "Manage account & sync"
            else -> "Sign in to sync your library"
        }

    return SettingsProfileState(
        isLoading = false,
        isLoggedIn = session.isLoggedIn,
        accountName = resolvedTitle,
        accountEmail = resolvedSubtitle,
        accountImageUrl = if (session.isLoggedIn) accountImageUrl else null,
    )
}

@Composable
private fun rememberCurrentSongArtworkUrl(): String? {
    val playerConnection = LocalPlayerConnection.current ?: return null
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()
    return mediaMetadata?.thumbnailUrl
}

@Composable
private fun SettingsTonalIconButton(
    icon: androidx.compose.ui.graphics.painter.Painter,
    contentDescription: String?,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val animationsDisabled = LocalAnimationsDisabled.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec =
            if (animationsDisabled) snap() else spring(dampingRatio = 0.56f, stiffness = 500f),
        label = "topBarBtnScale",
    )

    val hairlineBorder = if (containerColor.luminance() < 0.5f) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.06f)

    Box(
        modifier =
            modifier
                .size(40.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .background(containerColor)
                .border(0.5.dp, hairlineBorder, CircleShape)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick,
                    onLongClick = onLongClick,
                ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun SettingsLayoutModeToggle(
    selectedMode: SettingsLayoutMode,
    onSelectMode: (SettingsLayoutMode) -> Unit,
    trackColor: Color,
    activeCapsuleColor: Color,
    activeIconColor: Color,
    inactiveIconColor: Color,
    modifier: Modifier = Modifier,
) {
    val animationsDisabled = LocalAnimationsDisabled.current
    val capsuleOffsetX by animateDpAsState(
        targetValue = if (selectedMode == SettingsLayoutMode.LIST) 0.dp else 38.dp,
        animationSpec =
            if (animationsDisabled) {
                snap()
            } else {
                spring(dampingRatio = 0.68f, stiffness = 460f)
            },
        label = "layoutToggleOffset",
    )

    val listTint by animateColorAsState(
        targetValue = if (selectedMode == SettingsLayoutMode.LIST) activeIconColor else inactiveIconColor,
        animationSpec = if (animationsDisabled) snap() else tween(180),
        label = "listToggleTint",
    )
    val gridTint by animateColorAsState(
        targetValue = if (selectedMode == SettingsLayoutMode.GRID) activeIconColor else inactiveIconColor,
        animationSpec = if (animationsDisabled) snap() else tween(180),
        label = "gridToggleTint",
    )

    val hairlineBorder = if (trackColor.luminance() < 0.5f) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.06f)

    Box(
        modifier =
            modifier
                .width(84.dp)
                .height(40.dp)
                .clip(RoundedCornerShape(50))
                .background(trackColor)
                .border(0.5.dp, hairlineBorder, RoundedCornerShape(50))
                .padding(4.dp),
    ) {
        // Spring-sliding active pill capsule
        Box(
            modifier =
                Modifier
                    .offset(x = capsuleOffsetX)
                    .width(38.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(activeCapsuleColor),
        )

        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelectMode(SettingsLayoutMode.LIST) },
                        ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.list),
                    contentDescription = "List view",
                    tint = listTint,
                    modifier = Modifier.size(18.dp),
                )
            }

            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelectMode(SettingsLayoutMode.GRID) },
                        ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.grid_view),
                    contentDescription = "Grid view",
                    tint = gridTint,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

@Composable
private fun SettingsAccountHeroCard(
    profile: SettingsProfileState,
    backdropImageUrl: String?,
    surfaceColor: Color,
    cardBaseColor: Color,
    avatarContainerColor: Color,
    primaryContainer: Color,
    tertiaryContainer: Color,
    onSurface: Color,
    onSurfaceVariant: Color,
    isAndroid12OrLater: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val animationsDisabled = LocalAnimationsDisabled.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val cardScale by animateFloatAsState(
        targetValue = if (isPressed) 0.975f else 1f,
        animationSpec =
            if (animationsDisabled) snap() else spring(dampingRatio = 0.58f, stiffness = 460f),
        label = "accountHeroScale",
    )

    val chevronShift by animateDpAsState(
        targetValue = if (isPressed) 3.dp else 0.dp,
        animationSpec =
            if (animationsDisabled) snap() else spring(dampingRatio = 0.55f, stiffness = 460f),
        label = "accountHeroChevronShift",
    )

    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer =
            LifecycleEventObserver { _, _ ->
                isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val shouldAnimateSparkles = isResumed && !animationsDisabled
    val sparklePhase =
        if (shouldAnimateSparkles) {
            val infinite = rememberInfiniteTransition(label = "accountHeroSparkles")
            infinite.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec =
                    infiniteRepeatable(
                        animation = tween(durationMillis = 2800),
                        repeatMode = RepeatMode.Reverse,
                    ),
                label = "sparkleBreath",
            ).value
        } else {
            0.5f
        }

    val hairlineBorder = if (surfaceColor.luminance() < 0.5f) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(152.dp)
                .graphicsLayer {
                    scaleX = cardScale
                    scaleY = cardScale
                }
                .clip(HeroCardShape)
                .background(cardBaseColor)
                .border(0.5.dp, hairlineBorder, HeroCardShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick,
                ),
    ) {
        // Soft atmospheric gradient fallback (always warm & Now-Playing tinted)
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val radialPrimary =
                            Brush.radialGradient(
                                colors =
                                    listOf(
                                        primaryContainer.copy(alpha = 0.62f),
                                        Color.Transparent,
                                    ),
                                center = Offset(size.width * 0.20f, size.height * 0.22f),
                                radius = size.width * 0.72f,
                            )
                        val radialTertiary =
                            Brush.radialGradient(
                                colors =
                                    listOf(
                                        tertiaryContainer.copy(alpha = 0.46f),
                                        Color.Transparent,
                                    ),
                                center = Offset(size.width * 0.84f, size.height * 0.26f),
                                radius = size.width * 0.62f,
                            )
                        onDrawBehind {
                            drawRect(brush = radialPrimary)
                            drawRect(brush = radialTertiary)
                        }
                    },
        )

        // Blurred user avatar / Now-Playing song artwork atmospheric wash
        val useHeaderBlur =
            isAndroid12OrLater &&
                moe.rukamori.archivetune.LocalVisualPerformanceMode.current ==
                    moe.rukamori.archivetune.VisualPerformanceMode.FULL
        if (!backdropImageUrl.isNullOrBlank()) {
            AsyncImage(
                model = backdropImageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .then(if (useHeaderBlur) Modifier.blur(26.dp) else Modifier)
                        .graphicsLayer {
                            alpha = if (useHeaderBlur) 0.56f else 0.24f
                            scaleX = 1.12f
                            scaleY = 1.12f
                        },
            )
        }

        // Smooth vertical scrim melting artwork into surfaceContainer for crisp legibility
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val scrim =
                            Brush.verticalGradient(
                                colorStops =
                                    arrayOf(
                                        0.0f to cardBaseColor.copy(alpha = 0.18f),
                                        0.52f to cardBaseColor.copy(alpha = 0.62f),
                                        1.0f to cardBaseColor.copy(alpha = 0.94f),
                                    ),
                            )
                        onDrawBehind {
                            drawRect(brush = scrim)
                        }
                    },
        )

        // Subtle breathing 4-point sparkle accents near avatar area
        Canvas(
            modifier =
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { clip = false },
        ) {
            val sparkleColor = onSurface.copy(alpha = 0.80f)
            val s1Scale = 0.78f + 0.32f * sparklePhase
            val s2Scale = 1.10f - 0.32f * sparklePhase
            val s3Scale = 0.84f + 0.26f * kotlin.math.abs(sparklePhase - 0.5f) * 2f

            drawFourPointSparkle(
                center = Offset(86.dp.toPx(), 24.dp.toPx()),
                radius = 5.5.dp.toPx() * s1Scale,
                color = sparkleColor.copy(alpha = (0.34f + 0.42f * sparklePhase).coerceIn(0f, 1f)),
            )
            drawFourPointSparkle(
                center = Offset(102.dp.toPx(), 42.dp.toPx()),
                radius = 3.8.dp.toPx() * s2Scale,
                color = primaryContainer.copy(alpha = (0.48f + 0.38f * (1f - sparklePhase)).coerceIn(0f, 1f)),
            )
            drawFourPointSparkle(
                center = Offset(88.dp.toPx(), 64.dp.toPx()),
                radius = 3.0.dp.toPx() * s3Scale,
                color = tertiaryContainer.copy(alpha = (0.42f + 0.34f * sparklePhase).coerceIn(0f, 1f)),
            )
        }

        // Foreground content
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top-left 58.dp circular avatar with soft surface highlight ring
            Box(
                modifier =
                    Modifier
                        .size(58.dp)
                        .clip(CircleShape)
                        .background(avatarContainerColor)
                        .border(1.5.dp, surfaceColor.copy(alpha = 0.72f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.person),
                    contentDescription = null,
                    tint = onSurfaceVariant,
                    modifier = Modifier.size(28.dp),
                )
                if (!profile.accountImageUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = profile.accountImageUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .clip(CircleShape),
                    )
                }
            }

            // Bottom row: Account title, subtitle & trailing chevron
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = profile.accountName,
                        fontSize = 21.sp,
                        lineHeight = 25.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.3).sp,
                        color = onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = profile.accountEmail,
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        color = onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Icon(
                    painter = painterResource(R.drawable.ic_arrow_right),
                    contentDescription = null,
                    tint = onSurfaceVariant.copy(alpha = 0.78f),
                    modifier =
                        Modifier
                            .size(18.dp)
                            .graphicsLayer {
                                translationX = chevronShift.toPx()
                            },
                )
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFourPointSparkle(
    center: Offset,
    radius: Float,
    color: Color,
) {
    val inner = radius * 0.24f
    val path =
        Path().apply {
            moveTo(center.x, center.y - radius)
            quadraticTo(center.x + inner * 0.4f, center.y - inner * 0.4f, center.x + radius, center.y)
            quadraticTo(center.x + inner * 0.4f, center.y + inner * 0.4f, center.x, center.y + radius)
            quadraticTo(center.x - inner * 0.4f, center.y + inner * 0.4f, center.x - radius, center.y)
            quadraticTo(center.x - inner * 0.4f, center.y - inner * 0.4f, center.x, center.y - radius)
            close()
        }
    drawPath(path = path, color = color)
}

@Composable
private fun SettingsInlineSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    onClose: () -> Unit,
    onSearchAction: () -> Unit,
    focusRequester: FocusRequester,
    containerColor: Color,
    contentColor: Color,
    mutedColor: Color,
    accentColor: Color,
    onAccentColor: Color,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(CircleShape)
                .background(containerColor)
                .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_search),
            contentDescription = null,
            tint = if (isFocused) contentColor else mutedColor,
            modifier = Modifier.size(19.dp),
        )

        Spacer(modifier = Modifier.width(12.dp))

        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (query.isEmpty()) {
                Text(
                    text = "Find a setting...",
                    fontSize = 14.5.sp,
                    color = mutedColor.copy(alpha = 0.80f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                interactionSource = interactionSource,
                cursorBrush = SolidColor(contentColor),
                textStyle =
                    TextStyle(
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Normal,
                        color = contentColor,
                    ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearchAction() }),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Box(
            modifier =
                Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(if (query.isNotEmpty()) accentColor else mutedColor.copy(alpha = 0.14f))
                    .clickable(onClick = if (query.isNotEmpty()) onClear else onClose),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.close),
                contentDescription = if (query.isNotEmpty()) "Clear search" else "Close search",
                tint = if (query.isNotEmpty()) onAccentColor else contentColor.copy(alpha = 0.82f),
                modifier = Modifier.size(14.dp),
            )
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
            delay(index * 24L)
            revealed = true
        }
    }

    val alpha by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = if (animationsDisabled) snap() else tween(durationMillis = 240),
        label = "settingsCascadeAlpha",
    )

    val offsetY by animateDpAsState(
        targetValue = if (revealed) 0.dp else 14.dp,
        animationSpec =
            if (animationsDisabled) {
                snap()
            } else {
                spring(dampingRatio = 0.82f, stiffness = 430f)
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
private fun SettingsExpressiveSection(
    group: SettingsGroup,
    layoutMode: SettingsLayoutMode,
    cardContainer: Color,
    cardPressedContainer: Color,
    badgeContainer: Color,
    badgeContent: Color,
    updateBadgeContainer: Color,
    updateBadgeContent: Color,
    onSurface: Color,
    onSurfaceVariant: Color,
    tertiary: Color,
    onItemTap: (SettingsItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = group.title.uppercase(),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.9.sp,
            color = onSurfaceVariant.copy(alpha = 0.80f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
        )

        if (layoutMode == SettingsLayoutMode.LIST) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(SegmentedPillGap),
            ) {
                group.items.forEachIndexed { index, item ->
                    val radii = remember(index, group.items.size) { segmentedCornerRadiiFor(index, group.items.size) }
                    SettingsExpressiveListRow(
                        item = item,
                        shape =
                            RoundedCornerShape(
                                topStart = radii.topStartDp.dp,
                                topEnd = radii.topEndDp.dp,
                                bottomEnd = radii.bottomEndDp.dp,
                                bottomStart = radii.bottomStartDp.dp,
                            ),
                        containerColor = cardContainer,
                        pressedContainerColor = cardPressedContainer,
                        badgeContainer = if (item.showUpdateIndicator) updateBadgeContainer else badgeContainer,
                        badgeContent = if (item.showUpdateIndicator) updateBadgeContent else badgeContent,
                        onSurface = onSurface,
                        onSurfaceVariant = onSurfaceVariant,
                        tertiary = tertiary,
                        onClick = { onItemTap(item) },
                    )
                }
            }
        } else {
            val rows = remember(group.items) { group.items.chunked(2) }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(GridSpacing),
            ) {
                rows.forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(GridSpacing),
                    ) {
                        rowItems.forEach { item ->
                            SettingsExpressiveGridTile(
                                item = item,
                                containerColor = cardContainer,
                                pressedContainerColor = cardPressedContainer,
                                badgeContainer = if (item.showUpdateIndicator) updateBadgeContainer else badgeContainer,
                                badgeContent = if (item.showUpdateIndicator) updateBadgeContent else badgeContent,
                                onSurface = onSurface,
                                onSurfaceVariant = onSurfaceVariant,
                                tertiary = tertiary,
                                onClick = { onItemTap(item) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (rowItems.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsExpressiveListRow(
    item: SettingsItem,
    shape: RoundedCornerShape,
    containerColor: Color,
    pressedContainerColor: Color,
    badgeContainer: Color,
    badgeContent: Color,
    onSurface: Color,
    onSurfaceVariant: Color,
    tertiary: Color,
    onClick: () -> Unit,
) {
    val animationsDisabled = LocalAnimationsDisabled.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val rowBackground by animateColorAsState(
        targetValue = if (isPressed) pressedContainerColor else containerColor,
        animationSpec = if (animationsDisabled) snap() else tween(durationMillis = 120),
        label = "listRowBg",
    )

    val rowScale by animateFloatAsState(
        targetValue = if (isPressed) 0.985f else 1f,
        animationSpec =
            if (animationsDisabled) snap() else spring(dampingRatio = 0.58f, stiffness = 480f),
        label = "listRowScale",
    )

    val chevronShift by animateDpAsState(
        targetValue = if (isPressed) 3.dp else 0.dp,
        animationSpec =
            if (animationsDisabled) snap() else spring(dampingRatio = 0.55f, stiffness = 460f),
        label = "listRowChevronShift",
    )

    val hairlineBorder = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = rowScale
                    scaleY = rowScale
                }
                .clip(shape)
                .background(rowBackground)
                .border(0.5.dp, hairlineBorder, shape)
                .focusable()
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick,
                )
                .heightIn(min = 68.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OzoneTonalSquircleBadge(
            icon = item.icon,
            role = item.tone,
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
                fontSize = 15.5.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                color = onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            item.subtitle?.let { subtitle ->
                Text(
                    text = subtitle,
                    fontSize = 12.5.sp,
                    lineHeight = 16.sp,
                    color = if (item.showUpdateIndicator) tertiary else onSurfaceVariant,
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
                        .background(badgeContainer)
                        .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    text = badge,
                    style =
                        TextStyle(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = badgeContent,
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
            tint = onSurfaceVariant.copy(alpha = 0.62f),
            modifier =
                Modifier
                    .size(17.dp)
                    .graphicsLayer {
                        translationX = chevronShift.toPx()
                    },
        )
    }
}

@Composable
private fun SettingsExpressiveGridTile(
    item: SettingsItem,
    containerColor: Color,
    pressedContainerColor: Color,
    badgeContainer: Color,
    badgeContent: Color,
    onSurface: Color,
    onSurfaceVariant: Color,
    tertiary: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val animationsDisabled = LocalAnimationsDisabled.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val tileBackground by animateColorAsState(
        targetValue = if (isPressed) pressedContainerColor else containerColor,
        animationSpec = if (animationsDisabled) snap() else tween(durationMillis = 120),
        label = "gridTileBg",
    )

    val tileScale by animateFloatAsState(
        targetValue = if (isPressed) 0.965f else 1f,
        animationSpec =
            if (animationsDisabled) snap() else spring(dampingRatio = 0.56f, stiffness = 460f),
        label = "gridTileScale",
    )

    val hairlineBorder = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)

    Column(
        modifier =
            modifier
                .heightIn(min = 132.dp)
                .graphicsLayer {
                    scaleX = tileScale
                    scaleY = tileScale
                }
                .clip(GridTileShape)
                .background(tileBackground)
                .border(0.5.dp, hairlineBorder, GridTileShape)
                .focusable()
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick,
                )
                .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            OzoneTonalSquircleBadge(
                icon = item.icon,
                role = item.tone,
                isPressed = isPressed,
                gesture = item.gesture,
                showUpdateIndicator = item.showUpdateIndicator,
            )

            item.badge?.let { badge ->
                Box(
                    modifier =
                        Modifier
                            .clip(CircleShape)
                            .background(badgeContainer)
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = badge,
                        style =
                            TextStyle(
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = badgeContent,
                                fontFeatureSettings = "tnum",
                            ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = item.title,
                fontSize = 14.5.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            item.subtitle?.let { subtitle ->
                Text(
                    text = subtitle,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    color = if (item.showUpdateIndicator) tertiary else onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SettingsSearchEmptyState(
    query: String,
    onClearSearch: () -> Unit,
    containerColor: Color,
    buttonColor: Color,
    buttonTextColor: Color,
    onSurface: Color,
    onSurfaceVariant: Color,
    modifier: Modifier = Modifier,
) {
    val hairlineBorder = if (containerColor.luminance() < 0.5f) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(EmptyStateShape)
                .background(containerColor)
                .border(0.5.dp, hairlineBorder, EmptyStateShape)
                .padding(horizontal = 24.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_search),
            contentDescription = null,
            tint = onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.size(28.dp),
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "No matching settings",
            fontSize = 15.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = "Nothing matched \"${query.trim()}\"",
            fontSize = 13.sp,
            color = onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier =
                Modifier
                    .clip(CircleShape)
                    .background(buttonColor)
                    .clickable(onClick = onClearSearch)
                    .padding(horizontal = 18.dp, vertical = 9.dp),
        ) {
            Text(
                text = "Clear search",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = buttonTextColor,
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
