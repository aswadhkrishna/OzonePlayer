/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune

import android.graphics.Bitmap
import android.os.Build
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.Uri
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.key.Keyer
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.CachePolicy
import coil3.request.Options
import coil3.request.allowHardware
import coil3.request.bitmapConfig
import coil3.request.crossfade
import coil3.size.Precision
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.cast.protocol.LocalCastHttpServer
import moe.rukamori.archivetune.constants.MaxImageCacheSizeKey
import moe.rukamori.archivetune.constants.SmartTrimmerKey
import moe.rukamori.archivetune.external.ExternalSourceRedactor
import moe.rukamori.archivetune.external.subsonic.SubsonicClient
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.storage.StorageFolderKind
import moe.rukamori.archivetune.storage.StorageLocationRepository
import moe.rukamori.archivetune.utils.dataStore
import moe.rukamori.archivetune.utils.get
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

internal fun App.createAppImageLoader(context: PlatformContext): ImageLoader {
    val smartTrimmer = dataStore[SmartTrimmerKey] ?: false
    val imageCacheConfig = resolveImageDiskCacheConfig(dataStore[MaxImageCacheSizeKey])

    val diskCache =
        DiskCache
            .Builder()
            .directory(StorageLocationRepository.cacheDirectory(this, StorageFolderKind.IMAGE_CACHE))
            .maxSizeBytes(imageCacheConfig.maxSizeBytes)
            .build()

    if (smartTrimmer && imageCacheConfig.policy == CachePolicy.ENABLED && didRunImageCacheTrim.compareAndSet(false, true)) {
        applicationScope.launch(Dispatchers.IO) { trimImageDiskCache(diskCache) }
    }

    val imageOkHttp =
        OkHttpClient
            .Builder()
            .dns(YouTube.dns)
            .dispatcher(
                Dispatcher().apply {
                    maxRequests = 48
                    maxRequestsPerHost = 12
                },
            )
            .connectionPool(ConnectionPool(12, 5, TimeUnit.MINUTES))
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .addInterceptor(lanImageHttpInterceptor())
            .build()

    return ImageLoader
        .Builder(this)
        .components {
            add(SubsonicCoverArtKeyer())
            add(OkHttpNetworkFetcherFactory(callFactory = { imageOkHttp }))
        }
        .memoryCache {
            MemoryCache.Builder()
                .maxSizePercent(this, 0.25)
                .build()
        }
        .crossfade(true)
        .precision(Precision.INEXACT)
        .bitmapConfig(Bitmap.Config.ARGB_8888)
        .allowHardware(Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
        .diskCache(diskCache)
        .diskCachePolicy(imageCacheConfig.policy)
        .build()
}

private fun lanImageHttpInterceptor(): Interceptor =
    Interceptor { chain ->
        val request = chain.request()
        val url = request.url.toString()
        if (!SubsonicClient.isLanHttpUrl(url)) {
            return@Interceptor chain.proceed(request)
        }
        val opened = LocalCastHttpServer.openRemoteHttpResource(
            remoteUrl = url,
            fallbackMimeType = "image/jpeg",
            rangeHeader = null,
            isHead = false,
        ) ?: throw IOException("Unable to load LAN artwork")
        val bytes = opened.use { res ->
            res.input?.readBytes() ?: ByteArray(0)
        }
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(opened.statusCode)
            .message(opened.statusMessage)
            .body(bytes.toResponseBody(opened.mimeType.toMediaTypeOrNull()))
            .build()
    }

private class SubsonicCoverArtKeyer : Keyer<Uri> {
    override fun key(data: Uri, options: Options): String? =
        ExternalSourceRedactor.stableCoverArtCacheKey(data.toString())
}

internal fun trimImageDiskCache(diskCache: DiskCache) {
    try {
        val limitBytes = diskCache.maxSize
        if (limitBytes <= 0L || limitBytes == Long.MAX_VALUE) return

        val dir = File(diskCache.directory.toString())
        if (!dir.exists()) return

        val files =
            dir
                .walkTopDown()
                .filter { it.isFile }
                .sortedBy { it.lastModified() }
                .toList()
        var currentSize = files.sumOf { it.length() }
        if (currentSize <= limitBytes) return

        for (file in files) {
            if (currentSize <= limitBytes) break
            val size = file.length()
            if (runCatching { file.delete() }.getOrDefault(false)) currentSize -= size
        }
    } catch (_: Exception) {
    }
}

internal data class ImageDiskCacheConfig(
    val policy: CachePolicy,
    val maxSizeBytes: Long,
)

internal fun resolveImageDiskCacheConfig(maxImageCacheSizeMb: Int?): ImageDiskCacheConfig {
    val sizeMb = maxImageCacheSizeMb ?: 512
    if (sizeMb == 0) return ImageDiskCacheConfig(policy = CachePolicy.DISABLED, maxSizeBytes = 1L)
    if (sizeMb < 0) return ImageDiskCacheConfig(policy = CachePolicy.ENABLED, maxSizeBytes = Long.MAX_VALUE)
    val bytesPerMb = 1024L * 1024L
    val safeSizeMb = sizeMb.toLong().coerceAtMost(Long.MAX_VALUE / bytesPerMb)
    return ImageDiskCacheConfig(policy = CachePolicy.ENABLED, maxSizeBytes = safeSizeMb * bytesPerMb)
}
