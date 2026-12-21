/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3Api::class)

package moe.rukamori.archivetune.qa

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.BuildConfig
import moe.rukamori.archivetune.musicrecognition.MusicRecognitionRoute
import moe.rukamori.archivetune.remoteconfig.RemoteAnnouncement
import moe.rukamori.archivetune.remoteconfig.RemoteConfig
import moe.rukamori.archivetune.remoteconfig.RemoteConfigManager
import moe.rukamori.archivetune.remoteconfig.RemoteUpdatePrompt
import moe.rukamori.archivetune.ui.screens.Screens
import moe.rukamori.archivetune.ui.screens.settings.AppearanceContract
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

// Exact OLED console palette tokens
private object QaColors {
    val Base = Color(0xFF050507)
    val Elevated = Color(0xFF13171F)
    val Sheet = Color(0xFF10141B)
    val Hairline = Color(0xFF232A36)
    val Accent = Color(0xFF1E90E8)
    val Live = Color(0xFF10B981)
    val Error = Color(0xFFEF4444)
    val Warn = Color(0xFFF59E0B)
    val TextPrimary = Color(0xFFF2F6FA)
    val TextSecondary = Color(0xFF8A99AA)
}

private const val CRASH_FILE_NAME = "qa_last_crash.txt"
private const val MAX_CRASH_CHARS = 16_384

private val qaInitialized = AtomicBoolean(false)
private val qaScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

private enum class QaSheetTab(val label: String) {
    ALL("All"),
    PROBES("R8 Probes"),
    ROUTES("Routes"),
    CONFIG("Config"),
    LOGS("Logs"),
}

fun initQaPanel(application: Application) {
    if (!qaInitialized.compareAndSet(false, true)) return

    // Load previous session crash if present
    readPersistedCrash(application)?.let { savedCrash ->
        QaOverrides.setLastCrashReport(savedCrash)
        QaEventLog.crash("CrashCatcher", "Recovered crash from previous session", savedCrash)
    }

    // Chain uncaught exception handler without breaking existing crash UI
    installCrashCatcher(application)

    // Load cached RemoteConfig immediately (read-only local file, silent on miss)
    RemoteConfigManager.loadCached(application)

    // Register starter controls, probes, and static route jumps
    registerCoreControls(application)
    registerLaunchAndVisualControls(application)
    registerAudioDspControls(application)
    registerNetworkAndStorageControls(application)
    registerSocialAndTogetherControls(application)

    QaEventLog.info(
        "QaPanel",
        "r8Qa console ready (${BuildConfig.VERSION_NAME}, ${application.packageName})",
    )
}

private fun installCrashCatcher(application: Application) {
    val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
        try {
            val report = formatCrashReport(thread, throwable)
            QaOverrides.setLastCrashReport(report)
            QaEventLog.crash(
                tag = "Uncaught",
                message = "${throwable.message ?: "Uncaught exception"} on ${thread.name}",
                detail = report,
            )
            persistCrash(application, report)
        } catch (_: Throwable) {
            // Never interfere with upstream crash handling
        } finally {
            previousHandler?.uncaughtException(thread, throwable)
        }
    }
}

private fun formatCrashReport(thread: Thread, throwable: Throwable): String {
    val sw = StringWriter()
    val pw = PrintWriter(sw)
    throwable.printStackTrace(pw)
    val stack = sw.toString().take(MAX_CRASH_CHARS)
    val stamp = formatTimestamp(System.currentTimeMillis())
    return buildString {
        appendLine("Time: $stamp")
        appendLine("Thread: ${thread.name}")
        appendLine("App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) / ${BuildConfig.BUILD_TYPE}")
        appendLine("Device: SDK ${Build.VERSION.SDK_INT} / ${Build.SUPPORTED_ABIS.joinToString()}")
        appendLine()
        append(stack)
    }
}

private fun persistCrash(context: Context, report: String) {
    runCatching {
        File(context.filesDir, CRASH_FILE_NAME).writeText(report, Charsets.UTF_8)
    }
}

private fun readPersistedCrash(context: Context): String? =
    runCatching {
        val file = File(context.filesDir, CRASH_FILE_NAME)
        if (file.isFile && file.length() > 0L) file.readText(Charsets.UTF_8).take(MAX_CRASH_CHARS) else null
    }.getOrNull()

private fun clearPersistedCrash(context: Context) {
    runCatching { File(context.filesDir, CRASH_FILE_NAME).delete() }
    QaOverrides.setLastCrashReport(null)
}

private fun registerCoreControls(application: Application) {
    val items = buildList<QaControlItem> {
        // --- Readouts ---
        add(
            QaControlItem.Readout(
                id = "info.build",
                category = "Build & RemoteConfig",
                title = "Build Identity",
                description = "Variant, version, and package name",
                value = { "${BuildConfig.BUILD_TYPE} · ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · ${application.packageName}" },
            ),
        )
        add(
            QaControlItem.Readout(
                id = "rc.source",
                category = "Build & RemoteConfig",
                title = "RemoteConfig Source",
                description = "Active source and fetch status",
                value = {
                    val s = RemoteConfigManager.state.value
                    "${RemoteConfigManager.effectiveSource.name} · v${RemoteConfigManager.effectiveConfig.schemaVersion} · ${s.lastStatus}"
                },
            ),
        )
        add(
            QaControlItem.Readout(
                id = "rc.announcement",
                category = "Build & RemoteConfig",
                title = "Effective Announcement",
                description = "Whether announcement is active",
                value = {
                    val ann = RemoteConfigManager.effectiveConfig.announcement
                    if (ann.enabled) "ON: ${ann.title.ifBlank { "(untitled)" }}" else "OFF"
                },
            ),
        )
        add(
            QaControlItem.Readout(
                id = "rc.update_prompt",
                category = "Build & RemoteConfig",
                title = "Effective Update Prompt",
                description = "Whether update prompt is active",
                value = {
                    val up = RemoteConfigManager.effectiveConfig.updatePrompt
                    if (up.enabled) "ON (min=${up.minVersionCode}, latest=${up.latestVersionName})" else "OFF"
                },
            ),
        )

        // --- RemoteConfig Overrides ---
        add(
            QaControlItem.Toggle(
                id = "rc.override.announcement",
                category = "RemoteConfig Overrides",
                title = "Force QA Announcement",
                description = "Overrides announcement.enabled in-memory (r8Qa only)",
                defaultValue = false,
                getValue = { QaOverrides.remoteConfigOverride.value?.announcement?.enabled == true },
                setValue = { enabled ->
                    val base = QaOverrides.remoteConfigOverride.value ?: RemoteConfigManager.state.value.config
                    val updated = base.copy(
                        announcement = if (enabled) {
                            RemoteAnnouncement(
                                enabled = true,
                                id = "qa-preview",
                                title = "QA Announcement Preview",
                                message = "In-memory override active inside r8Qa.",
                                dismissible = true,
                            )
                        } else {
                            base.announcement.copy(enabled = false)
                        },
                    )
                    QaOverrides.setRemoteConfigOverride(if (enabled || updated.updatePrompt.enabled) updated else null)
                    QaEventLog.info("RemoteConfig", "QA announcement override -> $enabled")
                },
            ),
        )
        add(
            QaControlItem.Toggle(
                id = "rc.override.update",
                category = "RemoteConfig Overrides",
                title = "Force QA Update Prompt",
                description = "Overrides updatePrompt.enabled in-memory (r8Qa only)",
                defaultValue = false,
                getValue = { QaOverrides.remoteConfigOverride.value?.updatePrompt?.enabled == true },
                setValue = { enabled ->
                    val base = QaOverrides.remoteConfigOverride.value ?: RemoteConfigManager.state.value.config
                    val updated = base.copy(
                        updatePrompt = if (enabled) {
                            RemoteUpdatePrompt(
                                enabled = true,
                                minVersionCode = BuildConfig.VERSION_CODE + 1,
                                latestVersionName = "9.9.9-qa",
                                message = "Simulated update prompt from r8Qa console.",
                                forceUpdate = false,
                            )
                        } else {
                            base.updatePrompt.copy(enabled = false)
                        },
                    )
                    QaOverrides.setRemoteConfigOverride(if (enabled || updated.announcement.enabled) updated else null)
                    QaEventLog.info("RemoteConfig", "QA update prompt override -> $enabled")
                },
            ),
        )

        // --- Actions ---
        add(
            QaControlItem.Action(
                id = "rc.action.refresh",
                category = "Actions",
                title = "Fetch RemoteConfig Now",
                description = "Read-only GET (5s timeout, bypasses interval)",
                actionLabel = "Fetch",
                onClick = {
                    qaScope.launch {
                        val state = RemoteConfigManager.refreshIfEnabled(application, force = true)
                        QaOverrides.bumpRevision()
                        QaEventLog.info("RemoteConfig", "Manual fetch -> ${state.lastStatus} (${state.source.name})")
                    }
                },
            ),
        )
        add(
            QaControlItem.Action(
                id = "rc.action.clear_cache",
                category = "Actions",
                title = "Clear RemoteConfig Cache",
                description = "Delete local cached JSON and revert to defaults",
                actionLabel = "Clear",
                onClick = {
                    RemoteConfigManager.clearCache(application)
                    QaOverrides.bumpRevision()
                    QaEventLog.info("RemoteConfig", "Cache cleared")
                },
            ),
        )
        add(
            QaControlItem.Action(
                id = "qa.action.reset_overrides",
                category = "Actions",
                title = "Reset All QA Overrides",
                description = "Clear all in-memory toggles, sliders, choices, and RemoteConfig overrides",
                actionLabel = "Reset",
                onClick = { QaOverrides.resetAll() },
            ),
        )

        // --- R8 Probes (no reflection) ---
        add(
            QaControlItem.Probe(
                id = "probe.remoteconfig_json_roundtrip",
                category = "R8 Probes",
                title = "RemoteConfig JSON Roundtrip",
                description = "Encode/decode RemoteConfig DTOs and verify unknown-key tolerance under R8",
                run = {
                    val start = System.currentTimeMillis()
                    val result = RemoteConfigManager.runRoundtripSelfTest()
                    val elapsed = System.currentTimeMillis() - start
                    result.fold(
                        onSuccess = { msg -> QaProbeResult(true, msg, elapsed) },
                        onFailure = { err -> QaProbeResult(false, err.message ?: "Serialization failure", elapsed) },
                    )
                },
            ),
        )
        add(
            QaControlItem.Probe(
                id = "probe.remoteconfig_defaults",
                category = "R8 Probes",
                title = "RemoteConfig Bundled Defaults",
                description = "Verifies safe defaults: announcements/update off, killSwitches on",
                run = {
                    val start = System.currentTimeMillis()
                    val cfg = RemoteConfig.DEFAULT
                    val ks = cfg.killSwitches
                    val allKillSwitchesOn = ks.remoteConfigFetchEnabled &&
                        ks.musicTogetherEnabled &&
                        ks.lyricsEnhancementsEnabled &&
                        ks.canvasArtworkEnabled &&
                        ks.internetRadioEnabled &&
                        ks.inAppUpdatePromptEnabled
                    val safe = cfg.schemaVersion >= 1 &&
                        !cfg.announcement.enabled &&
                        !cfg.updatePrompt.enabled &&
                        allKillSwitchesOn
                    val elapsed = System.currentTimeMillis() - start
                    if (safe) {
                        QaProbeResult(true, "schema v${cfg.schemaVersion}, safe defaults verified", elapsed)
                    } else {
                        QaProbeResult(false, "Default invariant violated", elapsed)
                    }
                },
            ),
        )
        add(
            QaControlItem.Probe(
                id = "probe.event_log_ring",
                category = "R8 Probes",
                title = "QaEventLog Ring Buffer",
                description = "Verifies in-memory log write/snapshot and max capacity invariant",
                run = {
                    val start = System.currentTimeMillis()
                    QaEventLog.debug("Probe", "Ring buffer ping")
                    val snap = QaEventLog.snapshot()
                    val elapsed = System.currentTimeMillis() - start
                    val ok = snap.size in 1..QaEventLog.MAX_ENTRIES
                    QaProbeResult(ok, "size=${snap.size}/${QaEventLog.MAX_ENTRIES}", elapsed)
                },
            ),
        )
        add(
            QaControlItem.Probe(
                id = "probe.overrides_state",
                category = "R8 Probes",
                title = "QaOverrides Container",
                description = "Tests toggle/slider/choice roundtrip without touching DataStore",
                run = {
                    val start = System.currentTimeMillis()
                    val k = "__probe_tmp__"
                    QaOverrides.setToggle(k, true)
                    QaOverrides.setSlider(k, 0.75f)
                    QaOverrides.setChoice(k, "beta")
                    val ok = QaOverrides.getToggle(k, false) &&
                        QaOverrides.getSlider(k, 0f) == 0.75f &&
                        QaOverrides.getChoice(k, "") == "beta"
                    QaOverrides.setToggle(k, null)
                    QaOverrides.setSlider(k, null)
                    QaOverrides.setChoice(k, null)
                    val elapsed = System.currentTimeMillis() - start
                    QaProbeResult(ok, if (ok) "toggle/slider/choice verified" else "mismatch", elapsed)
                },
            ),
        )
        add(
            QaControlItem.Probe(
                id = "probe.r8qa_identity",
                category = "R8 Probes",
                title = "r8Qa Side-by-Side Identity",
                description = "Confirms QA_PANEL_ENABLED=true and .qa package suffix",
                run = {
                    val start = System.currentTimeMillis()
                    val pkg = application.packageName
                    val ok = BuildConfig.QA_PANEL_ENABLED && pkg.endsWith(".qa")
                    val elapsed = System.currentTimeMillis() - start
                    QaProbeResult(ok, "pkg=$pkg, enabled=${BuildConfig.QA_PANEL_ENABLED}", elapsed)
                },
            ),
        )
        add(
            QaControlItem.Probe(
                id = "probe.cache_dir",
                category = "R8 Probes",
                title = "Cache Dir Writable",
                description = "Verifies private cache dir write/read/delete for RemoteConfig cache",
                run = {
                    val start = System.currentTimeMillis()
                    val tmp = File(application.cacheDir, ".qa_probe_rw")
                    val ok = runCatching {
                        tmp.writeText("ok", Charsets.UTF_8)
                        val match = tmp.readText(Charsets.UTF_8) == "ok"
                        tmp.delete()
                        match
                    }.getOrDefault(false)
                    val elapsed = System.currentTimeMillis() - start
                    QaProbeResult(ok, if (ok) "read/write/delete ok" else "failed", elapsed)
                },
            ),
        )

        // --- Static Route Jumps ---
        val routes = buildList {
            add(Triple("Core", "Home", Screens.Home.route))
            add(Triple("Core", "Search", Screens.Search.route))
            add(Triple("Core", "Library", Screens.Library.route))
            add(Triple("Core", "Mood & Genres", Screens.MoodAndGenres.route))
            add(Triple("Core", "Local Songs", "local_songs"))
            add(Triple("Core", "History", "history"))
            add(Triple("Core", "Stats", "stats"))
            add(Triple("Core", "News", "news"))
            add(Triple("Core", "Music Recognition", MusicRecognitionRoute))
            add(Triple("Core", "Internet Radio", "internet_radio"))
            add(Triple("Core", "Account", "account"))
            add(Triple("Core", "New Release", "new_release"))
            add(Triple("Core", "Charts", "charts_screen"))
            add(Triple("Core", "Spotify Liked Songs", "spotify_liked_songs"))
            add(Triple("Core", "Subsonic Library", "subsonic_library"))

            add(Triple("Settings", "Settings Root", "settings"))
            add(Triple("Settings", "Account Settings", "settings/account"))
            add(Triple("Settings", "Hidden Playlists", "settings/hidden_playlists"))
            add(Triple("Settings", "Appearance", "settings/appearance"))
            add(Triple("Settings", "Canvas Settings", AppearanceContract.CANVAS_ROUTE))
            add(Triple("Settings", "App Icon", "settings/appearance/icon"))
            add(Triple("Settings", "Palette Picker", "settings/appearance/palette_picker"))
            add(Triple("Settings", "Theme Creator", "settings/appearance/theme_creator"))
            add(Triple("Settings", "Content", "settings/content"))
            add(Triple("Settings", "Personalization", "settings/personalization"))
            add(Triple("Settings", "Player", "settings/player"))
            add(Triple("Settings", "Lyrics", "settings/lyrics"))
            add(Triple("Settings", "Lock Screen Lyrics", "settings/lyrics/lock_screen"))
            add(Triple("Settings", "Internet", "settings/internet"))
            add(Triple("Settings", "Storage", "settings/storage"))
            add(Triple("Settings", "Privacy", "settings/privacy"))
            add(Triple("Settings", "Backup & Restore", "settings/backup_restore"))
            add(Triple("Settings", "Discord", "settings/discord"))
            add(Triple("Settings", "Discord Experimental", "settings/discord/experimental"))
            add(Triple("Settings", "Integrations", "settings/integration"))
            add(Triple("Settings", "AI Integration", "settings/ai_integration"))
            add(Triple("Settings", "External Sources", "settings/external_sources"))
            add(Triple("Settings", "Music Together", "settings/music_together"))
            add(Triple("Settings", "Last.fm", "settings/lastfm"))
            add(Triple("Settings", "Debug / Misc", "settings/misc"))
            add(Triple("Settings", "Spatial Audio", "settings/spatial_audio"))
            add(Triple("Settings", "Dual Play Debug", "settings/dual_play_debug"))
            add(Triple("Settings", "About", "settings/about"))
            add(Triple("Settings", "PO Token", "settings/po_token"))
            if (BuildConfig.ENABLE_SELF_UPDATE) {
                add(Triple("Settings", "Updater", "settings/update?autostart=0&download=0"))
            }
        }
        for ((group, label, route) in routes) {
            add(
                QaControlItem.RouteJump(
                    id = "route.$route",
                    category = "Routes · $group",
                    title = label,
                    description = route,
                    route = route,
                ),
            )
        }
    }

    QaControlRegistry.registerAll(items)
}

@Composable
fun QaPanelOverlay(navController: NavHostController) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val hasErrorOrCrash by QaEventLog.hasErrorOrCrash.collectAsStateWithLifecycle()
    val probeResults = remember { mutableStateMapOf<String, QaProbeResult>() }
    val hasProbeFailure = probeResults.values.any { !it.passed }
    val statusColor by animateColorAsState(
        targetValue = if (hasErrorOrCrash || hasProbeFailure) QaColors.Error else QaColors.Live,
        label = "qaStatusDot",
    )

    var showSheet by remember { mutableStateOf(false) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val maxWidthPx = with(density) { maxWidth.toPx() }
        val maxHeightPx = with(density) { maxHeight.toPx() }
        val pillWidthPx = with(density) { 86.dp.toPx() }
        val pillHeightPx = with(density) { 36.dp.toPx() }
        val edgeMarginPx = with(density) { 8.dp.toPx() }
        val topSafePx = with(density) { 72.dp.toPx() }
        val bottomSafePx = with(density) { 120.dp.toPx() }

        var offsetX by remember { mutableFloatStateOf(-1f) }
        var offsetY by remember { mutableFloatStateOf(-1f) }

        LaunchedEffect(maxWidthPx, maxHeightPx) {
            if (offsetX < 0f || offsetY < 0f) {
                offsetX = (maxWidthPx - pillWidthPx - edgeMarginPx).coerceAtLeast(edgeMarginPx)
                offsetY = (maxHeightPx * 0.72f).coerceIn(topSafePx, (maxHeightPx - pillHeightPx - bottomSafePx).coerceAtLeast(topSafePx))
            }
        }

        val clampedX = offsetX.coerceIn(edgeMarginPx, (maxWidthPx - pillWidthPx - edgeMarginPx).coerceAtLeast(edgeMarginPx))
        val clampedY = offsetY.coerceIn(topSafePx, (maxHeightPx - pillHeightPx - bottomSafePx).coerceAtLeast(topSafePx))

        Surface(
            modifier = Modifier
                .offset { IntOffset(clampedX.roundToInt(), clampedY.roundToInt()) }
                .size(width = 86.dp, height = 36.dp)
                .pointerInput(maxWidthPx, maxHeightPx) {
                    detectDragGestures(
                        onDragEnd = {
                            val mid = (maxWidthPx - pillWidthPx) / 2f
                            offsetX = if (offsetX < mid) {
                                edgeMarginPx
                            } else {
                                (maxWidthPx - pillWidthPx - edgeMarginPx).coerceAtLeast(edgeMarginPx)
                            }
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            offsetX = (offsetX + dragAmount.x).coerceIn(
                                edgeMarginPx,
                                (maxWidthPx - pillWidthPx - edgeMarginPx).coerceAtLeast(edgeMarginPx),
                            )
                            offsetY = (offsetY + dragAmount.y).coerceIn(
                                topSafePx,
                                (maxHeightPx - pillHeightPx - bottomSafePx).coerceAtLeast(topSafePx),
                            )
                        },
                    )
                }
                .clip(RoundedCornerShape(18.dp))
                .clickable { showSheet = true },
            shape = RoundedCornerShape(18.dp),
            color = QaColors.Base.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, QaColors.Hairline),
            shadowElevation = 6.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(statusColor),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "QA",
                    color = QaColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 0.8.sp,
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "R8",
                    color = QaColors.Accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }

    if (showSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSheet = false },
            sheetState = sheetState,
            containerColor = QaColors.Sheet,
            contentColor = QaColors.TextPrimary,
            dragHandle = {
                Box(
                    modifier = Modifier
                        .padding(vertical = 10.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(QaColors.Hairline),
                )
            },
        ) {
            QaConsoleSheetContent(
                context = context,
                navController = navController,
                probeResults = probeResults,
                onRunProbe = { probe ->
                    scope.launch {
                        probeResults[probe.id] = executeProbeSafely(probe)
                    }
                },
                onRunAllProbes = { probes ->
                    scope.launch {
                        for (probe in probes) {
                            probeResults[probe.id] = executeProbeSafely(probe)
                        }
                    }
                },
                onNavigate = { route ->
                    val ok = runCatching {
                        navController.navigate(route) { launchSingleTop = true }
                    }.onFailure { err ->
                        QaEventLog.error("Routes", "Failed navigating to '$route'", err.message)
                        Toast.makeText(context, "Route failed: ${err.message}", Toast.LENGTH_SHORT).show()
                    }.isSuccess
                    if (ok) {
                        QaEventLog.info("Routes", "Jumped to $route")
                        showSheet = false
                    }
                },
                onClose = { showSheet = false },
            )
        }
    }
}

private suspend fun executeProbeSafely(probe: QaControlItem.Probe): QaProbeResult {
    val start = System.currentTimeMillis()
    return try {
        val res = probe.run()
        QaEventLog.log(
            level = if (res.passed) QaLogLevel.INFO else QaLogLevel.ERROR,
            tag = "Probe",
            message = "${if (res.passed) "PASS" else "FAIL"} ${probe.title}: ${res.summary} (${res.durationMs}ms)",
        )
        res
    } catch (t: Throwable) {
        val elapsed = System.currentTimeMillis() - start
        val msg = t.message?.takeIf { it.isNotBlank() } ?: "Throwable caught"
        QaEventLog.error("Probe", "FAIL ${probe.title}: $msg (${elapsed}ms)")
        QaProbeResult(passed = false, summary = msg, durationMs = elapsed)
    }
}

@Composable
private fun QaConsoleSheetContent(
    context: Context,
    navController: NavHostController,
    probeResults: Map<String, QaProbeResult>,
    onRunProbe: (QaControlItem.Probe) -> Unit,
    onRunAllProbes: (List<QaControlItem.Probe>) -> Unit,
    onNavigate: (String) -> Unit,
    onClose: () -> Unit,
) {
    val allItems by QaControlRegistry.items.collectAsStateWithLifecycle()
    val logEntries by QaEventLog.entries.collectAsStateWithLifecycle()
    val lastCrash by QaOverrides.lastCrashReport.collectAsStateWithLifecycle()
    val revision by QaOverrides.revision.collectAsStateWithLifecycle()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: "(none)"

    var selectedTabIndex by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.86f)
            .background(QaColors.Sheet),
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(if (lastCrash != null || probeResults.values.any { !it.passed }) QaColors.Error else QaColors.Live),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "OZONE QA",
                color = QaColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            )
            Spacer(Modifier.width(8.dp))
            QaBadge(text = "R8", color = QaColors.Accent)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onClose) {
                Text("Close", color = QaColors.TextSecondary, fontSize = 13.sp)
            }
        }

        Text(
            text = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · route: $currentRoute · rev:$revision",
            color = QaColors.TextSecondary,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        Spacer(Modifier.height(10.dp))

        // Tab Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QaSheetTab.entries.forEachIndexed { index, tab ->
                val selected = selectedTabIndex == index
                val count = when (tab) {
                    QaSheetTab.ALL -> allItems.size
                    QaSheetTab.PROBES -> allItems.count { it is QaControlItem.Probe }
                    QaSheetTab.ROUTES -> allItems.count { it is QaControlItem.RouteJump }
                    QaSheetTab.CONFIG -> 6
                    QaSheetTab.LOGS -> logEntries.size
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) QaColors.Accent.copy(alpha = 0.18f) else QaColors.Elevated,
                    border = BorderStroke(1.dp, if (selected) QaColors.Accent else QaColors.Hairline),
                    modifier = Modifier.clickable { selectedTabIndex = index },
                ) {
                    Text(
                        text = "${tab.label} ($count)",
                        color = if (selected) QaColors.TextPrimary else QaColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = QaColors.Hairline, thickness = 1.dp)

        when (QaSheetTab.entries[selectedTabIndex]) {
            QaSheetTab.ALL -> AllControlsTab(
                context = context,
                items = allItems,
                searchQuery = searchQuery,
                onSearchChange = { searchQuery = it },
                probeResults = probeResults,
                onRunProbe = onRunProbe,
                onNavigate = onNavigate,
                revision = revision,
            )

            QaSheetTab.PROBES -> ProbesTab(
                probes = allItems.filterIsInstance<QaControlItem.Probe>(),
                probeResults = probeResults,
                onRunProbe = onRunProbe,
                onRunAll = onRunAllProbes,
            )

            QaSheetTab.ROUTES -> RoutesTab(
                routes = allItems.filterIsInstance<QaControlItem.RouteJump>(),
                currentRoute = currentRoute,
                searchQuery = searchQuery,
                onSearchChange = { searchQuery = it },
                onNavigate = onNavigate,
            )

            QaSheetTab.CONFIG -> RemoteConfigTab(
                context = context,
                revision = revision,
            )

            QaSheetTab.LOGS -> LogsTab(
                context = context,
                entries = logEntries,
                lastCrash = lastCrash,
                probeResults = probeResults,
                currentRoute = currentRoute,
                onClearLogs = { QaEventLog.clear() },
                onClearCrash = { clearPersistedCrash(context) },
            )
        }
    }
}

@Composable
private fun QaSearchField(
    query: String,
    placeholder: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(QaColors.Base)
            .border(1.dp, QaColors.Hairline, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    text = placeholder,
                    color = QaColors.TextSecondary,
                    fontSize = 13.sp,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = QaColors.TextPrimary,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                ),
                cursorBrush = SolidColor(QaColors.Accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Text(
                text = "Clear",
                color = QaColors.Accent,
                fontSize = 12.sp,
                modifier = Modifier
                    .clickable { onQueryChange("") }
                    .padding(start = 8.dp),
            )
        }
    }
}

@Composable
private fun AllControlsTab(
    context: Context,
    items: List<QaControlItem>,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    probeResults: Map<String, QaProbeResult>,
    onRunProbe: (QaControlItem.Probe) -> Unit,
    onNavigate: (String) -> Unit,
    revision: Int,
) {
    val filtered = remember(items, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) {
            items
        } else {
            items.filter { item ->
                item.title.lowercase(Locale.ROOT).contains(q) ||
                    item.description.lowercase(Locale.ROOT).contains(q) ||
                    item.category.lowercase(Locale.ROOT).contains(q) ||
                    item.id.lowercase(Locale.ROOT).contains(q)
            }
        }
    }
    val grouped = remember(filtered) { filtered.groupBy { it.category } }

    Column(modifier = Modifier.fillMaxSize()) {
        // Built-in 1-tap Presets bar + Clipboard Export/Import
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BuiltInQaPreset.entries.forEach { preset ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = QaColors.Elevated,
                    border = BorderStroke(1.dp, QaColors.Hairline),
                    modifier = Modifier.clickable {
                        QaPresetCodec.applyPreset(preset.payload)
                        Toast.makeText(context, "Preset: ${preset.label}", Toast.LENGTH_SHORT).show()
                    },
                ) {
                    Text(
                        text = preset.label,
                        color = QaColors.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = QaColors.Accent.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, QaColors.Accent),
                modifier = Modifier.clickable {
                    val json = runCatching { QaPresetCodec.exportCurrentJson() }.getOrElse { "{}" }
                    copyToClipboard(context, "Ozone QA Preset", json)
                    Toast.makeText(context, "Overrides JSON copied", Toast.LENGTH_SHORT).show()
                },
            ) {
                Text(
                    text = "Export JSON",
                    color = QaColors.Accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = QaColors.Elevated,
                border = BorderStroke(1.dp, QaColors.Accent.copy(alpha = 0.6f)),
                modifier = Modifier.clickable {
                    val text = readFromClipboard(context).orEmpty()
                    QaPresetCodec.importFromJson(text)
                        .onSuccess {
                            Toast.makeText(context, "Imported '${it.name}'", Toast.LENGTH_SHORT).show()
                        }
                        .onFailure {
                            QaEventLog.error("Presets", "Import failed", it.message)
                            Toast.makeText(context, "Import failed: ${it.message}", Toast.LENGTH_SHORT).show()
                        }
                },
            ) {
                Text(
                    text = "Import JSON",
                    color = QaColors.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }

        QaSearchField(
            query = searchQuery,
            placeholder = "Search controls, probes, routes...",
            onQueryChange = onSearchChange,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (grouped.isEmpty()) {
                item {
                    Text(
                        text = "No matching QA controls.",
                        color = QaColors.TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            }
            grouped.forEach { (category, groupItems) ->
                item(key = "cat.$category") {
                    Text(
                        text = category.uppercase(Locale.ROOT),
                        color = QaColors.Accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.8.sp,
                        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                    )
                }
                items(groupItems, key = { it.id }) { item ->
                    QaControlCard(
                        item = item,
                        probeResult = probeResults[item.id],
                        onRunProbe = onRunProbe,
                        onNavigate = onNavigate,
                        revision = revision,
                    )
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun QaControlCard(
    item: QaControlItem,
    probeResult: QaProbeResult?,
    onRunProbe: (QaControlItem.Probe) -> Unit,
    onNavigate: (String) -> Unit,
    revision: Int,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = QaColors.Elevated,
        border = BorderStroke(1.dp, QaColors.Hairline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        when (item) {
            is QaControlItem.Toggle -> {
                var checked by remember(item.id, revision) { mutableStateOf(runCatching { item.getValue() }.getOrDefault(item.defaultValue)) }
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.title, color = QaColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        if (item.description.isNotBlank()) {
                            Text(item.description, color = QaColors.TextSecondary, fontSize = 12.sp)
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(
                        checked = checked,
                        onCheckedChange = { next ->
                            checked = next
                            runCatching { item.setValue(next) }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = QaColors.TextPrimary,
                            checkedTrackColor = QaColors.Accent,
                            uncheckedTrackColor = QaColors.Base,
                            uncheckedBorderColor = QaColors.Hairline,
                        ),
                    )
                }
            }

            is QaControlItem.Slider -> {
                var value by remember(item.id, revision) {
                    mutableFloatStateOf(runCatching { item.getValue() }.getOrDefault(item.valueRange.start))
                }
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(item.title, color = QaColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        Text(item.format(value), color = QaColors.Accent, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                    if (item.description.isNotBlank()) {
                        Text(item.description, color = QaColors.TextSecondary, fontSize = 12.sp)
                    }
                    Slider(
                        value = value,
                        onValueChange = {
                            value = it
                            runCatching { item.setValue(it) }
                        },
                        valueRange = item.valueRange,
                        steps = item.steps,
                        colors = SliderDefaults.colors(
                            thumbColor = QaColors.Accent,
                            activeTrackColor = QaColors.Accent,
                            inactiveTrackColor = QaColors.Hairline,
                        ),
                    )
                }
            }

            is QaControlItem.Choice -> {
                var selected by remember(item.id, revision) {
                    mutableStateOf(runCatching { item.getValue() }.getOrDefault(item.options.firstOrNull().orEmpty()))
                }
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(item.title, color = QaColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    if (item.description.isNotBlank()) {
                        Text(item.description, color = QaColors.TextSecondary, fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        item.options.forEach { option ->
                            val isSel = option == selected
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isSel) QaColors.Accent.copy(alpha = 0.22f) else QaColors.Base,
                                border = BorderStroke(1.dp, if (isSel) QaColors.Accent else QaColors.Hairline),
                                modifier = Modifier.clickable {
                                    selected = option
                                    runCatching { item.setValue(option) }
                                },
                            ) {
                                Text(
                                    text = option,
                                    color = if (isSel) QaColors.TextPrimary else QaColors.TextSecondary,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
            }

            is QaControlItem.Action -> {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.title, color = QaColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        if (item.description.isNotBlank()) {
                            Text(item.description, color = QaColors.TextSecondary, fontSize = 12.sp)
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    OutlinedButton(
                        onClick = {
                            runCatching { item.onClick() }
                                .onFailure { QaEventLog.error("Action", "${item.title} failed", it.message) }
                        },
                        border = BorderStroke(1.dp, QaColors.Accent),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = QaColors.Accent),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Text(item.actionLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            is QaControlItem.Probe -> {
                ProbeCardBody(probe = item, result = probeResult, onRun = { onRunProbe(item) })
            }

            is QaControlItem.Readout -> {
                val readoutValue = remember(item.id, revision) {
                    runCatching { item.value() }.getOrElse { "error: ${it.message}" }
                }
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(item.title, color = QaColors.TextSecondary, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    Spacer(Modifier.height(2.dp))
                    Text(readoutValue, color = QaColors.TextPrimary, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                }
            }

            is QaControlItem.RouteJump -> {
                Row(
                    modifier = Modifier
                        .clickable { onNavigate(item.route) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.title, color = QaColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(item.route, color = QaColors.TextSecondary, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    }
                    QaBadge(text = "JUMP", color = QaColors.Accent)
                }
            }
        }
    }
}

@Composable
private fun ProbesTab(
    probes: List<QaControlItem.Probe>,
    probeResults: Map<String, QaProbeResult>,
    onRunProbe: (QaControlItem.Probe) -> Unit,
    onRunAll: (List<QaControlItem.Probe>) -> Unit,
) {
    val passCount = probes.count { probeResults[it.id]?.passed == true }
    val failCount = probes.count { probeResults[it.id]?.passed == false }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Pass: $passCount · Fail: $failCount · Total: ${probes.size}",
                    color = QaColors.TextPrimary,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                )
                Text(
                    text = "Runs safely inside try/catch (no reflection)",
                    color = QaColors.TextSecondary,
                    fontSize = 11.sp,
                )
            }
            Button(
                onClick = { onRunAll(probes) },
                colors = ButtonDefaults.buttonColors(containerColor = QaColors.Accent, contentColor = QaColors.TextPrimary),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text("Run All", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(probes, key = { it.id }) { probe ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = QaColors.Elevated,
                    border = BorderStroke(
                        1.dp,
                        when (probeResults[probe.id]?.passed) {
                            true -> QaColors.Live.copy(alpha = 0.55f)
                            false -> QaColors.Error.copy(alpha = 0.7f)
                            null -> QaColors.Hairline
                        },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ProbeCardBody(
                        probe = probe,
                        result = probeResults[probe.id],
                        onRun = { onRunProbe(probe) },
                    )
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun ProbeCardBody(
    probe: QaControlItem.Probe,
    result: QaProbeResult?,
    onRun: () -> Unit,
) {
    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(probe.title, color = QaColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                if (probe.description.isNotBlank()) {
                    Text(probe.description, color = QaColors.TextSecondary, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.width(8.dp))
            if (result != null) {
                QaBadge(
                    text = if (result.passed) "PASS" else "FAIL",
                    color = if (result.passed) QaColors.Live else QaColors.Error,
                )
                Spacer(Modifier.width(6.dp))
            }
            OutlinedButton(
                onClick = onRun,
                border = BorderStroke(1.dp, QaColors.Hairline),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = QaColors.TextPrimary),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text("Run", fontSize = 11.sp)
            }
        }
        if (result != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "${result.summary} · ${result.durationMs}ms",
                color = if (result.passed) QaColors.Live else QaColors.Error,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

@Composable
private fun RoutesTab(
    routes: List<QaControlItem.RouteJump>,
    currentRoute: String,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onNavigate: (String) -> Unit,
) {
    val filtered = remember(routes, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) {
            routes
        } else {
            routes.filter {
                it.title.lowercase(Locale.ROOT).contains(q) || it.route.lowercase(Locale.ROOT).contains(q)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        QaSearchField(
            query = searchQuery,
            placeholder = "Filter routes...",
            onQueryChange = onSearchChange,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(filtered, key = { it.id }) { item ->
                val isCurrent = item.route == currentRoute
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isCurrent) QaColors.Accent.copy(alpha = 0.14f) else QaColors.Elevated,
                    border = BorderStroke(1.dp, if (isCurrent) QaColors.Accent else QaColors.Hairline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onNavigate(item.route) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.title, color = QaColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text(item.route, color = QaColors.TextSecondary, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        }
                        QaBadge(
                            text = if (isCurrent) "HERE" else "GO",
                            color = if (isCurrent) QaColors.Live else QaColors.Accent,
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun LogsTab(
    context: Context,
    entries: List<QaLogEntry>,
    lastCrash: String?,
    probeResults: Map<String, QaProbeResult>,
    currentRoute: String,
    onClearLogs: () -> Unit,
    onClearCrash: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = {
                    val report = buildDiagnosticReport(
                        context = context,
                        currentRoute = currentRoute,
                        probeResults = probeResults,
                        entries = entries,
                        lastCrash = lastCrash,
                    )
                    copyToClipboard(context, "Ozone QA Report", report)
                    Toast.makeText(context, "Diagnostic report copied", Toast.LENGTH_SHORT).show()
                },
                colors = ButtonDefaults.buttonColors(containerColor = QaColors.Accent, contentColor = QaColors.TextPrimary),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text("Copy Diagnostic Report", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = onClearLogs,
                border = BorderStroke(1.dp, QaColors.Hairline),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = QaColors.TextSecondary),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text("Clear", fontSize = 12.sp)
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (!lastCrash.isNullOrBlank()) {
                item(key = "last_crash") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = QaColors.Error.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, QaColors.Error),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("LAST UNCAUGHT CRASH", color = QaColors.Error, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                                Spacer(Modifier.weight(1f))
                                Text(
                                    text = "Dismiss",
                                    color = QaColors.TextSecondary,
                                    fontSize = 11.sp,
                                    modifier = Modifier.clickable { onClearCrash() },
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = lastCrash.take(1200),
                                color = QaColors.TextPrimary,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 14.sp,
                            )
                        }
                    }
                }
            }

            if (entries.isEmpty()) {
                item {
                    Text(
                        text = "No QA events recorded yet.",
                        color = QaColors.TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 20.dp),
                    )
                }
            } else {
                itemsIndexed(entries.asReversed(), key = { idx, it -> "$idx-${it.timestampMs}-${it.tag}" }) { _, entry ->
                    val levelColor = when (entry.level) {
                        QaLogLevel.DEBUG -> QaColors.TextSecondary
                        QaLogLevel.INFO -> QaColors.Live
                        QaLogLevel.WARN -> QaColors.Warn
                        QaLogLevel.ERROR, QaLogLevel.CRASH -> QaColors.Error
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = QaColors.Elevated,
                        border = BorderStroke(1.dp, QaColors.Hairline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = entry.level.name,
                                    color = levelColor,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = entry.tag,
                                    color = QaColors.Accent,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                                Spacer(Modifier.weight(1f))
                                Text(
                                    text = formatTimestamp(entry.timestampMs),
                                    color = QaColors.TextSecondary,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = entry.message,
                                color = QaColors.TextPrimary,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun QaBadge(
    text: String,
    color: Color,
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.6f)),
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

private fun buildDiagnosticReport(
    context: Context,
    currentRoute: String,
    probeResults: Map<String, QaProbeResult>,
    entries: List<QaLogEntry>,
    lastCrash: String?,
): String = buildString {
    appendLine("=== OzonePlayer r8Qa Diagnostic Report ===")
    appendLine("Generated: ${formatTimestamp(System.currentTimeMillis())}")
    appendLine("Package: ${context.packageName}")
    appendLine("Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) / ${BuildConfig.BUILD_TYPE}")
    appendLine("Distribution: ${BuildConfig.DISTRIBUTION_CHANNEL}")
    appendLine("QA_PANEL_ENABLED: ${BuildConfig.QA_PANEL_ENABLED}")
    appendLine("Android SDK: ${Build.VERSION.SDK_INT} / ABIs: ${Build.SUPPORTED_ABIS.joinToString()}")
    appendLine("Current Route: $currentRoute")
    appendLine()
    val rcState = RemoteConfigManager.state.value
    appendLine("--- RemoteConfig ---")
    appendLine("Source: ${RemoteConfigManager.effectiveSource.name} (status=${rcState.lastStatus})")
    appendLine("Schema: v${RemoteConfigManager.effectiveConfig.schemaVersion} updatedAt=${RemoteConfigManager.effectiveConfig.updatedAt}")
    appendLine()
    appendLine("--- R8 Probes (${probeResults.size}) ---")
    if (probeResults.isEmpty()) {
        appendLine("(not run)")
    } else {
        probeResults.forEach { (id, res) ->
            appendLine("[${if (res.passed) "PASS" else "FAIL"}] $id: ${res.summary} (${res.durationMs}ms)")
        }
    }
    if (!lastCrash.isNullOrBlank()) {
        appendLine()
        appendLine("--- Last Uncaught Crash ---")
        appendLine(lastCrash)
    }
    appendLine()
    appendLine("--- Recent Events (${entries.size}/${QaEventLog.MAX_ENTRIES}) ---")
    entries.takeLast(60).forEach { e ->
        appendLine("${formatTimestamp(e.timestampMs)} [${e.level.name}] ${e.tag}: ${e.message}")
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun readFromClipboard(context: Context): String? {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val clip = cm.primaryClip ?: return null
    if (clip.itemCount <= 0) return null
    return clip.getItemAt(0)?.coerceToText(context)?.toString()
}

@Composable
private fun RemoteConfigTab(
    context: Context,
    revision: Int,
) {
    val sourceLabel = remember(revision) { RemoteConfigManager.effectiveSource.name }
    val effective = remember(revision) { RemoteConfigManager.effectiveConfig }
    val ks = effective.killSwitches
    var jsonDraft by remember {
        mutableStateOf(
            runCatching { RemoteConfigManager.json.encodeToString(RemoteConfig.serializer(), effective) }.getOrDefault("{}"),
        )
    }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = QaColors.Elevated,
                border = BorderStroke(1.dp, QaColors.Hairline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Active Source", color = QaColors.TextSecondary, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        Text("v${effective.schemaVersion} · ${effective.updatedAt.ifBlank { "default" }}", color = QaColors.TextPrimary, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                    }
                    QaBadge(
                        text = sourceLabel,
                        color = if (sourceLabel == "QA_OVERRIDE") QaColors.Warn else QaColors.Live,
                    )
                }
            }
        }

        item {
            Text(
                text = "KILL SWITCHES (LIVE OVERRIDE)",
                color = QaColors.Accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        val switches = listOf(
            Triple("remoteConfigFetchEnabled", ks.remoteConfigFetchEnabled) { v: Boolean ->
                QaPresetCodec.updateKillSwitch { it.copy(remoteConfigFetchEnabled = v) }
            },
            Triple("musicTogetherEnabled", ks.musicTogetherEnabled) { v: Boolean ->
                QaPresetCodec.updateKillSwitch { it.copy(musicTogetherEnabled = v) }
            },
            Triple("lyricsEnhancementsEnabled", ks.lyricsEnhancementsEnabled) { v: Boolean ->
                QaPresetCodec.updateKillSwitch { it.copy(lyricsEnhancementsEnabled = v) }
            },
            Triple("canvasArtworkEnabled", ks.canvasArtworkEnabled) { v: Boolean ->
                QaPresetCodec.updateKillSwitch { it.copy(canvasArtworkEnabled = v) }
            },
            Triple("internetRadioEnabled", ks.internetRadioEnabled) { v: Boolean ->
                QaPresetCodec.updateKillSwitch { it.copy(internetRadioEnabled = v) }
            },
            Triple("inAppUpdatePromptEnabled", ks.inAppUpdatePromptEnabled) { v: Boolean ->
                QaPresetCodec.updateKillSwitch { it.copy(inAppUpdatePromptEnabled = v) }
            },
        )
        items(switches, key = { it.first }) { (name, checked, onToggle) ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = QaColors.Elevated,
                border = BorderStroke(1.dp, QaColors.Hairline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(name, color = QaColors.TextPrimary, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                    Switch(
                        checked = checked,
                        onCheckedChange = onToggle,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = QaColors.TextPrimary,
                            checkedTrackColor = QaColors.Accent,
                            uncheckedTrackColor = QaColors.Base,
                            uncheckedBorderColor = QaColors.Hairline,
                        ),
                    )
                }
            }
        }

        item {
            Text(
                text = "RAW JSON OVERRIDE",
                color = QaColors.Accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(QaColors.Base)
                    .border(1.dp, QaColors.Hairline, RoundedCornerShape(10.dp))
                    .padding(10.dp),
            ) {
                BasicTextField(
                    value = jsonDraft,
                    onValueChange = { jsonDraft = it },
                    textStyle = TextStyle(
                        color = QaColors.TextPrimary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 15.sp,
                    ),
                    cursorBrush = SolidColor(QaColors.Accent),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        QaPresetCodec.applyRemoteConfigJsonOverride(jsonDraft)
                            .onSuccess {
                                statusMessage = "Applied override v${it.schemaVersion}"
                                Toast.makeText(context, statusMessage, Toast.LENGTH_SHORT).show()
                            }
                            .onFailure {
                                statusMessage = "Error: ${it.message}"
                                QaEventLog.error("RemoteConfig", "JSON override parse failed", it.message)
                            }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = QaColors.Accent, contentColor = QaColors.TextPrimary),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Apply JSON", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        QaOverrides.setRemoteConfigOverride(null)
                        val live = RemoteConfigManager.state.value.config
                        jsonDraft = runCatching { RemoteConfigManager.json.encodeToString(RemoteConfig.serializer(), live) }.getOrDefault("{}")
                        statusMessage = "Reset to ${RemoteConfigManager.state.value.source.name}"
                        QaEventLog.info("RemoteConfig", "Reset override to live/default")
                    },
                    border = BorderStroke(1.dp, QaColors.Hairline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = QaColors.TextSecondary),
                ) {
                    Text("Reset to Live/Default", fontSize = 12.sp)
                }
            }
            statusMessage?.let { msg ->
                Spacer(Modifier.height(6.dp))
                Text(
                    text = msg,
                    color = if (msg.startsWith("Error")) QaColors.Error else QaColors.Live,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun formatTimestamp(ms: Long): String =
    SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date(ms))
