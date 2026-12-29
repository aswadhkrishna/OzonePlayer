/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.onboarding.pages

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import moe.rukamori.archivetune.App.Companion.forgetAccount
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.HomeBackgroundStyle
import moe.rukamori.archivetune.constants.PlaybackSource
import moe.rukamori.archivetune.onboarding.OnboardingUiState
import moe.rukamori.archivetune.spotify.SpotifyAccountViewModel
import moe.rukamori.archivetune.ui.screens.LoginActivity
import moe.rukamori.archivetune.ui.screens.onboarding.components.OnboardingContentMaxWidth
import moe.rukamori.archivetune.ui.screens.onboarding.components.OnboardingGlassHeroBadge
import moe.rukamori.archivetune.ui.screens.onboarding.components.OnboardingPalette
import moe.rukamori.archivetune.ui.screens.settings.DarkMode
import moe.rukamori.archivetune.ui.screens.settings.SpotifyLoginSheet
import moe.rukamori.archivetune.ui.screens.settings.account.providers.TokenEditorDialog
import moe.rukamori.archivetune.ui.screens.settings.player.FlacTokenInputs
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily
import moe.rukamori.archivetune.utils.PreferenceStore
import moe.rukamori.archivetune.utils.dataStore
import moe.rukamori.archivetune.utils.putLegacyPoToken

private enum class CustomizationDialogType {
    DARK_MODE,
    HOME_BACKGROUND,
    PLAYBACK_SOURCE,
}

@Composable
internal fun CustomizationPage(
    @Suppress("UNUSED_PARAMETER") uiState: OnboardingUiState,
    @Suppress("UNUSED_PARAMETER") pageIndex: Int,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current

    val spotifyAccountViewModel: SpotifyAccountViewModel = hiltViewModel()
    val spotifyState by spotifyAccountViewModel.uiState.collectAsStateWithLifecycle()

    val homeViewModel: moe.rukamori.archivetune.viewmodels.HomeViewModel = hiltViewModel()
    val accountNameFromViewModel by homeViewModel.accountName.collectAsStateWithLifecycle()
    val accountImageUrl by homeViewModel.accountImageUrl.collectAsStateWithLifecycle()

    val (accountNamePref, onAccountNameChange) = moe.rukamori.archivetune.utils.rememberPreference(moe.rukamori.archivetune.constants.AccountNameKey, "")
    val (accountEmail, onAccountEmailChange) = moe.rukamori.archivetune.utils.rememberPreference(moe.rukamori.archivetune.constants.AccountEmailKey, "")
    val (accountChannelHandle, onAccountChannelHandleChange) = moe.rukamori.archivetune.utils.rememberPreference(moe.rukamori.archivetune.constants.AccountChannelHandleKey, "")
    val (innerTubeCookie, onInnerTubeCookieChange) = moe.rukamori.archivetune.utils.rememberPreference(moe.rukamori.archivetune.constants.InnerTubeCookieKey, "")
    val (visitorData, onVisitorDataChange) = moe.rukamori.archivetune.utils.rememberPreference(moe.rukamori.archivetune.constants.VisitorDataKey, "")
    val (dataSyncId, onDataSyncIdChange) = moe.rukamori.archivetune.utils.rememberPreference(moe.rukamori.archivetune.constants.DataSyncIdKey, "")

    val isLoggedIn = remember(innerTubeCookie) {
        moe.rukamori.archivetune.innertube.utils.hasYouTubeLoginCookie(innerTubeCookie)
    }

    val displayName = when {
        accountNameFromViewModel.isNotBlank() -> accountNameFromViewModel
        accountNamePref.isNotBlank() -> accountNamePref
        isLoggedIn -> stringResource(R.string.account)
        else -> stringResource(R.string.login)
    }
    val accountSubtitle = when {
        !isLoggedIn -> "Not logged in"
        accountEmail.isNotBlank() -> accountEmail
        accountChannelHandle.isNotBlank() -> accountChannelHandle
        else -> "Connected"
    }

    val (darkMode, onDarkModeChange) = moe.rukamori.archivetune.utils.rememberEnumPreference(
        moe.rukamori.archivetune.constants.DarkModeKey,
        defaultValue = DarkMode.AUTO,
    )
    val (homeBackgroundStyle, onHomeBackgroundStyleChange) = moe.rukamori.archivetune.utils.rememberEnumPreference(
        moe.rukamori.archivetune.constants.HomeBackgroundStyleKey,
        defaultValue = HomeBackgroundStyle.OFF,
    )
    val (useSpotifyHome, onUseSpotifyHomeChange) = moe.rukamori.archivetune.utils.rememberPreference(
        moe.rukamori.archivetune.constants.UseSpotifyHomeKey,
        false,
    )
    val (playbackSource, onPlaybackSourceChange) = moe.rukamori.archivetune.utils.rememberEnumPreference(
        moe.rukamori.archivetune.constants.PlaybackSourceKey,
        defaultValue = PlaybackSource.YT_MUSIC,
    )
    val (_, onEnableLosslessChange) = moe.rukamori.archivetune.utils.rememberPreference(
        moe.rukamori.archivetune.constants.EnableLosslessKey,
        defaultValue = false,
    )

    val (qobuzAppId, onQobuzAppIdChange) = moe.rukamori.archivetune.utils.rememberPreference(moe.rukamori.archivetune.constants.QobuzAppIdKey, "")
    val (qobuzAppSecret, onQobuzAppSecretChange) = moe.rukamori.archivetune.utils.rememberPreference(moe.rukamori.archivetune.constants.QobuzAppSecretKey, "")
    val (qobuzUserAuthToken, onQobuzUserAuthTokenChange) = moe.rukamori.archivetune.utils.rememberPreference(moe.rukamori.archivetune.constants.QobuzUserAuthTokenKey, "")

    var showTokenEditor by remember { mutableStateOf(false) }
    var showSpotifyLogin by remember { mutableStateOf(false) }
    var activeDialog by remember { mutableStateOf<CustomizationDialogType?>(null) }

    val onLegacyPoTokenChange: (String) -> Unit = { value ->
        PreferenceStore.launchEdit(context.dataStore) {
            putLegacyPoToken(value)
        }
    }

    val lazyListState = rememberLazyListState()
    LaunchedEffect(playbackSource) {
        if (playbackSource == PlaybackSource.FLAC) {
            lazyListState.animateScrollToItem(3)
        }
    }

    LazyColumn(
        state = lazyListState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "customization_header", contentType = "header") {
            Column(
                modifier = Modifier
                    .widthIn(max = OnboardingContentMaxWidth)
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 8.dp),
            ) {
                OnboardingGlassHeroBadge(
                    iconRes = R.drawable.format_paint,
                    contentDescription = null,
                    isCompleted = isLoggedIn,
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Make it yours.",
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
                    text = "Choose your theme, background, and primary music source.",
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

        // Module 1: Account & Home Screen Glass Card
        item(key = "account_home_module", contentType = "account_home_module") {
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
                // Login row
                val loginIconBg by animateColorAsState(
                    targetValue = if (isLoggedIn) OnboardingPalette.OzoneLimeTint else Color.White.copy(alpha = 0.07f),
                    animationSpec = tween(260),
                    label = "loginTileBg",
                )
                val loginIconBorder by animateColorAsState(
                    targetValue = if (isLoggedIn) OnboardingPalette.OzoneLimeRim else Color.White.copy(alpha = 0.12f),
                    animationSpec = tween(260),
                    label = "loginTileBorder",
                )
                val loginIconTint by animateColorAsState(
                    targetValue = if (isLoggedIn) OnboardingPalette.OzoneLimeInk else OnboardingPalette.WarmIvory,
                    animationSpec = tween(260),
                    label = "loginTileTint",
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        val iconShape = RoundedCornerShape(12.dp)
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(iconShape)
                                .background(loginIconBg)
                                .border(0.75.dp, loginIconBorder, iconShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isLoggedIn && !accountImageUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = accountImageUrl,
                                    contentDescription = displayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(iconShape),
                                )
                            } else {
                                Icon(
                                    painter = painterResource(R.drawable.person),
                                    contentDescription = null,
                                    tint = loginIconTint,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = displayName,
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
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = accountSubtitle,
                                style = TextStyle(
                                    fontFamily = LocalArchiveTuneFontFamily.current,
                                    fontSize = 12.5.sp,
                                    color = if (isLoggedIn) OnboardingPalette.OzoneLimeInk else OnboardingPalette.WarmStone,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (!isLoggedIn) {
                            GlassActionPill(
                                label = stringResource(R.string.login),
                                isPrimary = true,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    LoginActivity.launch(context)
                                },
                            )
                            GlassActionPill(
                                label = "Token",
                                isPrimary = false,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    showTokenEditor = true
                                },
                            )
                        } else {
                            GlassActionPill(
                                label = "Switch",
                                isPrimary = true,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    LoginActivity.launch(context)
                                },
                            )
                            GlassActionPill(
                                label = stringResource(R.string.logout),
                                isPrimary = false,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onInnerTubeCookieChange("")
                                    forgetAccount(context, clearWebAuthSession = true)
                                },
                            )
                        }
                    }
                }

                HorizontalDivider(
                    thickness = 0.75.dp,
                    color = Color.White.copy(alpha = 0.08f),
                    modifier = Modifier.padding(horizontal = 18.dp),
                )

                // Home screen provider segmented pill
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.home_screen_provider),
                        style = TextStyle(
                            fontFamily = LocalArchiveTuneFontFamily.current,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = OnboardingPalette.WarmIvory,
                        ),
                    )
                    HomeProviderSegmentedPill(
                        useSpotifyHome = useSpotifyHome,
                        onSelectSpotify = { isSpotify ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (isSpotify && !spotifyState.isAuthenticated) {
                                showSpotifyLogin = true
                            } else {
                                onUseSpotifyHomeChange(isSpotify)
                            }
                        },
                    )
                }
            }
        }

        // Module 2: Unified Preferences Frosted Glass Card (Dark theme / Home background / Source)
        item(key = "preferences_glass_card", contentType = "preferences_glass_card") {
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
                EditorialPreferenceRow(
                    iconResId = R.drawable.contrast,
                    title = stringResource(R.string.dark_theme),
                    valueLabel = darkModeLabel(darkMode),
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        activeDialog = CustomizationDialogType.DARK_MODE
                    },
                )
                HorizontalDivider(
                    thickness = 0.75.dp,
                    color = Color.White.copy(alpha = 0.08f),
                    modifier = Modifier.padding(horizontal = 18.dp),
                )
                EditorialPreferenceRow(
                    iconResId = R.drawable.image,
                    title = stringResource(R.string.home_background),
                    valueLabel = homeBackgroundLabel(homeBackgroundStyle),
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        activeDialog = CustomizationDialogType.HOME_BACKGROUND
                    },
                )
                HorizontalDivider(
                    thickness = 0.75.dp,
                    color = Color.White.copy(alpha = 0.08f),
                    modifier = Modifier.padding(horizontal = 18.dp),
                )
                EditorialPreferenceRow(
                    iconResId = R.drawable.music_note,
                    title = "Source",
                    valueLabel = playbackSourceLabel(playbackSource),
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        activeDialog = CustomizationDialogType.PLAYBACK_SOURCE
                    },
                )
            }
        }

        if (playbackSource == PlaybackSource.FLAC) {
            item(key = "flac_tokens_card", contentType = "flacTokens") {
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
                        )
                        .padding(vertical = 8.dp),
                ) {
                    FlacTokenInputs(
                        qobuzAppId = qobuzAppId,
                        onQobuzAppIdChange = onQobuzAppIdChange,
                        qobuzAppSecret = qobuzAppSecret,
                        onQobuzAppSecretChange = onQobuzAppSecretChange,
                        qobuzUserAuthToken = qobuzUserAuthToken,
                        onQobuzUserAuthTokenChange = onQobuzUserAuthTokenChange,
                    )
                }
            }
        }
    }

    when (activeDialog) {
        CustomizationDialogType.DARK_MODE -> {
            EditorialSelectionDialog(
                title = stringResource(R.string.dark_theme),
                options = DarkMode.entries,
                selected = darkMode,
                labelProvider = { darkModeLabel(it) },
                onSelect = {
                    onDarkModeChange(it)
                    activeDialog = null
                },
                onDismiss = { activeDialog = null },
            )
        }

        CustomizationDialogType.HOME_BACKGROUND -> {
            EditorialSelectionDialog(
                title = stringResource(R.string.home_background),
                options = HomeBackgroundStyle.entries,
                selected = homeBackgroundStyle,
                labelProvider = { homeBackgroundLabel(it) },
                onSelect = {
                    onHomeBackgroundStyleChange(it)
                    activeDialog = null
                },
                onDismiss = { activeDialog = null },
            )
        }

        CustomizationDialogType.PLAYBACK_SOURCE -> {
            EditorialSelectionDialog(
                title = "Source",
                options = PlaybackSource.entries,
                selected = playbackSource,
                labelProvider = { playbackSourceLabel(it) },
                onSelect = { source ->
                    onPlaybackSourceChange(source)
                    onEnableLosslessChange(source == PlaybackSource.FLAC)
                    activeDialog = null
                },
                onDismiss = { activeDialog = null },
            )
        }

        null -> Unit
    }

    if (showTokenEditor) {
        TokenEditorDialog(
            innerTubeCookie = innerTubeCookie,
            visitorData = visitorData,
            dataSyncId = dataSyncId,
            accountNamePref = accountNamePref,
            accountEmail = accountEmail,
            accountChannelHandle = accountChannelHandle,
            onInnerTubeCookieChange = onInnerTubeCookieChange,
            onPoTokenChange = onLegacyPoTokenChange,
            onVisitorDataChange = onVisitorDataChange,
            onDataSyncIdChange = onDataSyncIdChange,
            onAccountNameChange = onAccountNameChange,
            onAccountEmailChange = onAccountEmailChange,
            onAccountChannelHandleChange = onAccountChannelHandleChange,
            onDismiss = { showTokenEditor = false },
        )
    }

    if (showSpotifyLogin) {
        SpotifyLoginSheet(
            onDismiss = { showSpotifyLogin = false },
            onCookiesCaptured = { spDc, spKey ->
                spotifyAccountViewModel.connectWithCookies(spDc = spDc, spKey = spKey)
                onUseSpotifyHomeChange(true)
                showSpotifyLogin = false
            },
        )
    }
}

@Composable
private fun GlassActionPill(
    label: String,
    isPrimary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "glassActionPillScale",
    )
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .height(40.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(if (isPrimary) OnboardingPalette.WarmIvory else Color.White.copy(alpha = 0.08f))
            .then(
                if (isPrimary) {
                    Modifier
                } else {
                    Modifier.border(0.75.dp, Color.White.copy(alpha = 0.18f), shape)
                },
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = TextStyle(
                fontFamily = LocalArchiveTuneFontFamily.current,
                fontWeight = if (isPrimary) FontWeight.Bold else FontWeight.SemiBold,
                fontSize = 13.sp,
                color = if (isPrimary) OnboardingPalette.CanvasObsidian else OnboardingPalette.WarmIvory,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun HomeProviderSegmentedPill(
    useSpotifyHome: Boolean,
    onSelectSpotify: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val trackShape = RoundedCornerShape(50)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(trackShape)
            .background(Color.White.copy(alpha = 0.06f))
            .border(0.75.dp, Color.White.copy(alpha = 0.12f), trackShape)
            .padding(3.dp),
    ) {
        SegmentedOption(
            label = "YouTube Music",
            selected = !useSpotifyHome,
            onClick = { onSelectSpotify(false) },
            modifier = Modifier.weight(1f),
        )
        SegmentedOption(
            label = "Spotify",
            selected = useSpotifyHome,
            onClick = { onSelectSpotify(true) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SegmentedOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) OnboardingPalette.WarmIvory else Color.Transparent,
        animationSpec = tween(220),
        label = "segmentBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) OnboardingPalette.CanvasObsidian else OnboardingPalette.WarmStone,
        animationSpec = tween(220),
        label = "segmentFg",
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = TextStyle(
                fontFamily = LocalArchiveTuneFontFamily.current,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.5.sp,
                color = fg,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun EditorialPreferenceRow(
    iconResId: Int,
    title: String,
    valueLabel: String,
    onClick: () -> Unit,
) {
    val iconShape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(iconShape)
                .background(Color.White.copy(alpha = 0.07f))
                .border(0.75.dp, Color.White.copy(alpha = 0.12f), iconShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconResId),
                contentDescription = null,
                tint = OnboardingPalette.WarmIvory,
                modifier = Modifier.size(20.dp),
            )
        }

        Text(
            text = title,
            style = TextStyle(
                fontFamily = LocalArchiveTuneFontFamily.current,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                letterSpacing = (-0.2).sp,
                color = OnboardingPalette.WarmIvory,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    text = valueLabel,
                    style = TextStyle(
                        fontFamily = LocalArchiveTuneFontFamily.current,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = OnboardingPalette.WarmIvory,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                painter = painterResource(R.drawable.ic_arrow_right),
                contentDescription = null,
                tint = OnboardingPalette.WarmStone,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun <T> EditorialSelectionDialog(
    title: String,
    options: List<T>,
    selected: T,
    labelProvider: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Color(0xFF171412))
                .border(0.75.dp, OnboardingPalette.SpecularGlassRim, shape)
                .padding(vertical = 18.dp),
        ) {
            Text(
                text = title,
                style = TextStyle(
                    fontFamily = LocalArchiveTuneFontFamily.current,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = OnboardingPalette.WarmIvory,
                ),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
            Spacer(modifier = Modifier.height(6.dp))
            options.forEachIndexed { index, option ->
                val isSelected = option == selected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(option) }
                        .padding(horizontal = 20.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = labelProvider(option),
                        style = TextStyle(
                            fontFamily = LocalArchiveTuneFontFamily.current,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            fontSize = 15.sp,
                            color = if (isSelected) OnboardingPalette.OzoneLimeInk else OnboardingPalette.WarmIvory,
                        ),
                    )
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(OnboardingPalette.OzoneLimeTint)
                                .border(0.75.dp, OnboardingPalette.OzoneLimeRim, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = OnboardingPalette.OzoneLimeInk,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
                if (index < options.lastIndex) {
                    HorizontalDivider(
                        thickness = 0.75.dp,
                        color = Color.White.copy(alpha = 0.06f),
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun darkModeLabel(darkMode: DarkMode): String =
    when (darkMode) {
        DarkMode.ON -> stringResource(R.string.dark_theme_on)
        DarkMode.OFF -> stringResource(R.string.dark_theme_off)
        DarkMode.AUTO -> stringResource(R.string.dark_theme_follow_system)
    }

@Composable
private fun homeBackgroundLabel(style: HomeBackgroundStyle): String =
    when (style) {
        HomeBackgroundStyle.OFF -> stringResource(R.string.home_background_none)
        HomeBackgroundStyle.TONAL -> stringResource(R.string.home_background_tonal)
        HomeBackgroundStyle.CIRCLES -> stringResource(R.string.home_background_circles)
        HomeBackgroundStyle.RINGS -> stringResource(R.string.home_background_rings)
        HomeBackgroundStyle.MESH -> stringResource(R.string.home_background_mesh)
        HomeBackgroundStyle.GRID -> stringResource(R.string.home_background_grid)
        HomeBackgroundStyle.PARTICLES -> stringResource(R.string.home_background_particles)
        HomeBackgroundStyle.SNOW -> stringResource(R.string.home_background_snow)
        HomeBackgroundStyle.SPACE -> stringResource(R.string.home_background_space)
        HomeBackgroundStyle.LAVA -> stringResource(R.string.home_background_lava)
    }

private fun playbackSourceLabel(source: PlaybackSource): String =
    when (source) {
        PlaybackSource.YT_MUSIC -> "YT Music"
        PlaybackSource.FLAC -> "FLAC"
    }
