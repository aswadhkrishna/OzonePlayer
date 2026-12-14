/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package moe.rukamori.archivetune.ui.screens.settings

import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavController
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.LiveWallpaperBottomInsetKey
import moe.rukamori.archivetune.constants.LiveWallpaperIdleImageVersionKey
import moe.rukamori.archivetune.constants.LiveWallpaperMode
import moe.rukamori.archivetune.constants.LiveWallpaperModeKey
import moe.rukamori.archivetune.constants.LiveWallpaperSafeZoneEnabledKey
import moe.rukamori.archivetune.constants.LiveWallpaperTopInsetKey
import moe.rukamori.archivetune.constants.MusicLockScreenClockGardenKey
import moe.rukamori.archivetune.constants.MusicLockScreenEnabledKey
import moe.rukamori.archivetune.constants.MusicLockScreenModeKey
import moe.rukamori.archivetune.constants.MusicLockScreenNotificationsKey
import moe.rukamori.archivetune.lockscreen.LockNotificationBridge
import moe.rukamori.archivetune.lockscreen.OzoneLockScreenActivity
import moe.rukamori.archivetune.ui.component.IconButton
import moe.rukamori.archivetune.ui.component.PreferenceGroup
import moe.rukamori.archivetune.ui.component.PreferenceGroupTitle
import moe.rukamori.archivetune.ui.component.SwitchPreference
import moe.rukamori.archivetune.ui.settings.OzoneUi
import moe.rukamori.archivetune.ui.settings.SettingsDimensions
import moe.rukamori.archivetune.ui.utils.backToMain
import moe.rukamori.archivetune.utils.rememberEnumPreference
import moe.rukamori.archivetune.utils.rememberPreference
import moe.rukamori.archivetune.wallpaper.OzoneLyricsWallpaperService

private const val MAX_IDLE_WALLPAPER_EDGE_PX = 2160
private const val MAX_THUMBNAIL_EDGE_PX = 720
private const val TOP_INSET_MIN = 0.15f
private const val TOP_INSET_MAX = 0.42f
private const val BOTTOM_INSET_MIN = 0.08f
private const val BOTTOM_INSET_MAX = 0.28f

@Composable
fun LiveWallpaperSettingsScreen(
    navController: NavController,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    val (wallpaperMode, onWallpaperModeChange) =
        rememberEnumPreference(
            key = LiveWallpaperModeKey,
            defaultValue = LiveWallpaperMode.FOLLOW_PLAYER,
        )
    val (safeZoneEnabled, onSafeZoneEnabledChange) =
        rememberPreference(
            key = LiveWallpaperSafeZoneEnabledKey,
            defaultValue = true,
        )
    val (topInset, onTopInsetChange) =
        rememberPreference(
            key = LiveWallpaperTopInsetKey,
            defaultValue = 0.28f,
        )
    val (bottomInset, onBottomInsetChange) =
        rememberPreference(
            key = LiveWallpaperBottomInsetKey,
            defaultValue = 0.16f,
        )
    val (idleImageVersion, onIdleImageVersionChange) =
        rememberPreference(
            key = LiveWallpaperIdleImageVersionKey,
            defaultValue = 0L,
        )

    val (lockScreenEnabled, onLockScreenEnabledChange) =
        rememberPreference(
            key = MusicLockScreenEnabledKey,
            defaultValue = false,
        )
    val (lockScreenMode, onLockScreenModeChange) =
        rememberEnumPreference(
            key = MusicLockScreenModeKey,
            defaultValue = LiveWallpaperMode.TYPE_GARDEN,
        )
    val (lockClockGarden, onLockClockGardenChange) =
        rememberPreference(
            key = MusicLockScreenClockGardenKey,
            defaultValue = true,
        )
    val (lockNotifications, onLockNotificationsChange) =
        rememberPreference(
            key = MusicLockScreenNotificationsKey,
            defaultValue = true,
        )

    var isLiveWallpaperActive by remember { mutableStateOf(false) }
    var hasOverlayPermission by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var hasNotificationAccess by remember { mutableStateOf(LockNotificationBridge.isNotificationAccessEnabled(context)) }
    var idlePreviewBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var isProcessingImage by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, context) {
        val refreshStatus = {
            hasOverlayPermission = Settings.canDrawOverlays(context)
            hasNotificationAccess = LockNotificationBridge.isNotificationAccessEnabled(context)
            coroutineScope.launch {
                isLiveWallpaperActive =
                    withContext(Dispatchers.IO) {
                        isOzoneLiveWallpaperActive(context)
                    }
            }
        }
        refreshStatus()
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    refreshStatus()
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(idleImageVersion, context) {
        idlePreviewBitmap =
            withContext(Dispatchers.IO) {
                loadIdleThumbnailBitmap(context)
            }
    }

    fun handlePickedUri(uri: Uri?) {
        if (uri == null || isProcessingImage) return
        isProcessingImage = true
        coroutineScope.launch {
            val saved =
                withContext(Dispatchers.IO) {
                    savePickedIdleWallpaper(context, uri)
                }
            isProcessingImage = false
            if (saved) {
                onIdleImageVersionChange(System.currentTimeMillis())
                Toast
                    .makeText(
                        context,
                        context.getString(R.string.live_wallpaper_image_saved),
                        Toast.LENGTH_SHORT,
                    ).show()
            } else {
                Toast
                    .makeText(
                        context,
                        context.getString(R.string.live_wallpaper_image_error),
                        Toast.LENGTH_SHORT,
                    ).show()
            }
        }
    }

    val pickVisualMediaLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickVisualMedia(),
        ) { uri ->
            handlePickedUri(uri)
        }

    val legacyContentLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.GetContent(),
        ) { uri ->
            handlePickedUri(uri)
        }

    fun launchImagePicker() {
        try {
            pickVisualMediaLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
            )
        } catch (_: ActivityNotFoundException) {
            try {
                legacyContentLauncher.launch("image/*")
            } catch (_: ActivityNotFoundException) {
                Toast
                    .makeText(
                        context,
                        context.getString(R.string.live_wallpaper_image_error),
                        Toast.LENGTH_SHORT,
                    ).show()
            }
        }
    }

    fun clearIdleImage() {
        if (isProcessingImage) return
        isProcessingImage = true
        coroutineScope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    val file = OzoneLyricsWallpaperService.idleWallpaperFile(context)
                    if (file.exists()) {
                        file.delete()
                    }
                }
            }
            isProcessingImage = false
            onIdleImageVersionChange(System.currentTimeMillis())
            Toast
                .makeText(
                    context,
                    context.getString(R.string.live_wallpaper_image_cleared),
                    Toast.LENGTH_SHORT,
                ).show()
        }
    }

    SettingsScreenBackground(modifier = modifier) {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.live_wallpaper_title)) },
                    navigationIcon = {
                        IconButton(
                            onClick = navController::navigateUp,
                            onLongClick = navController::backToMain,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.arrow_back),
                                contentDescription = null,
                            )
                        }
                    },
                    colors =
                        TopAppBarDefaults.topAppBarColors(
                            containerColor = Color.Transparent,
                            scrolledContainerColor = Color.Transparent,
                        ),
                )
            },
        ) { innerPadding ->
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(
                            LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal),
                        ).padding(top = innerPadding.calculateTopPadding())
                        .verticalScroll(rememberScrollState())
                        .playerAwareBottomPadding()
                        .padding(bottom = SettingsDimensions.ScreenBottomPadding),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                MusicLockScreenHeroAndToggleSection(
                    enabled = lockScreenEnabled,
                    onEnabledChange = onLockScreenEnabledChange,
                    onPreviewClick = { launchLockScreenPreview(context) },
                )

                ModeSelectorSection(
                    title = stringResource(R.string.music_lock_screen_style_section),
                    selectedMode = lockScreenMode,
                    onModeSelected = onLockScreenModeChange,
                    trailingContent = {
                        item {
                            SwitchPreference(
                                title = {
                                    Text(
                                        text = stringResource(R.string.music_lock_screen_clock_garden),
                                        color = OzoneUi.TextPrimary,
                                    )
                                },
                                description = stringResource(R.string.music_lock_screen_clock_garden_desc),
                                icon = {
                                    Icon(
                                        painter = painterResource(R.drawable.ozn_sparkles),
                                        contentDescription = null,
                                        tint = OzoneUi.TextSecondary,
                                    )
                                },
                                checked = lockClockGarden,
                                onCheckedChange = onLockClockGardenChange,
                            )
                        }
                        item {
                            SwitchPreference(
                                title = {
                                    Text(
                                        text = stringResource(R.string.music_lock_screen_notifications),
                                        color = OzoneUi.TextPrimary,
                                    )
                                },
                                description = stringResource(R.string.music_lock_screen_notifications_desc),
                                icon = {
                                    Icon(
                                        painter = painterResource(R.drawable.lock),
                                        contentDescription = null,
                                        tint = OzoneUi.TextSecondary,
                                    )
                                },
                                checked = lockNotifications,
                                onCheckedChange = onLockNotificationsChange,
                            )
                        }
                    },
                )

                LockScreenPermissionsSection(
                    hasOverlayPermission = hasOverlayPermission,
                    hasNotificationAccess = hasNotificationAccess,
                    onOverlayClick = { openOverlayPermissionSettings(context) },
                    onNotificationAccessClick = { openNotificationListenerSettings(context) },
                    onOemAppInfoClick = { openAppDetailsSettings(context) },
                )

                PreferenceGroupTitle(title = stringResource(R.string.live_wallpaper_section_header))

                WallpaperStatusAndActionCard(
                    isActive = isLiveWallpaperActive,
                    onApplyClick = { launchSystemLiveWallpaperPicker(context) },
                )

                IdleWallpaperSection(
                    previewBitmap = idlePreviewBitmap,
                    isProcessing = isProcessingImage,
                    onChooseImageClick = ::launchImagePicker,
                    onClearImageClick = ::clearIdleImage,
                )

                ModeSelectorSection(
                    title = stringResource(R.string.live_wallpaper_mode_section),
                    selectedMode = wallpaperMode,
                    onModeSelected = onWallpaperModeChange,
                )
                SafeZoneSection(
                    safeZoneEnabled = safeZoneEnabled,
                    onSafeZoneEnabledChange = onSafeZoneEnabledChange,
                    topInset = topInset.coerceIn(TOP_INSET_MIN, TOP_INSET_MAX),
                    onTopInsetChange = { value ->
                        onTopInsetChange(value.coerceIn(TOP_INSET_MIN, TOP_INSET_MAX))
                    },
                    bottomInset = bottomInset.coerceIn(BOTTOM_INSET_MIN, BOTTOM_INSET_MAX),
                    onBottomInsetChange = { value ->
                        onBottomInsetChange(value.coerceIn(BOTTOM_INSET_MIN, BOTTOM_INSET_MAX))
                    },
                )
            }
        }
    }
}

@Composable
private fun MusicLockScreenHeroAndToggleSection(
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onPreviewClick: () -> Unit,
) {
    PreferenceGroup(title = stringResource(R.string.music_lock_screen_section)) {
        item {
            SwitchPreference(
                title = {
                    Text(
                        text = stringResource(R.string.music_lock_screen_enable),
                        color = OzoneUi.TextPrimary,
                    )
                },
                description = stringResource(R.string.music_lock_screen_enable_desc),
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.lock),
                        contentDescription = null,
                        tint = if (enabled) OzoneUi.Lime else OzoneUi.TextSecondary,
                    )
                },
                checked = enabled,
                onCheckedChange = onEnabledChange,
            )
        }

        item {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Button(
                    onClick = onPreviewClick,
                    modifier = Modifier.fillMaxWidth(),
                    shape = CircleShape,
                    contentPadding = PaddingValues(vertical = 13.dp),
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = OzoneUi.Lime,
                            contentColor = OzoneUi.LimeDark,
                        ),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.play),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.music_lock_screen_preview),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun LockScreenPermissionsSection(
    hasOverlayPermission: Boolean,
    hasNotificationAccess: Boolean,
    onOverlayClick: () -> Unit,
    onNotificationAccessClick: () -> Unit,
    onOemAppInfoClick: () -> Unit,
) {
    PreferenceGroup(title = stringResource(R.string.music_lock_screen_permissions_section)) {
        item {
            PermissionStatusRow(
                title = stringResource(R.string.music_lock_screen_perm_overlay_title),
                description = stringResource(R.string.music_lock_screen_perm_overlay_desc),
                badgeText =
                    stringResource(
                        if (hasOverlayPermission) {
                            R.string.music_lock_screen_badge_granted
                        } else {
                            R.string.music_lock_screen_badge_required
                        },
                    ),
                isGranted = hasOverlayPermission,
                isRequiredHighlight = !hasOverlayPermission,
                onClick = onOverlayClick,
            )
        }
        item {
            PermissionStatusRow(
                title = stringResource(R.string.music_lock_screen_perm_notifications_title),
                description = stringResource(R.string.music_lock_screen_perm_notifications_desc),
                badgeText =
                    stringResource(
                        if (hasNotificationAccess) {
                            R.string.music_lock_screen_badge_granted
                        } else {
                            R.string.music_lock_screen_badge_optional
                        },
                    ),
                isGranted = hasNotificationAccess,
                isRequiredHighlight = false,
                onClick = onNotificationAccessClick,
            )
        }
        item {
            PermissionStatusRow(
                title = stringResource(R.string.music_lock_screen_perm_oem_title),
                description = stringResource(R.string.music_lock_screen_perm_oem_desc),
                badgeText = stringResource(R.string.music_lock_screen_badge_open),
                isGranted = false,
                isRequiredHighlight = false,
                onClick = onOemAppInfoClick,
            )
        }
    }
}

@Composable
private fun PermissionStatusRow(
    title: String,
    description: String,
    badgeText: String,
    isGranted: Boolean,
    isRequiredHighlight: Boolean,
    onClick: () -> Unit,
) {
    val badgeBg =
        when {
            isGranted -> OzoneUi.LimeContainer
            isRequiredHighlight -> OzoneUi.Destructive.copy(alpha = 0.16f)
            else -> OzoneUi.SurfaceElevated
        }
    val badgeBorder =
        when {
            isGranted -> OzoneUi.LimeBorder
            isRequiredHighlight -> OzoneUi.Destructive.copy(alpha = 0.55f)
            else -> OzoneUi.BorderElevated
        }
    val badgeInk =
        when {
            isGranted -> OzoneUi.Lime
            isRequiredHighlight -> OzoneUi.Destructive
            else -> OzoneUi.TextSecondary
        }

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            painter = painterResource(if (isGranted) R.drawable.check else R.drawable.tune),
            contentDescription = null,
            tint = if (isGranted) OzoneUi.Lime else OzoneUi.TextSecondary,
            modifier = Modifier.size(20.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                color = OzoneUi.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = description,
                color = OzoneUi.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )
        }
        Box(
            modifier =
                Modifier
                    .clip(CircleShape)
                    .background(badgeBg)
                    .border(1.dp, badgeBorder, CircleShape)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(
                text = badgeText,
                color = badgeInk,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun WallpaperStatusAndActionCard(
    isActive: Boolean,
    onApplyClick: () -> Unit,
) {
    val badgeBg by
        animateColorAsState(
            targetValue = if (isActive) OzoneUi.LimeContainer else OzoneUi.SurfaceElevated,
            label = "statusBadgeBg",
        )
    val badgeBorder by
        animateColorAsState(
            targetValue = if (isActive) OzoneUi.LimeBorder else OzoneUi.BorderElevated,
            label = "statusBadgeBorder",
        )
    val badgeText by
        animateColorAsState(
            targetValue = if (isActive) OzoneUi.Lime else OzoneUi.TextSecondary,
            label = "statusBadgeText",
        )

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = SettingsDimensions.ScreenHorizontalPadding)
                .clip(RoundedCornerShape(22.dp))
                .background(Brush.verticalGradient(listOf(OzoneUi.SurfaceElevated, OzoneUi.SurfaceCard)))
                .border(1.dp, if (isActive) OzoneUi.LimeBorder else OzoneUi.Hairline, RoundedCornerShape(22.dp))
                .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isActive) OzoneUi.LimeContainer else OzoneUi.SurfaceInput)
                            .border(1.dp, if (isActive) OzoneUi.LimeBorder else OzoneUi.BorderElevated, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(if (isActive) R.drawable.check else R.drawable.lyrics),
                        contentDescription = null,
                        tint = if (isActive) OzoneUi.Lime else OzoneUi.TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.live_wallpaper_name),
                        color = OzoneUi.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text =
                            stringResource(
                                if (isActive) {
                                    R.string.live_wallpaper_status_active_desc
                                } else {
                                    R.string.live_wallpaper_status_inactive_desc
                                },
                            ),
                        color = OzoneUi.TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Box(
                modifier =
                    Modifier
                        .clip(CircleShape)
                        .background(badgeBg)
                        .border(1.dp, badgeBorder, CircleShape)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    text =
                        stringResource(
                            if (isActive) {
                                R.string.live_wallpaper_status_active
                            } else {
                                R.string.live_wallpaper_status_inactive
                            },
                        ),
                    color = badgeText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        Button(
            onClick = onApplyClick,
            modifier = Modifier.fillMaxWidth(),
            shape = CircleShape,
            contentPadding = PaddingValues(vertical = 13.dp),
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = OzoneUi.Lime,
                    contentColor = OzoneUi.LimeDark,
                ),
        ) {
            Icon(
                painter = painterResource(R.drawable.lock),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.live_wallpaper_set_button),
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
            )
        }

        Text(
            text = stringResource(R.string.live_wallpaper_set_caption),
            color = OzoneUi.TextSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp,
        )
    }
}

@Composable
private fun IdleWallpaperSection(
    previewBitmap: ImageBitmap?,
    isProcessing: Boolean,
    onChooseImageClick: () -> Unit,
    onClearImageClick: () -> Unit,
) {
    PreferenceGroup(title = stringResource(R.string.live_wallpaper_idle_section)) {
        item {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.live_wallpaper_idle_desc),
                    color = OzoneUi.TextSecondary,
                    fontSize = 13.sp,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .width(84.dp)
                                .aspectRatio(9f / 16f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.Black)
                                .border(1.dp, OzoneUi.BorderElevated, RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (previewBitmap != null) {
                            Image(
                                bitmap = previewBitmap,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(8.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.hide_image),
                                    contentDescription = null,
                                    tint = OzoneUi.TextSecondary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = "OLED",
                                    color = OzoneUi.TextSecondary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }

                        if (isProcessing) {
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.55f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(
                                    color = OzoneUi.Lime,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text =
                                if (previewBitmap != null) {
                                    stringResource(R.string.live_wallpaper_idle_section)
                                } else {
                                    stringResource(R.string.live_wallpaper_idle_unset)
                                },
                            color = OzoneUi.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )

                        Button(
                            onClick = onChooseImageClick,
                            enabled = !isProcessing,
                            modifier = Modifier.fillMaxWidth(),
                            shape = CircleShape,
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = OzoneUi.SurfaceElevated,
                                    contentColor = OzoneUi.TextPrimary,
                                ),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.image),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.live_wallpaper_choose_image),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }

                        OutlinedButton(
                            onClick = onClearImageClick,
                            enabled = !isProcessing && previewBitmap != null,
                            modifier = Modifier.fillMaxWidth(),
                            shape = CircleShape,
                            colors =
                                ButtonDefaults.outlinedButtonColors(
                                    contentColor = OzoneUi.TextSecondary,
                                    disabledContentColor = OzoneUi.TextDisabled,
                                ),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.delete),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.live_wallpaper_clear_image),
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeSelectorSection(
    title: String,
    selectedMode: LiveWallpaperMode,
    onModeSelected: (LiveWallpaperMode) -> Unit,
    trailingContent: (moe.rukamori.archivetune.ui.component.PreferenceGroupScope.() -> Unit)? = null,
) {
    val options =
        listOf(
            LiveWallpaperMode.TYPE_GARDEN to R.string.live_wallpaper_mode_type_garden,
            LiveWallpaperMode.BOOK_HIGHLIGHT to R.string.live_wallpaper_mode_book_highlight,
            LiveWallpaperMode.FOLLOW_PLAYER to R.string.live_wallpaper_mode_follow_player,
        )

    PreferenceGroup(title = title) {
        options.forEach { (mode, labelRes) ->
            item {
                val isSelected = selectedMode == mode
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clickable { onModeSelected(mode) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        painter = painterResource(if (mode == LiveWallpaperMode.TYPE_GARDEN) R.drawable.ozn_palette else R.drawable.lyrics),
                        contentDescription = null,
                        tint = if (isSelected) OzoneUi.Lime else OzoneUi.TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(labelRes),
                        color = if (isSelected) OzoneUi.TextPrimary else OzoneUi.TextSecondary,
                        fontSize = 15.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.weight(1f),
                    )
                    RadioButton(
                        selected = isSelected,
                        onClick = { onModeSelected(mode) },
                        colors =
                            RadioButtonDefaults.colors(
                                selectedColor = OzoneUi.Lime,
                                unselectedColor = OzoneUi.TextSecondary,
                            ),
                    )
                }
            }
        }
        trailingContent?.invoke(this)
    }
}

@Composable
private fun SafeZoneSection(
    safeZoneEnabled: Boolean,
    onSafeZoneEnabledChange: (Boolean) -> Unit,
    topInset: Float,
    onTopInsetChange: (Float) -> Unit,
    bottomInset: Float,
    onBottomInsetChange: (Float) -> Unit,
) {
    PreferenceGroup(title = stringResource(R.string.live_wallpaper_safe_zone_section)) {
        item {
            SwitchPreference(
                title = {
                    Text(
                        text = stringResource(R.string.live_wallpaper_safe_zone_enable),
                        color = OzoneUi.TextPrimary,
                    )
                },
                description = stringResource(R.string.live_wallpaper_safe_zone_enable_desc),
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.tune),
                        contentDescription = null,
                        tint = OzoneUi.TextSecondary,
                    )
                },
                checked = safeZoneEnabled,
                onCheckedChange = onSafeZoneEnabledChange,
            )
        }

        item {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                LockScreenSafeZonePreview(
                    safeZoneEnabled = safeZoneEnabled,
                    topInset = topInset,
                    bottomInset = bottomInset,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )

                InsetSliderRow(
                    label = stringResource(R.string.live_wallpaper_top_inset),
                    value = topInset,
                    valueRange = TOP_INSET_MIN..TOP_INSET_MAX,
                    enabled = safeZoneEnabled,
                    onValueChange = onTopInsetChange,
                )

                InsetSliderRow(
                    label = stringResource(R.string.live_wallpaper_bottom_inset),
                    value = bottomInset,
                    valueRange = BOTTOM_INSET_MIN..BOTTOM_INSET_MAX,
                    enabled = safeZoneEnabled,
                    onValueChange = onBottomInsetChange,
                )
            }
        }
    }
}

@Composable
private fun InsetSliderRow(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = if (enabled) OzoneUi.TextPrimary else OzoneUi.TextDisabled,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = "${(value * 100f).roundToInt()}%",
                color = if (enabled) OzoneUi.Lime else OzoneUi.TextDisabled,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            enabled = enabled,
            colors =
                SliderDefaults.colors(
                    thumbColor = OzoneUi.Lime,
                    activeTrackColor = OzoneUi.Lime,
                    inactiveTrackColor = OzoneUi.TrackInactive,
                    disabledThumbColor = OzoneUi.TextDisabled,
                    disabledActiveTrackColor = OzoneUi.TrackInactive,
                    disabledInactiveTrackColor = OzoneUi.SurfaceInput,
                ),
        )
    }
}

@Composable
private fun LockScreenSafeZonePreview(
    safeZoneEnabled: Boolean,
    topInset: Float,
    bottomInset: Float,
    modifier: Modifier = Modifier,
) {
    val activeTop = if (safeZoneEnabled) topInset else 0.08f
    val activeBottom = if (safeZoneEnabled) bottomInset else 0.08f
    val clockLabel = stringResource(R.string.live_wallpaper_preview_clock_area)
    val bandLabel = stringResource(R.string.live_wallpaper_preview_lyrics_band)
    val shortcutsLabel = stringResource(R.string.live_wallpaper_preview_shortcuts_area)

    BoxWithConstraints(
        modifier =
            modifier
                .width(126.dp)
                .aspectRatio(9f / 19f)
                .clip(RoundedCornerShape(20.dp))
                .background(OzoneUi.SurfaceInput)
                .border(1.5.dp, OzoneUi.BorderElevated, RoundedCornerShape(20.dp)),
    ) {
        val totalHeight = maxHeight
        val bandTopDp = totalHeight * activeTop
        val bandHeightDp = (totalHeight * (1f - activeBottom - activeTop)).coerceAtLeast(24.dp)

        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val topY = h * activeTop
            val bottomY = h * (1f - activeBottom)
            val bandHeight = (bottomY - topY).coerceAtLeast(16f)

            // Subtle mock clock pill at top of lock screen
            val clockW = w * 0.44f
            val clockH = h * 0.08f
            drawRoundRect(
                color = OzoneUi.BorderElevated,
                topLeft = Offset((w - clockW) / 2f, h * 0.06f),
                size = Size(clockW, clockH),
                cornerRadius = CornerRadius(12f, 12f),
            )

            // Safe-zone highlight band for lyrics
            drawRect(
                color = if (safeZoneEnabled) OzoneUi.LimeGlow else Color.White.copy(alpha = 0.06f),
                topLeft = Offset(w * 0.08f, topY),
                size = Size(w * 0.84f, bandHeight),
            )
            drawRoundRect(
                color = if (safeZoneEnabled) OzoneUi.Lime else OzoneUi.TextSecondary,
                topLeft = Offset(w * 0.08f, topY),
                size = Size(w * 0.84f, bandHeight),
                cornerRadius = CornerRadius(10f, 10f),
                style =
                    Stroke(
                        width = 2.5f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f),
                    ),
            )

            // Bottom shortcut / fingerprint dots
            val dotY = h * 0.92f
            drawCircle(
                color = OzoneUi.BorderElevated,
                radius = 5.5f,
                center = Offset(w * 0.2f, dotY),
            )
            drawCircle(
                color = OzoneUi.BorderElevated,
                radius = 5.5f,
                center = Offset(w * 0.5f, h * 0.86f),
            )
            drawCircle(
                color = OzoneUi.BorderElevated,
                radius = 5.5f,
                center = Offset(w * 0.8f, dotY),
            )
        }

        Text(
            text = clockLabel,
            color = OzoneUi.TextSecondary,
            fontSize = 9.sp,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 18.dp, start = 8.dp, end = 8.dp),
        )
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(top = bandTopDp, start = 12.dp, end = 12.dp)
                    .height(bandHeightDp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = bandLabel,
                color = if (safeZoneEnabled) OzoneUi.Lime else OzoneUi.TextPrimary,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
        }
        Text(
            text = shortcutsLabel,
            color = OzoneUi.TextSecondary,
            fontSize = 9.sp,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp, start = 8.dp, end = 8.dp),
        )
    }
}

private fun isOzoneLiveWallpaperActive(context: Context): Boolean =
    runCatching {
        val manager = WallpaperManager.getInstance(context)
        val info = manager.wallpaperInfo ?: return@runCatching false
        info.packageName == context.packageName &&
            info.serviceName == OzoneLyricsWallpaperService::class.java.name
    }.getOrDefault(false)

private fun launchSystemLiveWallpaperPicker(context: Context) {
    val component = ComponentName(context, OzoneLyricsWallpaperService::class.java)
    val directIntent =
        Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
            putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component)
        }
    val directLaunched =
        try {
            context.startActivity(directIntent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }

    if (directLaunched) return

    val chooserIntent = Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)
    val chooserLaunched =
        try {
            context.startActivity(chooserIntent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }

    if (!chooserLaunched) {
        Toast
            .makeText(
                context,
                context.getString(R.string.live_wallpaper_chooser_unavailable),
                Toast.LENGTH_LONG,
            ).show()
    }
}

private fun loadIdleThumbnailBitmap(context: Context): ImageBitmap? {
    val file = OzoneLyricsWallpaperService.idleWallpaperFile(context)
    if (!file.exists() || !file.isFile) return null
    return runCatching {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return@runCatching null

        var sample = 1
        var longest = max(boundsOpts.outWidth, boundsOpts.outHeight)
        while (longest / sample > MAX_THUMBNAIL_EDGE_PX) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeFile(file.absolutePath, decodeOpts)?.asImageBitmap()
    }.getOrNull()
}

private fun savePickedIdleWallpaper(
    context: Context,
    uri: Uri,
): Boolean {
    var decodedBitmap: Bitmap? = null
    val tempFile = File(context.filesDir, "live_wallpaper_idle.jpg.tmp")
    return try {
        decodedBitmap = decodeScaledBitmap(context, uri, MAX_IDLE_WALLPAPER_EDGE_PX) ?: return false

        FileOutputStream(tempFile).use { stream ->
            if (!decodedBitmap.compress(Bitmap.CompressFormat.JPEG, 90, stream)) {
                return false
            }
            stream.flush()
        }

        val targetFile = OzoneLyricsWallpaperService.idleWallpaperFile(context)
        if (!tempFile.renameTo(targetFile)) {
            tempFile.copyTo(targetFile, overwrite = true)
            tempFile.delete()
        }
        true
    } catch (_: Throwable) {
        tempFile.delete()
        false
    } finally {
        decodedBitmap?.let { bmp ->
            if (!bmp.isRecycled) bmp.recycle()
        }
    }
}

private fun decodeScaledBitmap(
    context: Context,
    uri: Uri,
    maxEdgePx: Int,
): Bitmap? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val srcW = info.size.width
            val srcH = info.size.height
            val longest = max(srcW, srcH)
            if (longest > maxEdgePx && srcW > 0 && srcH > 0) {
                val scale = maxEdgePx.toFloat() / longest.toFloat()
                val targetW = (srcW * scale).roundToInt().coerceAtLeast(1)
                val targetH = (srcH * scale).roundToInt().coerceAtLeast(1)
                decoder.setTargetSize(targetW, targetH)
            }
        }
    }

    val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, boundsOpts)
    } ?: return null

    val srcW = boundsOpts.outWidth
    val srcH = boundsOpts.outHeight
    if (srcW <= 0 || srcH <= 0) return null

    var sample = 1
    var longest = max(srcW, srcH)
    while (longest / sample > maxEdgePx) {
        sample *= 2
    }

    val decodeOpts =
        BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
    return context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, decodeOpts)
    }
}

private fun launchLockScreenPreview(context: Context) {
    moe.rukamori.archivetune.lockscreen.MusicLockScreenController.requestSyncSnapshot()
    val intent =
        Intent(context, OzoneLockScreenActivity::class.java).apply {
            putExtra(OzoneLockScreenActivity.EXTRA_PREVIEW_MODE, true)
        }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast
            .makeText(
                context,
                context.getString(R.string.music_lock_screen_settings_unavailable),
                Toast.LENGTH_SHORT,
            ).show()
    } catch (_: SecurityException) {
        Toast
            .makeText(
                context,
                context.getString(R.string.music_lock_screen_settings_unavailable),
                Toast.LENGTH_SHORT,
            ).show()
    }
}

private fun openOverlayPermissionSettings(context: Context) {
    val overlayIntent =
        Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}"),
        )
    val launched =
        try {
            context.startActivity(overlayIntent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    if (!launched) {
        openAppDetailsSettings(context)
    }
}

private fun openNotificationListenerSettings(context: Context) {
    val listenerIntent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    val launched =
        try {
            context.startActivity(listenerIntent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    if (!launched) {
        Toast
            .makeText(
                context,
                context.getString(R.string.music_lock_screen_settings_unavailable),
                Toast.LENGTH_LONG,
            ).show()
    }
}

private fun openAppDetailsSettings(context: Context) {
    val detailsIntent =
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}"),
        )
    try {
        context.startActivity(detailsIntent)
    } catch (_: ActivityNotFoundException) {
        Toast
            .makeText(
                context,
                context.getString(R.string.music_lock_screen_settings_unavailable),
                Toast.LENGTH_LONG,
            ).show()
    } catch (_: SecurityException) {
        Toast
            .makeText(
                context,
                context.getString(R.string.music_lock_screen_settings_unavailable),
                Toast.LENGTH_LONG,
            ).show()
    }
}
