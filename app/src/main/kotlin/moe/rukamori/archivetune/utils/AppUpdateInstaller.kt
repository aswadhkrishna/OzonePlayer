/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.utils

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.BuildConfig
import moe.rukamori.archivetune.R
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

/**
 * Update launcher & installer.
 * - Direct GitHub `gms` builds support verified in-app APK updates (permission checked
 *   before download, SHA-256 verification, atomic `.part` download, PackageInstaller).
 * - Non-GMS / store builds route releases to the system browser via [openReleaseInBrowser].
 */
object AppUpdateInstaller {
    private const val UpdateDirectoryName = "updates"
    private const val LegacyCacheDirectoryName = "app_update"
    private const val ApkMimeType = "application/vnd.android.package-archive"
    private const val STREAM_BUFFER_SIZE = 256 * 1024
    private const val PROGRESS_UPDATE_INTERVAL_MS = 180L
    private const val STALE_PART_AGE_MS = 60 * 60 * 1000L

    private const val PREFS_NAME = "ozone_updater_pending"
    private const val KEY_VERSION_TAG = "pending_version_tag"
    private const val KEY_DOWNLOAD_URL = "pending_download_url"
    private const val KEY_RELEASE_PAGE_URL = "pending_release_page_url"
    private const val KEY_SHA256 = "pending_sha256"
    private const val DEFAULT_RELEASES_URL = "https://github.com/aswadhkrishna/OzonePlayer/releases/latest"
    private const val INSTALL_CONFIRM_NOTIFICATION_ID = 9998
    private const val INSTALL_CONFIRM_CHANNEL_ID = "update_notification_channel"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _installState = MutableStateFlow(UpdateInstallState())
    val installState: StateFlow<UpdateInstallState> = _installState.asStateFlow()

    val showSignatureConflictDialog = MutableStateFlow(false)

    @Volatile
    private var activeSessionId: Int = -1

    @Volatile
    private var activeWorkJob: Job? = null

    @Volatile
    private var watchdogJob: Job? = null

    @Volatile
    private var pendingRequest: PendingUpdateRequest? = null

    @Volatile
    private var pendingConfirmationIntent: Intent? = null

    data class Progress(
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) {
        val fraction: Float?
            get() =
                totalBytes
                    .takeIf { it > 0L }
                    ?.let { downloadedBytes.toFloat() / it.toFloat() }
                    ?.coerceIn(0f, 1f)
    }

    sealed interface InstallProgress {
        data class Downloading(val progress: Progress) : InstallProgress
        data class Installing(val progress: Float? = null) : InstallProgress
    }

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun notifySignatureConflict() {
        showSignatureConflictDialog.value = true
    }

    fun dismissSignatureConflictDialog() {
        showSignatureConflictDialog.value = false
    }

    private fun dispatch(event: UpdateInstallEvent) {
        _installState.update { current -> AppUpdateLogic.reduce(current, event) }
    }

    private fun updatesDir(context: Context): File =
        File(context.applicationContext.filesDir, UpdateDirectoryName).apply { mkdirs() }

    private fun currentVersionCode(context: Context): Long =
        runCatching {
            val info = getInstalledPackageInfo(context)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
        }.getOrDefault(BuildConfig.VERSION_CODE.toLong())

    private fun getInstalledPackageInfo(context: Context): PackageInfo {
        val pm = context.packageManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, 0)
        }
    }

    private fun getArchiveInfo(
        context: Context,
        apkFile: File,
    ): PackageInfo? =
        runCatching {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, 0)
            }
        }.getOrNull()

    private fun PackageInfo.compatVersionCode(): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            longVersionCode
        } else {
            @Suppress("DEPRECATION")
            versionCode.toLong()
        }

    private fun computeSha256(file: File): String? =
        runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(STREAM_BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()

    fun getValidCachedApk(
        context: Context,
        versionTag: String,
        expectedSha256: String? = null,
    ): File? {
        val appContext = context.applicationContext
        val candidate = File(updatesDir(appContext), AppUpdateLogic.apkFileName(versionTag))
        if (!candidate.isFile || candidate.length() <= 0L) return null

        val normalizedExpected = AppUpdateLogic.normalizeSha256Digest(expectedSha256)
        if (normalizedExpected != null) {
            val actual = computeSha256(candidate)
            if (actual == null || !actual.equals(normalizedExpected, ignoreCase = true)) {
                Timber.w("Cached APK digest mismatch for $versionTag; discarding")
                candidate.delete()
                return null
            }
        }

        val archiveInfo = getArchiveInfo(appContext, candidate)
        if (archiveInfo == null || archiveInfo.packageName != appContext.packageName) {
            Timber.w("Cached APK invalid or wrong package for $versionTag; discarding")
            candidate.delete()
            return null
        }

        val installedCode = currentVersionCode(appContext)
        val cachedCode = archiveInfo.compatVersionCode()
        val versionMatches =
            archiveInfo.versionName
                ?.let { cachedName ->
                    AppUpdateLogic.sanitizeVersion(cachedName) == AppUpdateLogic.sanitizeVersion(versionTag)
                } == true
        if (cachedCode < installedCode && !versionMatches) {
            Timber.i("Cached APK $versionTag ($cachedCode) older than installed ($installedCode); discarding")
            candidate.delete()
            return null
        }
        return candidate
    }

    fun cleanupStaleUpdates(context: Context) {
        val appContext = context.applicationContext
        runCatching {
            // Remove legacy cacheDir updates from previous app versions
            val legacyDir = File(appContext.cacheDir, LegacyCacheDirectoryName)
            if (legacyDir.exists()) legacyDir.deleteRecursively()

            val dir = File(appContext.filesDir, UpdateDirectoryName)
            if (!dir.exists()) return@runCatching
            val installedCode = currentVersionCode(appContext)
            val now = System.currentTimeMillis()
            val downloadingActive = activeWorkJob?.isActive == true

            dir.listFiles()?.forEach { file ->
                if (!file.isFile) return@forEach
                when {
                    file.name.endsWith(".part") -> {
                        if (!downloadingActive && now - file.lastModified() > STALE_PART_AGE_MS) {
                            file.delete()
                        }
                    }
                    file.name.endsWith(".apk") -> {
                        val info = getArchiveInfo(appContext, file)
                        val shouldDelete =
                            info == null ||
                                info.packageName != appContext.packageName ||
                                AppUpdateLogic.shouldDeleteCachedApk(
                                    currentVersionCode = installedCode,
                                    cachedVersionCode = info.compatVersionCode(),
                                    currentVersionName = BuildConfig.VERSION_NAME,
                                    cachedVersionName = info.versionName,
                                )
                        if (shouldDelete) {
                            Timber.i("Removing stale cached update APK: ${file.name}")
                            file.delete()
                        }
                    }
                }
            }
        }
    }

    private fun savePendingUpdate(
        context: Context,
        request: PendingUpdateRequest,
    ) {
        pendingRequest = request
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_VERSION_TAG, request.versionTag)
            .putString(KEY_DOWNLOAD_URL, request.downloadUrl)
            .putString(KEY_RELEASE_PAGE_URL, request.releasePageUrl)
            .putString(KEY_SHA256, request.sha256Digest)
            .apply()
    }

    private fun loadPendingUpdate(context: Context): PendingUpdateRequest? {
        pendingRequest?.let { return it }
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val versionTag = prefs.getString(KEY_VERSION_TAG, null)?.takeIf { it.isNotBlank() } ?: return null
        val downloadUrl = prefs.getString(KEY_DOWNLOAD_URL, null)?.takeIf { it.isNotBlank() } ?: return null
        val releasePageUrl =
            prefs.getString(KEY_RELEASE_PAGE_URL, null)?.takeIf { it.isNotBlank() }
                ?: "https://github.com/aswadhkrishna/OzonePlayer/releases/latest"
        val sha256 = prefs.getString(KEY_SHA256, null)?.takeIf { it.isNotBlank() }
        return PendingUpdateRequest(versionTag, downloadUrl, releasePageUrl, sha256).also {
            pendingRequest = it
        }
    }

    fun clearPendingUpdate(context: Context) {
        pendingRequest = null
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }

    fun canRequestPackageInstalls(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        } else {
            true
        }

    fun createInstallPermissionIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
            .setData(Uri.parse("package:${context.packageName}"))

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                context.startActivity(
                    createInstallPermissionIntent(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }

    /**
     * Entry point for GMS in-app updates:
     * 1. Reuses a verified cached APK for [versionTag] if already on disk.
     * 2. Checks install permission BEFORE downloading.
     * 3. Saves pending update so returning from Settings auto-resumes with zero extra taps.
     */
    fun startOrResumeUpdate(
        context: Context,
        versionTag: String,
        downloadUrl: String,
        releasePageUrl: String,
        sha256Digest: String? = null,
    ) {
        if (BuildConfig.DISTRIBUTION != "gms") return
        val appContext = context.applicationContext
        val safeVersion = versionTag.ifBlank { "latest" }
        val normalizedDigest = AppUpdateLogic.normalizeSha256Digest(sha256Digest)
        val safeReleasePage = releasePageUrl.ifBlank { "https://github.com/aswadhkrishna/OzonePlayer/releases/latest" }

        if (activeWorkJob?.isActive == true) {
            Timber.d("Update job already active; ignoring duplicate start")
            return
        }

        activeWorkJob =
            scope.launch {
                val cachedApk = getValidCachedApk(appContext, safeVersion, normalizedDigest)
                if (!canRequestPackageInstalls(appContext)) {
                    savePendingUpdate(
                        appContext,
                        PendingUpdateRequest(safeVersion, downloadUrl, safeReleasePage, normalizedDigest),
                    )
                    dispatch(
                        UpdateInstallEvent.RequestPermission(
                            versionTag = safeVersion,
                            downloadUrl = downloadUrl,
                            releasePageUrl = safeReleasePage,
                            sha256Digest = normalizedDigest,
                            cachedApkPath = cachedApk?.absolutePath,
                        ),
                    )
                    return@launch
                }

                clearPendingUpdate(appContext)
                if (cachedApk != null) {
                    Timber.i("Reusing verified cached APK: ${cachedApk.name}")
                    dispatch(
                        UpdateInstallEvent.ApkReady(
                            versionTag = safeVersion,
                            apkPath = cachedApk.absolutePath,
                            releasePageUrl = safeReleasePage,
                        ),
                    )
                    startInstallFromFile(appContext, cachedApk)
                    return@launch
                }

                if (downloadUrl.isBlank()) {
                    dispatch(UpdateInstallEvent.DownloadFailed("Update download URL unavailable."))
                    return@launch
                }

                dispatch(
                    UpdateInstallEvent.StartDownload(
                        versionTag = safeVersion,
                        downloadUrl = downloadUrl,
                        releasePageUrl = safeReleasePage,
                        sha256Digest = normalizedDigest,
                    ),
                )

                try {
                    val apkFile =
                        downloadApkAtomically(
                            context = appContext,
                            versionTag = safeVersion,
                            url = downloadUrl,
                            expectedSha256 = normalizedDigest,
                        ) { progress ->
                            dispatch(
                                UpdateInstallEvent.DownloadProgress(
                                    downloadedBytes = progress.downloadedBytes,
                                    totalBytes = progress.totalBytes,
                                ),
                            )
                        }
                    dispatch(
                        UpdateInstallEvent.ApkReady(
                            versionTag = safeVersion,
                            apkPath = apkFile.absolutePath,
                            releasePageUrl = safeReleasePage,
                        ),
                    )
                    startInstallFromFile(appContext, apkFile)
                } catch (e: CancellationException) {
                    dispatch(UpdateInstallEvent.Reset)
                    throw e
                } catch (e: Throwable) {
                    Timber.e(e, "Update download failed")
                    dispatch(
                        UpdateInstallEvent.DownloadFailed(
                            e.message ?: "Download failed. Check your connection and try again.",
                        ),
                    )
                }
            }
    }

    fun isAppInForeground(): Boolean =
        runCatching {
            ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }.getOrDefault(false)

    private fun clearPendingConfirmationNotification(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context.applicationContext).cancel(INSTALL_CONFIRM_NOTIFICATION_ID)
        }
    }

    /**
     * Called when PackageInstaller emits STATUS_PENDING_USER_ACTION while the app is
     * backgrounded (Android 10+ BAL would silently drop startActivity). Keeps the watchdog
     * alive and phase in INSTALLING, stores the intent for next ON_RESUME, and posts a
     * user-tappable notification if notifications are enabled.
     */
    fun onPendingUserActionDeferred(
        context: Context,
        confirmationIntent: Intent,
    ) {
        val appContext = context.applicationContext
        val safeIntent = Intent(confirmationIntent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        pendingConfirmationIntent = safeIntent
        runCatching {
            UpdateNotificationManager.createNotificationChannel(appContext)
            if (!NotificationManagerCompat.from(appContext).areNotificationsEnabled()) return@runCatching
            val pendingIntent =
                PendingIntent.getActivity(
                    appContext,
                    INSTALL_CONFIRM_NOTIFICATION_ID,
                    safeIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            val notification =
                NotificationCompat.Builder(appContext, INSTALL_CONFIRM_CHANNEL_ID)
                    .setSmallIcon(R.drawable.music_note)
                    .setContentTitle(appContext.getString(R.string.update_notification_title))
                    .setContentText("Tap to finish installing the update")
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setAutoCancel(true)
                    .setContentIntent(pendingIntent)
                    .build()
            NotificationManagerCompat.from(appContext).notify(INSTALL_CONFIRM_NOTIFICATION_ID, notification)
        }.onFailure { e ->
            Timber.w(e, "Could not post deferred install confirmation notification")
        }
    }

    private fun consumePendingConfirmationIntent(context: Context): Boolean {
        val appContext = context.applicationContext
        val pending = pendingConfirmationIntent ?: return false
        pendingConfirmationIntent = null
        clearPendingConfirmationNotification(appContext)
        return runCatching {
            pending.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(pending)
            onPendingUserActionLaunched(appContext)
            true
        }.onFailure { e ->
            Timber.e(e, "Failed to launch deferred PackageInstaller confirmation intent")
            onInstallFailure(
                context = appContext,
                status = PackageInstaller.STATUS_FAILURE,
                statusMessage = e.message ?: "Could not open install confirmation screen.",
            )
        }.getOrDefault(false)
    }

    /**
     * Called when returning from "Install unknown apps" Settings (via ActivityResult or ON_RESUME).
     * Launches any deferred installer confirmation intent, or resumes a pending download/install.
     */
    fun onResumeCheckPendingUpdate(context: Context): Boolean {
        if (BuildConfig.DISTRIBUTION != "gms") return false
        val appContext = context.applicationContext
        if (consumePendingConfirmationIntent(appContext)) return true
        val pending = loadPendingUpdate(appContext) ?: return false
        if (!canRequestPackageInstalls(appContext)) return false
        clearPendingUpdate(appContext)
        startOrResumeUpdate(
            context = appContext,
            versionTag = pending.versionTag,
            downloadUrl = pending.downloadUrl,
            releasePageUrl = pending.releasePageUrl,
            sha256Digest = pending.sha256Digest,
        )
        return true
    }

    /**
     * Re-launches the installer directly using the already-downloaded valid APK (zero re-download).
     */
    fun retryInstallOnly(context: Context) {
        val appContext = context.applicationContext
        val state = _installState.value
        val existingPath = state.cachedApkPath
        val existingFile = existingPath?.let(::File)?.takeIf { it.isFile && it.length() > 0L }
            ?: state.versionTag?.let { getValidCachedApk(appContext, it, state.sha256Digest) }

        if (existingFile == null) {
            val url = state.downloadUrl
            val tag = state.versionTag
            val page = state.releasePageUrl ?: "https://github.com/aswadhkrishna/OzonePlayer/releases/latest"
            if (!url.isNullOrBlank() && !tag.isNullOrBlank()) {
                startOrResumeUpdate(appContext, tag, url, page, state.sha256Digest)
            } else {
                dispatch(UpdateInstallEvent.DownloadFailed("Cached update APK not found. Please download again."))
            }
            return
        }

        if (!canRequestPackageInstalls(appContext)) {
            savePendingUpdate(
                appContext,
                PendingUpdateRequest(
                    versionTag = state.versionTag ?: "latest",
                    downloadUrl = state.downloadUrl.orEmpty(),
                    releasePageUrl = state.releasePageUrl ?: "https://github.com/aswadhkrishna/OzonePlayer/releases/latest",
                    sha256Digest = state.sha256Digest,
                ),
            )
            dispatch(
                UpdateInstallEvent.RequestPermission(
                    versionTag = state.versionTag ?: "latest",
                    downloadUrl = state.downloadUrl.orEmpty(),
                    releasePageUrl = state.releasePageUrl ?: "https://github.com/aswadhkrishna/OzonePlayer/releases/latest",
                    sha256Digest = state.sha256Digest,
                    cachedApkPath = existingFile.absolutePath,
                ),
            )
            return
        }

        activeWorkJob?.cancel()
        activeWorkJob =
            scope.launch {
                dispatch(UpdateInstallEvent.RetryInstall)
                startInstallFromFile(appContext, existingFile)
            }
    }

    fun openInstallerViaActionView(context: Context): Boolean {
        val appContext = context.applicationContext
        val state = _installState.value
        val apkFile =
            state.cachedApkPath?.let(::File)?.takeIf { it.isFile && it.length() > 0L }
                ?: state.versionTag?.let { getValidCachedApk(appContext, it, state.sha256Digest) }
                ?: return false
        return launchActionViewInstaller(appContext, apkFile)
    }

    fun cancelActiveUpdate(context: Context) {
        activeWorkJob?.cancel()
        activeWorkJob = null
        pendingConfirmationIntent = null
        clearPendingConfirmationNotification(context.applicationContext)
        cancelWatchdog()
        abandonActiveSession(context.applicationContext)
        clearPendingUpdate(context.applicationContext)
        dispatch(UpdateInstallEvent.Reset)
    }

    fun dismissState() {
        pendingConfirmationIntent = null
        cancelWatchdog()
        dispatch(UpdateInstallEvent.Reset)
    }

    fun onPendingUserActionLaunched(context: Context? = null) {
        pendingConfirmationIntent = null
        context?.let(::clearPendingConfirmationNotification)
        cancelWatchdog()
        dispatch(UpdateInstallEvent.InstallerOpened)
    }

    fun onInstallSuccess() {
        pendingConfirmationIntent = null
        cancelWatchdog()
        activeSessionId = -1
        dispatch(UpdateInstallEvent.InstallSucceeded)
    }

    fun onInstallFailure(
        context: Context,
        status: Int,
        statusMessage: String?,
    ) {
        pendingConfirmationIntent = null
        clearPendingConfirmationNotification(context.applicationContext)
        cancelWatchdog()
        abandonActiveSession(context.applicationContext)
        val isSigConflict = AppUpdateLogic.isSignatureConflictStatus(status, statusMessage)
        val message = AppUpdateLogic.formatInstallFailureMessage(status, statusMessage)
        if (isSigConflict) {
            notifySignatureConflict()
        }
        dispatch(
            UpdateInstallEvent.InstallFailed(
                message = message,
                statusCode = status,
                isSignatureConflict = isSigConflict,
            ),
        )
    }

    private fun startWatchdog(context: Context) {
        cancelWatchdog()
        watchdogJob =
            scope.launch {
                delay(AppUpdateLogic.INSTALL_WATCHDOG_TIMEOUT_MS)
                if (_installState.value.phase == UpdateInstallPhase.INSTALLING) {
                    Timber.w("PackageInstaller watchdog timed out after ${AppUpdateLogic.INSTALL_WATCHDOG_TIMEOUT_MS}ms")
                    pendingConfirmationIntent = null
                    clearPendingConfirmationNotification(context.applicationContext)
                    abandonActiveSession(context.applicationContext)
                    dispatch(UpdateInstallEvent.WatchdogTimedOut)
                }
            }
    }

    private fun cancelWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = null
    }

    private fun abandonActiveSession(context: Context) {
        val id = activeSessionId
        activeSessionId = -1
        if (id > 0) {
            runCatching { context.packageManager.packageInstaller.abandonSession(id) }
        }
    }

    private suspend fun startInstallFromFile(
        context: Context,
        apkFile: File,
    ) {
        if (!canRequestPackageInstalls(context)) {
            dispatch(UpdateInstallEvent.InstallFailed("Please allow app installation from this source in Settings."))
            return
        }

        dispatch(UpdateInstallEvent.StartInstalling(0f))
        val sessionCommitted =
            tryInstallWithPackageInstaller(context, apkFile) { frac ->
                dispatch(UpdateInstallEvent.InstallProgressUpdate(frac))
            }

        if (sessionCommitted) {
            startWatchdog(context)
        } else {
            val launched = launchActionViewInstaller(context, apkFile)
            if (launched) {
                dispatch(UpdateInstallEvent.InstallerOpened)
            } else {
                dispatch(
                    UpdateInstallEvent.InstallFailed(
                        "Could not open Android Package Installer. Tap Download from GitHub to install manually.",
                    ),
                )
            }
        }
    }

    fun openReleaseInBrowser(
        context: Context,
        url: String,
    ): Result<Unit> =
        runCatching {
            val targetUrl =
                url.trim().takeIf {
                    it.startsWith("https://", ignoreCase = true) ||
                        it.startsWith("http://", ignoreCase = true)
                } ?: DEFAULT_RELEASES_URL
            val intent =
                Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }

    private fun launchActionViewInstaller(
        context: Context,
        apkFile: File,
    ): Boolean =
        runCatching {
            val uri =
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.FileProvider",
                    apkFile,
                )
            val intent =
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, ApkMimeType)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.onFailure { e ->
            Timber.e(e, "ACTION_VIEW APK installer handoff failed")
        }.getOrDefault(false)

    private suspend fun downloadApkAtomically(
        context: Context,
        versionTag: String,
        url: String,
        expectedSha256: String?,
        onProgress: (Progress) -> Unit,
    ): File {
        val dir = updatesDir(context)
        val partFile = File(dir, AppUpdateLogic.partFileName(versionTag))
        val finalFile = File(dir, AppUpdateLogic.apkFileName(versionTag))
        if (partFile.exists()) partFile.delete()

        val request = Request.Builder().url(url).build()
        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Update download failed: HTTP ${response.code}")
                }
                val body = response.body ?: throw IOException("Update download failed: empty response")
                val totalBytes = body.contentLength()
                var downloadedBytes = 0L
                var lastUpdateMs = 0L

                partFile.outputStream().use { output ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(STREAM_BUFFER_SIZE)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloadedBytes += read.toLong()
                            val now = System.currentTimeMillis()
                            if (now - lastUpdateMs >= PROGRESS_UPDATE_INTERVAL_MS) {
                                onProgress(Progress(downloadedBytes, totalBytes))
                                lastUpdateMs = now
                            }
                        }
                        output.flush()
                    }
                }
                onProgress(Progress(downloadedBytes, totalBytes))

                if (totalBytes > 0L && downloadedBytes != totalBytes) {
                    throw IOException("Download incomplete ($downloadedBytes of $totalBytes bytes)")
                }
            }

            // If GitHub returned a zip bundle rather than direct APK, extract the GMS APK
            val candidateFile =
                if (!url.lowercase(Locale.US).substringBefore('?').endsWith(".apk") && !partFile.containsApkManifest()) {
                    val extracted = File(dir, "${AppUpdateLogic.partFileName(versionTag)}.extracted")
                    extractGmsApk(partFile, extracted) ?: throw IOException("No compatible APK found in update archive")
                    partFile.delete()
                    extracted
                } else {
                    partFile
                }

            val normalizedExpected = AppUpdateLogic.normalizeSha256Digest(expectedSha256)
            if (normalizedExpected != null) {
                val actualDigest = computeSha256(candidateFile)
                if (actualDigest == null || !actualDigest.equals(normalizedExpected, ignoreCase = true)) {
                    candidateFile.delete()
                    throw IOException("Downloaded APK failed SHA-256 integrity verification.")
                }
            }

            val archiveInfo = getArchiveInfo(context, candidateFile)
            if (archiveInfo == null || archiveInfo.packageName != context.packageName) {
                candidateFile.delete()
                throw IOException("Downloaded APK is invalid or does not match this app.")
            }

            if (finalFile.exists()) finalFile.delete()
            if (!candidateFile.renameTo(finalFile)) {
                candidateFile.copyTo(finalFile, overwrite = true)
                candidateFile.delete()
            }
            return finalFile
        } catch (e: Throwable) {
            if (partFile.exists()) partFile.delete()
            throw e
        }
    }

    private fun extractGmsApk(
        sourceFile: File,
        targetFile: File,
    ): File? =
        runCatching {
            ZipFile(sourceFile).use { zip ->
                val candidates =
                    zip.entries().asSequence()
                        .filter { !it.isDirectory && it.name.endsWith(".apk", ignoreCase = true) }
                        .map { entry ->
                            ApkAssetCandidate(
                                name = entry.name.substringAfterLast('/'),
                                downloadUrl = "zip://${entry.name}",
                                sizeBytes = entry.size,
                            )
                        }.toList()
                val abis =
                    runCatching { Build.SUPPORTED_ABIS?.toList().orEmpty() }
                        .getOrDefault(listOf("arm64-v8a", "armeabi-v7a"))
                val selected =
                    AppUpdateLogic.selectBestApkAsset(
                        assets = candidates,
                        supportedAbis = abis,
                        distribution = BuildConfig.DISTRIBUTION,
                        device = BuildConfig.DEVICE,
                    ) ?: return@runCatching null
                val entryName = selected.downloadUrl.removePrefix("zip://")
                val entry = zip.getEntry(entryName) ?: return@runCatching null
                zip.getInputStream(entry).use { input ->
                    targetFile.outputStream().use { output -> input.copyTo(output) }
                }
                targetFile
            }
        }.getOrNull()

    private fun File.containsApkManifest(): Boolean =
        runCatching {
            ZipFile(this).use { zip -> zip.getEntry("AndroidManifest.xml") != null }
        }.getOrDefault(false)

    private suspend fun tryInstallWithPackageInstaller(
        context: Context,
        apkFile: File,
        onProgress: (Float) -> Unit = {},
    ): Boolean {
        var session: PackageInstaller.Session? = null
        var createdSessionId = -1
        return try {
            val appContext = context.applicationContext
            val packageInstaller = appContext.packageManager.packageInstaller
            val apkLength = apkFile.length()
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setAppPackageName(appContext.packageName)
            if (apkLength > 0L) {
                params.setSize(apkLength)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                params.setPackageSource(PackageInstaller.PACKAGE_SOURCE_OTHER)
            }

            createdSessionId = packageInstaller.createSession(params)
            activeSessionId = createdSessionId
            session = packageInstaller.openSession(createdSessionId)

            session.openWrite("package", 0, apkLength).use { output ->
                apkFile.inputStream().use { input ->
                    val buffer = ByteArray(STREAM_BUFFER_SIZE)
                    var writtenBytes = 0L
                    var lastUpdateMs = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        writtenBytes += read.toLong()
                        val now = System.currentTimeMillis()
                        if (now - lastUpdateMs >= PROGRESS_UPDATE_INTERVAL_MS && apkLength > 0L) {
                            onProgress((writtenBytes.toFloat() / apkLength.toFloat()).coerceIn(0f, 1f))
                            lastUpdateMs = now
                        }
                    }
                    if (apkLength > 0L) onProgress(1f)
                }
                output.flush()
                session.fsync(output)
            }

            val intent =
                Intent(appContext, AppUpdateInstallReceiver::class.java).apply {
                    action = AppUpdateInstallReceiver.ACTION_INSTALL_STATUS
                    setPackage(appContext.packageName)
                }
            val flags =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
            val pendingIntent =
                PendingIntent.getBroadcast(
                    appContext,
                    createdSessionId,
                    intent,
                    flags,
                )

            session.commit(pendingIntent.intentSender)
            session.close()
            session = null
            true
        } catch (e: CancellationException) {
            runCatching { session?.abandon() }
            if (createdSessionId > 0) {
                runCatching { context.applicationContext.packageManager.packageInstaller.abandonSession(createdSessionId) }
            }
            activeSessionId = -1
            throw e
        } catch (e: Throwable) {
            Timber.e(e, "PackageInstaller commit failed; falling back to ACTION_VIEW")
            runCatching { session?.abandon() }
            if (createdSessionId > 0) {
                runCatching { context.applicationContext.packageManager.packageInstaller.abandonSession(createdSessionId) }
            }
            activeSessionId = -1
            false
        }
    }

    // Legacy compatibility helper kept for callers passing only url/progress callback.
    suspend fun downloadAndInstallWithStages(
        context: Context,
        url: String,
        onInstallProgress: (InstallProgress) -> Unit,
    ): Result<Unit> {
        if (BuildConfig.DISTRIBUTION != "gms") {
            return Result.failure(IllegalStateException("In-app updates are only available for GMS builds"))
        }
        val appContext = context.applicationContext
        val versionTag = BuildConfig.VERSION_NAME
        return try {
            val cached = getValidCachedApk(appContext, versionTag)
            if (!canRequestPackageInstalls(appContext)) {
                savePendingUpdate(
                    appContext,
                    PendingUpdateRequest(
                        versionTag = versionTag,
                        downloadUrl = url,
                        releasePageUrl = "https://github.com/aswadhkrishna/OzonePlayer/releases/latest",
                    ),
                )
                return Result.failure(SecurityException("Please allow app installation from this source in Settings"))
            }
            val apkFile =
                cached ?: withContext(Dispatchers.IO) {
                    downloadApkAtomically(appContext, versionTag, url, null) { progress ->
                        onInstallProgress(InstallProgress.Downloading(progress))
                    }
                }
            withContext(Dispatchers.Main) {
                onInstallProgress(InstallProgress.Installing(0f))
            }
            withContext(Dispatchers.IO) {
                startInstallFromFile(appContext, apkFile)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }
}
