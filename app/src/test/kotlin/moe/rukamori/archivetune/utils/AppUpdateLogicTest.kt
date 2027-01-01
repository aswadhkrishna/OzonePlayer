/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateLogicTest {
    private val sampleAssets =
        listOf(
            ApkAssetCandidate(
                name = "app-gms-mobile-x86_64-release.apk",
                downloadUrl = "https://example.com/gms-x86_64.apk",
            ),
            ApkAssetCandidate(
                name = "app-gms-mobile-x86-release.apk",
                downloadUrl = "https://example.com/gms-x86.apk",
            ),
            ApkAssetCandidate(
                name = "app-gms-mobile-armeabi-v7a-release.apk",
                downloadUrl = "https://example.com/gms-armeabi.apk",
            ),
            ApkAssetCandidate(
                name = "app-gms-mobile-arm64-v8a-release.apk",
                downloadUrl = "https://example.com/gms-arm64.apk",
                sha256Digest = "sha256:0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            ),
            ApkAssetCandidate(
                name = "app-gms-mobile-universal-release.apk",
                downloadUrl = "https://example.com/gms-universal.apk",
            ),
            ApkAssetCandidate(
                name = "app-foss-mobile-arm64-v8a-release.apk",
                downloadUrl = "https://example.com/foss-arm64.apk",
            ),
        )

    @Test
    fun selectBestApkAsset_prefersArm64OverUniversalAndSkipsFoss() {
        val chosen =
            AppUpdateLogic.selectBestApkAsset(
                assets = sampleAssets,
                supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
                distribution = "gms",
                device = "mobile",
            )
        assertNotNull(chosen)
        assertEquals("app-gms-mobile-arm64-v8a-release.apk", chosen?.name)
    }

    @Test
    fun selectBestApkAsset_selectsArmeabiV7aWhenOnly32BitSupported() {
        val chosen =
            AppUpdateLogic.selectBestApkAsset(
                assets = sampleAssets,
                supportedAbis = listOf("armeabi-v7a"),
                distribution = "gms",
                device = "mobile",
            )
        assertEquals("app-gms-mobile-armeabi-v7a-release.apk", chosen?.name)
    }

    @Test
    fun selectBestApkAsset_fallsBackToUniversalWhenNoExactArmMatch() {
        val assets =
            listOf(
                ApkAssetCandidate("app-gms-mobile-x86_64-release.apk", "https://example.com/x86_64.apk"),
                ApkAssetCandidate("app-gms-mobile-universal-release.apk", "https://example.com/universal.apk"),
            )
        val chosen =
            AppUpdateLogic.selectBestApkAsset(
                assets = assets,
                supportedAbis = listOf("arm64-v8a"),
                distribution = "gms",
                device = "mobile",
            )
        assertEquals("app-gms-mobile-universal-release.apk", chosen?.name)
    }

    @Test
    fun selectBestApkAsset_skipsEmulatorApksOnArmDevice() {
        val emulatorOnly =
            listOf(
                ApkAssetCandidate("app-gms-mobile-x86-release.apk", "https://example.com/x86.apk"),
                ApkAssetCandidate("app-gms-mobile-x86_64-release.apk", "https://example.com/x86_64.apk"),
            )
        val chosen =
            AppUpdateLogic.selectBestApkAsset(
                assets = emulatorOnly,
                supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
                distribution = "gms",
                device = "mobile",
            )
        assertNull(chosen)
    }

    @Test
    fun selectBestApkAsset_respectsFossDistribution() {
        val chosen =
            AppUpdateLogic.selectBestApkAsset(
                assets = sampleAssets,
                supportedAbis = listOf("arm64-v8a"),
                distribution = "foss",
                device = "mobile",
            )
        assertEquals("app-foss-mobile-arm64-v8a-release.apk", chosen?.name)
    }

    @Test
    fun normalizeSha256Digest_handlesPrefixAndInvalidValues() {
        val valid = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        assertEquals(valid, AppUpdateLogic.normalizeSha256Digest("sha256:$valid"))
        assertEquals(valid, AppUpdateLogic.normalizeSha256Digest("SHA256:${valid.uppercase()}"))
        assertNull(AppUpdateLogic.normalizeSha256Digest("sha256:short"))
        assertNull(AppUpdateLogic.normalizeSha256Digest(null))
    }

    @Test
    fun cacheNaming_andStaleCleanupLogic() {
        assertEquals("update-1.3.5-early.apk", AppUpdateLogic.apkFileName("v1.3.5-early"))
        assertEquals("update-1.3.5-early.apk.part", AppUpdateLogic.partFileName("v1.3.5-early"))
        assertEquals("1.3.5-early", AppUpdateLogic.parseVersionFromFileName("update-1.3.5-early.apk"))
        assertNull(AppUpdateLogic.parseVersionFromFileName("update-1.3.5-early.apk.part"))

        assertTrue(
            AppUpdateLogic.shouldDeleteCachedApk(
                currentVersionCode = 1_030_005L,
                cachedVersionCode = 1_030_005L,
                currentVersionName = "1.3.5",
                cachedVersionName = "1.3.5",
            ),
        )
        assertTrue(
            AppUpdateLogic.shouldDeleteCachedApk(
                currentVersionCode = 1_030_006L,
                cachedVersionCode = 1_030_005L,
                currentVersionName = "1.3.6",
                cachedVersionName = "1.3.5",
            ),
        )
        assertFalse(
            AppUpdateLogic.shouldDeleteCachedApk(
                currentVersionCode = 1_030_000L,
                cachedVersionCode = 1_030_005L,
                currentVersionName = "1.3.0",
                cachedVersionName = "1.3.5",
            ),
        )
        assertTrue(
            AppUpdateLogic.shouldDeleteCachedApk(
                currentVersionCode = 1_030_000L,
                cachedVersionCode = null,
                currentVersionName = "1.3.0",
                cachedVersionName = null,
            ),
        )
    }

    @Test
    fun stateTransitions_fullHappyAndTimeoutRetryWithoutRedownloadFlow() {
        var state = UpdateInstallState()

        state =
            AppUpdateLogic.reduce(
                state,
                UpdateInstallEvent.RequestPermission(
                    versionTag = "v1.3.5",
                    downloadUrl = "https://example.com/update.apk",
                    releasePageUrl = "https://example.com/releases/v1.3.5",
                ),
            )
        assertEquals(UpdateInstallPhase.PERMISSION_REQUIRED, state.phase)

        state =
            AppUpdateLogic.reduce(
                state,
                UpdateInstallEvent.StartDownload(
                    versionTag = "v1.3.5",
                    downloadUrl = "https://example.com/update.apk",
                    releasePageUrl = "https://example.com/releases/v1.3.5",
                ),
            )
        assertEquals(UpdateInstallPhase.DOWNLOADING, state.phase)

        state = AppUpdateLogic.reduce(state, UpdateInstallEvent.DownloadProgress(500L, 1000L))
        assertEquals(0.5f, state.downloadFraction ?: -1f, 0.001f)

        val cachedPath = "/data/user/0/com.ozone.player/files/updates/update-1.3.5.apk"
        state = AppUpdateLogic.reduce(state, UpdateInstallEvent.ApkReady("v1.3.5", cachedPath))
        assertEquals(UpdateInstallPhase.READY_TO_INSTALL, state.phase)
        assertEquals(cachedPath, state.cachedApkPath)

        state = AppUpdateLogic.reduce(state, UpdateInstallEvent.StartInstalling(0f))
        assertEquals(UpdateInstallPhase.INSTALLING, state.phase)

        // Watchdog timeout MUST keep cachedApkPath so retry skips download
        state = AppUpdateLogic.reduce(state, UpdateInstallEvent.WatchdogTimedOut)
        assertEquals(UpdateInstallPhase.TIMEOUT, state.phase)
        assertTrue(state.hasCachedApk)

        // RetryInstall MUST jump directly to INSTALLING without going through DOWNLOADING
        state = AppUpdateLogic.reduce(state, UpdateInstallEvent.RetryInstall)
        assertEquals(UpdateInstallPhase.INSTALLING, state.phase)
        assertEquals(cachedPath, state.cachedApkPath)

        state = AppUpdateLogic.reduce(state, UpdateInstallEvent.InstallerOpened)
        assertEquals(UpdateInstallPhase.INSTALLER_OPENED, state.phase)

        state = AppUpdateLogic.reduce(state, UpdateInstallEvent.InstallSucceeded)
        assertEquals(UpdateInstallPhase.SUCCESS, state.phase)
    }

    @Test
    fun stateTransitions_failureAndSignatureConflictAndCancel() {
        val ready =
            AppUpdateLogic.reduce(
                UpdateInstallState(),
                UpdateInstallEvent.ApkReady("v1.3.5", "/tmp/update-1.3.5.apk"),
            )
        val aborted =
            AppUpdateLogic.reduce(
                ready,
                UpdateInstallEvent.InstallFailed(
                    message = AppUpdateLogic.formatInstallFailureMessage(AppUpdateLogic.STATUS_FAILURE_ABORTED, null),
                    statusCode = AppUpdateLogic.STATUS_FAILURE_ABORTED,
                    isSignatureConflict = false,
                ),
            )
        assertEquals(UpdateInstallPhase.FAILED, aborted.phase)
        assertEquals("Installation canceled.", aborted.errorMessage)
        assertTrue(aborted.hasCachedApk)

        val conflict =
            AppUpdateLogic.reduce(
                ready,
                UpdateInstallEvent.InstallFailed(
                    message = AppUpdateLogic.formatInstallFailureMessage(AppUpdateLogic.STATUS_FAILURE_CONFLICT, null),
                    statusCode = AppUpdateLogic.STATUS_FAILURE_CONFLICT,
                    isSignatureConflict = AppUpdateLogic.isSignatureConflictStatus(AppUpdateLogic.STATUS_FAILURE_CONFLICT, null),
                ),
            )
        assertEquals(UpdateInstallPhase.SIGNATURE_CONFLICT, conflict.phase)

        val reset = AppUpdateLogic.reduce(conflict, UpdateInstallEvent.Reset)
        assertEquals(UpdateInstallPhase.IDLE, reset.phase)
        assertFalse(reset.hasCachedApk)
    }
}
