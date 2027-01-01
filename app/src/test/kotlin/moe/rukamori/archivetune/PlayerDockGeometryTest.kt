/*
 * Ozone Player (2026)
 * JVM Unit Tests verifying strict 8.dp vertical separation between Mini-Player and Bottom Navigation Bar.
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune

import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.constants.MiniPlayerBottomSpacing
import moe.rukamori.archivetune.constants.MiniPlayerHeight
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerDockGeometryTest {
    @Test
    fun sheetCollapsedOffset_keepsExact8dpGapWithGestureNavBar() {
        val safeBottom = 24.dp
        val floatingBottomPadding = safeBottom + 8.dp // matches YdsInsets.floatingToolbarBottomPadding()
        val navHeight = 64.dp
        val navTopEdge = floatingBottomPadding + navHeight

        val collapsedTopEdge =
            PlayerDockGeometry.sheetCollapsedOffset(
                safeBottomPadding = safeBottom,
                bottomBarHeight = navHeight,
                navBarHeight = navHeight,
                floatingToolbarBottomPadding = floatingBottomPadding,
            )
        val miniPlayerBottomEdge = collapsedTopEdge - MiniPlayerHeight
        val gap = miniPlayerBottomEdge - navTopEdge

        assertEquals(MiniPlayerBottomSpacing, gap)
        assertEquals(8.dp, gap)
    }

    @Test
    fun sheetCollapsedOffset_keepsExact8dpGapWith3ButtonNavBar() {
        val safeBottom = 48.dp
        val floatingBottomPadding = safeBottom + 8.dp
        val navHeight = 64.dp
        val navTopEdge = floatingBottomPadding + navHeight

        val collapsedTopEdge =
            PlayerDockGeometry.sheetCollapsedOffset(
                safeBottomPadding = safeBottom,
                bottomBarHeight = navHeight,
                navBarHeight = navHeight,
                floatingToolbarBottomPadding = floatingBottomPadding,
            )
        val miniPlayerBottomEdge = collapsedTopEdge - MiniPlayerHeight
        val gap = miniPlayerBottomEdge - navTopEdge

        assertEquals(8.dp, gap)
    }

    @Test
    fun sheetCollapsedOffset_preservesSafeBottomPaddingWhenNavBarHidden() {
        val safeBottom = 24.dp
        val floatingBottomPadding = safeBottom + 8.dp
        val navHeight = 64.dp

        val collapsedTopEdge =
            PlayerDockGeometry.sheetCollapsedOffset(
                safeBottomPadding = safeBottom,
                bottomBarHeight = 0.dp,
                navBarHeight = navHeight,
                floatingToolbarBottomPadding = floatingBottomPadding,
            )
        val miniPlayerBottomEdge = collapsedTopEdge - MiniPlayerHeight

        assertEquals(safeBottom + MiniPlayerBottomSpacing, miniPlayerBottomEdge)
    }
}
