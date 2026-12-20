/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.qa

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.datastore.preferences.core.edit
import coil3.SingletonImageLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.BuildConfig
import moe.rukamori.archivetune.constants.BlurNavBarKey
import moe.rukamori.archivetune.constants.DisableBlurKey
import moe.rukamori.archivetune.constants.HasPressedStarKey
import moe.rukamori.archivetune.constants.LaunchCountKey
import moe.rukamori.archivetune.constants.LyricsAnimationStyle
import moe.rukamori.archivetune.constants.LyricsAnimationStyleKey
import moe.rukamori.archivetune.constants.MusicLockScreenEnabledKey
import moe.rukamori.archivetune.constants.OnboardingCompletedKey
import moe.rukamori.archivetune.constants.RemindAfterKey
import moe.rukamori.archivetune.constants.UpdateRemindLaterTimestampKey
import moe.rukamori.archivetune.lyrics.LrcParser
import moe.rukamori.archivetune.lyrics.LyricsSyncType
import moe.rukamori.archivetune.utils.dataStore

private val launchVisualsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

internal fun registerLaunchAndVisualControls(application: Application) {
    val items = buildList<QaControlItem> {
        // ============================================================
        // 1. Launch & Popups
        // ============================================================
        add(
            QaControlItem.Action(
                id = "launch.reset_onboarding",
                category = "Launch & Popups",
                title = "Reset Onboarding",
                description = "Sets onboarding_completed = false (restart app to trigger)",
                actionLabel = "Reset",
                onClick = {
                    launchVisualsScope.launch {
                        application.dataStore.edit { it[OnboardingCompletedKey] = false }
                        QaEventLog.info("Launch", "Reset onboarding_completed=false")
                    }
                },
            ),
        )
        add(
            QaControlItem.Action(
                id = "launch.retrigger_star",
                category = "Launch & Popups",
                title = "Re-arm Star Dialog",
                description = "Clears has_pressed_star and sets launch_count=99, remind_after=1",
                actionLabel = "Arm",
                onClick = {
                    launchVisualsScope.launch {
                        application.dataStore.edit {
                            it[HasPressedStarKey] = false
                            it[LaunchCountKey] = 99
                            it[RemindAfterKey] = 1
                        }
                        QaEventLog.info("Popup", "Star dialog re-armed for next launch")
                    }
                },
            ),
        )
        add(
            QaControlItem.Action(
                id = "launch.reset_update_remind",
                category = "Launch & Popups",
                title = "Reset Update Remind-Later",
                description = "Clears update_remind_later_timestamp",
                actionLabel = "Reset",
                onClick = {
                    launchVisualsScope.launch {
                        application.dataStore.edit { it[UpdateRemindLaterTimestampKey] = 0L }
                        QaEventLog.info("Popup", "Update remind-later timestamp reset")
                    }
                },
            ),
        )
        add(
            QaControlItem.Action(
                id = "launch.open_app_settings",
                category = "Launch & Popups",
                title = "Open App Permissions (Notif / BT)",
                description = "Opens Android App Info screen to test permission states",
                actionLabel = "Open",
                onClick = {
                    runCatching {
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", application.packageName, null)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        application.startActivity(intent)
                        QaEventLog.info("Launch", "Opened system app settings")
                    }.onFailure {
                        QaEventLog.error("Launch", "Failed opening app settings", it.message)
                    }
                },
            ),
        )
        add(
            QaControlItem.RouteJump(
                id = "launch.jump_changelog",
                category = "Launch & Popups",
                title = "Open Changelog Screen",
                description = "settings/changelog",
                route = "settings/changelog",
            ),
        )
        add(
            QaControlItem.RouteJump(
                id = "launch.jump_account",
                category = "Launch & Popups",
                title = "Open Account / Profile Screen",
                description = "account",
                route = "account",
            ),
        )
        if (BuildConfig.ENABLE_SELF_UPDATE) {
            add(
                QaControlItem.RouteJump(
                    id = "launch.jump_updater",
                    category = "Launch & Popups",
                    title = "Open Browser Update Prompt",
                    description = "settings/update?autostart=0&download=0",
                    route = "settings/update?autostart=0&download=0",
                ),
            )
        }
        // TODO: Direct Profile bottom-sheet re-trigger hook can be wired when a global sheet controller is exposed.
        add(
            QaControlItem.Choice(
                id = "home.state_override",
                category = "Launch & Popups",
                title = "Home State Override",
                description = "QA override key qa.home.state_override (TODO: wire into HomeScreen composer)",
                options = listOf("Normal", "Empty", "Loading", "Error"),
                getValue = { QaOverrides.getChoice("qa.home.state_override", "Normal") },
                setValue = {
                    QaOverrides.setChoice("qa.home.state_override", if (it == "Normal") null else it)
                    QaEventLog.info("Home", "State override -> $it")
                },
            ),
        )
        add(
            QaControlItem.Toggle(
                id = "home.section.hero",
                category = "Launch & Popups",
                title = "Show Home Hero Section",
                description = "QA toggle qa.home.show_hero",
                defaultValue = true,
                getValue = { QaOverrides.getToggle("qa.home.show_hero", true) },
                setValue = { QaOverrides.setToggle("qa.home.show_hero", it) },
            ),
        )
        add(
            QaControlItem.Toggle(
                id = "home.section.quick_picks",
                category = "Launch & Popups",
                title = "Show Quick Picks Section",
                description = "QA toggle qa.home.show_quick_picks",
                defaultValue = true,
                getValue = { QaOverrides.getToggle("qa.home.show_quick_picks", true) },
                setValue = { QaOverrides.setToggle("qa.home.show_quick_picks", it) },
            ),
        )
        add(
            QaControlItem.Toggle(
                id = "home.section.for_you",
                category = "Launch & Popups",
                title = "Show For You Section",
                description = "QA toggle qa.home.show_for_you",
                defaultValue = true,
                getValue = { QaOverrides.getToggle("qa.home.show_for_you", true) },
                setValue = { QaOverrides.setToggle("qa.home.show_for_you", it) },
            ),
        )
        add(
            QaControlItem.Toggle(
                id = "home.section.mini_player",
                category = "Launch & Popups",
                title = "Show Mini-Player",
                description = "QA toggle qa.mini_player.visible",
                defaultValue = true,
                getValue = { QaOverrides.getToggle("qa.mini_player.visible", true) },
                setValue = { QaOverrides.setToggle("qa.mini_player.visible", it) },
            ),
        )

        // ============================================================
        // 3. Lyrics & Visuals
        // ============================================================
        add(
            QaControlItem.Choice(
                id = "lyrics.animation_style",
                category = "Lyrics & Visuals",
                title = "Kinetic Lyrics Mode",
                description = "Writes lyricsAnimationStyle preference",
                options = listOf(
                    LyricsAnimationStyle.TYPE_GARDEN.name,
                    LyricsAnimationStyle.BOOK_HIGHLIGHT.name,
                    LyricsAnimationStyle.APPLE.name,
                    LyricsAnimationStyle.FADE.name,
                ),
                getValue = { QaOverrides.getChoice("qa.lyrics.style", LyricsAnimationStyle.TYPE_GARDEN.name) },
                setValue = { style ->
                    QaOverrides.setChoice("qa.lyrics.style", style)
                    launchVisualsScope.launch {
                        application.dataStore.edit { it[LyricsAnimationStyleKey] = style }
                        QaEventLog.info("Lyrics", "Animation style -> $style")
                    }
                },
            ),
        )
        add(
            QaControlItem.Toggle(
                id = "lyrics.lock_screen",
                category = "Lyrics & Visuals",
                title = "Lock Screen Lyrics",
                description = "Toggles music_lock_screen_enabled preference",
                defaultValue = false,
                getValue = { QaOverrides.getToggle("qa.lyrics.lock_screen", false) },
                setValue = { enabled ->
                    QaOverrides.setToggle("qa.lyrics.lock_screen", enabled)
                    launchVisualsScope.launch {
                        application.dataStore.edit { it[MusicLockScreenEnabledKey] = enabled }
                        QaEventLog.info("Lyrics", "Lock screen lyrics -> $enabled")
                    }
                },
            ),
        )
        add(
            QaControlItem.Probe(
                id = "probe.lyrics_parser",
                category = "Lyrics & Visuals",
                title = "Lyric Parser Probe",
                description = "Tests LrcParser time parsing, LRC sync detection, and TTML detection",
                run = {
                    val start = System.currentTimeMillis()
                    val t = LrcParser.parseTimeMs("01:23.45")
                    val lrcSample = "[00:01.00]Hello Ozone\n[00:04.50]Testing lyrics"
                    val isSynced = LrcParser.isLineSyncedLrc(lrcSample)
                    val syncType = LrcParser.resolveSyncType(lrcSample)
                    val isTtml = LrcParser.isTtml("<tt><body><p begin=\"00:01.00\">Line</p></body></tt>")
                    val ok = t == 83_450L && isSynced && syncType == LyricsSyncType.LINE_SYNCED && isTtml
                    val elapsed = System.currentTimeMillis() - start
                    QaProbeResult(ok, "time=${t}ms, lrc=$isSynced, type=$syncType, ttml=$isTtml", elapsed)
                },
            ),
        )
        add(
            QaControlItem.Action(
                id = "visuals.clear_coil_cache",
                category = "Lyrics & Visuals",
                title = "Clear Coil Image Cache",
                description = "Clears Coil memory and disk artwork caches",
                actionLabel = "Clear",
                onClick = {
                    launchVisualsScope.launch {
                        val loader = SingletonImageLoader.get(application)
                        loader.memoryCache?.clear()
                        loader.diskCache?.clear()
                        QaEventLog.info("Visuals", "Coil memory + disk cache cleared")
                    }
                },
            ),
        )
        add(
            QaControlItem.Toggle(
                id = "visuals.liquid_glass_blur",
                category = "Lyrics & Visuals",
                title = "Liquid Glass Blur Enabled",
                description = "Toggles disableBlur (inverted) & blurNavBar",
                defaultValue = true,
                getValue = { QaOverrides.getToggle("qa.visuals.blur", true) },
                setValue = { enabled ->
                    QaOverrides.setToggle("qa.visuals.blur", enabled)
                    launchVisualsScope.launch {
                        application.dataStore.edit {
                            it[DisableBlurKey] = !enabled
                            it[BlurNavBarKey] = enabled
                        }
                        QaEventLog.info("Visuals", "Liquid glass blur -> $enabled")
                    }
                },
            ),
        )
        add(
            QaControlItem.Toggle(
                id = "visuals.long_text_overflow",
                category = "Lyrics & Visuals",
                title = "Long-Text Overflow Simulator",
                description = "Sets qa.ui.long_text_overflow override flag",
                defaultValue = false,
                getValue = { QaOverrides.getToggle("qa.ui.long_text_overflow", false) },
                setValue = {
                    QaOverrides.setToggle("qa.ui.long_text_overflow", it)
                    QaEventLog.info("Visuals", "Long-text overflow simulator -> $it")
                },
            ),
        )
        // TODO: Bento Merge cover regenerate trigger skipped — no Bento cover class exists in repo yet.
        // TODO: Bottom nav 3-tab vs 4-tab override skipped — Screens.MainScreens only defines 3 tabs (Home, Search, Library).

        // Hydrate persisted toggles asynchronously for accurate initial state
        launchVisualsScope.launch {
            runCatching {
                val prefs = application.dataStore.data.first()
                prefs[LyricsAnimationStyleKey]?.let { QaOverrides.setChoice("qa.lyrics.style", it) }
                prefs[MusicLockScreenEnabledKey]?.let { QaOverrides.setToggle("qa.lyrics.lock_screen", it) }
                prefs[DisableBlurKey]?.let { QaOverrides.setToggle("qa.visuals.blur", !it) }
            }
        }
    }

    QaControlRegistry.registerAll(items)
}
