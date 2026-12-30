/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.utils

import java.util.Locale

data class ApkAssetCandidate(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long = -1L,
    val sha256Digest: String? = null,
)

data class PendingUpdateRequest(
    val versionTag: String,
    val downloadUrl: String,
    val releasePageUrl: String,
    val sha256Digest: String? = null,
)

enum class UpdateInstallPhase {
    IDLE,
    PERMISSION_REQUIRED,
    DOWNLOADING,
    READY_TO_INSTALL,
    INSTALLING,
    INSTALLER_OPENED,
    TIMEOUT,
    FAILED,
    SIGNATURE_CONFLICT,
    SUCCESS,
}

data class UpdateInstallState(
    val phase: UpdateInstallPhase = UpdateInstallPhase.IDLE,
    val versionTag: String? = null,
    val downloadUrl: String? = null,
    val releasePageUrl: String? = null,
    val sha256Digest: String? = null,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val installProgress: Float? = null,
    val cachedApkPath: String? = null,
    val errorMessage: String? = null,
    val statusCode: Int? = null,
) {
    val downloadFraction: Float?
        get() =
            totalBytes
                .takeIf { it > 0L }
                ?.let { downloadedBytes.toFloat() / it.toFloat() }
                ?.coerceIn(0f, 1f)

    val hasCachedApk: Boolean
        get() = !cachedApkPath.isNullOrBlank()
}

sealed interface UpdateInstallEvent {
    data class RequestPermission(
        val versionTag: String,
        val downloadUrl: String,
        val releasePageUrl: String,
        val sha256Digest: String? = null,
        val cachedApkPath: String? = null,
    ) : UpdateInstallEvent

    data class StartDownload(
        val versionTag: String,
        val downloadUrl: String,
        val releasePageUrl: String,
        val sha256Digest: String? = null,
    ) : UpdateInstallEvent

    data class DownloadProgress(
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : UpdateInstallEvent

    data class ApkReady(
        val versionTag: String,
        val apkPath: String,
        val releasePageUrl: String? = null,
    ) : UpdateInstallEvent

    data class StartInstalling(
        val progress: Float? = 0f,
    ) : UpdateInstallEvent

    data class InstallProgressUpdate(
        val progress: Float?,
    ) : UpdateInstallEvent

    data object InstallerOpened : UpdateInstallEvent

    data object WatchdogTimedOut : UpdateInstallEvent

    data class InstallFailed(
        val message: String,
        val statusCode: Int? = null,
        val isSignatureConflict: Boolean = false,
    ) : UpdateInstallEvent

    data class DownloadFailed(
        val message: String,
    ) : UpdateInstallEvent

    data object InstallSucceeded : UpdateInstallEvent

    data object RetryInstall : UpdateInstallEvent

    data object Reset : UpdateInstallEvent
}

object AppUpdateLogic {
    const val STATUS_PENDING_USER_ACTION = -1
    const val STATUS_SUCCESS = 0
    const val STATUS_FAILURE = 1
    const val STATUS_FAILURE_BLOCKED = 2
    const val STATUS_FAILURE_ABORTED = 3
    const val STATUS_FAILURE_INVALID = 4
    const val STATUS_FAILURE_CONFLICT = 5
    const val STATUS_FAILURE_STORAGE = 6
    const val STATUS_FAILURE_INCOMPATIBLE = 7

    const val INSTALL_WATCHDOG_TIMEOUT_MS = 14_000L

    private val versionSanitizeRegex = Regex("""[^A-Za-z0-9._-]+""")
    private val cachedApkRegex = Regex("""^update-(.+)\.apk$""")

    fun normalizeSha256Digest(rawDigest: String?): String? {
        if (rawDigest.isNullOrBlank()) return null
        val cleaned =
            rawDigest
                .trim()
                .removePrefix("sha256:")
                .removePrefix("SHA256:")
                .trim()
                .lowercase(Locale.US)
        return cleaned.takeIf { it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } }
    }

    fun sanitizeVersion(version: String): String =
        version
            .trim()
            .removePrefix("v")
            .removePrefix("V")
            .replace(versionSanitizeRegex, "-")
            .trim('-', '.')
            .ifBlank { "latest" }

    fun apkFileName(version: String): String = "update-${sanitizeVersion(version)}.apk"

    fun partFileName(version: String): String = "update-${sanitizeVersion(version)}.apk.part"

    fun parseVersionFromFileName(fileName: String): String? =
        cachedApkRegex.matchEntire(fileName)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }

    /**
     * Returns true when a cached APK should be deleted on startup because the installed
     * app is already at or newer than the cached package.
     */
    fun shouldDeleteCachedApk(
        currentVersionCode: Long,
        cachedVersionCode: Long?,
        currentVersionName: String,
        cachedVersionName: String?,
    ): Boolean {
        if (cachedVersionCode == null || cachedVersionCode <= 0L) return true
        if (currentVersionCode >= cachedVersionCode) return true
        if (!cachedVersionName.isNullOrBlank() && currentVersionName.isNotBlank()) {
            if (currentVersionName.trim().equals(cachedVersionName.trim(), ignoreCase = true)) {
                return true
            }
        }
        return false
    }

    /**
     * Selects the best matching APK release asset according to [supportedAbis] priority
     * (e.g., arm64-v8a -> armeabi-v7a -> universal), avoiding emulator-only APKs (x86/x86_64)
     * on ARM devices and respecting distribution (gms vs foss).
     */
    fun selectBestApkAsset(
        assets: List<ApkAssetCandidate>,
        supportedAbis: List<String>,
        distribution: String = "gms",
        device: String = "mobile",
        preferCanary: Boolean = false,
    ): ApkAssetCandidate? {
        val apkAssets =
            assets.filter { asset ->
                val lower = asset.name.lowercase(Locale.US)
                lower.endsWith(".apk") && asset.downloadUrl.isNotBlank()
            }
        if (apkAssets.isEmpty()) return null

        val targetDist = distribution.lowercase(Locale.US)
        val oppositeDist = if (targetDist == "gms") "foss" else "gms"
        val targetDevice = device.lowercase(Locale.US)
        val oppositeDevice = if (targetDevice == "mobile") "tv" else "mobile"

        val distFiltered =
            apkAssets.filter { asset ->
                val lower = asset.name.lowercase(Locale.US)
                val isOppositeDist = lower.contains("-$oppositeDist-") || lower.startsWith("${oppositeDist}-") || lower.contains("app-$oppositeDist-") || lower.contains("izzy-")
                val isOppositeDevice = lower.contains("-$oppositeDevice-")
                !isOppositeDist && !isOppositeDevice
            }
        if (distFiltered.isEmpty()) return null

        val channelPreferred =
            if (preferCanary) {
                distFiltered.filter { it.name.contains("canary", ignoreCase = true) || it.name.contains("nightly", ignoreCase = true) }
                    .ifEmpty { distFiltered }
            } else {
                distFiltered.filter { !it.name.contains("canary", ignoreCase = true) && !it.name.contains("nightly", ignoreCase = true) }
                    .ifEmpty { distFiltered }
            }

        val normalizedAbis = supportedAbis.map { it.lowercase(Locale.US) }
        val deviceIsArm = normalizedAbis.any { it.contains("arm") }
        val compatibleAssets =
            if (deviceIsArm) {
                channelPreferred.filterNot { isEmulatorOnlyApk(it.name) }
            } else {
                channelPreferred
            }
        if (compatibleAssets.isEmpty()) return null

        // 1. Exact ABI match in Build.SUPPORTED_ABIS priority order
        for (abi in normalizedAbis) {
            val tokens = abiTokensFor(abi)
            val match =
                compatibleAssets.firstOrNull { asset ->
                    val lower = asset.name.lowercase(Locale.US)
                    tokens.any { token -> matchesAbiToken(lower, token) }
                }
            if (match != null) return match
        }

        // 2. Universal APK
        compatibleAssets.firstOrNull { asset ->
            asset.name.lowercase(Locale.US).contains("universal")
        }?.let { return it }

        // 3. Unlabeled generic APK (not tagged with an incompatible ABI)
        compatibleAssets.firstOrNull { asset ->
            !hasExplicitAbiTag(asset.name)
        }?.let { return it }

        // 4. First remaining compatible asset
        return compatibleAssets.firstOrNull()
    }

    private fun abiTokensFor(abi: String): List<String> =
        when (abi.lowercase(Locale.US)) {
            "arm64-v8a", "arm64" -> listOf("arm64-v8a", "arm64")
            "armeabi-v7a", "armeabi" -> listOf("armeabi-v7a", "armeabi", "armv7")
            "x86_64" -> listOf("x86_64")
            "x86" -> listOf("x86")
            else -> listOf(abi.lowercase(Locale.US))
        }

    private fun matchesAbiToken(
        lowerFileName: String,
        token: String,
    ): Boolean {
        if (token == "x86") {
            return (lowerFileName.contains("-x86-") || lowerFileName.contains("_x86_") || lowerFileName.contains("-x86.")) &&
                !lowerFileName.contains("x86_64")
        }
        return lowerFileName.contains("-$token-") ||
            lowerFileName.contains("_${token}_") ||
            lowerFileName.contains("-$token.") ||
            lowerFileName.contains("_$token.")
    }

    private fun isEmulatorOnlyApk(fileName: String): Boolean {
        val lower = fileName.lowercase(Locale.US)
        if (lower.contains("universal")) return false
        return matchesAbiToken(lower, "x86_64") || matchesAbiToken(lower, "x86")
    }

    private fun hasExplicitAbiTag(fileName: String): Boolean {
        val lower = fileName.lowercase(Locale.US)
        return listOf("arm64-v8a", "arm64", "armeabi-v7a", "armeabi", "armv7", "x86_64", "x86")
            .any { token -> matchesAbiToken(lower, token) }
    }

    fun isSignatureConflictStatus(
        status: Int,
        statusMessage: String?,
    ): Boolean =
        status == STATUS_FAILURE_CONFLICT ||
            status == STATUS_FAILURE_INCOMPATIBLE ||
            statusMessage?.contains("signature", ignoreCase = true) == true ||
            statusMessage?.contains("incompatible", ignoreCase = true) == true ||
            statusMessage?.contains("INSTALL_FAILED_UPDATE_INCOMPATIBLE", ignoreCase = true) == true

    fun formatInstallFailureMessage(
        status: Int,
        statusMessage: String?,
    ): String {
        val cleanMsg = statusMessage?.trim()?.takeIf { it.isNotEmpty() }
        return when (status) {
            STATUS_FAILURE_ABORTED -> "Installation canceled."
            STATUS_FAILURE_BLOCKED -> "Installation was blocked by the system or Play Protect."
            STATUS_FAILURE_CONFLICT -> "Signature mismatch: uninstall the old build first after backing up your library."
            STATUS_FAILURE_INCOMPATIBLE -> "This APK is incompatible with your device or installed version."
            STATUS_FAILURE_INVALID -> "Downloaded APK appears invalid or corrupted."
            STATUS_FAILURE_STORAGE -> "Not enough free storage to install the update."
            else ->
                when {
                    cleanMsg == null -> "Installation failed. You can retry or download from GitHub."
                    cleanMsg.contains("signature", ignoreCase = true) ||
                        cleanMsg.contains("INSTALL_FAILED_UPDATE_INCOMPATIBLE", ignoreCase = true) ->
                        "Signature mismatch: uninstall the old build first after backing up your library."
                    else -> cleanMsg
                }
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f MB", mb)
    }

    fun reduce(
        current: UpdateInstallState,
        event: UpdateInstallEvent,
    ): UpdateInstallState =
        when (event) {
            is UpdateInstallEvent.RequestPermission ->
                UpdateInstallState(
                    phase = UpdateInstallPhase.PERMISSION_REQUIRED,
                    versionTag = event.versionTag,
                    downloadUrl = event.downloadUrl,
                    releasePageUrl = event.releasePageUrl,
                    sha256Digest = event.sha256Digest,
                    cachedApkPath = event.cachedApkPath,
                )

            is UpdateInstallEvent.StartDownload ->
                UpdateInstallState(
                    phase = UpdateInstallPhase.DOWNLOADING,
                    versionTag = event.versionTag,
                    downloadUrl = event.downloadUrl,
                    releasePageUrl = event.releasePageUrl,
                    sha256Digest = event.sha256Digest,
                    downloadedBytes = 0L,
                    totalBytes = -1L,
                )

            is UpdateInstallEvent.DownloadProgress ->
                if (current.phase == UpdateInstallPhase.DOWNLOADING) {
                    current.copy(
                        downloadedBytes = event.downloadedBytes,
                        totalBytes = event.totalBytes,
                    )
                } else {
                    current
                }

            is UpdateInstallEvent.ApkReady ->
                current.copy(
                    phase = UpdateInstallPhase.READY_TO_INSTALL,
                    versionTag = event.versionTag,
                    cachedApkPath = event.apkPath,
                    releasePageUrl = event.releasePageUrl ?: current.releasePageUrl,
                    errorMessage = null,
                    statusCode = null,
                )

            is UpdateInstallEvent.StartInstalling ->
                current.copy(
                    phase = UpdateInstallPhase.INSTALLING,
                    installProgress = event.progress,
                    errorMessage = null,
                    statusCode = null,
                )

            is UpdateInstallEvent.InstallProgressUpdate ->
                if (current.phase == UpdateInstallPhase.INSTALLING) {
                    current.copy(installProgress = event.progress)
                } else {
                    current
                }

            UpdateInstallEvent.InstallerOpened ->
                current.copy(
                    phase = UpdateInstallPhase.INSTALLER_OPENED,
                    installProgress = 1f,
                    errorMessage = null,
                )

            UpdateInstallEvent.WatchdogTimedOut ->
                if (current.phase == UpdateInstallPhase.INSTALLING) {
                    current.copy(
                        phase = UpdateInstallPhase.TIMEOUT,
                        errorMessage = "The system installer did not respond yet. Tap Open Installer Again to continue.",
                    )
                } else {
                    current
                }

            is UpdateInstallEvent.InstallFailed ->
                current.copy(
                    phase = if (event.isSignatureConflict) UpdateInstallPhase.SIGNATURE_CONFLICT else UpdateInstallPhase.FAILED,
                    errorMessage = event.message,
                    statusCode = event.statusCode,
                )

            is UpdateInstallEvent.DownloadFailed ->
                current.copy(
                    phase = UpdateInstallPhase.FAILED,
                    errorMessage = event.message,
                )

            UpdateInstallEvent.InstallSucceeded ->
                current.copy(
                    phase = UpdateInstallPhase.SUCCESS,
                    installProgress = 1f,
                    errorMessage = null,
                    statusCode = STATUS_SUCCESS,
                )

            UpdateInstallEvent.RetryInstall ->
                if (current.hasCachedApk) {
                    current.copy(
                        phase = UpdateInstallPhase.INSTALLING,
                        installProgress = 0f,
                        errorMessage = null,
                        statusCode = null,
                    )
                } else {
                    current.copy(
                        phase = UpdateInstallPhase.IDLE,
                        errorMessage = null,
                        statusCode = null,
                    )
                }

            UpdateInstallEvent.Reset -> UpdateInstallState()
        }
}
