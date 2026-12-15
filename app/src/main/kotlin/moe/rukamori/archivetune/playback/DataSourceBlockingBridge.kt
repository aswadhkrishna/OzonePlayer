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
 * Any interrupt flag set at entry is treated as stale and cleared (see below).
 */
internal inline fun <T> runBlockingForDataSource(
    crossinline block: suspend () -> T,
): T {
    // Media3 Loader.LoadTask clears the interrupt flag only when load()
    // returns normally; on the IOException path it leaks into the next
    // task on this pooled thread. A flag set at entry is therefore stale
    // (previous task) or a cancel that raced past Loader's own check --
    // never a reliable cancellation signal (Loadable.load() contract,
    // b/79223737). Clear it and proceed; a genuinely canceled task is
    // discarded by Loader via its canceled flag, and Loadable.cancelLoad()
    // has already signaled downstream layers.
    Thread.interrupted()
    return try {
        runBlocking(Dispatchers.IO) {
            block()
        }
    } catch (e: InterruptedException) {
        // InterruptedException clears the flag; restore it (DownloadUtil
        // precedent) so the interruption isn't lost across the
        // InterruptedIOException translation. Safe on the Loader thread:
        // this task is canceled (discarded by Loader) and the next task's
        // entry clear above sanitizes the pooled thread.
        Thread.currentThread().interrupt()
        throw InterruptedIOException("DataSource load interrupted").apply { initCause(e) }
    } catch (e: CancellationException) {
        // Restore only thread-originated cancellation (runBlocking on an
        // interrupted thread surfaces as JobCancellationException caused
        // by InterruptedException); don't fabricate an interrupt for pure
        // coroutine cancellation.
        if (generateSequence<Throwable?>(e) { it.cause }
                .any { it is InterruptedException }) {
            Thread.currentThread().interrupt()
        }
        throw InterruptedIOException("DataSource load cancelled").apply { initCause(e) }
    }
}
