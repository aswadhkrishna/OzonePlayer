/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.playback

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import moe.rukamori.archivetune.utils.resolver.InFlightRequestCoalescer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.InterruptedIOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class DataSourceBlockingBridgeTest {
    @Test
    fun runBlockingForDataSourceMapsThreadInterruptionToInterruptedIOException(): Unit = runBlocking {
        val started = CountDownLatch(1)
        val caught = AtomicReference<Throwable?>()

        val worker =
            thread(start = true) {
                try {
                    runBlockingForDataSource {
                        started.countDown()
                        delay(5_000)
                    }
                } catch (t: Throwable) {
                    caught.set(t)
                }
            }

        assertTrue(started.await(5, TimeUnit.SECONDS))
        worker.interrupt()
        worker.join(5_000)
        assertFalse(worker.isAlive)

        val throwable = caught.get()
        assertTrue("Expected InterruptedIOException, got $throwable", throwable is InterruptedIOException)
    }

    @Test
    fun runBlockingForDataSourceClearsPreInterruptedThreadAndRunsBlock(): Unit = runBlocking {
        val caught = AtomicReference<Throwable?>()
        val executions = AtomicInteger(0)
        val first = AtomicReference<String?>()
        val second = AtomicReference<String?>()
        val interruptedAfter = AtomicBoolean(true)
        val worker =
            thread(start = true) {
                Thread.currentThread().interrupt()
                try {
                    first.set(
                        runBlockingForDataSource {
                            executions.incrementAndGet()
                            "ok"
                        },
                    )
                    second.set(
                        runBlockingForDataSource {
                            executions.incrementAndGet()
                            "ok"
                        },
                    )
                    interruptedAfter.set(Thread.currentThread().isInterrupted)
                } catch (t: Throwable) {
                    caught.set(t)
                }
            }
        worker.join(5_000)
        assertFalse(worker.isAlive)
        assertTrue("Expected no throwable, got ${caught.get()}", caught.get() == null)
        assertEquals("ok", first.get())
        assertEquals("ok", second.get())
        assertEquals(2, executions.get())
        assertFalse(interruptedAfter.get())
    }

    @Test
    fun runBlockingForDataSourceRestoresInterruptOnInterruptedException(): Unit = runBlocking {
        val caught = AtomicReference<Throwable?>()
        val interruptedInCatch = AtomicBoolean(false)
        val worker =
            thread(start = true) {
                try {
                    runBlockingForDataSource { throw InterruptedException("boom") }
                } catch (t: Throwable) {
                    caught.set(t)
                    interruptedInCatch.set(Thread.currentThread().isInterrupted)
                } finally {
                    Thread.interrupted()
                }
            }
        worker.join(5_000)
        assertFalse(worker.isAlive)
        assertTrue("Expected InterruptedIOException, got ${caught.get()}", caught.get() is InterruptedIOException)
        assertTrue(interruptedInCatch.get())
    }

    @Test
    fun runBlockingForDataSourceDoesNotFabricateInterruptOnCancellationException(): Unit = runBlocking {
        val caught = AtomicReference<Throwable?>()
        val interruptedInCatch = AtomicBoolean(true)
        val worker =
            thread(start = true) {
                try {
                    runBlockingForDataSource { throw CancellationException("x") }
                } catch (t: Throwable) {
                    caught.set(t)
                    interruptedInCatch.set(Thread.currentThread().isInterrupted)
                }
            }
        worker.join(5_000)
        assertFalse(worker.isAlive)
        assertTrue("Expected InterruptedIOException, got ${caught.get()}", caught.get() is InterruptedIOException)
        assertFalse(interruptedInCatch.get())
    }

    @Test
    fun inFlightRequestCoalescerKeepsSharedWorkAliveWhenOneWaiterCancels(): Unit = runBlocking {
        val coalescer = InFlightRequestCoalescer<String, String>()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val executions = AtomicInteger(0)

        val firstCaller =
            async {
                coalescer.coalesce("video:HIGH") {
                    executions.incrementAndGet()
                    started.complete(Unit)
                    release.await()
                    "resolved-url"
                }
            }
        started.await()

        val secondCaller =
            async {
                coalescer.coalesce("video:HIGH") {
                    executions.incrementAndGet()
                    "unexpected-second-execution"
                }
            }

        firstCaller.cancel()
        var firstCancelled = false
        try {
            firstCaller.await()
        } catch (_: CancellationException) {
            firstCancelled = true
        }
        assertTrue(firstCancelled)

        release.complete(Unit)
        assertEquals("resolved-url", secondCaller.await())
        assertEquals(1, executions.get())
    }

    @Test
    fun inFlightRequestCoalescerCancelsUnderlyingWorkOnlyWhenAllWaitersCancel(): Unit = runBlocking {
        val coalescer = InFlightRequestCoalescer<String, String>()
        val started = CompletableDeferred<Unit>()
        val underlyingCancelled = CompletableDeferred<Unit>()
        val executions = AtomicInteger(0)

        val firstCaller =
            async {
                coalescer.coalesce("video:LOW") {
                    executions.incrementAndGet()
                    started.complete(Unit)
                    try {
                        delay(5_000)
                        "unreachable"
                    } catch (ce: CancellationException) {
                        underlyingCancelled.complete(Unit)
                        throw ce
                    }
                }
            }
        started.await()
        firstCaller.cancel()

        try {
            firstCaller.await()
        } catch (_: CancellationException) {
        }
        underlyingCancelled.await()

        val subsequent =
            coalescer.coalesce("video:LOW") {
                executions.incrementAndGet()
                "fresh-result"
            }
        assertEquals("fresh-result", subsequent)
        assertEquals(2, executions.get())
    }
}
