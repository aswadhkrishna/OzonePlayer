/*
 * Ozone Player (2026)
 * Android MediaItem & Wi-Fi LAN IPv4 adapter for LocalCastHttpServer.
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.cast.protocol

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import moe.rukamori.archivetune.cast.CastMediaItemResolver
import moe.rukamori.archivetune.external.ExternalSourceRedactor
import moe.rukamori.archivetune.external.isSubsonicMediaIdOrUri
import moe.rukamori.archivetune.external.subsonic.SubsonicClient
import moe.rukamori.archivetune.external.subsonic.SubsonicRepositoryLocator
import timber.log.Timber
import java.io.File
import java.net.Inet4Address
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

data class PreparedCastMedia(
    val mediaItem: MediaItem,
    val streamUrl: String,
    val mimeType: String,
    val artworkUrl: String?,
)

/**
 * Resolves Android `MediaItem` URIs (`file://`, `content://`, `android.resource://`, and
 * resolved remote streams via [CastMediaItemResolver]) onto a shared [LocalCastHttpServer]
 * bound strictly to the active Wi-Fi/LAN IPv4 interface.
 */
class AndroidCastMediaPreparer(
    context: Context,
) {
    private val appContext = context.applicationContext

    val server: LocalCastHttpServer =
        LocalCastHttpServer(
            lanAddressProvider = { resolveWifiOrEthernetLanIpv4(appContext) },
            onLogWarn = { msg, err -> Timber.tag("Cast").w(err, "%s", msg) },
        )

    fun prepare(
        mediaItem: MediaItem,
        mediaItemResolver: CastMediaItemResolver? = null,
    ): PreparedCastMedia? {
        val rawUri = mediaItem.localConfiguration?.uri ?: return null
        val subsonicMime =
            if (isSubsonicMediaIdOrUri(rawUri.toString()) || isSubsonicMediaIdOrUri(mediaItem.mediaId)) {
                val ref = rawUri.toString().takeIf(::isSubsonicMediaIdOrUri) ?: mediaItem.mediaId
                SubsonicRepositoryLocator.get(appContext).resolveStreamBlocking(ref)?.mimeType
            } else {
                null
            }
        val fallbackMime = mediaItem.localConfiguration?.mimeType
            ?: subsonicMime
            ?: detectMimeType(rawUri, LocalCastHttpServer.DEFAULT_AUDIO_MIME_TYPE)

        val cachedResolved = AtomicReference<MediaItem?>(null)

        val opener =
            LocalCastHttpServer.ResourceOpener { rangeHeader, isHead ->
                val scheme = rawUri.scheme?.lowercase(Locale.US)
                when (scheme) {
                    "file" -> {
                        val file = rawUri.path?.let(::File) ?: return@ResourceOpener null
                        LocalCastHttpServer.openFileResource(file, fallbackMime, rangeHeader, isHead)
                    }
                    "content", "android.resource" -> openContentResource(rawUri, fallbackMime, rangeHeader, isHead)
                    "http", "https" -> {
                        if (mediaItemResolver == null) {
                            LocalCastHttpServer.openRemoteHttpResource(rawUri.toString(), fallbackMime, rangeHeader, isHead)
                        } else {
                            openViaResolver(mediaItem, cachedResolved.get(), { cachedResolved.set(it) }, mediaItemResolver, fallbackMime, rangeHeader, isHead)
                        }
                    }
                    else -> {
                        if (mediaItemResolver == null) {
                            null
                        } else {
                            openViaResolver(mediaItem, cachedResolved.get(), { cachedResolved.set(it) }, mediaItemResolver, fallbackMime, rangeHeader, isHead)
                        }
                    }
                }
            }

        val streamUrl = server.registerMediaOpener(opener) ?: return null
        val artworkUrl = prepareArtworkUrl(mediaItem)

        val updatedItem =
            mediaItem
                .buildUpon()
                .setUri(streamUrl.toUri())
                .setMimeType(fallbackMime)
                .apply {
                    if (artworkUrl != null) {
                        setMediaMetadata(
                            mediaItem.mediaMetadata
                                .buildUpon()
                                .setArtworkUri(artworkUrl.toUri())
                                .build(),
                        )
                    }
                }.build()

        return PreparedCastMedia(
            mediaItem = updatedItem,
            streamUrl = streamUrl,
            mimeType = fallbackMime,
            artworkUrl = artworkUrl,
        )
    }

    fun stop() {
        server.stop()
    }

    private fun prepareArtworkUrl(mediaItem: MediaItem): String? {
        val artUri = mediaItem.mediaMetadata.artworkUri ?: return null
        val scheme = artUri.scheme?.lowercase(Locale.US)
        val artString = artUri.toString()
        val shouldProxyArtwork =
            (scheme == "http" && SubsonicClient.isLanHttpUrl(artString)) ||
                ((scheme == "http" || scheme == "https") && ExternalSourceRedactor.containsSubsonicAuthParams(artString))
        if (shouldProxyArtwork) {
            return server.registerArtworkOpener { rangeHeader, isHead ->
                LocalCastHttpServer.openRemoteHttpResource(
                    remoteUrl = artString,
                    fallbackMimeType = LocalCastHttpServer.DEFAULT_IMAGE_MIME_TYPE,
                    rangeHeader = rangeHeader,
                    isHead = isHead,
                )
            }
        }
        if (scheme == "http" || scheme == "https") return artString
        if (scheme != "file" && scheme != "content" && scheme != "android.resource") return null

        val artMime = detectMimeType(artUri, LocalCastHttpServer.DEFAULT_IMAGE_MIME_TYPE)
        return server.registerArtworkOpener { rangeHeader, isHead ->
            when (scheme) {
                "file" -> artUri.path?.let(::File)?.let {
                    LocalCastHttpServer.openFileResource(it, artMime, rangeHeader, isHead)
                }
                else -> openContentResource(artUri, artMime, rangeHeader, isHead)
            }
        }
    }

    private fun openViaResolver(
        originalItem: MediaItem,
        alreadyResolved: MediaItem?,
        onResolved: (MediaItem) -> Unit,
        resolver: CastMediaItemResolver,
        fallbackMime: String,
        rangeHeader: String?,
        isHead: Boolean,
    ): LocalCastHttpServer.OpenedResource? {
        val resolved = alreadyResolved ?: resolver.resolveForCast(originalItem).also(onResolved)
        val resolvedUri = resolved.localConfiguration?.uri ?: return null
        val mime = resolved.localConfiguration?.mimeType ?: fallbackMime
        val scheme = resolvedUri.scheme?.lowercase(Locale.US)
        return when (scheme) {
            "file" -> resolvedUri.path?.let(::File)?.let {
                LocalCastHttpServer.openFileResource(it, mime, rangeHeader, isHead)
            }
            "content", "android.resource" -> openContentResource(resolvedUri, mime, rangeHeader, isHead)
            "http", "https" -> LocalCastHttpServer.openRemoteHttpResource(resolvedUri.toString(), mime, rangeHeader, isHead)
            else -> null
        }
    }

    private fun openContentResource(
        uri: Uri,
        mimeType: String,
        rangeHeader: String?,
        isHead: Boolean,
    ): LocalCastHttpServer.OpenedResource? {
        val length = runCatching {
            appContext.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                pfd.statSize.takeIf { it >= 0L }
            }
        }.getOrNull()

        return LocalCastHttpServer.openStreamWithLength(
            inputProvider = { appContext.contentResolver.openInputStream(uri) },
            totalLength = length,
            mimeType = mimeType,
            rangeHeader = rangeHeader,
            isHead = isHead,
        )
    }

    private fun detectMimeType(uri: Uri, fallback: String): String =
        runCatching { appContext.contentResolver.getType(uri) }
            .getOrNull()
            ?.substringBefore(';')
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: uri.path
                ?.substringAfterLast('.', "")
                ?.takeIf { it.isNotBlank() }
                ?.lowercase(Locale.US)
                ?.let(MimeTypeMap.getSingleton()::getMimeTypeFromExtension)
            ?: fallback

    companion object {
        fun resolveWifiOrEthernetLanIpv4(context: Context): String? {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            if (cm != null) {
                val lanNetworks = cm.allNetworks.filter { network ->
                    val caps = cm.getNetworkCapabilities(network) ?: return@filter false
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                }
                for (network in lanNetworks) {
                    val linkProps = cm.getLinkProperties(network) ?: continue
                    val v4 = linkProps.linkAddresses
                        .asSequence()
                        .map { it.address }
                        .filterIsInstance<Inet4Address>()
                        .firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress && it.isSiteLocalAddress }
                    if (v4?.hostAddress != null) return v4.hostAddress
                }
            }
            return LocalCastHttpServer.defaultWifiLanIpv4Address()
        }
    }
}
