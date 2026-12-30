package moe.rukamori.archivetune

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.valentinilk.shimmer.LocalShimmerTheme
import dev.chrisbanes.haze.hazeSource
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import io.github.fletchmckee.liquid.rememberLiquidState
import io.github.fletchmckee.liquid.liquefiable
import moe.rukamori.archivetune.ui.component.isBackdropGlassCapable
import moe.rukamori.archivetune.ui.component.LocalGlassBackdrop
import moe.rukamori.archivetune.constants.HomeBackgroundStyle
import moe.rukamori.archivetune.constants.SearchSource
import moe.rukamori.archivetune.constants.UpdateChannel
import moe.rukamori.archivetune.db.MusicDatabase
import moe.rukamori.archivetune.home.effects.HomeBackgroundSettings
import moe.rukamori.archivetune.home.effects.LocalHomeBackgroundStyle
import moe.rukamori.archivetune.home.effects.ScreenBackground
import moe.rukamori.archivetune.playback.DownloadUtil
import moe.rukamori.archivetune.playback.PlayerConnection
import moe.rukamori.archivetune.ui.PlayerViewModel
import moe.rukamori.archivetune.ui.component.BottomSheetPageState
import moe.rukamori.archivetune.ui.component.LocalBottomSheetPageState
import moe.rukamori.archivetune.ui.component.LocalMenuState
import moe.rukamori.archivetune.ui.component.MenuState
import moe.rukamori.archivetune.ui.component.shimmer.ShimmerTheme
import moe.rukamori.archivetune.ui.component.splash.OzoneLaunchAnimation
import moe.rukamori.archivetune.ui.haptics.LocalOzoneHaptics
import moe.rukamori.archivetune.ui.scaffold.ScaffoldNavigationRail
import moe.rukamori.archivetune.ui.scaffold.ScaffoldSearchBarHost
import moe.rukamori.archivetune.ui.scaffold.ScaffoldTopAppBar
import moe.rukamori.archivetune.ui.scaffold.rememberScaffoldAppState
import moe.rukamori.archivetune.ui.scaffold.rememberVoiceSearchLauncher
import moe.rukamori.archivetune.ui.screens.search.OzoneVoiceAndSongModal
import moe.rukamori.archivetune.ui.screens.search.SearchListenMode
import moe.rukamori.archivetune.ui.screens.settings.LocalSettingsBackdropCapture
import moe.rukamori.archivetune.ui.screens.settings.SettingsBackdropSnapshotHolder
import moe.rukamori.archivetune.ui.utils.LocalGlobalVisibility
import moe.rukamori.archivetune.ui.utils.LocalPlayerIsExpanded
import moe.rukamori.archivetune.utils.SyncUtils

@Composable
fun ScaffoldShell(
    activity: ComponentActivity, navController: NavHostController, database: MusicDatabase, downloadUtil: DownloadUtil,
    syncUtils: SyncUtils, playerConnection: PlayerConnection?, systemBarController: SystemBarController, playerViewModel: PlayerViewModel,
    bottomSheetPageState: BottomSheetPageState, menuState: MenuState, updateChannel: UpdateChannel, isHomeScreenVisible: Boolean,
    playerExpansionFraction: () -> Float = { 0f },
    onExpansionFraction: (() -> Float) -> Unit, disableAnimations: Boolean, marqueeEnabled: Boolean = true, splashEnabled: Boolean, useDarkTheme: Boolean,
    pureBlack: Boolean, homeBackgroundStyle: HomeBackgroundStyle, homeBackgroundParallaxEnabled: Boolean, homeBackgroundParallaxStrength: Float,
    homeBackgroundBrightness: Float, contentAlpha: Float, contentVisible: Boolean, onBurstStart: () -> Unit,
    splashDone: Boolean, onSplashDismiss: () -> Unit, pendingIntent: Intent?, onClearPendingIntent: () -> Unit,
    pendingBackupRestoreUri: Uri?, onClearPendingBackupRestoreUri: () -> Unit, aodModeLaunchRequestCount: Int,
    onResetAodLaunchRequestCount: () -> Unit, onHandleIntent: (Intent?, NavHostController) -> Unit,
) {

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(if (pureBlack) Color.Black else MaterialTheme.colorScheme.surface),
    ) {
        val appState = rememberScaffoldAppState(
            activity = activity, navController = navController, playerViewModel = playerViewModel,
            updateChannel = updateChannel, maxHeight = maxHeight, pendingIntent = pendingIntent,
            onClearPendingIntent = onClearPendingIntent, onHandleIntent = onHandleIntent,
        )
        val context = LocalContext.current
        val powerManager = remember(context) { context.getSystemService(PowerManager::class.java) }
        var isPowerSaveMode by remember(powerManager) { mutableStateOf(powerManager?.isPowerSaveMode == true) }
        DisposableEffect(context, powerManager) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context?, intent: Intent?) {
                    isPowerSaveMode = powerManager?.isPowerSaveMode == true
                }
            }
            val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            runCatching {
                ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            }
            onDispose {
                runCatching { context.unregisterReceiver(receiver) }
            }
        }

        var animatorDurationScale by remember(context) {
            mutableFloatStateOf(
                runCatching {
                    Settings.Global.getFloat(
                        context.contentResolver,
                        Settings.Global.ANIMATOR_DURATION_SCALE,
                        1f,
                    )
                }.getOrDefault(1f),
            )
        }
        DisposableEffect(context) {
            val resolver = context.contentResolver
            val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    animatorDurationScale = runCatching {
                        Settings.Global.getFloat(
                            resolver,
                            Settings.Global.ANIMATOR_DURATION_SCALE,
                            1f,
                        )
                    }.getOrDefault(1f)
                }
            }
            runCatching { resolver.registerContentObserver(uri, false, observer) }
            onDispose {
                runCatching { resolver.unregisterContentObserver(observer) }
            }
        }

        val visualPerformanceMode =
            when {
                animatorDurationScale == 0f -> VisualPerformanceMode.REDUCED_MOTION
                isPowerSaveMode || disableAnimations -> VisualPerformanceMode.CINEMA_LITE
                else -> VisualPerformanceMode.FULL
            }
        val effectiveAnimationsDisabled = visualPerformanceMode != VisualPerformanceMode.FULL
        val canUseLiveVoiceBlur =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                visualPerformanceMode == VisualPerformanceMode.FULL

        var activeListenMode by remember { mutableStateOf<SearchListenMode?>(null) }
        val backdropBlurRadius by animateDpAsState(
            targetValue = if (activeListenMode != null && canUseLiveVoiceBlur) 26.dp else 0.dp,
            animationSpec = tween(durationMillis = if (visualPerformanceMode == VisualPerformanceMode.REDUCED_MOTION) 0 else 280, easing = FastOutSlowInEasing),
            label = "VoiceModalBackdropBlur",
        )
        val systemVoiceFallbackLauncher = rememberVoiceSearchLauncher(appState.searchState)
        val rootView = LocalView.current
        val backdropSnapshotLayer = rememberGraphicsLayer()
        val isSettingsRoute = appState.currentRoute?.startsWith("settings") == true
        var wasInSettings by remember { mutableStateOf(false) }
        LaunchedEffect(isSettingsRoute) {
            if (isSettingsRoute) {
                wasInSettings = true
            } else if (wasInSettings) {
                wasInSettings = false
                SettingsBackdropSnapshotHolder.clear()
            }
        }
        val canRecordBackdropSnapshot =
            !isSettingsRoute &&
                !appState.playerBottomSheetState.isExpanded &&
                visualPerformanceMode == VisualPerformanceMode.FULL
        val appBackgroundColor = if (pureBlack) Color.Black else MaterialTheme.colorScheme.background
        val appBackgroundArgb = appBackgroundColor.toArgb()
        val captureSettingsBackdrop: (() -> Unit) -> Unit = { onCaptured ->
            SettingsBackdropSnapshotHolder.captureAndBlurAsync(
                scope = appState.coroutineScope,
                layer = backdropSnapshotLayer,
                useLayerCapture = canRecordBackdropSnapshot,
                fallbackView = rootView,
                appBackgroundColor = appBackgroundArgb,
                onCaptured = onCaptured,
            )
        }

        CompositionLocalProvider(
            LocalOzoneHaptics provides appState.ozoneHaptics,
            LocalHapticFeedback provides appState.customHaptic,
            LocalVisualPerformanceMode provides visualPerformanceMode,
            LocalAnimationsDisabled provides effectiveAnimationsDisabled,
            LocalMarqueeEnabled provides marqueeEnabled,
            LocalSettingsBackdropCapture provides captureSettingsBackdrop,
            LocalHomeBackgroundStyle provides HomeBackgroundSettings(homeBackgroundStyle, homeBackgroundParallaxEnabled, homeBackgroundParallaxStrength, homeBackgroundBrightness),
            LocalDatabase provides database,
            LocalContentColor provides if (pureBlack) Color.White else contentColorFor(MaterialTheme.colorScheme.surface),
            LocalPlayerConnection provides playerConnection,
            LocalPlayerAwareWindowInsets provides appState.playerAwareWindowInsets,
            LocalDownloadUtil provides downloadUtil,
            LocalShimmerTheme provides ShimmerTheme,
            LocalSyncUtils provides syncUtils,
            LocalBottomSheetPageState provides bottomSheetPageState,
            LocalMenuState provides menuState,
            LocalGlobalVisibility provides isHomeScreenVisible,
            LocalPlayerIsExpanded provides appState.playerBottomSheetState.isExpanded,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (backdropBlurRadius > 0.5.dp && canUseLiveVoiceBlur) {
                            Modifier.blur(backdropBlurRadius)
                        } else {
                            Modifier
                        },
                    ),
            ) {
                ScaffoldNavigationRail(
                    visible = appState.useRail && appState.shouldShowNavigationBar, isTvDevice = appState.isTvDevice,
                    useRail = appState.useRail, active = appState.searchState.active, currentRoute = appState.currentRoute,
                    navigationItems = appState.navigationItems, topLevelScreens = appState.topLevelScreens,
                    navBackStackEntry = appState.navBackStackEntry, disableAnimations = effectiveAnimationsDisabled,
                    pureBlack = pureBlack, playerBottomSheetState = appState.playerBottomSheetState,
                    tvRailFocusRequester = appState.searchState.tvRailFocusRequester,
                    searchBarFocusRequester = appState.searchState.searchBarFocusRequester,
                    contentAreaFocusRequester = appState.searchState.contentAreaFocusRequester,
                    onPrimaryNavigationClick = appState.handlePrimaryNavigationClick,
                )

                val scaffoldHazeState = rememberScaffoldHazeState(blurNavBar = appState.blurNavBar)
                val barScrollVisibility = rememberBarScrollVisibility()

                Box(
                    modifier = Modifier.fillMaxSize().nestedScroll(barScrollVisibility.nestedScrollConnection),
                ) {
                    val accountName by appState.homeViewModel.accountName.collectAsStateWithLifecycle()
                    val accountImageUrl by appState.homeViewModel.accountImageUrl.collectAsStateWithLifecycle()
                    val accountAccentColor by appState.homeViewModel.accountAccentColor.collectAsStateWithLifecycle()
                    val glassCapable = isBackdropGlassCapable()
                    val glassBackdrop = if (glassCapable) {
                        rememberLayerBackdrop {
                            drawRect(appBackgroundColor)
                            drawContent()
                        }
                    } else null
                    val useLiquidNav = appState.blurNavBar
                    val navLiquidState = if (useLiquidNav) rememberLiquidState() else null

                    CompositionLocalProvider(
                        LocalGlassBackdrop provides glassBackdrop,
                    ) {
                        @Suppress("UnusedMaterial3ScaffoldPaddingParameter")
                        Scaffold(
                            topBar = {
                                ScaffoldTopAppBar(
                                    visible = appState.shouldShowTopBar,
                                    navController = navController,
                                    navBackStackEntry = appState.navBackStackEntry,
                                    scrollController = appState.scrollController,
                                    useRail = appState.useRail,
                                    pureBlack = pureBlack,
                                    splashDone = splashDone,
                                    updateState = appState.updateState,
                                    avatarUrl = accountImageUrl,
                                    accountName = accountName,
                                    accentColor = accountAccentColor,
                                    hazeState = scaffoldHazeState.effectiveHazeState,
                                    blurRadius = appState.blurRadius,
                                    blurNavBar = appState.blurNavBar,
                                    homeHeroScrollProgress = { appState.scrollController.homeHeroScrollProgress },
                                    homeHeroScrollOffsetPx = { appState.scrollController.homeHeroScrollOffsetPx },
                                    homeHasHero = appState.scrollController.homeHasHero,
                                )
                                ScaffoldSearchBarHost(
                                    searchState = appState.searchState, navController = navController,
                                    navBackStackEntry = appState.navBackStackEntry, navigationItems = appState.navigationItems,
                                    searchHazeState = scaffoldHazeState.effectiveSearchHazeState,
                                    isMiniPlayerVisible = appState.isMiniPlayerVisible, disableAnimations = effectiveAnimationsDisabled,
                                    pureBlack = pureBlack, blurRadius = appState.blurRadius, modifier = Modifier.align(Alignment.TopCenter),
                                    glassBackdrop = glassBackdrop,
                                    onOpenListenModal = { mode -> activeListenMode = mode },
                                )
                            },
                            bottomBar = {},
                            containerColor = Color.Transparent,
                            modifier = Modifier.fillMaxSize(),
                        ) { _ ->
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(appBackgroundColor)
                                    .then(
                                        if (scaffoldHazeState.effectiveHazeState != null) {
                                            Modifier.hazeSource(scaffoldHazeState.effectiveHazeState)
                                        } else Modifier
                                    )
                                    .then(
                                        if (glassBackdrop != null) {
                                            Modifier.layerBackdrop(glassBackdrop)
                                        } else Modifier
                                    ),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .then(
                                            if (navLiquidState != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                                                Modifier.liquefiable(navLiquidState)
                                            } else Modifier
                                        )
                                        .then(
                                            if (canRecordBackdropSnapshot) {
                                                Modifier.drawWithContent {
                                                    backdropSnapshotLayer.record {
                                                        drawRect(appBackgroundColor)
                                                        this@drawWithContent.drawContent()
                                                    }
                                                    drawLayer(backdropSnapshotLayer)
                                                }
                                            } else {
                                                Modifier
                                            },
                                        ),
                                ) {
                                    ScreenBackground(isVisible = LocalGlobalVisibility.current, modifier = Modifier.fillMaxSize())
                                    NavigationHost(
                                        navController = navController, topAppBarScrollBehavior = appState.scrollController.topAppBarScrollBehavior,
                                        hazeState = null, updateState = appState.updateState,
                                        searchActive = appState.searchState.active,
                                        glassBackdrop = glassBackdrop,
                                        pureBlack = pureBlack,
                                        onHeroScrollProgressChanged = appState.scrollController::updateHomeHeroScroll,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .then(
                                                if (scaffoldHazeState.effectiveSearchHazeState != null) Modifier.hazeSource(scaffoldHazeState.effectiveSearchHazeState) else Modifier,
                                            )
                                            .graphicsLayer {
                                                val p = if (effectiveAnimationsDisabled) 0f else playerExpansionFraction().coerceIn(0f, 1f)
                                                val scale = 1f - 0.06f * p
                                                scaleX = scale
                                                scaleY = scale
                                                alpha = if (p > 0.9f) ((1f - p) / 0.1f).coerceIn(0f, 1f) else 1f
                                            },
                                        homeScrollConnection = appState.scrollController.homeScrollBehavior.nestedScrollConnection,
                                        searchScrollConnection = appState.scrollController.searchScrollBehavior.nestedScrollConnection,
                                        onClearUpdateBadge = { appState.updateViewModel.dismissUpdate() }, disableAnimations = effectiveAnimationsDisabled,
                                        isTvDevice = appState.isTvDevice, contentAreaFocusRequester = appState.searchState.contentAreaFocusRequester,
                                        launchMusicRecognitionFromShortcut = appState.launchMusicRecognitionFromShortcut,
                                        tabOpenedFromShortcut = appState.tabOpenedFromShortcut, defaultOpenTab = appState.defaultOpenTab,
                                        navigationItems = appState.navigationItems, updateChannel = updateChannel,
                                    )
                                }
                            }
                        }
                    }

                    moe.rukamori.archivetune.kemo.KemoOverlay(
                        bottomInset = appState.bottomInset,
                        floatingToolbarBottomPadding = appState.floatingToolbarBottomPadding,
                        navVisibleHeight = appState.navVisibleHeight,
                        shouldShowNav = appState.shouldShowNavigationBar,
                        isMiniPlayerVisible = appState.isMiniPlayerVisible,
                        useRail = appState.useRail,
                        scrollVisibilityFactor = barScrollVisibility.scrollVisibilityFactor,
                        playerExpansionFraction = playerExpansionFraction,
                    )

                    PlayerOverlayHost(
                        modifier = Modifier.fillMaxSize(), navController = navController,
                        maxHeight = this@BoxWithConstraints.maxHeight, bottomInset = appState.bottomInset,
                        shouldShowNav = appState.shouldShowNavigationBar, isYearInMusic = appState.isYearInMusicScreen,
                        useRail = appState.useRail, hazeState = scaffoldHazeState.effectiveHazeState,
                        glassBackdrop = glassBackdrop,
                        navLiquidState = navLiquidState,
                        blurNavBar = appState.blurNavBar,
                        blurRadius = appState.blurRadius, pureBlack = pureBlack, playerViewModel = playerViewModel,
                        homeViewModel = appState.homeViewModel, playerConnection = playerConnection, database = database,
                        systemBarController = systemBarController, window = activity.window, sheetState = appState.playerBottomSheetState,
                        aodModeLaunchRequestCount = aodModeLaunchRequestCount, onResetAodLaunchRequestCount = onResetAodLaunchRequestCount,
                        useDarkTheme = useDarkTheme, shouldShowHomeShuffleButton = appState.shouldShowHomeShuffleButton,
                        navigationItems = appState.navigationItems, navBackStackEntry = appState.navBackStackEntry,
                        handlePrimaryNavigationClick = appState.handlePrimaryNavigationClick,
                        onSearchItemDoubleClick = {
                            appState.searchState.onSearchSourceChange(SearchSource.ONLINE)
                            appState.searchState.openSearch()
                        },
                        disableAnimations = effectiveAnimationsDisabled, navVisibleHeight = appState.navVisibleHeight,
                        floatingToolbarBottomPadding = appState.floatingToolbarBottomPadding, onExpansionFraction = onExpansionFraction,
                        scrollVisibilityFactor = barScrollVisibility.scrollVisibilityFactor,
                    )

                    GlobalDialogsHost(
                        navController = navController, playerConnection = playerConnection, playerViewModel = playerViewModel,
                        bottomSheetPageState = bottomSheetPageState, menuState = menuState,
                        networkBannerState = appState.networkBannerState, pendingBackupRestoreUri = pendingBackupRestoreUri,
                        onDismissBackupRestore = onClearPendingBackupRestoreUri, splashDone = splashDone,
                        searchActive = appState.searchState.active, shouldShowTopBar = appState.shouldShowTopBar,
                        topInset = appState.topInset, updateChannel = updateChannel, coroutineScope = appState.coroutineScope,
                    )
                }
            }

            if (activeListenMode != null && !canUseLiveVoiceBlur) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.62f)),
                )
            }

            OzoneVoiceAndSongModal(
                initialMode = activeListenMode,
                onDismiss = { activeListenMode = null },
                onVoiceQueryConfirmed = { spokenQuery ->
                    activeListenMode = null
                    appState.searchState.onQueryChange(TextFieldValue(spokenQuery, TextRange(spokenQuery.length)))
                    appState.searchState.onSearch(spokenQuery)
                },
                onSongMatchSelected = { match ->
                    activeListenMode = null
                    val query = match.searchQuery
                    if (query.isNotEmpty()) {
                        appState.searchState.onQueryChange(TextFieldValue(query, TextRange(query.length)))
                        appState.searchState.onSearch(query)
                    }
                },
                onSystemVoiceFallback = {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    }
                    runCatching { systemVoiceFallbackLauncher.launch(intent) }
                },
                modifier = Modifier.fillMaxSize(),
            )

            OzoneLaunchAnimation()
        }
    }
}
