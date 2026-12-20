/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.qa

import android.app.Application
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.BuildConfig
import moe.rukamori.archivetune.cast.protocol.LocalCastHttpServer
import moe.rukamori.archivetune.constants.InnerTubeCookieKey
import moe.rukamori.archivetune.constants.LastAlbumSyncKey
import moe.rukamori.archivetune.constants.LastLibSongSyncKey
import moe.rukamori.archivetune.constants.LastPlaylistSyncKey
import moe.rukamori.archivetune.constants.VisitorDataKey
import moe.rukamori.archivetune.external.subsonic.SubsonicClient
import moe.rukamori.archivetune.remoteconfig.RemoteConfigManager
import moe.rukamori.archivetune.utils.PlainPreferences
import moe.rukamori.archivetune.utils.SensitivePreferences
import moe.rukamori.archivetune.utils.dataStore
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

private val netStorageScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
private val qaCastServer by lazy { LocalCastHttpServer(lanAddressProvider = { "127.0.0.1" }) }

@Volatile
private var cachedYtStatus: String = "loading..."

@Volatile
private var cachedDbCounts: String = "tap probe or wait..."

@Volatile
private var cachedMaskedPrefsCount: String = "loading..."

internal fun registerNetworkAndStorageControls(application: Application) {
    refreshAsyncReadouts(application)

    val items = listOf(
        // ============================================================
        // 4. Sources & Network
        // ============================================================
        QaControlItem.Readout(
            id = "net.cast_server",
            category = "Sources & Network",
            title = "LocalCastHttpServer Status",
            description = "QA loopback server state, host, port",
            value = {
                if (qaCastServer.isRunning) {
                    "RUNNING · http://${qaCastServer.boundHost}:${qaCastServer.boundPort}"
                } else {
                    "STOPPED"
                }
            },
        ),
        QaControlItem.Action(
            id = "net.cast_start",
            category = "Sources & Network",
            title = "Start QA Cast HTTP Server",
            description = "Binds loopback-only test instance",
            actionLabel = "Start",
            onClick = {
                val res = qaCastServer.ensureStarted()
                QaOverrides.bumpRevision()
                if (res != null) {
                    QaEventLog.info("Cast", "QA server started on ${res.first}:${res.second}")
                } else {
                    QaEventLog.error("Cast", "Failed starting QA LocalCastHttpServer")
                }
            },
        ),
        QaControlItem.Action(
            id = "net.cast_stop",
            category = "Sources & Network",
            title = "Stop QA Cast HTTP Server",
            description = "Shuts down test server instance",
            actionLabel = "Stop",
            onClick = {
                qaCastServer.stop()
                QaOverrides.bumpRevision()
                QaEventLog.info("Cast", "QA server stopped")
            },
        ),
        QaControlItem.Probe(
            id = "probe.cast_health",
            category = "Sources & Network",
            title = "LocalCastHttpServer Health Probe",
            description = "Starts loopback server, serves test bytes via GET, verifies HTTP 200",
            run = {
                val start = System.currentTimeMillis()
                val payload = "ozone-qa-ok".toByteArray(Charsets.UTF_8)
                val wasRunning = qaCastServer.isRunning
                val urlStr = qaCastServer.registerMediaBytes(payload, "text/plain")
                val ok = if (urlStr == null) {
                    false
                } else {
                    runCatching {
                        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                            requestMethod = "GET"
                            connectTimeout = 3_000
                            readTimeout = 3_000
                        }
                        try {
                            val code = conn.responseCode
                            val body = conn.inputStream.bufferedReader().readText()
                            code == 200 && body == "ozone-qa-ok"
                        } finally {
                            conn.disconnect()
                        }
                    }.getOrDefault(false)
                }
                if (!wasRunning) qaCastServer.stop()
                QaOverrides.bumpRevision()
                val elapsed = System.currentTimeMillis() - start
                QaProbeResult(ok, if (ok) "HTTP 200 loopback verified" else "Cast health failed", elapsed)
            },
        ),
        QaControlItem.Probe(
            id = "probe.subsonic_json_r8",
            category = "Sources & Network",
            title = "SubsonicClient JSON R8 Probe",
            description = "Tests org.json ping and albumList2 parsing without reflection",
            run = {
                val start = System.currentTimeMillis()
                val pingJson = """{"subsonic-response":{"status":"ok","version":"1.16.1","type":"navidrome","openSubsonic":true}}"""
                val albumJson = """{"subsonic-response":{"status":"ok","version":"1.16.1","albumList2":{"album":[{"id":"a1","name":"Test Album","artist":"Ozone","year":2026}]}}}"""
                val ping = SubsonicClient.parsePingResponse(pingJson, latencyMs = 1L)
                val albums = SubsonicClient.parseAlbumList2Response(albumJson)
                val ok = ping.ok && ping.openSubsonic && albums.size == 1 && albums.first().id == "a1"
                val elapsed = System.currentTimeMillis() - start
                QaProbeResult(ok, "pingOk=${ping.ok}, albums=${albums.size}, type=${ping.serverType}", elapsed)
            },
        ),
        QaControlItem.Probe(
            id = "probe.lan_cleartext_guard",
            category = "Sources & Network",
            title = "LanCleartextHttpDataSource Guard",
            description = "Verifies LAN IPv4 accepted and public hosts rejected",
            run = {
                val start = System.currentTimeMillis()
                val lanOk = SubsonicClient.isLanHost("192.168.1.42")
                val loopbackOk = SubsonicClient.isLanHost("127.0.0.1")
                val publicRejected = !SubsonicClient.isLanHost("example.com")
                val ok = lanOk && loopbackOk && publicRejected
                val elapsed = System.currentTimeMillis() - start
                QaProbeResult(ok, "lan=$lanOk, loopback=$loopbackOk, publicRejected=$publicRejected", elapsed)
            },
        ),
        QaControlItem.Readout(
            id = "net.yt_sync_status",
            category = "Sources & Network",
            title = "YouTube Sync Status (Masked)",
            description = "Presence only — raw cookies/tokens are never displayed",
            value = { cachedYtStatus },
        ),
        QaControlItem.Toggle(
            id = "net.yt_sim_offline",
            category = "Sources & Network",
            title = "Simulate YouTube Offline",
            description = "Sets qa.yt.simulate_offline override flag",
            defaultValue = false,
            getValue = { QaOverrides.getToggle("qa.yt.simulate_offline", false) },
            setValue = {
                QaOverrides.setToggle("qa.yt.simulate_offline", it)
                QaEventLog.info("YouTube", "Simulate offline -> $it")
            },
        ),
        QaControlItem.Toggle(
            id = "net.yt_sim_expired",
            category = "Sources & Network",
            title = "Simulate Expired YT Session",
            description = "Sets qa.yt.simulate_expired override flag",
            defaultValue = false,
            getValue = { QaOverrides.getToggle("qa.yt.simulate_expired", false) },
            setValue = {
                QaOverrides.setToggle("qa.yt.simulate_expired", it)
                QaEventLog.info("YouTube", "Simulate expired session -> $it")
            },
        ),

        // ============================================================
        // 5. Storage & Compliance
        // ============================================================
        QaControlItem.Readout(
            id = "storage.build_cert",
            category = "Storage & Compliance",
            title = "Build & Signing Cert SHA-256",
            description = "applicationId, version, signing certificate fingerprint",
            value = {
                "${application.packageName} · v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · SHA-256: ${readSigningSha256(application)}"
            },
        ),
        QaControlItem.Readout(
            id = "storage.prefs_summary",
            category = "Storage & Compliance",
            title = "DataStore Keys (Auth Masked)",
            description = "Classified key counts; all SensitivePreferences values masked",
            value = { cachedMaskedPrefsCount },
        ),
        QaControlItem.Readout(
            id = "storage.room_counts",
            category = "Storage & Compliance",
            title = "Room DB Row Counts",
            description = "Read-only row counts from song.db",
            value = { cachedDbCounts },
        ),
        QaControlItem.Action(
            id = "storage.refresh_readouts",
            category = "Storage & Compliance",
            title = "Refresh Storage & Sync Readouts",
            description = "Re-queries DataStore counts (masked) and Room row counts",
            actionLabel = "Refresh",
            onClick = {
                refreshAsyncReadouts(application)
                QaEventLog.info("Storage", "Refreshed masked prefs, YT sync, and Room counts")
            },
        ),
        QaControlItem.Action(
            id = "storage.clear_safe_cache",
            category = "Storage & Compliance",
            title = "Clear Safe App Caches",
            description = "Clears RemoteConfig cache and temp cache files (never clears auth/DB)",
            actionLabel = "Clear",
            onClick = {
                netStorageScope.launch {
                    RemoteConfigManager.clearCache(application)
                    runCatching {
                        application.cacheDir.listFiles()?.forEach { file ->
                            if (file.isFile && file.name.endsWith(".tmp")) file.delete()
                        }
                    }
                    QaEventLog.info("Storage", "Cleared safe temp & RemoteConfig caches")
                }
            },
        ),
        QaControlItem.Probe(
            id = "probe.play_protect_permissions",
            category = "Storage & Compliance",
            title = "Play Protect Permission Checklist",
            description = "Checks merged manifest for restricted permissions",
            run = {
                val start = System.currentTimeMillis()
                val restricted = listOf(
                    "android.permission.SYSTEM_ALERT_WINDOW",
                    "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE",
                    "android.permission.REQUEST_INSTALL_PACKAGES",
                    "android.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION",
                )
                val requested = readRequestedPermissions(application)
                val found = restricted.filter { it in requested }
                val elapsed = System.currentTimeMillis() - start
                if (found.isEmpty()) {
                    QaProbeResult(true, "All ${restricted.size} restricted perms absent", elapsed)
                } else {
                    val shortNames = found.joinToString(", ") { it.substringAfterLast('.') }
                    QaProbeResult(false, "Present in merged manifest: $shortNames", elapsed)
                }
            },
        ),
    )

    QaControlRegistry.registerAll(items)
}

private fun refreshAsyncReadouts(application: Application) {
    netStorageScope.launch {
        runCatching {
            val prefs = application.dataStore.data.first()
            val hasCookie = !prefs[InnerTubeCookieKey].isNullOrBlank()
            val hasVisitor = !prefs[VisitorDataKey].isNullOrBlank()
            val lastLib = prefs[LastLibSongSyncKey] ?: 0L
            val lastAlb = prefs[LastAlbumSyncKey] ?: 0L
            val lastPl = prefs[LastPlaylistSyncKey] ?: 0L
            cachedYtStatus = "cookie=${if (hasCookie) "***SET***" else "unset"} · visitor=${if (hasVisitor) "***SET***" else "unset"} · sync(lib=$lastLib, alb=$lastAlb, pl=$lastPl)"

            val totalSensitive = SensitivePreferences.KEYS.size
            val totalPlain = PlainPreferences.KEYS.size
            cachedMaskedPrefsCount = "plain=$totalPlain · secure=$totalSensitive (values masked)"
        }
        cachedDbCounts = readRoomRowCounts(application)
        QaOverrides.bumpRevision()
    }
}

private fun readRoomRowCounts(application: Application): String {
    val dbFile: File = application.getDatabasePath("song.db")
    if (!dbFile.exists()) return "song.db not created yet"
    val tables = listOf("song", "album", "artist", "playlist", "event", "format")
    return runCatching {
        SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            tables.joinToString(" · ") { table ->
                val count = runCatching {
                    db.rawQuery("SELECT COUNT(*) FROM $table", null).use { c ->
                        if (c.moveToFirst()) c.getLong(0) else -1L
                    }
                }.getOrDefault(-1L)
                "$table=$count"
            }
        }
    }.getOrElse { "read error: ${it.message}" }
}

@Suppress("DEPRECATION")
private fun readRequestedPermissions(application: Application): Set<String> =
    runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            application.packageManager.getPackageInfo(
                application.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
            )
        } else {
            application.packageManager.getPackageInfo(
                application.packageName,
                PackageManager.GET_PERMISSIONS,
            )
        }
        info.requestedPermissions?.toSet().orEmpty()
    }.getOrDefault(emptySet())

@Suppress("DEPRECATION")
private fun readSigningSha256(application: Application): String =
    runCatching {
        val sigBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = application.packageManager.getPackageInfo(
                application.packageName,
                PackageManager.GET_SIGNING_CERTIFICATES,
            )
            info.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
        } else {
            val info = application.packageManager.getPackageInfo(
                application.packageName,
                PackageManager.GET_SIGNATURES,
            )
            info.signatures?.firstOrNull()?.toByteArray()
        } ?: return "unavailable"
        val digest = MessageDigest.getInstance("SHA-256").digest(sigBytes)
        digest.take(8).joinToString(":") { "%02X".format(it) } + "..."
    }.getOrDefault("unavailable")
