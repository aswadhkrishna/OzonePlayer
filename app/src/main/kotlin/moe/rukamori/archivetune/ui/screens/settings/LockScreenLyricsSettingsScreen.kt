/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package moe.rukamori.archivetune.ui.screens.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavController
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.LockScreenLyricsMode
import moe.rukamori.archivetune.constants.PolarityCutSoftModeKey
import moe.rukamori.archivetune.constants.MusicLockScreenClockGardenKey
import moe.rukamori.archivetune.constants.MusicLockScreenEnabledKey
import moe.rukamori.archivetune.constants.MusicLockScreenModeKey
import moe.rukamori.archivetune.constants.MusicLockScreenNotificationsKey
import moe.rukamori.archivetune.lockscreen.LockNotificationBridge
import moe.rukamori.archivetune.lockscreen.MusicLockScreenController
import moe.rukamori.archivetune.lockscreen.OzoneLockScreenActivity
import moe.rukamori.archivetune.ui.component.IconButton
import moe.rukamori.archivetune.ui.component.PreferenceGroup
import moe.rukamori.archivetune.ui.component.SwitchPreference
import moe.rukamori.archivetune.ui.settings.SettingsDimensions
import moe.rukamori.archivetune.ui.utils.backToMain
import moe.rukamori.archivetune.utils.rememberEnumPreference
import moe.rukamori.archivetune.utils.rememberPreference

@Composable
fun LockScreenLyricsSettingsScreen(
    navController: NavController,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val (lockScreenEnabled, onLockScreenEnabledChange) =
        rememberPreference(
            key = MusicLockScreenEnabledKey,
            defaultValue = false,
        )
    val (lockScreenMode, onLockScreenModeChange) =
        rememberEnumPreference(
            key = MusicLockScreenModeKey,
            defaultValue = LockScreenLyricsMode.TYPE_GARDEN,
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

    var hasOverlayPermission by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var hasNotificationAccess by remember { mutableStateOf(LockNotificationBridge.isNotificationAccessEnabled(context)) }

    DisposableEffect(lifecycleOwner, context) {
        val refreshStatus = {
            hasOverlayPermission = Settings.canDrawOverlays(context)
            hasNotificationAccess = LockNotificationBridge.isNotificationAccessEnabled(context)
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

    SettingsScreenBackground(modifier = modifier) {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.lock_screen_lyrics_title)) },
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
                LockScreenHeroAndToggleCard(
                    enabled = lockScreenEnabled,
                    onEnabledChange = onLockScreenEnabledChange,
                    onPreviewClick = { launchLockScreenPreview(context) },
                )

                LockScreenStyleSelectorSection(
                    selectedMode = lockScreenMode,
                    onModeSelected = onLockScreenModeChange,
                )

                LockScreenCustomizationSection(
                    clockGarden = lockClockGarden,
                    onClockGardenChange = onLockClockGardenChange,
                    showNotifications = lockNotifications,
                    onShowNotificationsChange = onLockNotificationsChange,
                )

                LockScreenPermissionsSection(
                    hasOverlayPermission = hasOverlayPermission,
                    hasNotificationAccess = hasNotificationAccess,
                    onOverlayClick = { openOverlayPermissionSettings(context) },
                    onNotificationAccessClick = { openNotificationListenerSettings(context) },
                    onOemAppInfoClick = { openAppDetailsSettings(context) },
                )
            }
        }
    }
}

@Composable
private fun LockScreenHeroAndToggleCard(
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onPreviewClick: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = SettingsDimensions.ScreenHorizontalPadding)
                .clip(RoundedCornerShape(22.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.surfaceContainerHigh,
                            MaterialTheme.colorScheme.surfaceContainer,
                        ),
                    ),
                )
                .border(
                    width = 1.dp,
                    color =
                        if (enabled) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                    shape = RoundedCornerShape(22.dp),
                ).padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(
                            if (enabled) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                        )
                        .border(
                            width = 1.dp,
                            color =
                                if (enabled) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                },
                            shape = RoundedCornerShape(13.dp),
                        ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.lock),
                    contentDescription = null,
                    tint =
                        if (enabled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    modifier = Modifier.size(20.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = stringResource(R.string.lock_screen_lyrics_title),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.lock_screen_lyrics_hero_desc),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
            }
        }

        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 16.dp),
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        SwitchPreference(
            title = {
                Text(
                    text = stringResource(R.string.music_lock_screen_enable),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            },
            description = stringResource(R.string.music_lock_screen_enable_desc),
            icon = {
                Icon(
                    painter = painterResource(R.drawable.lyrics),
                    contentDescription = null,
                    tint =
                        if (enabled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                )
            },
            checked = enabled,
            onCheckedChange = onEnabledChange,
        )

        Button(
            onClick = onPreviewClick,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            shape = CircleShape,
            contentPadding = PaddingValues(vertical = 13.dp),
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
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

@Composable
private fun LockScreenStyleSelectorSection(
    selectedMode: LockScreenLyricsMode,
    onModeSelected: (LockScreenLyricsMode) -> Unit,
) {
    val options =
        listOf(
            LockScreenLyricsMode.TYPE_GARDEN to R.string.lock_screen_lyrics_mode_type_garden,
            LockScreenLyricsMode.SAKURA_GARDEN to R.string.lock_screen_lyrics_mode_sakura_garden,
            LockScreenLyricsMode.SONIC_GLITCH to R.string.lock_screen_lyrics_mode_sonic_glitch,
            LockScreenLyricsMode.BOOK_HIGHLIGHT to R.string.lock_screen_lyrics_mode_book_highlight,
            LockScreenLyricsMode.CONSTELLATION to R.string.lock_screen_lyrics_mode_constellation,
            LockScreenLyricsMode.KINETIC_3D to R.string.lock_screen_lyrics_mode_kinetic_3d,
            LockScreenLyricsMode.POLARITY_CUT to R.string.lock_screen_lyrics_mode_polarity_cut,
            LockScreenLyricsMode.FOLLOW_PLAYER to R.string.lock_screen_lyrics_mode_follow_player,
        )

    PreferenceGroup(title = stringResource(R.string.lock_screen_lyrics_mode_section)) {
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
                        painter =
                            painterResource(
                                when (mode) {
                                    LockScreenLyricsMode.TYPE_GARDEN -> R.drawable.ic_palette
                                    LockScreenLyricsMode.SAKURA_GARDEN -> R.drawable.ic_palette
                                    LockScreenLyricsMode.SONIC_GLITCH -> R.drawable.lyrics
                                    LockScreenLyricsMode.CONSTELLATION -> R.drawable.auto_awesome
                                    LockScreenLyricsMode.KINETIC_3D -> R.drawable.lyrics
                                    LockScreenLyricsMode.POLARITY_CUT -> R.drawable.lyrics
                                    else -> R.drawable.lyrics
                                },
                            ),
                        contentDescription = null,
                        tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(labelRes),
                        color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 15.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.weight(1f),
                    )
                    RadioButton(
                        selected = isSelected,
                        onClick = { onModeSelected(mode) },
                        colors =
                            RadioButtonDefaults.colors(
                                selectedColor = MaterialTheme.colorScheme.primary,
                                unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                    )
                }
            }
        }
        if (selectedMode == LockScreenLyricsMode.POLARITY_CUT || selectedMode == LockScreenLyricsMode.FOLLOW_PLAYER) {
            item {
                val (softPolarity, onSoftPolarityChange) =
                    rememberPreference(PolarityCutSoftModeKey, defaultValue = false)
                SwitchPreference(
                    title = {
                        Text(
                            text = stringResource(R.string.lyrics_polarity_soft_mode),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    description = stringResource(R.string.lyrics_polarity_soft_mode_desc),
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_palette),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    checked = softPolarity,
                    onCheckedChange = onSoftPolarityChange,
                )
            }
        }
    }
}

@Composable
private fun LockScreenCustomizationSection(
    clockGarden: Boolean,
    onClockGardenChange: (Boolean) -> Unit,
    showNotifications: Boolean,
    onShowNotificationsChange: (Boolean) -> Unit,
) {
    PreferenceGroup(title = stringResource(R.string.lock_screen_lyrics_customization_section)) {
        item {
            SwitchPreference(
                title = {
                    Text(
                        text = stringResource(R.string.music_lock_screen_clock_garden),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                },
                description = stringResource(R.string.music_lock_screen_clock_garden_desc),
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.auto_awesome),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                checked = clockGarden,
                onCheckedChange = onClockGardenChange,
            )
        }
        item {
            SwitchPreference(
                title = {
                    Text(
                        text = stringResource(R.string.music_lock_screen_notifications),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                },
                description = stringResource(R.string.music_lock_screen_notifications_desc),
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.lock),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                checked = showNotifications,
                onCheckedChange = onShowNotificationsChange,
            )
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
            isGranted -> MaterialTheme.colorScheme.primaryContainer
            isRequiredHighlight -> MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
            else -> MaterialTheme.colorScheme.surfaceContainerHigh
        }
    val badgeBorder =
        when {
            isGranted -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            isRequiredHighlight -> MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
            else -> MaterialTheme.colorScheme.outlineVariant
        }
    val badgeInk =
        when {
            isGranted -> MaterialTheme.colorScheme.primary
            isRequiredHighlight -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.onSurfaceVariant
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
            tint = if (isGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = description,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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

private fun launchLockScreenPreview(context: Context) {
    MusicLockScreenController.requestSyncSnapshot()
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
