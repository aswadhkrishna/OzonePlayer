/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginWebViewControllerTest {
    private class FakeWebView(
        val id: String,
    )

    @Test
    fun dispose_actsOnLatestAttachedInstanceAndClearsReferences() {
        val destroyed = mutableListOf<FakeWebView>()
        val controller = WebViewLifecycleController<FakeWebView> { destroyed.add(it) }

        val first = FakeWebView("first")
        val second = FakeWebView("second")

        controller.attach(first)
        assertSame(first, controller.currentInstance)
        assertTrue(controller.isActive(first))

        // Replacing with a newer instance destroys the superseded one once.
        controller.attach(second)
        assertEquals(listOf(first), destroyed)
        assertSame(second, controller.currentInstance)
        assertFalse(controller.isActive(first))
        assertTrue(controller.isActive(second))

        // Disposing acts on the latest instance (second), not any stale initial state.
        controller.dispose()
        assertEquals(listOf(first, second), destroyed)
        assertNull(controller.currentInstance)
        assertFalse(controller.isActive(second))
        assertTrue(controller.isDisposed)
    }

    @Test
    fun disposeAndRelease_neverDoubleDestroySameInstance() {
        val destroyed = mutableListOf<FakeWebView>()
        val controller = WebViewLifecycleController<FakeWebView> { destroyed.add(it) }

        val instance = FakeWebView("single")
        controller.attach(instance)

        controller.release(instance)
        controller.release(instance)
        controller.dispose()
        controller.dispose()

        assertEquals(1, destroyed.size)
        assertSame(instance, destroyed.single())
        assertNull(controller.currentInstance)
    }

    @Test
    fun idempotentAttachOfSameInstance_doesNotDestroyOrRecreate() {
        val destroyed = mutableListOf<FakeWebView>()
        val controller = WebViewLifecycleController<FakeWebView> { destroyed.add(it) }

        val instance = FakeWebView("stable")
        controller.attach(instance)
        controller.attach(instance)
        controller.attach(instance)

        assertTrue(destroyed.isEmpty())
        assertSame(instance, controller.currentInstance)
        assertTrue(controller.isActive(instance))
    }
}
