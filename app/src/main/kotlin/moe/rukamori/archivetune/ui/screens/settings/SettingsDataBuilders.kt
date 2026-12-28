/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import moe.rukamori.archivetune.BuildConfig
import moe.rukamori.archivetune.R

@Composable
fun buildSettingsGroups(
    navController: NavController,
    isAndroid12OrLater: Boolean,
    hasUpdate: Boolean,
    context: Context,
    onOpenReportIssue: () -> Unit = {},
    onShareWithFriends: () -> Unit = {},
): List<SettingsGroup> =
    buildList {
        // Group 1: Account & Integrations
        add(
            SettingsGroup(
                id = "account_group",
                title = stringResource(R.string.settings_section_account),
                category = OzoneIconPodCategory.ACCOUNT,
                items =
                    listOf(
                        SettingsItem(
                            key = "account",
                            icon = painterResource(R.drawable.account),
                            title = stringResource(R.string.account),
                            subtitle = "Sync & sign in",
                            accentColor = OzoneIconPodCategory.ACCOUNT.tint,
                            keywords = defaultSettingsKeywords("account"),
                            onClick = { navController.navigate("settings/account") },
                        ),
                        SettingsItem(
                            key = "ai_integration",
                            icon = painterResource(R.drawable.ai),
                            title = stringResource(R.string.ai_integration),
                            subtitle = "Translation & smart mixes",
                            accentColor = OzoneIconPodCategory.ACCOUNT.tint,
                            keywords = defaultSettingsKeywords("ai_integration"),
                            onClick = { navController.navigate("settings/ai_integration") },
                        ),
                    ),
            ),
        )

        // Group 2: Interface & Appearance
        add(
            SettingsGroup(
                id = "appearance_group",
                title = stringResource(R.string.settings_section_appearance),
                category = OzoneIconPodCategory.APPEARANCE,
                items =
                    listOf(
                        SettingsItem(
                            key = "appearance",
                            icon = painterResource(R.drawable.ic_palette),
                            title = stringResource(R.string.appearance),
                            subtitle = "Themes, layout & visual style",
                            accentColor = OzoneIconPodCategory.APPEARANCE.tint,
                            keywords = defaultSettingsKeywords("appearance"),
                            gesture = OzoneIconGesture.ROTATE_TILT,
                            onClick = { navController.navigate("settings/appearance") },
                        ),
                        SettingsItem(
                            key = "lyrics",
                            icon = painterResource(R.drawable.lyrics),
                            title = stringResource(R.string.lyrics),
                            subtitle = "Providers, sync & translation",
                            accentColor = OzoneIconPodCategory.APPEARANCE.tint,
                            keywords = defaultSettingsKeywords("lyrics"),
                            gesture = OzoneIconGesture.NUDGE_UP_LYRICS,
                            onClick = { navController.navigate("settings/lyrics") },
                        ),
                        SettingsItem(
                            key = "lock_screen_lyrics",
                            icon = painterResource(R.drawable.auto_awesome),
                            title = stringResource(R.string.lock_screen_lyrics_title),
                            subtitle = "Type Garden & Book Highlight",
                            accentColor = OzoneIconPodCategory.APPEARANCE.tint,
                            keywords = defaultSettingsKeywords("lock_screen_lyrics"),
                            gesture = OzoneIconGesture.NUDGE_UP_LYRICS,
                            onClick = { navController.navigate("settings/lyrics/lock_screen") },
                        ),
                        SettingsItem(
                            key = "stats",
                            icon = painterResource(R.drawable.stats),
                            title = stringResource(R.string.settings_stats_title),
                            subtitle = "Top songs & playback history",
                            accentColor = OzoneIconPodCategory.APPEARANCE.tint,
                            keywords = defaultSettingsKeywords("stats"),
                            onClick = { navController.navigate("stats") },
                        ),
                    ),
            ),
        )

        // Group 3: Player & Content
        add(
            SettingsGroup(
                id = "player_group",
                title = stringResource(R.string.settings_section_player_content),
                category = OzoneIconPodCategory.PLAYER,
                items =
                    listOf(
                        SettingsItem(
                            key = "player",
                            icon = painterResource(R.drawable.play),
                            title = stringResource(R.string.player_and_audio),
                            subtitle = "Equalizer, quality, crossfade & DSP",
                            accentColor = OzoneIconPodCategory.PLAYER.tint,
                            keywords = defaultSettingsKeywords("player"),
                            gesture = OzoneIconGesture.PULSE_SCALE,
                            onClick = { navController.navigate("settings/player") },
                        ),
                        SettingsItem(
                            key = "content",
                            icon = painterResource(R.drawable.language),
                            title = stringResource(R.string.content),
                            subtitle = "Languages & recommendations",
                            accentColor = OzoneIconPodCategory.PLAYER.tint,
                            keywords = defaultSettingsKeywords("content"),
                            onClick = { navController.navigate("settings/content") },
                        ),
                        SettingsItem(
                            key = "personalization",
                            icon = painterResource(R.drawable.auto_awesome),
                            title = stringResource(R.string.personalization_settings_title),
                            subtitle = "Moods, genres, eras & artists",
                            accentColor = OzoneIconPodCategory.PLAYER.tint,
                            keywords = defaultSettingsKeywords("personalization"),
                            onClick = { navController.navigate("settings/personalization") },
                        ),
                        SettingsItem(
                            key = "storage",
                            icon = painterResource(R.drawable.storage),
                            title = stringResource(R.string.storage),
                            subtitle = "Cache, downloads & offline files",
                            accentColor = OzoneIconPodCategory.PLAYER.tint,
                            keywords = defaultSettingsKeywords("storage"),
                            onClick = { navController.navigate("settings/storage") },
                        ),
                        SettingsItem(
                            key = "backup_restore",
                            icon = painterResource(R.drawable.backup),
                            title = stringResource(R.string.backup_restore),
                            subtitle = "Export & recover app data",
                            accentColor = OzoneIconPodCategory.PLAYER.tint,
                            keywords = defaultSettingsKeywords("backup_restore"),
                            onClick = { navController.navigate("settings/backup_restore") },
                        ),
                    ),
            ),
        )

        // Group 4: Network & Services
        add(
            SettingsGroup(
                id = "network_group",
                title = stringResource(R.string.settings_section_network),
                category = OzoneIconPodCategory.NETWORK,
                items =
                    listOf(
                        SettingsItem(
                            key = "internet",
                            icon = painterResource(R.drawable.wifi_proxy),
                            title = stringResource(R.string.internet),
                            subtitle = "Proxy, DNS & network playback",
                            accentColor = OzoneIconPodCategory.NETWORK.tint,
                            keywords = defaultSettingsKeywords("internet"),
                            onClick = { navController.navigate("settings/internet") },
                        ),
                        SettingsItem(
                            key = "external_sources",
                            icon = painterResource(moe.rukamori.archivetune.designsystem.R.drawable.ic_sources),
                            title = stringResource(R.string.external_sources),
                            subtitle = "Subsonic & OpenSubsonic servers",
                            accentColor = OzoneIconPodCategory.NETWORK.tint,
                            keywords = defaultSettingsKeywords("external_sources"),
                            onClick = { navController.navigate("settings/external_sources") },
                        ),
                    ),
            ),
        )

        // Group 5: About & System
        add(
            SettingsGroup(
                id = "about_group",
                title = stringResource(R.string.settings_section_about),
                category = OzoneIconPodCategory.ABOUT,
                items =
                    buildList {
                        add(
                            SettingsItem(
                                key = "behavior",
                                icon = painterResource(R.drawable.swipe),
                                title = stringResource(R.string.settings_behavior_title),
                                subtitle = "History, defaults & privacy",
                                accentColor = OzoneIconPodCategory.ABOUT.tint,
                                keywords = defaultSettingsKeywords("behavior"),
                                onClick = { navController.navigate("settings/privacy") },
                            ),
                        )
                        if (isAndroid12OrLater) {
                            add(
                                SettingsItem(
                                    key = "default_links",
                                    icon = painterResource(R.drawable.link),
                                    title = stringResource(R.string.default_links),
                                    subtitle = "Open music links in Ozone",
                                    accentColor = OzoneIconPodCategory.ABOUT.tint,
                                    keywords = defaultSettingsKeywords("default_links"),
                                    onClick = {
                                        try {
                                            val intent =
                                                Intent(
                                                    Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS,
                                                    Uri.parse("package:${context.packageName}"),
                                                )
                                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            context.startActivity(intent)
                                        } catch (e: Exception) {
                                            Toast.makeText(
                                                context,
                                                context.getString(R.string.error_unknown),
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                    },
                                ),
                            )
                        }
                        if (BuildConfig.UPDATER_AVAILABLE) {
                            add(
                                SettingsItem(
                                    key = "updates",
                                    icon = painterResource(R.drawable.ic_refresh),
                                    title = stringResource(R.string.updates),
                                    subtitle =
                                        if (hasUpdate) {
                                            stringResource(R.string.new_version_available)
                                        } else {
                                            "Release notes & app version"
                                        },
                                    showUpdateIndicator = hasUpdate,
                                    badge = if (hasUpdate) "v${BuildConfig.VERSION_NAME}" else BuildConfig.VERSION_NAME,
                                    accentColor = OzoneIconPodCategory.ABOUT.tint,
                                    keywords = defaultSettingsKeywords("updates"),
                                    gesture = OzoneIconGesture.NUDGE_UP_UPDATE,
                                    onClick = { navController.navigate("settings/update") },
                                ),
                            )
                        }
                        add(
                            SettingsItem(
                                key = "share_with_friends",
                                icon = painterResource(R.drawable.ic_share),
                                title = stringResource(R.string.share_with_friends_title),
                                subtitle = "Share OzonePlayer",
                                accentColor = OzoneIconPodCategory.ABOUT.tint,
                                keywords = defaultSettingsKeywords("share_with_friends"),
                                onClick = onShareWithFriends,
                            ),
                        )
                        add(
                            SettingsItem(
                                key = "report_issue",
                                icon = painterResource(R.drawable.ic_bug_report),
                                title = stringResource(R.string.report_issue),
                                subtitle = "Report bugs or send feedback",
                                accentColor = OzoneIconPodCategory.ABOUT.tint,
                                keywords = defaultSettingsKeywords("report_issue"),
                                onClick = onOpenReportIssue,
                            ),
                        )
                        add(
                            SettingsItem(
                                key = "about",
                                icon = painterResource(R.drawable.ic_about),
                                title = stringResource(R.string.about),
                                subtitle = "Credits, licenses & source",
                                showUpdateIndicator = false,
                                accentColor = OzoneIconPodCategory.ABOUT.tint,
                                keywords = defaultSettingsKeywords("about"),
                                onClick = { navController.navigate("settings/about") },
                            ),
                        )
                    },
            ),
        )
    }
