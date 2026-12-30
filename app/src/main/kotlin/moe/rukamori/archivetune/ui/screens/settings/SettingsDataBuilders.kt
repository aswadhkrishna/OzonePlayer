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
import moe.rukamori.archivetune.ui.screens.whatsnew.ReleaseGuideOverlayState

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
                tone = OzoneTonalRole.PRIMARY,
                items =
                    listOf(
                        SettingsItem(
                            key = "account",
                            icon = painterResource(R.drawable.account),
                            title = stringResource(R.string.account),
                            subtitle = "Sync & sign in",
                            tone = OzoneTonalRole.PRIMARY,
                            keywords = defaultSettingsKeywords("account"),
                            onClick = { navController.navigate("settings/account") },
                        ),
                        SettingsItem(
                            key = "ai_integration",
                            icon = painterResource(R.drawable.ai),
                            title = stringResource(R.string.ai_integration),
                            subtitle = "Translation & smart mixes",
                            tone = OzoneTonalRole.PRIMARY,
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
                tone = OzoneTonalRole.PRIMARY,
                items =
                    listOf(
                        SettingsItem(
                            key = "appearance",
                            icon = painterResource(R.drawable.ic_palette),
                            title = stringResource(R.string.appearance),
                            subtitle = "Themes, layout & visual style",
                            tone = OzoneTonalRole.PRIMARY,
                            keywords = defaultSettingsKeywords("appearance"),
                            gesture = OzoneIconGesture.ROTATE_TILT,
                            onClick = { navController.navigate("settings/appearance") },
                        ),
                        SettingsItem(
                            key = "lyrics",
                            icon = painterResource(R.drawable.lyrics),
                            title = stringResource(R.string.lyrics),
                            subtitle = "Providers, sync & translation",
                            tone = OzoneTonalRole.PRIMARY,
                            keywords = defaultSettingsKeywords("lyrics"),
                            gesture = OzoneIconGesture.NUDGE_UP_LYRICS,
                            onClick = { navController.navigate("settings/lyrics") },
                        ),
                        SettingsItem(
                            key = "lock_screen_lyrics",
                            icon = painterResource(R.drawable.auto_awesome),
                            title = stringResource(R.string.lock_screen_lyrics_title),
                            subtitle = "Type Garden & Book Highlight",
                            tone = OzoneTonalRole.TERTIARY,
                            keywords = defaultSettingsKeywords("lock_screen_lyrics"),
                            gesture = OzoneIconGesture.NUDGE_UP_LYRICS,
                            onClick = { navController.navigate("settings/lyrics/lock_screen") },
                        ),
                        SettingsItem(
                            key = "stats",
                            icon = painterResource(R.drawable.stats),
                            title = stringResource(R.string.settings_stats_title),
                            subtitle = "Top songs & playback history",
                            tone = OzoneTonalRole.TERTIARY,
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
                tone = OzoneTonalRole.PRIMARY,
                items =
                    listOf(
                        SettingsItem(
                            key = "player",
                            icon = painterResource(R.drawable.play),
                            title = stringResource(R.string.player_and_audio),
                            subtitle = "Equalizer, quality, crossfade & DSP",
                            tone = OzoneTonalRole.PRIMARY,
                            keywords = defaultSettingsKeywords("player"),
                            gesture = OzoneIconGesture.PULSE_SCALE,
                            onClick = { navController.navigate("settings/player") },
                        ),
                        SettingsItem(
                            key = "content",
                            icon = painterResource(R.drawable.language),
                            title = stringResource(R.string.content),
                            subtitle = "Languages & recommendations",
                            tone = OzoneTonalRole.SECONDARY,
                            keywords = defaultSettingsKeywords("content"),
                            onClick = { navController.navigate("settings/content") },
                        ),
                        SettingsItem(
                            key = "personalization",
                            icon = painterResource(R.drawable.auto_awesome),
                            title = stringResource(R.string.personalization_settings_title),
                            subtitle = "Moods, genres, eras & artists",
                            tone = OzoneTonalRole.PRIMARY,
                            keywords = defaultSettingsKeywords("personalization"),
                            onClick = { navController.navigate("settings/personalization") },
                        ),
                        SettingsItem(
                            key = "storage",
                            icon = painterResource(R.drawable.storage),
                            title = stringResource(R.string.storage),
                            subtitle = "Cache, downloads & offline files",
                            tone = OzoneTonalRole.TERTIARY,
                            keywords = defaultSettingsKeywords("storage"),
                            onClick = { navController.navigate("settings/storage") },
                        ),
                        SettingsItem(
                            key = "backup_restore",
                            icon = painterResource(R.drawable.backup),
                            title = stringResource(R.string.backup_restore),
                            subtitle = "Export & recover app data",
                            tone = OzoneTonalRole.SECONDARY,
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
                tone = OzoneTonalRole.SECONDARY,
                items =
                    listOf(
                        SettingsItem(
                            key = "internet",
                            icon = painterResource(R.drawable.wifi_proxy),
                            title = stringResource(R.string.internet),
                            subtitle = "Proxy, DNS & network playback",
                            tone = OzoneTonalRole.SECONDARY,
                            keywords = defaultSettingsKeywords("internet"),
                            onClick = { navController.navigate("settings/internet") },
                        ),
                        SettingsItem(
                            key = "external_sources",
                            icon = painterResource(moe.rukamori.archivetune.designsystem.R.drawable.ic_sources),
                            title = stringResource(R.string.external_sources),
                            subtitle = "Subsonic & OpenSubsonic servers",
                            tone = OzoneTonalRole.SECONDARY,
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
                tone = OzoneTonalRole.SECONDARY,
                items =
                    buildList {
                        add(
                            SettingsItem(
                                key = "behavior",
                                icon = painterResource(R.drawable.swipe),
                                title = stringResource(R.string.settings_behavior_title),
                                subtitle = "History, defaults & privacy",
                                tone = OzoneTonalRole.SECONDARY,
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
                                    tone = OzoneTonalRole.SECONDARY,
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
                            val formattedVersion =
                                if (BuildConfig.VERSION_NAME.startsWith("v", ignoreCase = true)) {
                                    BuildConfig.VERSION_NAME
                                } else {
                                    "v${BuildConfig.VERSION_NAME}"
                                }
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
                                    badge = formattedVersion,
                                    tone = OzoneTonalRole.TERTIARY,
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
                                tone = OzoneTonalRole.SECONDARY,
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
                                tone = OzoneTonalRole.SECONDARY,
                                keywords = defaultSettingsKeywords("report_issue"),
                                onClick = onOpenReportIssue,
                            ),
                        )
                        add(
                            SettingsItem(
                                key = "whats_new",
                                icon = painterResource(R.drawable.auto_awesome),
                                title = "What's New",
                                subtitle = "Highlights in v${BuildConfig.VERSION_NAME}",
                                badge = "v${BuildConfig.VERSION_NAME}",
                                tone = OzoneTonalRole.TERTIARY,
                                keywords = defaultSettingsKeywords("whats_new"),
                                onClick = { ReleaseGuideOverlayState.requestOpenWhatsNew() },
                            ),
                        )
                        add(
                            SettingsItem(
                                key = "feature_guide",
                                icon = painterResource(R.drawable.discover_tune),
                                title = "Feature Guide",
                                subtitle = "4-step visual walkthrough & tips",
                                tone = OzoneTonalRole.PRIMARY,
                                keywords = defaultSettingsKeywords("feature_guide"),
                                onClick = { ReleaseGuideOverlayState.requestOpenFeatureGuide() },
                            ),
                        )
                        add(
                            SettingsItem(
                                key = "about",
                                icon = painterResource(R.drawable.ic_about),
                                title = stringResource(R.string.about),
                                subtitle = "Credits, licenses & source",
                                showUpdateIndicator = false,
                                tone = OzoneTonalRole.SECONDARY,
                                keywords = defaultSettingsKeywords("about"),
                                onClick = { navController.navigate("settings/about") },
                            ),
                        )
                    },
            ),
        )
    }
