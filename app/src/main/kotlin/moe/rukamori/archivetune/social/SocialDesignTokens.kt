/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.social

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Design tokens for OzonePlayer's Chats & social surfaces.
 * Pure OLED palette, 8pt spacing grid, and concentric corner radii.
 */
object SocialDesignTokens {
    // Colors
    val BackgroundOled: Color = Color(0xFF050507)
    val GlassSurface: Color = Color(0xFF141518)
    val ElevatedSurface: Color = Color(0xFF13171F)
    val SheetSurface: Color = Color(0xFF10141B)
    val Hairline: Color = Color(0xFF232A36)
    val Accent: Color = Color(0xFF1E90E8)
    val Live: Color = Color(0xFF10B981)
    val Destructive: Color = Color(0xFFEF4444)
    val TextPrimary: Color = Color(0xFFF2F6FA)
    val TextSecondary: Color = Color(0xFF8A99AA)

    // Borders
    val HairlineWidth: Dp = 1.dp

    // 8pt spacing grid
    val Space1: Dp = 4.dp
    val Space2: Dp = 8.dp
    val Space3: Dp = 16.dp
    val Space4: Dp = 24.dp
    val Space5: Dp = 32.dp
    val Space6: Dp = 40.dp
    val Space7: Dp = 48.dp

    // Concentric radii (outer = inner + padding)
    val RadiusSheet: Dp = 28.dp
    val RadiusCard: Dp = 20.dp
    val RadiusInner: Dp = 12.dp
    val RadiusChip: Dp = 16.dp
    val RadiusPill: Dp = 999.dp

    val SheetShape = RoundedCornerShape(topStart = RadiusSheet, topEnd = RadiusSheet)
    val CardShape = RoundedCornerShape(RadiusCard)
    val InnerShape = RoundedCornerShape(RadiusInner)
    val ChipShape = RoundedCornerShape(RadiusChip)
    val PillShape = RoundedCornerShape(RadiusPill)
}
