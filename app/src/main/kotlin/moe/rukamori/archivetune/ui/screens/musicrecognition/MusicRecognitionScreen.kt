/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package moe.rukamori.archivetune.ui.screens.musicrecognition

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.musicrecognition.AudioCaptureProjectionService
import moe.rukamori.archivetune.musicrecognition.RecognitionCaptureSource
import moe.rukamori.archivetune.ui.haptics.rememberOzoneHaptics
import moe.rukamori.archivetune.ui.screens.search.onlineSearchResultRoute
import moe.rukamori.archivetune.viewmodels.MusicRecognitionEvent
import moe.rukamori.archivetune.viewmodels.MusicRecognitionViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicRecognitionScreen(
    navController: NavHostController,
    viewModel: MusicRecognitionViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val haptics = rememberOzoneHaptics()
    val coroutineScope = rememberCoroutineScope()
    val screenState by viewModel.screenState.collectAsStateWithLifecycle()
    val historySheetState by viewModel.historySheetState.collectAsStateWithLifecycle()
    val captureSource by viewModel.captureSource.collectAsStateWithLifecycle()
    val modalSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val onNavigateBack =
        remember(navController) {
            {
                navController.navigateUp()
                Unit
            }
        }
    val onShowHistory = remember(viewModel) { { viewModel.onHistoryVisibilityChanged(true) } }
    val onListen = remember(viewModel) { { viewModel.onListenRequested() } }
    val onCancel = remember(viewModel) { { viewModel.onCancelRecognition() } }
    val onSelectSource =
        remember(viewModel) {
            { source: RecognitionCaptureSource -> viewModel.onCaptureSourceSelected(source) }
        }
    val onHistoryDismiss = remember(viewModel) { { viewModel.onHistoryVisibilityChanged(false) } }
    val onHistoryQueryChange =
        remember(viewModel) { { query: String -> viewModel.onHistoryQueryChanged(query) } }
    val onSearch =
        remember(viewModel) { { query: String -> viewModel.onTrackSearchRequested(query) } }
    val onOpenUri =
        remember(viewModel) { { uri: String -> viewModel.onExternalUriRequested(uri) } }

    DisposableEffect(context) {
        onDispose {
            AudioCaptureProjectionService.stop(context)
        }
    }

    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            viewModel.onMicrophonePermissionResult(granted)
        }

    val mediaProjectionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            if (result.resultCode == Activity.RESULT_OK && data != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                coroutineScope.launch {
                    AudioCaptureProjectionService.startAndAwaitReady(context)
                    val manager =
                        context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                    val projection =
                        runCatching {
                            manager?.getMediaProjection(result.resultCode, data)
                        }.getOrNull()
                    viewModel.onMediaProjectionResult(projection)
                }
            } else {
                viewModel.onMediaProjectionResult(null)
            }
        }

    LaunchedEffect(viewModel, context, navController, haptics) {
        viewModel.events.collect { event ->
            when (event) {
                MusicRecognitionEvent.RequestMicrophonePermission -> {
                    val permissionGranted =
                        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                            PackageManager.PERMISSION_GRANTED
                    if (permissionGranted) {
                        viewModel.onMicrophonePermissionResult(true)
                    } else {
                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }

                MusicRecognitionEvent.RequestMediaProjection -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val manager =
                            context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                        val intent = manager?.createScreenCaptureIntent()
                        if (intent != null) {
                            mediaProjectionLauncher.launch(intent)
                        } else {
                            viewModel.onMediaProjectionResult(null)
                        }
                    } else {
                        viewModel.onMediaProjectionResult(null)
                    }
                }

                MusicRecognitionEvent.StopCaptureProjectionService -> {
                    AudioCaptureProjectionService.stop(context)
                }

                MusicRecognitionEvent.RecognitionStarted -> {
                    haptics.longPress()
                }

                is MusicRecognitionEvent.Search -> {
                    navController.navigate(onlineSearchResultRoute(event.query))
                }

                is MusicRecognitionEvent.OpenUri -> {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(event.uri))
                    if (intent.resolveActivity(context.packageManager) != null) {
                        context.startActivity(intent)
                    }
                }
            }
        }
    }

    MusicRecognitionContent(
        state = screenState,
        captureSource = captureSource,
        onSelectCaptureSource = onSelectSource,
        onNavigateBack = onNavigateBack,
        onShowHistory = onShowHistory,
        onListen = onListen,
        onCancel = onCancel,
        onAllowPermission = onListen,
        onSearch = onSearch,
        onOpenUri = onOpenUri,
    )

    if (historySheetState.visible) {
        RecognitionHistoryBottomSheet(
            state = historySheetState,
            sheetState = modalSheetState,
            onDismiss = onHistoryDismiss,
            onQueryChange = onHistoryQueryChange,
            onSearch = onSearch,
            onOpenUri = onOpenUri,
        )
    }
}
