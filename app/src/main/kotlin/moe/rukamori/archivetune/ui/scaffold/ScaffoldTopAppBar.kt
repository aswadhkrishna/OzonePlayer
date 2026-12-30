package moe.rukamori.archivetune.ui.scaffold

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import android.widget.Toast
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import moe.rukamori.archivetune.ui.component.playlist.AddPlaylistBottomSheet
import androidx.navigation.NavHostController
import kotlinx.coroutines.delay
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.ui.component.OzoneHeaderLogo
import moe.rukamori.archivetune.ui.screens.Screens
import moe.rukamori.archivetune.ui.screens.home.computeHomeHeaderAlpha
import moe.rukamori.archivetune.ui.screens.home.computeHomeHeaderInteractionEnabled
import moe.rukamori.archivetune.ui.screens.settings.LocalSettingsBackdropCapture
import dev.chrisbanes.haze.HazeState
import moe.rukamori.archivetune.ui.settings.SettingsDimensions
import moe.rukamori.archivetune.ui.state.UpdateState
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun ScaffoldTopAppBar(
    visible: Boolean,
    navController: NavHostController,
    navBackStackEntry: NavBackStackEntry?,
    scrollController: ScaffoldScrollController,
    useRail: Boolean,
    pureBlack: Boolean,
    splashDone: Boolean,
    updateState: UpdateState,
    modifier: Modifier = Modifier,
    avatarUrl: String? = null,
    accountName: String = "",
    accentColor: Color? = null,
    hazeState: HazeState? = null,
    blurRadius: Float = SettingsDimensions.BlurRadiusDefault,
    blurNavBar: Boolean = true,
    homeHeroScrollProgress: () -> Float = { 1f },
    homeHeroScrollOffsetPx: () -> Float = { 0f },
    homeHasHero: Boolean = false,
) {
    if (!visible) return

    val isLibraryRoute = navBackStackEntry?.destination?.route == Screens.Library.route
    val currentRoute = navBackStackEntry?.destination?.route
    val isHomeRoute = currentRoute == Screens.Home.route
    val isSearchRoute = currentRoute == Screens.Search.route
    val isHomeHeroBar = isHomeRoute && homeHasHero
    val shouldUseFloatingTopBar = remember(currentRoute) {
        currentRoute == Screens.Home.route || currentRoute == Screens.Search.route || currentRoute == Screens.Library.route
    }
    val surfaceColor = MaterialTheme.colorScheme.surface
    val onSurfaceColor = MaterialTheme.colorScheme.onSurface
    val currentScrollBehavior = scrollController.currentScrollBehavior(currentRoute)
    val captureSettingsBackdrop = LocalSettingsBackdropCapture.current
    var showAddPlaylistSheet by rememberSaveable { mutableStateOf(false) }

    val heroProgress = if (isHomeHeroBar) homeHeroScrollProgress().coerceIn(0f, 1f) else 1f
    val heroHeaderAlpha = if (isHomeHeroBar) computeHomeHeaderAlpha(heroProgress) else 1f
    val isHeaderInteractive = !isHomeHeroBar || computeHomeHeaderInteractionEnabled(heroHeaderAlpha)
    val headerForegroundColor = if (isHomeHeroBar) Color.White else onSurfaceColor
    val titleShadow = if (isHomeHeroBar) {
        Shadow(
            color = Color.Black.copy(alpha = 0.50f),
            blurRadius = 10f,
        )
    } else {
        null
    }

    var headerHeightPx by remember { mutableStateOf(0) }
    LaunchedEffect(currentScrollBehavior, headerHeightPx, isHomeHeroBar) {
        if (headerHeightPx > 0 && !isLibraryRoute && !isHomeHeroBar) {
            val limit = -headerHeightPx.toFloat()
            val state = currentScrollBehavior.state
            if (state.heightOffsetLimit != limit) {
                state.heightOffsetLimit = limit
                state.heightOffset = state.heightOffset.coerceIn(limit, 0f)
            }
        }
    }

    val offsetPx = if (isLibraryRoute || isHomeHeroBar) 0f else currentScrollBehavior.state.heightOffset
    val collapseFraction = if (headerHeightPx > 0 && !isLibraryRoute && !isHomeHeroBar) {
        (abs(offsetPx) / headerHeightPx.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val headerAlpha = if (isLibraryRoute) 1f else (1f - collapseFraction * 1.35f).coerceIn(0f, 1f)
    val isScrolledDown = !isLibraryRoute && !isHomeHeroBar && currentScrollBehavior.state.contentOffset < -2f

    val density = LocalDensity.current
    val statusBarTop = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val statusBarTopPx = with(density) { statusBarTop.toPx() }
    val scrimSurface = if (pureBlack) Color.Black else surfaceColor
    val statusBarScrimBrush = remember(scrimSurface) {
        Brush.verticalGradient(
            0f to scrimSurface.copy(alpha = 0.94f),
            0.62f to scrimSurface.copy(alpha = 0.72f),
            1f to Color.Transparent,
        )
    }
    val revealedBarScrimBrush = remember(scrimSurface) {
        Brush.verticalGradient(
            0f to scrimSurface.copy(alpha = 0.92f),
            0.78f to scrimSurface.copy(alpha = 0.80f),
            1f to Color.Transparent,
        )
    }

    Box(modifier = modifier.fillMaxWidth()) {
        // Collapsing / unpinned TopAppBar clipped strictly below status bar so title never overlaps clock/icons
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = statusBarTop)
                .clipToBounds(),
        ) {
            TopAppBar(
                modifier = Modifier
                    .onSizeChanged { if (it.height > 0) headerHeightPx = it.height }
                    .offset { IntOffset(0, offsetPx.roundToInt()) }
                    .graphicsLayer {
                        if (isHomeHeroBar) {
                            val p = homeHeroScrollProgress().coerceIn(0f, 1f)
                            translationY = -homeHeroScrollOffsetPx().coerceAtLeast(0f)
                            alpha = computeHomeHeaderAlpha(p)
                        } else {
                            translationY = 0f
                            alpha = headerAlpha
                        }
                    }
                    .then(
                        if (isSearchRoute && headerAlpha > 0.01f) {
                            Modifier.background(scrimSurface.copy(alpha = 0.96f))
                        } else if (isScrolledDown && collapseFraction < 0.95f) {
                            Modifier.background(revealedBarScrimBrush)
                        } else {
                            Modifier
                        },
                    ),
                windowInsets = WindowInsets.safeDrawing.only(
                    if (useRail) WindowInsetsSides.Right else WindowInsetsSides.Horizontal,
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = if (isHomeHeroBar) Arrangement.spacedBy(8.dp) else Arrangement.Start,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        OzoneHeaderLogo(
                            isHomeScreen = isHomeRoute,
                            splashDone = splashDone,
                            tint = headerForegroundColor,
                            modifier = if (isHomeHeroBar) {
                                Modifier.size(28.dp)
                            } else {
                                Modifier
                                    .size(35.dp)
                                    .padding(end = 6.dp)
                            },
                        )

                        if (isHomeRoute) {
                            var showGreeting by remember { mutableStateOf(false) }

                            LaunchedEffect(Unit) {
                                while (true) {
                                    delay(6000.milliseconds)
                                    showGreeting = !showGreeting
                                }
                            }

                            Crossfade(
                                targetState = showGreeting,
                                animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing),
                                label = "HomeTitleCrossfade",
                                modifier = Modifier.weight(1f, fill = false),
                            ) { isGreeting ->
                                Text(
                                    text = if (isGreeting) getGreetingText() else stringResource(R.string.ui_app_name),
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = headerForegroundColor,
                                        shadow = titleShadow,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        } else {
                            Text(
                                text = stringResource(R.string.ui_app_name),
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                actions = {
                    val hasUpdate = splashDone && (updateState is UpdateState.SoftUpdate || updateState is UpdateState.CriticalUpdate)
                    if (isLibraryRoute) {
                        TopBarAddPlaylistButton(
                            onClick = { showAddPlaylistSheet = true },
                        )
                    }
                    HomeTopBarAccountMenu(
                        avatarUrl = avatarUrl,
                        accountName = accountName,
                        accentColor = accentColor,
                        hasUpdate = hasUpdate,
                        onNavigateProfile = { navController.navigate("account") },
                        onNavigateHistory = { navController.navigate("history") },
                        onNavigateMusicTogether = { navController.navigate("settings/music_together") },
                        onNavigateNewRelease = { navController.navigate("new_release") },
                        onNavigateSettings = {
                            if (captureSettingsBackdrop != null) {
                                captureSettingsBackdrop { navController.navigate("settings") }
                            } else {
                                navController.navigate("settings")
                            }
                        },
                        hazeState = hazeState,
                        blurRadius = blurRadius,
                        blurNavBar = blurNavBar,
                        pureBlack = pureBlack,
                        isHeroOverlay = isHomeHeroBar,
                        enabled = isHeaderInteractive,
                    )
                },
                scrollBehavior = if (isLibraryRoute || shouldUseFloatingTopBar) null else scrollController.topAppBarScrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = Color.Transparent,
                    titleContentColor = headerForegroundColor,
                    actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }

        // Silky status-bar-only feathered veil on Home scroll (zero thick pinned bar snap).
        // For non-Home routes (or Home without hero), keep existing status bar scrim behavior.
        if (isHomeHeroBar) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(statusBarTop + 16.dp)
                    .drawBehind {
                        val p = homeHeroScrollProgress().coerceIn(0f, 1f)
                        if (p > 0.001f && size.height > 0f) {
                            val statusFraction = (statusBarTopPx / size.height).coerceIn(0f, 0.9f)
                            val veilBrush = Brush.verticalGradient(
                                0.0f to surfaceColor.copy(alpha = 0.94f * p),
                                statusFraction to surfaceColor.copy(alpha = 0.94f * p),
                                1.0f to Color.Transparent,
                            )
                            drawRect(brush = veilBrush)
                        }
                    },
            )
        } else if (!isHomeRoute || isScrolledDown) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(statusBarTop + 24.dp)
                    .background(statusBarScrimBrush),
            )
        }

        if (showAddPlaylistSheet) {
            val context = LocalContext.current
            AddPlaylistBottomSheet(
                onDismissRequest = { showAddPlaylistSheet = false },
                onPlaylistAdded = { _ ->
                    val message = context.getString(R.string.playlist_added)
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                },
            )
        }
    }
}

@Composable
private fun getGreetingText(): String {
    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    return when (hour) {
        in 5..11 -> stringResource(R.string.good_morning)
        in 12..17 -> stringResource(R.string.good_afternoon)
        in 18..23 -> stringResource(R.string.good_evening)
        else -> stringResource(R.string.good_night)
    }
}
