/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.onboarding

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.onboarding.OnboardingCommunityActionUiModel
import moe.rukamori.archivetune.onboarding.OnboardingEvent
import moe.rukamori.archivetune.onboarding.OnboardingPageId
import moe.rukamori.archivetune.onboarding.OnboardingPermissionAction
import moe.rukamori.archivetune.onboarding.OnboardingScreenState
import moe.rukamori.archivetune.onboarding.OnboardingUiState
import moe.rukamori.archivetune.onboarding.OnboardingViewModel
import moe.rukamori.archivetune.personalization.PreferredArtist
import moe.rukamori.archivetune.ui.screens.onboarding.components.CinematicAlbumWall
import moe.rukamori.archivetune.ui.screens.onboarding.components.CuratedWallArtworkProvider
import moe.rukamori.archivetune.ui.screens.onboarding.components.GlassBottomNavigation
import moe.rukamori.archivetune.ui.screens.onboarding.components.OnboardingContentMaxWidth
import moe.rukamori.archivetune.ui.screens.onboarding.components.OnboardingMinimalTopBar
import moe.rukamori.archivetune.ui.screens.onboarding.components.OnboardingPalette
import moe.rukamori.archivetune.ui.screens.onboarding.components.resolveOnboardingBackdropState
import moe.rukamori.archivetune.ui.screens.onboarding.pages.CommunityPage
import moe.rukamori.archivetune.ui.screens.onboarding.pages.CustomizationPage
import moe.rukamori.archivetune.ui.screens.onboarding.pages.FavouriteArtistsPage
import moe.rukamori.archivetune.ui.screens.onboarding.pages.MoodsAndGenresPage
import moe.rukamori.archivetune.ui.screens.onboarding.pages.MusicErasPage
import moe.rukamori.archivetune.ui.screens.onboarding.pages.MusicLanguagesPage
import moe.rukamori.archivetune.ui.screens.onboarding.pages.PermissionsPage
import moe.rukamori.archivetune.ui.screens.onboarding.pages.WelcomePage
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily
import moe.rukamori.archivetune.ui.theme.ozoneGlassCard

@Composable
fun OnboardingRoute(
    modifier: Modifier = Modifier,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val state by viewModel.screenState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            viewModel.onPermissionResult()
        }
    val multiPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            viewModel.onPermissionResult()
        }
    val settingsLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            viewModel.onPermissionResult()
        }

    LaunchedEffect(context, viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is OnboardingEvent.RequestPermission -> {
                    permissionLauncher.launch(event.permission)
                }

                OnboardingEvent.OpenInstallPackagesSettings -> {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                        val intent =
                            Intent(
                                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                "package:${context.packageName}".toUri(),
                            )
                        settingsLauncher.launch(intent)
                    }
                }

                is OnboardingEvent.OpenUri -> {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(event.url))
                    context.startActivity(intent)
                }
            }
        }
    }

    OnboardingScreen(
        state = state,
        onNext = viewModel::onNext,
        onSkipStep = viewModel::onSkipStep,
        onBack = viewModel::onBack,
        onComplete = viewModel::complete,
        onPermissionAction = viewModel::onPermissionAction,
        onRequestAllPermissions = { permissions ->
            if (permissions.isNotEmpty()) {
                multiPermissionLauncher.launch(permissions.toTypedArray())
            }
        },
        onCommunityAction = viewModel::onCommunityAction,
        onToggleLanguage = viewModel::onToggleLanguage,
        onSelectPrimaryLanguage = viewModel::onSelectPrimaryLanguage,
        onSelectNotSureLanguages = viewModel::onSelectNotSureLanguages,
        onToggleMood = viewModel::onToggleMood,
        onToggleGenre = viewModel::onToggleGenre,
        onToggleEra = viewModel::onToggleEra,
        onToggleFavouriteArtist = viewModel::onToggleFavouriteArtist,
        onArtistSearchQueryChanged = viewModel::onArtistSearchQueryChanged,
        onRetryArtistSuggestions = viewModel::onRetryArtistSuggestions,
        onRetry = viewModel::retry,
        modifier = modifier,
    )
}

@Composable
fun OnboardingScreen(
    state: OnboardingScreenState,
    onNext: () -> Unit,
    onSkipStep: () -> Unit = onNext,
    onBack: () -> Unit,
    onComplete: () -> Unit,
    onPermissionAction: (OnboardingPermissionAction) -> Unit,
    onRequestAllPermissions: (List<String>) -> Unit = {},
    onCommunityAction: (OnboardingCommunityActionUiModel) -> Unit,
    onToggleLanguage: (String) -> Unit = {},
    onSelectPrimaryLanguage: (String) -> Unit = {},
    onSelectNotSureLanguages: () -> Unit = {},
    onToggleMood: (String) -> Unit = {},
    onToggleGenre: (String) -> Unit = {},
    onToggleEra: (String) -> Unit = {},
    onToggleFavouriteArtist: (PreferredArtist) -> Unit = {},
    onArtistSearchQueryChanged: (String) -> Unit = {},
    onRetryArtistSuggestions: () -> Unit = {},
    onRetry: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // Hoist the curated square album wall artwork fetch ONCE across all onboarding steps
    var albumArtworkUrls by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(Unit) {
        val fetched = CuratedWallArtworkProvider.fetchCleanAlbumCovers()
        if (fetched.isNotEmpty()) {
            albumArtworkUrls = fetched
        }
    }

    val isSuccess = state is OnboardingScreenState.Success
    val isWelcomeActive =
        state is OnboardingScreenState.Success &&
            state.uiState.pages.getOrNull(state.uiState.currentPage)?.id == OnboardingPageId.WELCOME

    val supportsRenderBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val backdropTarget = remember(isWelcomeActive, supportsRenderBlur) {
        resolveOnboardingBackdropState(
            isWelcomePage = isWelcomeActive,
            supportsRenderBlur = supportsRenderBlur,
        )
    }
    val animatedBlurDp by animateDpAsState(
        targetValue = backdropTarget.blurDp.dp,
        animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "onboardingBackdropBlur",
    )
    val animatedVeilAlpha by animateFloatAsState(
        targetValue = backdropTarget.veilAlpha,
        animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "onboardingBackdropVeil",
    )
    val animatedWelcomeScrimAlpha by animateFloatAsState(
        targetValue = if (isWelcomeActive) 1f else 0f,
        animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "onboardingWelcomeScrimAlpha",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(OnboardingPalette.CanvasObsidian)
            .clipToBounds(),
    ) {
        if (isSuccess) {
            val canBlurOnboarding =
                supportsRenderBlur &&
                    moe.rukamori.archivetune.LocalVisualPerformanceMode.current == moe.rukamori.archivetune.VisualPerformanceMode.FULL
            CinematicAlbumWall(
                artworkUrls = albumArtworkUrls,
                isMotionPaused = backdropTarget.isMotionPaused,
                welcomeScrimAlpha = animatedWelcomeScrimAlpha,
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .then(
                        if (canBlurOnboarding && animatedBlurDp > 0.5.dp) {
                            Modifier.blur(animatedBlurDp)
                        } else {
                            Modifier
                        },
                    ),
            )
            if (animatedVeilAlpha > 0.005f) {
                val effectiveVeilAlpha =
                    if (!canBlurOnboarding && animatedBlurDp > 0.5.dp) {
                        maxOf(animatedVeilAlpha, 0.62f * (animatedBlurDp / 24.dp).coerceIn(0f, 1f))
                    } else {
                        animatedVeilAlpha
                    }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(OnboardingPalette.CanvasObsidian.copy(alpha = effectiveVeilAlpha)),
                )
            }
        }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = if (isSuccess) {
                Color.Transparent
            } else {
                OnboardingPalette.CanvasObsidian
            },
        ) { padding ->
            when (state) {
                OnboardingScreenState.Loading -> {
                    LoadingContent(contentPadding = padding)
                }

                OnboardingScreenState.Empty -> {
                    MessageContent(
                        title = stringResource(R.string.onboarding_empty_title),
                        subtitle = stringResource(R.string.onboarding_empty_subtitle),
                        actionLabel = stringResource(R.string.onboarding_finish),
                        onAction = onComplete,
                        contentPadding = padding,
                    )
                }

                is OnboardingScreenState.Error -> {
                    MessageContent(
                        title = stringResource(state.messageResId),
                        subtitle = stringResource(R.string.onboarding_empty_subtitle),
                        actionLabel = stringResource(R.string.retry),
                        onAction = onRetry,
                        secondaryActionLabel = stringResource(R.string.onboarding_finish),
                        onSecondaryAction = onComplete,
                        contentPadding = padding,
                    )
                }

                is OnboardingScreenState.Success -> {
                    OnboardingSuccessContent(
                        uiState = state.uiState,
                        onNext = onNext,
                        onSkipStep = onSkipStep,
                        onBack = onBack,
                        onComplete = onComplete,
                        onPermissionAction = onPermissionAction,
                        onRequestAllPermissions = onRequestAllPermissions,
                        onCommunityAction = onCommunityAction,
                        onToggleLanguage = onToggleLanguage,
                        onSelectPrimaryLanguage = onSelectPrimaryLanguage,
                        onSelectNotSureLanguages = onSelectNotSureLanguages,
                        onToggleMood = onToggleMood,
                        onToggleGenre = onToggleGenre,
                        onToggleEra = onToggleEra,
                        onToggleFavouriteArtist = onToggleFavouriteArtist,
                        onArtistSearchQueryChanged = onArtistSearchQueryChanged,
                        onRetryArtistSuggestions = onRetryArtistSuggestions,
                        contentPadding = padding,
                    )
                }
            }
        }
    }
}

@Composable
private fun LoadingContent(contentPadding: PaddingValues) {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        LoadingIndicator()
    }
}

@Composable
private fun MessageContent(
    title: String,
    subtitle: String,
    actionLabel: String,
    onAction: () -> Unit,
    contentPadding: PaddingValues,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
) {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = OnboardingContentMaxWidth)
                    .ozoneGlassCard(shape = RoundedCornerShape(28.dp))
                    .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                fontFamily = LocalArchiveTuneFontFamily.current,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontFamily = LocalArchiveTuneFontFamily.current,
                textAlign = TextAlign.Center,
            )
            Button(
                onClick = onAction,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text(
                    text = actionLabel,
                    fontFamily = LocalArchiveTuneFontFamily.current,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
            if (secondaryActionLabel != null && onSecondaryAction != null) {
                TextButton(onClick = onSecondaryAction) {
                    Text(
                        text = secondaryActionLabel,
                        fontFamily = LocalArchiveTuneFontFamily.current,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingSuccessContent(
    uiState: OnboardingUiState,
    onNext: () -> Unit,
    onSkipStep: () -> Unit,
    onBack: () -> Unit,
    onComplete: () -> Unit,
    onPermissionAction: (OnboardingPermissionAction) -> Unit,
    onRequestAllPermissions: (List<String>) -> Unit,
    onCommunityAction: (OnboardingCommunityActionUiModel) -> Unit,
    onToggleLanguage: (String) -> Unit,
    onSelectPrimaryLanguage: (String) -> Unit,
    onSelectNotSureLanguages: () -> Unit,
    onToggleMood: (String) -> Unit,
    onToggleGenre: (String) -> Unit,
    onToggleEra: (String) -> Unit,
    onToggleFavouriteArtist: (PreferredArtist) -> Unit,
    onArtistSearchQueryChanged: (String) -> Unit,
    onRetryArtistSuggestions: () -> Unit,
    @Suppress("UNUSED_PARAMETER") contentPadding: PaddingValues,
) {
    val pagerState =
        rememberPagerState(
            initialPage = uiState.currentPage,
            pageCount = { uiState.pages.size },
        )

    LaunchedEffect(uiState.currentPage, uiState.pages.size) {
        val targetPage = uiState.currentPage.coerceIn(0, uiState.pages.lastIndex)
        if (pagerState.currentPage != targetPage) {
            pagerState.animateScrollToPage(targetPage)
        }
    }

    val currentPageId = uiState.pages.getOrNull(pagerState.currentPage)?.id
    val isWelcomePage = currentPageId == OnboardingPageId.WELCOME
    val showSkip =
        currentPageId == OnboardingPageId.MUSIC_LANGUAGES ||
            currentPageId == OnboardingPageId.MUSIC_MOODS_GENRES ||
            currentPageId == OnboardingPageId.MUSIC_ERAS ||
            currentPageId == OnboardingPageId.FAVOURITE_ARTISTS

    Column(
        modifier = Modifier.fillMaxSize(),
    ) {
        // Shared minimal editorial top bar across every onboarding step for silky progress transitions
        OnboardingMinimalTopBar(
            currentStep = pagerState.currentPage + 1,
            totalSteps = uiState.pages.size,
        )

        HorizontalPager(
            state = pagerState,
            userScrollEnabled = false,
            beyondViewportPageCount = 1,
            key = { pageIndex -> uiState.pages[pageIndex].id },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clipToBounds(),
        ) { pageIndex ->
            when (uiState.pages[pageIndex].id) {
                OnboardingPageId.WELCOME -> {
                    WelcomePage(
                        uiState = uiState,
                        pageIndex = pageIndex,
                        onStartListening = onNext,
                        onSkipSetup = onComplete,
                        showTopBar = false,
                    )
                }

                OnboardingPageId.PERMISSIONS -> {
                    PermissionsPage(
                        uiState = uiState,
                        pageIndex = pageIndex,
                        onPermissionAction = onPermissionAction,
                        onRequestAllPermissions = onRequestAllPermissions,
                    )
                }

                OnboardingPageId.MUSIC_LANGUAGES -> {
                    MusicLanguagesPage(
                        uiState = uiState,
                        pageIndex = pageIndex,
                        onToggleLanguage = onToggleLanguage,
                        onSelectPrimaryLanguage = onSelectPrimaryLanguage,
                        onSelectNotSure = onSelectNotSureLanguages,
                    )
                }

                OnboardingPageId.MUSIC_MOODS_GENRES -> {
                    MoodsAndGenresPage(
                        uiState = uiState,
                        pageIndex = pageIndex,
                        onToggleMood = onToggleMood,
                        onToggleGenre = onToggleGenre,
                    )
                }

                OnboardingPageId.MUSIC_ERAS -> {
                    MusicErasPage(
                        uiState = uiState,
                        pageIndex = pageIndex,
                        onToggleEra = onToggleEra,
                    )
                }

                OnboardingPageId.FAVOURITE_ARTISTS -> {
                    FavouriteArtistsPage(
                        uiState = uiState,
                        pageIndex = pageIndex,
                        onSearchQueryChange = onArtistSearchQueryChanged,
                        onToggleArtist = onToggleFavouriteArtist,
                        onRetry = onRetryArtistSuggestions,
                    )
                }

                OnboardingPageId.CUSTOMIZATION -> {
                    CustomizationPage(
                        uiState = uiState,
                        pageIndex = pageIndex,
                    )
                }

                OnboardingPageId.COMMUNITY -> {
                    CommunityPage(
                        uiState = uiState,
                        pageIndex = pageIndex,
                        onCommunityAction = onCommunityAction,
                    )
                }
            }
        }

        if (!isWelcomePage) {
            GlassBottomNavigation(
                currentPage = pagerState.currentPage,
                pageCount = uiState.pages.size,
                onBack = onBack,
                onNext = onNext,
                showSkip = showSkip,
                onSkip = onSkipStep,
            )
        }
    }
}
