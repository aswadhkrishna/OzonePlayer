/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.playback

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.io.InterruptedIOException

/**
 * Bridges synchronous Media3 DataSource resolution to suspend IO code.
 *
 * Media3's Loader cancels active LoadTasks by interrupting the loader thread.
 * Calling [runBlocking] on an interrupted thread throws [InterruptedException] or
 * a coroutine [CancellationException] (JobCancellationException) wrapping it;
 * letting a non-IOException escape DataSource.open() causes Media3 Loader to wrap
 * it into a fatal [androidx.media3.exoplayer.upstream.Loader.UnexpectedLoaderException]
 * (PlaybackException.ERROR_CODE_IO_UNSPECIFIED / "Source error").
 * Mapping thread interruption and cancellation to [InterruptedIOException] keeps
 * cancellation within Media3's standard IOException contract.
 */
internal inline fun <T> runBlockingForDataSource(
    crossinline block: suspend () -> T,
): T {
    if (Thread.currentThread().isInterrupted) {
        throw InterruptedIOException("DataSource load interrupted")
    }
    return try {
        runBlocking(Dispatchers.IO) {
            block()
        }
    } catch (e: InterruptedException) {
        throw InterruptedIOException("DataSource load interrupted").apply { initCause(e) }
    } catch (e: CancellationException) {
        throw InterruptedIOException("DataSource load cancelled").apply { initCause(e) }
    }
}
